package com.gigfinder.controller;

import com.gigfinder.model.User;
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

    @PostMapping("/withdraw")
    public ResponseEntity<?> withdrawMoney(@RequestBody Map<String, Object> request) {
        Object bankAccount = request.get("bankAccount");
        if (!(bankAccount instanceof String account) || account.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Bank account is required"));
        }

        return withCurrentUser(user -> {
            BigDecimal newBalance = walletService.withdraw(user, request.get("amount"));
            return ResponseEntity.ok(Map.of(
                    "message", "Withdrawal to account " + mask(account) + " initiated successfully",
                    "newBalance", newBalance));
        });
    }

    @GetMapping("/transactions")
    public ResponseEntity<?> getTransactions() {
        // No transaction log exists yet.
        return withCurrentUser(user -> ResponseEntity.ok(Map.of("transactions", new Object[0])));
    }

    private ResponseEntity<?> withCurrentUser(Function<User, ResponseEntity<?>> action) {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        Optional<User> user = userRepository.findByEmail(email);
        if (user.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "User not found"));
        }
        try {
            return action.apply(user.get());
        } catch (TopUpUnavailableException e) {
            return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).body(Map.of("error", e.getMessage()));
        } catch (WalletException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("Wallet operation failed", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Wallet operation failed"));
        }
    }

    /** Shows only the last four characters of an account number. */
    private static String mask(String account) {
        String trimmed = account.trim();
        int visible = Math.min(4, trimmed.length());
        return "*".repeat(trimmed.length() - visible) + trimmed.substring(trimmed.length() - visible);
    }
}
