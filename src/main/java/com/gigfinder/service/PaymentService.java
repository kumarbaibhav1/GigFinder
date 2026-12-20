package com.gigfinder.service;

import com.gigfinder.dto.PaymentRequestDTO;
import com.gigfinder.dto.PaymentResponseDTO;
import com.gigfinder.model.Job;
import com.gigfinder.model.Payment;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.PaymentStatus;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.repository.PaymentRepository;
import com.gigfinder.repository.JobAssignmentRepository;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.util.SecurityUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PaymentService {
    
    private final PaymentRepository paymentRepository;
    private final JobRepository jobRepository;
    private final JobAssignmentRepository jobAssignmentRepository;
    private final UserRepository userRepository;
    private final WalletService walletService;

    /**
     * There is no real payment gateway yet. When this is on (dev profile), "processing" a payment
     * succeeds at once without charging anyone, so the flow can be tried end to end. Off by
     * default: then paying online answers 501 instead of pretending money moved.
     */
    @Value("${app.payments.simulated-gateway-enabled:false}")
    private boolean simulatedGatewayEnabled;

    public boolean isGatewayAvailable() {
        return simulatedGatewayEnabled;
    }
    
    @Transactional
    public PaymentResponseDTO createPayment(PaymentRequestDTO paymentRequest) {
        String username = SecurityUtil.getCurrentUsername();
        User currentUser = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
        
        Job job = jobRepository.findById(paymentRequest.getJobId())
                .orElseThrow(() -> new RuntimeException("Job not found"));
        
        // Verify the current user is the client of this job
        if (!job.getClient().getUser().getId().equals(currentUser.getId())) {
            throw new RuntimeException("Not authorized to make payment for this job");
        }
        
        if (job.getStatus() != com.gigfinder.model.enums.JobStatus.COMPLETED) {
            throw new RuntimeException("You can pay once the job is completed");
        }
        if (!simulatedGatewayEnabled) {
            throw new PaymentGatewayUnavailableException();
        }

        // Check if payment already exists for this job
        Optional<Payment> existingPayment = paymentRepository.findByJobId(job.getId());
        if (existingPayment.isPresent()) {
            throw new RuntimeException("Payment already exists for this job");
        }
        
        // The worker who did the job
        User worker = job.getWorker() != null ? job.getWorker()
                : jobAssignmentRepository.findByJob(job)
                        .map(a -> a.getWorker().getUser())
                        .orElseThrow(() -> new RuntimeException("No worker assigned to this job"));

        Payment payment = Payment.builder()
                .job(job)
                .client(currentUser)
                .worker(worker)
                .amount(paymentRequest.getAmount())
                .status(PaymentStatus.PENDING)
                .paymentMethod(paymentRequest.getPaymentMethod())
                .transactionId(generateTransactionId())
                .build();
        
        Payment savedPayment = paymentRepository.save(payment);
        return convertToPaymentResponseDTO(savedPayment);
    }
    
    @Transactional
    public PaymentResponseDTO processPayment(Long paymentId) {
        String username = SecurityUtil.getCurrentUsername();
        User currentUser = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new RuntimeException("Payment not found"));

        // Only the client who owes the payment may settle it. Answer "not found" to
        // anyone else, so payment ids can't be probed.
        if (!payment.getClient().getId().equals(currentUser.getId())) {
            throw new RuntimeException("Payment not found");
        }
        // Settling twice (or reviving a failed/refunded payment) is not allowed.
        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new PaymentStateException("Payment cannot be processed: it is " + payment.getStatus());
        }

        if (!simulatedGatewayEnabled) {
            throw new PaymentGatewayUnavailableException();
        }

        // Test-mode gateway: nothing is charged. A real gateway integration must mark the payment
        // COMPLETED only once the provider confirms the charge (e.g. a verified webhook).
        payment.setStatus(PaymentStatus.COMPLETED);
        payment.setPaymentDate(LocalDateTime.now());
        Payment savedPayment = paymentRepository.save(payment);

        // Same transaction: the payment can't be COMPLETED without the worker being credited.
        walletService.creditJobEarning(savedPayment);
        return convertToPaymentResponseDTO(savedPayment);
    }
    
    public List<PaymentResponseDTO> getClientPayments() {
        String username = SecurityUtil.getCurrentUsername();
        User currentUser = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
        List<Payment> payments = paymentRepository.findByClient(currentUser);
        return payments.stream()
                .map(this::convertToPaymentResponseDTO)
                .collect(Collectors.toList());
    }
    
    public List<PaymentResponseDTO> getWorkerPayments() {
        String username = SecurityUtil.getCurrentUsername();
        User currentUser = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
        List<Payment> payments = paymentRepository.findByWorker(currentUser);
        return payments.stream()
                .map(this::convertToPaymentResponseDTO)
                .collect(Collectors.toList());
    }
    
    public PaymentResponseDTO getPaymentById(Long paymentId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new RuntimeException("Payment not found"));
        
        String username = SecurityUtil.getCurrentUsername();
        User currentUser = userRepository.findByEmail(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
        if (!payment.getClient().getId().equals(currentUser.getId()) && 
            !payment.getWorker().getId().equals(currentUser.getId())) {
            throw new RuntimeException("Not authorized to view this payment");
        }
        
        return convertToPaymentResponseDTO(payment);
    }
    
    public static class PaymentGatewayUnavailableException extends RuntimeException {
        public PaymentGatewayUnavailableException() {
            super("Online payment is not available yet: no payment gateway is set up");
        }
    }

    public static class PaymentStateException extends RuntimeException {
        public PaymentStateException(String message) {
            super(message);
        }
    }

    private String generateTransactionId() {
        return "TXN_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }
    
    private PaymentResponseDTO convertToPaymentResponseDTO(Payment payment) {
        PaymentResponseDTO dto = new PaymentResponseDTO();
        dto.setId(payment.getId());
        dto.setJobId(payment.getJob().getId());
        dto.setClientName(payment.getClient().getName());
        dto.setWorkerName(payment.getWorker().getName());
        dto.setAmount(payment.getAmount());
        dto.setStatus(payment.getStatus());
        dto.setPaymentMethod(payment.getPaymentMethod());
        dto.setTransactionId(payment.getTransactionId());
        dto.setPaymentDate(payment.getPaymentDate());
        dto.setFailureReason(payment.getFailureReason());
        dto.setCreatedAt(payment.getCreatedAt());
        return dto;
    }
}
