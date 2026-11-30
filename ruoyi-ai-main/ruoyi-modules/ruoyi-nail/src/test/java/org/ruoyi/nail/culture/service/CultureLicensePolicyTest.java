package org.ruoyi.nail.culture.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.culture.domain.LicenseTerms;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import java.time.Instant;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;
import static org.ruoyi.nail.culture.domain.LicenseTerms.Channel.*;
import static org.ruoyi.nail.culture.domain.LicenseTerms.Purpose.*;

@Tag("dev")
class CultureLicensePolicyTest {
    private final CultureLicensePolicy policy = new CultureLicensePolicy();
    private final Instant start = Instant.parse("2026-09-01T00:00:00Z");
    private final Instant end = Instant.parse("2026-10-01T00:00:00Z");
    private LicenseTerms terms(boolean sale, boolean ai, boolean training, boolean crossBorder, Set<String> regions) {
        return new LicenseTerms("test-contract", "a".repeat(64), start, end, sale, ai, training, crossBorder,
            "注明测试权利人", 500, regions, Set.of(H5, WECHAT_MINI));
    }

    @Test void intervalIncludesStartButExcludesEndAndRevocationIsImmediate() {
        var terms = terms(true, true, false, false, Set.of("CN"));
        assertDoesNotThrow(() -> policy.requireAllowed(terms, "ACTIVE", SELL, "CN-HN", H5, start));
        assertThrows(NailBusinessException.class, () -> policy.requireAllowed(terms, "ACTIVE", SELL, "CN", H5, start.minusMillis(1)));
        assertThrows(NailBusinessException.class, () -> policy.requireAllowed(terms, "ACTIVE", SELL, "CN", H5, end));
        assertThrows(NailBusinessException.class, () -> policy.requireAllowed(terms, "REVOKED", SELL, "CN", H5, start));
    }

    @Test void displayDoesNotImplySaleAndAiAdaptationDoesNotImplyTraining() {
        var terms = terms(false, true, false, false, Set.of("CN"));
        assertDoesNotThrow(() -> policy.requireAllowed(terms, "ACTIVE", DISPLAY, "CN", H5, start));
        assertDoesNotThrow(() -> policy.requireAllowed(terms, "ACTIVE", AI_ADAPT, "CN", H5, start));
        assertThrows(NailBusinessException.class, () -> policy.requireAllowed(terms, "ACTIVE", SELL, "CN", H5, start));
        assertThrows(NailBusinessException.class, () -> policy.requireAllowed(terms, "ACTIVE", TRAIN, "CN", H5, start));
    }

    @Test void regionAndChannelScopesAreExactAndFailClosed() {
        var terms = terms(true, true, false, false, Set.of("CN-HN"));
        assertDoesNotThrow(() -> policy.requireAllowed(terms, "ACTIVE", SELL, "CN-HN", WECHAT_MINI, start));
        for (String region : new String[]{"CN", "CN-HB", "CN-HNX", "*", "cn-hn"}) {
            assertThrows(NailBusinessException.class, () -> policy.requireAllowed(terms, "ACTIVE", SELL, region, H5, start));
        }
        assertThrows(NailBusinessException.class, () -> policy.requireAllowed(terms, "ACTIVE", SELL, "CN-HN", STORE, start));
    }

    @Test void countryGrantDoesNotOverrideCrossBorderProhibition() {
        var prohibited = terms(true, true, false, false, Set.of("US"));
        assertThrows(NailBusinessException.class, () -> policy.requireAllowed(prohibited, "ACTIVE", SELL, "US", H5, start));
        assertDoesNotThrow(() -> policy.requireAllowed(terms(true, true, false, true, Set.of("US")), "ACTIVE", SELL, "US-CA", H5, start));
    }
}
