package com.gigfinder.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WalletServiceTest {

    @Test
    void acceptsIntegersDecimalsAndNumericStrings() {
        // JSON whole numbers arrive as Integer, which the old (Double) cast rejected.
        assertEquals(new BigDecimal("100.00"), WalletService.parseAmount(100));
        assertEquals(new BigDecimal("99.50"), WalletService.parseAmount(99.5));
        assertEquals(new BigDecimal("250.00"), WalletService.parseAmount("250.00"));
        assertEquals(WalletService.MAX_BALANCE, WalletService.parseAmount(WalletService.MAX_BALANCE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "1.005", "abc", "", "100000000"})
    void rejectsInvalidAmounts(String raw) {
        assertThrows(WalletService.WalletException.class, () -> WalletService.parseAmount(raw));
    }

    @Test
    void rejectsMissingAndNonNumericTypes() {
        assertThrows(WalletService.WalletException.class, () -> WalletService.parseAmount(null));
        assertThrows(WalletService.WalletException.class, () -> WalletService.parseAmount(true));
    }
}
