package com.gigfinder.service;

import com.gigfinder.model.Payment;
import com.gigfinder.model.User;
import com.gigfinder.model.Wallet;
import com.gigfinder.model.WalletTransaction;
import com.gigfinder.model.enums.WalletTransactionStatus;
import com.gigfinder.model.enums.WalletTransactionType;
import com.gigfinder.repository.WalletRepository;
import com.gigfinder.repository.WalletTransactionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Wallet balances and their history. Every balance change is written to wallet_transactions in
 * the same transaction as the change, with the balance it left behind.
 */
@Service
public class WalletService {

    /** Largest value the wallets.balance column (NUMERIC(10,2)) can hold. */
    static final BigDecimal MAX_BALANCE = new BigDecimal("99999999.99");

    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("^[0-9]{9,18}$");
    private static final Pattern IFSC = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern UPI_ID = Pattern.compile("^[a-zA-Z0-9.\\-_]{2,256}@[a-zA-Z]{2,64}$");

    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final PayoutAccountCrypto crypto;
    private final NotificationService notificationService;
    private final boolean unverifiedTopUpEnabled;

    public WalletService(WalletRepository walletRepository,
                         WalletTransactionRepository transactionRepository,
                         PayoutAccountCrypto crypto,
                         NotificationService notificationService,
                         @Value("${app.wallet.unverified-topup-enabled:false}") boolean unverifiedTopUpEnabled) {
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.crypto = crypto;
        this.notificationService = notificationService;
        this.unverifiedTopUpEnabled = unverifiedTopUpEnabled;
    }

    @Transactional
    public BigDecimal getBalance(User user) {
        return walletRepository.findByUser(user)
                .orElseGet(() -> walletRepository.save(newWallet(user)))
                .getBalance();
    }

    /** The user's latest 100 wallet entries, newest first. */
    @Transactional(readOnly = true)
    public List<WalletTransaction> transactions(User user) {
        return transactionRepository.findTop100ByUserOrderByCreatedAtDescIdDesc(user);
    }

    /**
     * Credits the wallet. There is no payment gateway yet, so nothing proves the money was
     * paid: this is refused unless app.wallet.unverified-topup-enabled is set (local
     * testing only). A real implementation must credit only after the gateway confirms.
     */
    @Transactional
    public BigDecimal addMoney(User user, Object rawAmount) {
        if (!unverifiedTopUpEnabled) {
            throw new TopUpUnavailableException();
        }
        BigDecimal amount = parseAmount(rawAmount);
        Wallet wallet = credit(user, amount);
        record(user, WalletTransactionType.TOP_UP, WalletTransactionStatus.COMPLETED, amount,
                wallet.getBalance(), "Money added (test mode, not verified by a gateway)", null);
        return wallet.getBalance();
    }

    /**
     * Credits the worker with a client's completed payment for a job. Runs inside the payment's
     * transaction, so the payment can't end up COMPLETED without the credit (or the reverse).
     * Crediting the same payment twice is a no-op.
     */
    @Transactional
    public void creditJobEarning(Payment payment) {
        if (transactionRepository.existsByPaymentIdAndType(payment.getId(), WalletTransactionType.JOB_EARNING)) {
            return;
        }
        User worker = payment.getWorker();
        String jobTitle = payment.getJob().getTitle();
        Wallet wallet = credit(worker, payment.getAmount());
        record(worker, WalletTransactionType.JOB_EARNING, WalletTransactionStatus.COMPLETED, payment.getAmount(),
                wallet.getBalance(), "Payment for job #" + payment.getJob().getId() + ": " + jobTitle, payment);
        notificationService.notify(worker, "PAYMENT_RECEIVED", "Payment received",
                "₹" + payment.getAmount().toPlainString() + " for '" + jobTitle + "' was added to your wallet",
                Map.of("jobId", payment.getJob().getId(), "amount", payment.getAmount()));
    }

    /** Where a withdrawal goes: a bank account (holder, number, IFSC) or a UPI id. */
    public record PayoutDestination(String accountHolder, String accountNumber, String ifsc, String upiId) {}

    /**
     * Requests a payout. The amount leaves the balance at once, so it can't be spent twice, and
     * waits as a PENDING withdrawal until an admin transfers it (and records the bank reference)
     * or rejects it, which gives the money back. The wallet row is locked for the whole
     * check-and-debit, so two concurrent withdrawals can't both pass the balance check.
     */
    @Transactional
    public WalletTransaction withdraw(User user, Object rawAmount, PayoutDestination destination) {
        BigDecimal amount = parseAmount(rawAmount);
        String[] described = describe(destination);   // {plain, masked}
        if (!crypto.isConfigured()) {
            throw new PayoutsUnavailableException();
        }

        Wallet wallet = walletRepository.findByUserForUpdate(user)
                .orElseThrow(() -> new WalletException("Insufficient balance"));
        if (wallet.getBalance().compareTo(amount) < 0) {
            throw new WalletException("Insufficient balance");
        }
        wallet.setBalance(wallet.getBalance().subtract(amount));
        wallet.setUpdatedAt(LocalDateTime.now());
        walletRepository.save(wallet);

        return transactionRepository.save(WalletTransaction.builder()
                .user(user)
                .type(WalletTransactionType.WITHDRAWAL)
                .status(WalletTransactionStatus.PENDING)
                .amount(amount)
                .balanceAfter(wallet.getBalance())
                .description("Withdrawal to " + described[1])
                .payoutAccountEncrypted(crypto.encrypt(described[0]))
                .payoutAccountMasked(described[1])
                .createdAt(LocalDateTime.now())
                .build());
    }

    // ------------------------------------------------------------------ admin: payouts

    /** Withdrawal requests: with a status, oldest first (a work queue); without, the latest 200. */
    @Transactional(readOnly = true)
    public List<WalletTransaction> payoutRequests(WalletTransactionStatus status) {
        return status == null
                ? transactionRepository.findTop200ByTypeOrderByCreatedAtDesc(WalletTransactionType.WITHDRAWAL)
                : transactionRepository.findByTypeAndStatusOrderByCreatedAtAsc(WalletTransactionType.WITHDRAWAL, status);
    }

    /** The full payout destination, for the admin making the transfer. */
    public String payoutDestination(WalletTransaction withdrawal) {
        if (withdrawal.getPayoutAccountEncrypted() == null) {
            return null;
        }
        String[] parts = crypto.decrypt(withdrawal.getPayoutAccountEncrypted()).split("\\|", -1);
        if ("UPI".equals(parts[0]) && parts.length == 2) {
            return "UPI: " + parts[1];
        }
        if ("BANK".equals(parts[0]) && parts.length == 4) {
            return "Bank: " + parts[1] + ", A/C " + parts[2] + ", IFSC " + parts[3];
        }
        return null;
    }

    /** Records that an admin transferred the money, with the bank's reference (UTR). */
    @Transactional
    public WalletTransaction markPayoutPaid(Long withdrawalId, User admin, String reference) {
        String ref = reference == null ? "" : reference.trim();
        if (ref.isEmpty() || ref.length() > 100) {
            throw new WalletException("Enter the bank transfer reference (UTR), up to 100 characters");
        }
        WalletTransaction withdrawal = pendingWithdrawal(withdrawalId);
        withdrawal.setStatus(WalletTransactionStatus.COMPLETED);
        withdrawal.setAdminNote("Bank reference: " + ref);
        withdrawal.setProcessedBy(admin);
        withdrawal.setProcessedAt(LocalDateTime.now());
        transactionRepository.save(withdrawal);

        notificationService.notify(withdrawal.getUser(), "PAYOUT_SENT", "Payout sent",
                "₹" + withdrawal.getAmount().toPlainString() + " was sent to " + withdrawal.getPayoutAccountMasked()
                        + ". Bank reference: " + ref,
                Map.of("transactionId", withdrawal.getId()));
        return withdrawal;
    }

    /** Turns a withdrawal down and puts the money back in the wallet. */
    @Transactional
    public WalletTransaction rejectPayout(Long withdrawalId, User admin, String reason) {
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty() || why.length() > 200) {
            throw new WalletException("Give a reason (up to 200 characters); the worker will see it");
        }
        WalletTransaction withdrawal = pendingWithdrawal(withdrawalId);
        withdrawal.setStatus(WalletTransactionStatus.REJECTED);
        withdrawal.setAdminNote(why);
        withdrawal.setProcessedBy(admin);
        withdrawal.setProcessedAt(LocalDateTime.now());
        transactionRepository.save(withdrawal);

        User user = withdrawal.getUser();
        Wallet wallet = credit(user, withdrawal.getAmount());
        record(user, WalletTransactionType.REFUND, WalletTransactionStatus.COMPLETED, withdrawal.getAmount(),
                wallet.getBalance(), "Withdrawal #" + withdrawal.getId() + " returned: " + why, null);

        notificationService.notify(user, "PAYOUT_REJECTED", "Withdrawal returned",
                "Your withdrawal of ₹" + withdrawal.getAmount().toPlainString()
                        + " was not sent and is back in your wallet. Reason: " + why,
                Map.of("transactionId", withdrawal.getId()));
        return withdrawal;
    }

    private WalletTransaction pendingWithdrawal(Long id) {
        WalletTransaction withdrawal = transactionRepository.findByIdForUpdate(id)
                .filter(t -> t.getType() == WalletTransactionType.WITHDRAWAL)
                .orElseThrow(() -> new PayoutNotFoundException());
        if (withdrawal.getStatus() != WalletTransactionStatus.PENDING) {
            throw new WalletException("This withdrawal was already " + withdrawal.getStatus().name().toLowerCase());
        }
        return withdrawal;
    }

    // ------------------------------------------------------------------ helpers

    private Wallet credit(User user, BigDecimal amount) {
        Wallet wallet = walletRepository.findByUserForUpdate(user)
                .orElseGet(() -> walletRepository.save(newWallet(user)));
        BigDecimal newBalance = wallet.getBalance().add(amount);
        if (newBalance.compareTo(MAX_BALANCE) > 0) {
            throw new WalletException("Amount exceeds the wallet limit");
        }
        wallet.setBalance(newBalance);
        wallet.setUpdatedAt(LocalDateTime.now());
        return walletRepository.save(wallet);
    }

    private void record(User user, WalletTransactionType type, WalletTransactionStatus status, BigDecimal amount,
                        BigDecimal balanceAfter, String description, Payment payment) {
        transactionRepository.save(WalletTransaction.builder()
                .user(user)
                .type(type)
                .status(status)
                .amount(amount)
                .balanceAfter(balanceAfter)
                .description(description.length() > 255 ? description.substring(0, 255) : description)
                .payment(payment)
                .createdAt(LocalDateTime.now())
                .build());
    }

    /**
     * Checks a payout destination and returns {stored form, masked form}. A UPI id wins if both
     * are given. "bankAccount" from older clients is accepted as the account number.
     */
    static String[] describe(PayoutDestination d) {
        if (d == null) {
            throw new WalletException("Bank account or UPI id is required");
        }
        if (d.upiId() != null && !d.upiId().isBlank()) {
            String upi = d.upiId().trim();
            if (!UPI_ID.matcher(upi).matches()) {
                throw new WalletException("Invalid UPI id");
            }
            int at = upi.indexOf('@');
            return new String[]{"UPI|" + upi, "UPI " + upi.substring(0, Math.min(2, at)) + "***" + upi.substring(at)};
        }
        String account = d.accountNumber() == null ? "" : d.accountNumber().replaceAll("\\s", "");
        if (account.isEmpty()) {
            throw new WalletException("Bank account or UPI id is required");
        }
        if (!ACCOUNT_NUMBER.matcher(account).matches()) {
            throw new WalletException("Bank account number must be 9 to 18 digits");
        }
        String ifsc = d.ifsc() == null ? "" : d.ifsc().trim().toUpperCase();
        if (!IFSC.matcher(ifsc).matches()) {
            throw new WalletException("Invalid IFSC code");
        }
        String holder = d.accountHolder() == null ? "" : d.accountHolder().trim();
        if (holder.isEmpty() || holder.length() > 100 || holder.contains("|")) {
            throw new WalletException("Account holder name is required");
        }
        return new String[]{"BANK|" + holder + "|" + account + "|" + ifsc,
                "Bank ****" + account.substring(account.length() - 4) + " (" + ifsc + ")"};
    }

    /**
     * Accepts a JSON number or numeric string (e.g. 100, 99.5, "250.00"): positive, at
     * most two decimal places, and within the column's range.
     */
    static BigDecimal parseAmount(Object raw) {
        BigDecimal amount;
        try {
            if (raw instanceof BigDecimal bd) {
                amount = bd;
            } else if (raw instanceof Number || raw instanceof String) {
                amount = new BigDecimal(raw.toString().trim());
            } else {
                throw new WalletException("Invalid amount");
            }
        } catch (NumberFormatException e) {
            throw new WalletException("Invalid amount");
        }

        if (amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 2
                || amount.compareTo(MAX_BALANCE) > 0) {
            throw new WalletException("Invalid amount");
        }
        return amount.setScale(2);
    }

    private static Wallet newWallet(User user) {
        return Wallet.builder()
                .user(user)
                .balance(BigDecimal.ZERO)
                .createdAt(LocalDateTime.now())
                .build();
    }

    public static class WalletException extends RuntimeException {
        public WalletException(String message) {
            super(message);
        }
    }

    public static class TopUpUnavailableException extends RuntimeException {
        public TopUpUnavailableException() {
            super("Adding money is unavailable until a payment gateway is configured");
        }
    }

    public static class PayoutsUnavailableException extends RuntimeException {
        public PayoutsUnavailableException() {
            super("Withdrawals are not set up on this server (PAYOUT_ENCRYPTION_KEY is missing)");
        }
    }

    public static class PayoutNotFoundException extends RuntimeException {
        public PayoutNotFoundException() {
            super("Withdrawal request not found");
        }
    }
}
