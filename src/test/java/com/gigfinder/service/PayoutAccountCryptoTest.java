package com.gigfinder.service;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PayoutAccountCryptoTest {

    private static String key(char fill) {
        return Base64.getEncoder().encodeToString(String.valueOf(fill).repeat(32).getBytes());
    }

    @Test
    void roundTripsWithAFreshIvEachTime() {
        PayoutAccountCrypto crypto = new PayoutAccountCrypto(key('a'));
        String first = crypto.encrypt("BANK|Asha|001234567890|SBIN0001234");
        String second = crypto.encrypt("BANK|Asha|001234567890|SBIN0001234");

        assertThat(first).isNotEqualTo(second).doesNotContain("001234567890");
        assertThat(crypto.decrypt(first)).isEqualTo("BANK|Asha|001234567890|SBIN0001234");
        assertThat(crypto.decrypt(second)).isEqualTo("BANK|Asha|001234567890|SBIN0001234");
    }

    @Test
    void anotherKeyCannotReadOrForgeIt() {
        String sealed = new PayoutAccountCrypto(key('a')).encrypt("UPI|x@okaxis");
        assertThatThrownBy(() -> new PayoutAccountCrypto(key('b')).decrypt(sealed))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void missingKeySwitchesPayoutsOffAndBadKeysFailAtStartup() {
        assertThat(new PayoutAccountCrypto("").isConfigured()).isFalse();
        assertThatThrownBy(() -> new PayoutAccountCrypto("").encrypt("x"))
                .isInstanceOf(WalletService.PayoutsUnavailableException.class);
        assertThatThrownBy(() -> new PayoutAccountCrypto(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new PayoutAccountCrypto("not base64!"))
                .isInstanceOf(IllegalStateException.class);
    }
}
