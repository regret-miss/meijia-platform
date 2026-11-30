package org.ruoyi.nail.creation.consumer;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerSiteResolver;
import org.ruoyi.nail.culture.service.CultureContentService;
import org.ruoyi.nail.culture.service.CultureContentTypes.PublicCard;
import org.ruoyi.nail.culture.service.CulturePublicCatalog;
import org.ruoyi.nail.culture.service.CultureLicenseService;
import org.ruoyi.nail.culture.domain.LicenseTerms;
import org.ruoyi.nail.handprofile.HandProfileMapper;
import org.ruoyi.nail.handprofile.HandProfileSupport;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

/** Resolves only server-owned sizing and published cultural facts; private photos never enter prompts. */
@RequiredArgsConstructor
public class DesignBriefService {
    private final HandProfileMapper hands;
    private final HandProfileSupport handSupport;
    private final ConsumerSiteResolver sites;
    private final CulturePublicCatalog catalog;
    private final CultureContentService culture;
    private final CultureLicenseService licenses;

    public record CulturalBrief(PublicCard card, String craftNotes, Long licenseId, String termsHash,
                                String region, LicenseTerms.Channel channel) { }
    public record InputSnapshot(int schemaVersion, String siteKey, ConsumerDesignTypes.Create input,
                                String handSnapshotHash, CulturalBrief culture) { }

    public InputSnapshot resolve(ConsumerPrincipal owner, ConsumerDesignTypes.Create input) {
        requireSite(owner.tenantId(), owner.siteKey());
        var version = hands.version(owner.tenantId(), input.handProfileVersionId());
        if (version == null) DesignSupport.missing();
        var profile = hands.profile(owner.tenantId(), version.getProfileId());
        if (profile == null || !owner.consumerId().equals(profile.getConsumerId())) DesignSupport.missing();
        if (version.getConfirmedTime() == null) throw new NailBusinessException(NailErrorCode.HAND_PROFILE_STATE_CONFLICT);
        if (!version.getSnapshotHash().equals(handSupport.hash(handSupport.decode(version.getSnapshotJson())))) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_INTEGRITY_FAILED);
        }
        return new InputSnapshot(1, owner.siteKey(), input, version.getSnapshotHash(),
            requireCulture(owner.tenantId(), owner.siteKey(), input.cultureElementVersionId()));
    }

    public CulturalBrief requireCulture(String tenant, String siteKey, Long versionId) {
        requireSite(tenant, siteKey);
        if (versionId == null) return null;
        var card = catalog.get(siteKey, versionId);
        var revision = culture.get(tenant, versionId);
        var content = revision.content();
        var license = licenses.requireAllowed(tenant, content.licenseId(), LicenseTerms.Purpose.AI_ADAPT, content.region(), content.channel());
        return new CulturalBrief(card, content.craftNotes(), content.licenseId(), license.termsHash(), content.region(), content.channel());
    }

    public void recordUsage(String tenant, Long sessionId, CulturalBrief brief) {
        if (brief != null) licenses.recordUsage(tenant, brief.licenseId(), LicenseTerms.Subject.DESIGN, sessionId,
            LicenseTerms.Purpose.AI_ADAPT, brief.region(), brief.channel());
    }

    public void recordConfirmation(String tenant, Long versionId, CulturalBrief brief) {
        if (brief != null) licenses.recordUsage(tenant, brief.licenseId(), LicenseTerms.Subject.DESIGN, versionId,
            LicenseTerms.Purpose.SELL, brief.region(), brief.channel());
    }

    private void requireSite(String tenant, String siteKey) {
        if (!tenant.equals(sites.require(siteKey).getTenantId())) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_SITE_INVALID);
        }
    }
}
