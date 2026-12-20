package com.gigfinder.service;

import com.gigfinder.model.User;
import com.gigfinder.model.Wallet;
import com.gigfinder.repository.WalletRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Service
public class WalletService {

    /** Largest value the wallets.balance column (NUMERIC(10,2)) can hold. */
    static final BigDecimal MAX_BALANCE = new BigDecimal("99999999.99");

    private final WalletRepository walletRepository;
    private final boolean unverifiedTopUpEnabled;

    public WalletService(WalletRepository walletRepository,
                         @Value("${app.wallet.unverified-topup-enabled:false}") boolean unverifiedTopUpEnabled) {
        this.walletRepository = walletRepository;
        this.unverifiedTopUpEnabled = unverifiedTopUpEnabled;
    }

    @Transactional
    public BigDecimal getBalance(User user) {
        return walletRepository.findByUser(user)
                .orElseGet(() -> walletRepository.save(newWallet(user)))
                .getBalance();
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

        Wallet wallet = walletRepository.findByUserForUpdate(user)
                .orElseGet(() -> newWallet(user));

        BigDecimal newBalance = wallet.getBalance().add(amount);
        if (newBalance.compareTo(MAX_BALANCE) > 0) {
            throw new WalletException("Amount exceeds the wallet limit");
        }
        wallet.setBalance(newBalance);
        wallet.setUpdatedAt(LocalDateTime.now());
        return walletRepository.save(wallet).getBalance();
    }

    /**
     * Debits the wallet. The row is locked for the whole check-and-debit, so two
     * concurrent withdrawals cannot both pass the balance check.
     */
    @Transactional
    public BigDecimal withdraw(User user, Object rawAmount) {
        BigDecimal amount = parseAmount(rawAmount);

        Wallet wallet = walletRepository.findByUserForUpdate(user)
                .orElseThrow(() -> new WalletException("Insufficient balance"));

        if (wallet.getBalance().compareTo(amount) < 0) {
            throw new WalletException("Insufficient balance");
        }
        wallet.setBalance(wallet.getBalance().subtract(amount));
        wallet.setUpdatedAt(LocalDateTime.now());
        return walletRepository.save(wallet).getBalance();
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
}
