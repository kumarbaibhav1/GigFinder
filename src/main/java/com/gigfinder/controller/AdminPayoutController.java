package com.gigfinder.controller;

import com.gigfinder.model.User;
import com.gigfinder.model.WalletTransaction;
import com.gigfinder.model.enums.WalletTransactionStatus;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.service.WalletService;
import com.gigfinder.service.WalletService.PayoutNotFoundException;
import com.gigfinder.service.WalletService.WalletException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.function.Function;

/**
 * Withdrawal requests for admins (/api/admin/** is ADMIN-only in SecurityConfig). There is no
 * payout provider: an admin sends the money from the company bank account, then records the
 * bank reference here, or rejects the request, which refunds the worker's wallet.
 */
@RestController
@RequestMapping("/api/admin/payouts")
@RequiredArgsConstructor
@Slf4j
public class AdminPayoutController {

    private final WalletService walletService;
    private final UserRepository userRepository;

    /** ?status=PENDING (default) | COMPLETED | REJECTED | ALL */
    @GetMapping
    public ResponseEntity<?> list(@RequestParam(defaultValue = "PENDING") String status) {
        WalletTransactionStatus wanted = null;
        if (!"ALL".equalsIgnoreCase(status)) {
            try {
                wanted = WalletTransactionStatus.valueOf(status.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().body(Map.of("error", "Unknown status: " + status));
            }
        }
        return ResponseEntity.ok(walletService.payoutRequests(wanted).stream().map(this::toView).toList());
    }

    /** Body: {"reference": "<bank UTR>"} */
    @PostMapping("/{id}/paid")
    public ResponseEntity<?> markPaid(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        return asAdmin(admin -> ResponseEntity.ok(toView(
                walletService.markPayoutPaid(id, admin, body != null ? body.get("reference") : null))));
    }

    /** Body: {"reason": "..."} (shown to the worker). The amount goes back to their wallet. */
    @PostMapping("/{id}/reject")
    public ResponseEntity<?> reject(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        return asAdmin(admin -> ResponseEntity.ok(toView(
                walletService.rejectPayout(id, admin, body != null ? body.get("reason") : null))));
    }

    private Map<String, Object> toView(WalletTransaction t) {
        Map<String, Object> m = WalletController.toView(t);
        m.put("userId", t.getUser().getId());
        m.put("userName", t.getUser().getName());
        m.put("userPhone", t.getUser().getPhone());
        m.put("userEmail", t.getUser().getEmail());
        m.put("destination", walletService.payoutDestination(t));
        m.put("processedBy", t.getProcessedBy() != null ? t.getProcessedBy().getName() : null);
        return m;
    }

    private ResponseEntity<?> asAdmin(Function<User, ResponseEntity<?>> action) {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User admin = userRepository.findByEmail(email).orElse(null);
        if (admin == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "User not found"));
        }
        try {
            return action.apply(admin);
        } catch (PayoutNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (WalletException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("Payout action failed", e);
            return ResponseEntity.internalServerError().body(Map.of("error", "Payout action failed"));
        }
    }
}
