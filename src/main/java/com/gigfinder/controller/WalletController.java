package com.gigfinder.controller;

import com.gigfinder.model.User;
import com.gigfinder.model.WalletTransaction;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.service.WalletService;
import com.gigfinder.service.WalletService.TopUpUnavailableException;
import com.gigfinder.service.WalletService.WalletException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

@RestController
@RequestMapping("/api/wallet")
@RequiredArgsConstructor
@Slf4j
public class WalletController {

    private final WalletService walletService;
    private final UserRepository userRepository;

    @GetMapping("/balance")
    public ResponseEntity<?> getBalance() {
        return withCurrentUser(user -> ResponseEntity.ok(Map.of("balance", walletService.getBalance(user))));
    }

    @PostMapping("/add-money")
    public ResponseEntity<?> addMoney(@RequestBody Map<String, Object> request) {
        return withCurrentUser(user -> {
            BigDecimal newBalance = walletService.addMoney(user, request.get("amount"));
            return ResponseEntity.ok(Map.of(
                    "message", "Money added successfully",
                    "newBalance", newBalance));
        });
    }

    /**
     * Requests a payout. Body: {"amount", and either "upiId" or "accountHolder", "accountNumber"
     * (or "bankAccount"), "ifsc"}. The money is held at once; an admin sends it by bank transfer
     * and the request then shows as completed (or rejected and refunded) in the history.
     */
    @PostMapping("/withdraw")
    public ResponseEntity<?> withdrawMoney(@RequestBody Map<String, Object> request) {
        WalletService.PayoutDestination destination = new WalletService.PayoutDestination(
                text(request.get("accountHolder")),
                text(request.get("accountNumber") != null ? request.get("accountNumber") : request.get("bankAccount")),
                text(request.get("ifsc")),
                text(request.get("upiId")));

        return withCurrentUser(user -> {
            WalletTransaction withdrawal = walletService.withdraw(user, request.get("amount"), destination);
            return ResponseEntity.ok(Map.of(
                    "message", "Withdrawal to " + withdrawal.getPayoutAccountMasked()
                            + " requested. You'll be notified when the money is sent.",
                    "newBalance", withdrawal.getBalanceAfter(),
                    "transaction", toView(withdrawal)));
        });
    }

    /** The latest 100 wallet entries: earnings, withdrawals (with their status), refunds, top-ups. */
    @GetMapping("/transactions")
    public ResponseEntity<?> getTransactions() {
        return withCurrentUser(user -> ResponseEntity.ok(Map.of("transactions",
                walletService.transactions(user).stream().map(WalletController::toView).toList())));
    }

    static Map<String, Object> toView(WalletTransaction t) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", t.getId());
        m.put("type", t.getType().name());
        m.put("status", t.getStatus().name());
        m.put("amount", t.getAmount());
        m.put("balanceAfter", t.getBalanceAfter());
        m.put("description", t.getDescription());
        m.put("payoutAccount", t.getPayoutAccountMasked());
        m.put("note", t.getAdminNote());
        m.put("createdAt", t.getCreatedAt());
        m.put("processedAt", t.getProcessedAt());
        return m;
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private ResponseEntity<?> withCurrentUser(Function<User, ResponseEntity<?>> action) {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        Optional<User> user = userRepository.findByEmail(email);
        if (user.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "User not found"));
        }
        try {
            return action.apply(user.get());
        } catch (TopUpUnavailableException | WalletService.PayoutsUnavailableException e) {
            return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).body(Map.of("error", e.getMessage()));
        } catch (WalletException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("Wallet operation failed", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Wallet operation failed"));
        }
    }
}
