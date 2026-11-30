package org.ruoyi.nail.culture.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import org.ruoyi.nail.culture.domain.*;
import org.ruoyi.nail.culture.mapper.CultureMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Relational authorization ledger. No endpoint accepts an order ID to fabricate an authorized order. */
public class CultureLicenseService {
    private final CultureMapper mapper;
    private final Validator validator;
    private final CultureCommands commands;
    private final Clock clock;
    private final CultureLicensePolicy policy = new CultureLicensePolicy();

    public CultureLicenseService(CultureMapper mapper, Validator validator, ObjectMapper json, Clock clock) {
        this.mapper = mapper; this.validator = validator; this.commands = new CultureCommands(mapper, json); this.clock = clock;
    }

    public record IpRegistration(@NotBlank @Size(max=120) String name,
        @NotBlank @Size(max=160) String rightsHolder, @NotBlank @Size(max=2000) String description) { }
    public record IpView(String id, String name, String rightsHolder, String description) { }
    public record LicenseView(String id, String ipId, int version, String status, LicenseTerms terms, String termsHash) { }
    public record UsageView(String id, String licenseId, String subjectType, String subjectId,
                            String purpose, String region, String channel, String termsHash, Instant usedAt) { }
    public enum RevocationReason { RIGHTS_HOLDER_REQUEST, CONTRACT_TERMINATED, EVIDENCE_INVALID }

    @Transactional(rollbackFor = Exception.class)
    public String registerIp(String tenant, Long actor, IpRegistration input, String requestId) {
        validate(input);
        return command(tenant, actor, requestId, "REGISTER_IP", hash(List.of(actor, input)), null, () -> {
            var ip = new CultureIp(); ip.setId(IdWorker.getId()); ip.setTenantId(tenant);
            ip.setName(input.name()); ip.setRightsHolder(input.rightsHolder()); ip.setDescription(input.description());
            mapper.insertIp(ip); return ip.getId();
        }).toString();
    }

    public List<IpView> listIps(String tenant, Long after) {
        tenant(tenant);
        return mapper.ips(tenant, after == null ? 0L : after).stream()
            .map(ip -> new IpView(ip.getId().toString(), ip.getName(), ip.getRightsHolder(), ip.getDescription())).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public LicenseView registerLicense(String tenant, Long actor, Long ipId, @Valid LicenseTerms terms, String requestId) {
        validate(terms);
        if (!terms.validUntil().isAfter(terms.validFrom()) || terms.validFrom().getNano() % 1_000_000 != 0
            || terms.validUntil().getNano() % 1_000_000 != 0) invalid();
        String termsHash = termsHash(terms);
        Long id = command(tenant, actor, requestId, "REGISTER_LICENSE", hash(List.of(actor, ipId, termsHash)), null, () -> {
            if (mapper.lockIp(tenant, ipId) == null) notFound();
            var license = new CultureLicense(); license.setId(IdWorker.getId()); license.setTenantId(tenant); license.setIpId(ipId);
            license.setVersionNumber(mapper.nextVersion(tenant, ipId)); license.setContractReference(terms.contractReference());
            license.setEvidenceSha256(terms.evidenceSha256()); license.setValidFrom(utc(terms.validFrom())); license.setValidUntil(utc(terms.validUntil()));
            license.setAllowSale(terms.allowSale()); license.setAllowAiAdaptation(terms.allowAiAdaptation());
            license.setAllowTraining(terms.allowTraining()); license.setAllowCrossBorder(terms.allowCrossBorder());
            license.setAttributionRule(terms.attributionRule()); license.setRoyaltyBasisPoints(terms.royaltyBasisPoints());
            license.setTermsHash(termsHash); license.setRegisteredBy(actor);
            mapper.insertLicense(license);
            for (String region : new TreeSet<>(terms.regions())) mapper.insertScope(tenant, license.getId(), "REGION", region);
            for (var channel : terms.channels().stream().sorted().toList()) mapper.insertScope(tenant, license.getId(), "CHANNEL", channel.name());
            return license.getId();
        });
        return getLicense(tenant, id);
    }

    public LicenseView getLicense(String tenant, Long id) { tenant(tenant); return view(require(tenant, id)); }
    public List<LicenseView> licenses(String tenant, Long ipId) {
        return licenses(tenant, ipId, null);
    }
    public List<LicenseView> licenses(String tenant, Long ipId, Integer beforeVersion) {
        tenant(tenant);
        if (ipId == null || ipId <= 0 || (beforeVersion != null && beforeVersion <= 0)) invalid();
        return mapper.licenses(tenant, ipId, beforeVersion == null ? Integer.MAX_VALUE : beforeVersion).stream().map(this::view).toList();
    }
    public List<LicenseView> expiring(String tenant, int days) {
        tenant(tenant); if (days < 1 || days > 90) invalid();
        LocalDateTime now = utc(clock.instant());
        return mapper.expiring(tenant, now, now.plusDays(days)).stream().map(this::view).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public LicenseView revoke(String tenant, Long actor, Long licenseId, RevocationReason reason, String requestId) {
        if (reason == null) invalid();
        command(tenant, actor, requestId, "REVOKE_LICENSE", hash(List.of(actor, licenseId, reason)), reason.name(), () -> {
            var license = mapper.lockLicense(tenant, licenseId);
            if (license == null) notFound();
            if ("ACTIVE".equals(license.getStatus())) mapper.revoke(tenant, licenseId, utc(clock.instant()));
            return licenseId;
        });
        return getLicense(tenant, licenseId);
    }

    /** Read-only eligibility; quote results are advisory and must be checked again in the order transaction. */
    public LicenseView requireAllowed(String tenant, Long licenseId, LicenseTerms.Purpose purpose, String region, LicenseTerms.Channel channel) {
        var license = getLicense(tenant, licenseId);
        policy.requireAllowed(license.terms(), license.status(), purpose, region, channel, clock.instant());
        return license;
    }

    /** Called only by domain services in the same transaction that creates the actual business resource. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY, rollbackFor = Exception.class)
    public LicenseView recordUsage(String tenant, Long licenseId, LicenseTerms.Subject subject, Long subjectId,
                                  LicenseTerms.Purpose purpose, String region, LicenseTerms.Channel channel) {
        tenant(tenant);
        if (subject == null || subjectId == null || subjectId <= 0 || purpose == null || channel == null || region == null) invalid();
        var row = mapper.lockLicense(tenant, licenseId);
        if (row == null) notFound();
        var license = view(row);
        var existing = mapper.usage(tenant, licenseId, subject.name(), subjectId, purpose.name());
        if (existing != null) {
            if (!region.equals(existing.getRegionCode()) || !channel.name().equals(existing.getChannelCode())) {
                throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
            }
            return license; // A committed business operation replay preserves its historical evidence.
        }
        Instant now = clock.instant();
        policy.requireAllowed(license.terms(), license.status(), purpose, region, channel, now);
        var usage = new CultureUsage(); usage.setId(IdWorker.getId()); usage.setTenantId(tenant); usage.setLicenseId(licenseId);
        usage.setIpId(row.getIpId()); usage.setSubjectType(subject.name()); usage.setSubjectId(subjectId);
        usage.setUsagePurpose(purpose.name()); usage.setRegionCode(region); usage.setChannelCode(channel.name());
        usage.setTermsHash(row.getTermsHash()); usage.setUsedAt(utc(now)); mapper.insertUsage(usage);
        return license;
    }

    public List<UsageView> usages(String tenant, LicenseTerms.Subject subject, Long id) {
        tenant(tenant); if (subject == null || id == null) invalid();
        return mapper.usages(tenant, subject.name(), id).stream().map(usage -> new UsageView(usage.getId().toString(),
            usage.getLicenseId().toString(), usage.getSubjectType(), usage.getSubjectId().toString(), usage.getUsagePurpose(),
            usage.getRegionCode(), usage.getChannelCode(), usage.getTermsHash(), usage.getUsedAt().toInstant(ZoneOffset.UTC))).toList();
    }

    private Long command(String tenant, Long actor, String requestId, String operation, String payloadHash, String reason, Supplier<Long> work) {
        return commands.execute(tenant, actor, requestId, operation, payloadHash, reason, work);
    }

    private CultureLicense require(String tenant, Long id) {
        var license = mapper.license(tenant, id); if (license == null) notFound(); return license;
    }
    private LicenseView view(CultureLicense license) {
        var terms = new LicenseTerms(license.getContractReference(), license.getEvidenceSha256(), license.getValidFrom().toInstant(ZoneOffset.UTC),
            license.getValidUntil().toInstant(ZoneOffset.UTC), license.getAllowSale(), license.getAllowAiAdaptation(), license.getAllowTraining(),
            license.getAllowCrossBorder(), license.getAttributionRule(), license.getRoyaltyBasisPoints(),
            new TreeSet<>(mapper.scopes(license.getTenantId(), license.getId(), "REGION")),
            mapper.scopes(license.getTenantId(), license.getId(), "CHANNEL").stream().map(LicenseTerms.Channel::valueOf).collect(Collectors.toSet()));
        return new LicenseView(license.getId().toString(), license.getIpId().toString(), license.getVersionNumber(), license.getStatus(), terms, license.getTermsHash());
    }
    private String termsHash(LicenseTerms terms) {
        return hash(List.of(terms.contractReference(), terms.evidenceSha256(), terms.validFrom().toString(), terms.validUntil().toString(),
            terms.allowSale(), terms.allowAiAdaptation(), terms.allowTraining(), terms.allowCrossBorder(), terms.attributionRule(),
            terms.royaltyBasisPoints(), new TreeSet<>(terms.regions()), terms.channels().stream().map(Enum::name).sorted().toList()));
    }
    private String hash(Object value) {
        return commands.hash(value);
    }

    private void validate(Object value) { if (value == null || !validator.validate(value).isEmpty()) invalid(); }
    private static LocalDateTime utc(Instant value) { return LocalDateTime.ofInstant(value, ZoneOffset.UTC); }
    private static void tenant(String tenant) { if (tenant == null || !tenant.matches("[A-Za-z0-9_-]{1,20}")) invalid(); }
    private static void invalid() { throw new NailBusinessException(NailErrorCode.CULTURE_INPUT_INVALID); }
    private static void notFound() { throw new NailBusinessException(NailErrorCode.CULTURE_NOT_FOUND); }
}
