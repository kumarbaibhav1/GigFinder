package com.gigfinder.controller;

import com.gigfinder.dto.PaymentRequestDTO;
import com.gigfinder.service.PaymentService;
import com.gigfinder.service.PaymentService.PaymentGatewayUnavailableException;
import com.gigfinder.service.PaymentService.PaymentStateException;
import com.gigfinder.service.WalletService.WalletException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.function.Supplier;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
@Slf4j
public class PaymentController {

    private final PaymentService paymentService;

    /** Whether paying online works on this server, so the app can say so instead of failing. */
    @GetMapping("/gateway")
    public Map<String, Object> gateway() {
        boolean available = paymentService.isGatewayAvailable();
        return Map.of(
                "available", available,
                "mode", available ? "TEST" : "NONE",
                "message", available
                        ? "Test mode: payments succeed without charging anyone"
                        : "Online payment is not available yet");
    }

    @PostMapping
    public ResponseEntity<?> createPayment(@Valid @RequestBody PaymentRequestDTO paymentRequest) {
        return handle("Creating payment", () -> paymentService.createPayment(paymentRequest));
    }

    @PutMapping("/{id}/process")
    public ResponseEntity<?> processPayment(@PathVariable Long id) {
        return handle("Processing payment " + id, () -> paymentService.processPayment(id));
    }

    @GetMapping("/client")
    public ResponseEntity<?> getClientPayments() {
        return handle("Fetching client payments", paymentService::getClientPayments);
    }

    @GetMapping("/worker")
    public ResponseEntity<?> getWorkerPayments() {
        return handle("Fetching worker payments", paymentService::getWorkerPayments);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getPaymentById(@PathVariable Long id) {
        return handle("Fetching payment " + id, () -> paymentService.getPaymentById(id));
    }

    /**
     * Rejections the service raises on purpose (a plain RuntimeException, a payment in the wrong
     * state, a wallet limit) are a 400 with their message; no gateway is a 501; anything else is
     * a 500 that doesn't leak internals.
     */
    private ResponseEntity<?> handle(String what, Supplier<?> action) {
        try {
            return ResponseEntity.ok(action.get());
        } catch (PaymentGatewayUnavailableException e) {
            return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).body(Map.of("error", e.getMessage()));
        } catch (PaymentStateException | WalletException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (RuntimeException e) {
            if (e.getClass() == RuntimeException.class) {
                log.warn("{} rejected: {}", what, e.getMessage());
                return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
            }
            log.error("{} failed", what, e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Something went wrong. Please try again."));
        }
    }
}
