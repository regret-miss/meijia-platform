package org.ruoyi.nail.culture.service;

import org.ruoyi.nail.culture.domain.LicenseTerms;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.time.Instant;

/** One policy for publication, generation, quotation, order creation and dataset admission. */
public final class CultureLicensePolicy {
    public void requireAllowed(LicenseTerms terms, String status, LicenseTerms.Purpose purpose,
                               String region, LicenseTerms.Channel channel, Instant now) {
        if (purpose == null || channel == null || region == null || !region.matches("[A-Z]{2}(-[A-Z0-9]{1,6})?")) denied();
        String country = region.substring(0, 2);
        boolean regionAllowed = terms.regions().contains(region) || terms.regions().contains(country);
        boolean purposeAllowed = switch (purpose) {
            case DISPLAY -> true;
            case SELL -> terms.allowSale();
            case AI_ADAPT -> terms.allowAiAdaptation();
            case TRAIN -> terms.allowTraining();
        };
        if (!"ACTIVE".equals(status) || now.isBefore(terms.validFrom()) || !now.isBefore(terms.validUntil())
            || !regionAllowed || !terms.channels().contains(channel) || !purposeAllowed
            || (!country.equals("CN") && !terms.allowCrossBorder())) denied();
    }

    private static void denied() { throw new NailBusinessException(NailErrorCode.CULTURE_LICENSE_DENIED); }
}
