package org.ruoyi.nail.culture.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import jakarta.validation.Validator;
import org.ruoyi.nail.culture.domain.*;
import org.ruoyi.nail.culture.mapper.CultureContentMapper;
import org.ruoyi.nail.culture.mapper.CultureMapper;
import org.ruoyi.nail.culture.media.CulturePrivateStorage;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import static org.ruoyi.nail.culture.service.CultureContentTypes.*;

/** Immutable content and explicit editorial transitions; stable element locks serialize publication. */
public class CultureContentService {
    private final CultureContentMapper mapper;
    private final CultureMapper cultures;
    private final CultureLicenseService licenses;
    private final CultureCommands commands;
    private final CulturePrivateStorage storage;
    private final Validator validator;
    private final Clock clock;

    public CultureContentService(CultureContentMapper mapper, CultureMapper cultures, CultureLicenseService licenses,
                                 CultureCommands commands, CulturePrivateStorage storage, Validator validator, Clock clock) {
        this.mapper = mapper; this.cultures = cultures; this.licenses = licenses; this.commands = commands;
        this.storage = storage; this.validator = validator; this.clock = clock;
    }

    @Transactional(rollbackFor=Exception.class)
    public ElementView create(String tenant, Long actor, ElementInput input, String requestId) {
        validate(input);
        Long id = commands.execute(tenant, actor, requestId, "CREATE_ELEMENT", commands.hash(List.of(actor, input)), null, () -> {
            if (cultures.lockIp(tenant, input.ipId()) == null) missing();
            if (mapper.byCode(tenant, input.code()) != null) conflict();
            var element = new CultureElement(); element.setId(IdWorker.getId()); element.setTenantId(tenant);
            element.setIpId(input.ipId()); element.setElementCode(input.code()); mapper.insertElement(element);
            return element.getId();
        });
        return elementView(mapper.element(tenant, id));
    }

    public List<ElementView> elements(String tenant, Long ip, Long after) {
        CultureCommands.requireTenant(tenant); positive(ip); cursor(after);
        return mapper.elements(tenant, ip, after).stream().map(this::elementView).toList();
    }

    @Transactional(rollbackFor=Exception.class)
    public RevisionView revise(String tenant, Long actor, Long elementId, RevisionInput input, String requestId) {
        validate(input); positive(elementId);
        Long id = commands.execute(tenant, actor, requestId, "REVISE_ELEMENT", commands.hash(List.of(actor, elementId, input)), null, () -> {
            var element = mapper.lockElement(tenant, elementId); if (element == null) missing();
            var license = licenses.getLicense(tenant, input.licenseId());
            if (!element.getIpId().toString().equals(license.ipId())) invalid();
            requireAsset(tenant, input.assetId(), element.getIpId(), AssetKind.IMAGE, false);
            var evidence = requireAsset(tenant, input.evidenceAssetId(), element.getIpId(), AssetKind.LICENSE_FILE, false);
            if (!evidence.getContentSha256().equals(license.terms().evidenceSha256())) invalid();
            var row = new CultureElementVersion(); row.setId(IdWorker.getId()); row.setTenantId(tenant); row.setElementId(elementId);
            row.setVersionNumber(mapper.nextVersion(tenant, elementId)); row.setName(input.name()); row.setDescription(input.description());
            row.setCraftNotes(input.craftNotes()); row.setLicenseId(input.licenseId()); row.setAssetId(input.assetId());
            row.setEvidenceAssetId(input.evidenceAssetId()); row.setRegionCode(input.region()); row.setChannelCode(input.channel().name());
            row.setContentHash(commands.hash(input)); row.setCreatedBy(actor); mapper.insertVersion(row);
            var story = new CultureStoryCard(); story.setId(row.getId()); story.setTenantId(tenant); story.setTitle(input.story().title());
            story.setBody(input.story().body()); story.setSourceReference(input.story().sourceReference()); story.setAttribution(input.story().attribution());
            mapper.insertStory(story); return row.getId();
        });
        return get(tenant, id);
    }

    public RevisionView get(String tenant, Long id) { return view(require(tenant, id)); }
    public List<RevisionView> versions(String tenant, Long element, Integer before) {
        CultureCommands.requireTenant(tenant); positive(element);
        if (before != null && before <= 0) invalid();
        return mapper.versions(tenant, element, before == null ? Integer.MAX_VALUE : before).stream().map(this::view).toList();
    }

    @Transactional(rollbackFor=Exception.class)
    public RevisionView submit(String tenant, Long actor, Long id, VersionCommand input, String requestId) {
        validate(input); positive(id);
        commands.execute(tenant, actor, requestId, "SUBMIT_ELEMENT", commands.hash(List.of(actor, id, input)), input.reason(), () -> {
            var row = lock(tenant, id); expected(row, input.version(), State.DRAFT);
            transition(row, State.REVIEW, actor, input.reason()); return id;
        });
        return get(tenant, id);
    }

    @Transactional(rollbackFor=Exception.class)
    public RevisionView review(String tenant, Long actor, Long id, Review input, String requestId) {
        validate(input); positive(id);
        commands.execute(tenant, actor, requestId, "PUBLISH_ELEMENT", commands.hash(List.of(actor, id, input)), input.reason(), () -> {
            var row = lock(tenant, id); expected(row, input.version(), State.REVIEW);
            if (actor.equals(row.getCreatedBy())) throw new NailBusinessException(NailErrorCode.CULTURE_REVIEW_REQUIRED);
            if (input.decision() == Decision.REJECT) { transition(row, State.REJECTED, actor, input.reason()); return id; }
            var element = mapper.element(tenant, row.getElementId());
            requireAsset(tenant, row.getAssetId(), element.getIpId(), AssetKind.IMAGE, true);
            requireAsset(tenant, row.getEvidenceAssetId(), element.getIpId(), AssetKind.LICENSE_FILE, true);
            // Usage and publication commit together, competing with revocation on the same license row.
            licenses.recordUsage(tenant, row.getLicenseId(), LicenseTerms.Subject.ELEMENT, id,
                LicenseTerms.Purpose.SELL, row.getRegionCode(), LicenseTerms.Channel.valueOf(row.getChannelCode()));
            mapper.retirePrevious(tenant, row.getElementId(), row.getRegionCode(), row.getChannelCode(), actor);
            transition(row, State.PUBLISHED, actor, input.reason()); return id;
        });
        return get(tenant, id);
    }

    @Transactional(rollbackFor=Exception.class)
    public RevisionView retire(String tenant, Long actor, Long id, VersionCommand input, String requestId) {
        validate(input); positive(id);
        commands.execute(tenant, actor, requestId, "RETIRE_ELEMENT", commands.hash(List.of(actor, id, input)), input.reason(), () -> {
            var row = lock(tenant, id); expected(row, input.version(), State.PUBLISHED);
            transition(row, State.RETIRED, actor, input.reason()); return id;
        });
        return get(tenant, id);
    }

    public CatalogPage catalog(String tenant, String region, LicenseTerms.Channel channel, Long after) {
        CultureCommands.requireTenant(tenant); cursor(after); scope(region, channel);
        var rows = mapper.catalog(tenant, region, channel.name(), after, now());
        var cards = rows.stream().map(row -> {
            licenses.requireAllowed(tenant, row.getLicenseId(), LicenseTerms.Purpose.SELL, region, channel);
            return card(row);
        }).toList();
        return new CatalogPage(cards, rows.size() == 100 ? rows.get(99).getId().toString() : null);
    }

    public PublicCard publicCard(String tenant, Long id, String region, LicenseTerms.Channel channel) {
        return card(visible(tenant, id, region, channel));
    }
    public byte[] displayImage(String tenant, Long id, String region, LicenseTerms.Channel channel) {
        var row = visible(tenant, id, region, channel);
        var asset = mapper.asset(tenant, row.getAssetId());
        return storage.read(asset.getDerivativeKey(), CultureAssetService.MAX_BYTES);
    }

    private CultureElementVersion visible(String tenant, Long id, String region, LicenseTerms.Channel channel) {
        scope(region, channel);
        var row = require(tenant, id);
        if (!State.PUBLISHED.name().equals(row.getStatus()) || !region.equals(row.getRegionCode()) || !channel.name().equals(row.getChannelCode())) missing();
        licenses.requireAllowed(tenant, row.getLicenseId(), LicenseTerms.Purpose.SELL, region, channel);
        return row;
    }
    private CultureElementVersion lock(String tenant, Long id) {
        var initial = require(tenant, id);
        if (mapper.lockElement(tenant, initial.getElementId()) == null) missing();
        var row = mapper.lockVersion(tenant, id); if (row == null) missing(); return row;
    }
    private CultureElementVersion require(String tenant, Long id) {
        CultureCommands.requireTenant(tenant); positive(id);
        var row = mapper.version(tenant, id); if (row == null) missing(); return row;
    }
    private CultureAsset requireAsset(String tenant, Long id, Long ip, AssetKind kind, boolean approved) {
        var row = mapper.asset(tenant, id);
        if (row == null || !Objects.equals(row.getIpId(), ip) || !kind.name().equals(row.getAssetKind())) invalid();
        if (approved && !"APPROVED".equals(row.getStatus())) throw new NailBusinessException(NailErrorCode.CULTURE_REVIEW_REQUIRED);
        return row;
    }
    private void expected(CultureElementVersion row, int version, State state) {
        if (row.getLockVersion() != version || !state.name().equals(row.getStatus())) conflict();
    }
    private void transition(CultureElementVersion row, State next, Long actor, String reason) {
        if (mapper.transition(row.getTenantId(), row.getId(), row.getLockVersion(), row.getStatus(), next.name(), actor, reason, now()) != 1) conflict();
    }
    private ElementView elementView(CultureElement row) { return new ElementView(row.getId().toString(), row.getIpId().toString(), row.getElementCode()); }
    private Story story(CultureElementVersion row) {
        var story = mapper.story(row.getTenantId(), row.getId());
        return new Story(story.getTitle(), story.getBody(), story.getSourceReference(), story.getAttribution());
    }
    private RevisionView view(CultureElementVersion row) {
        return new RevisionView(row.getId().toString(), row.getElementId().toString(), row.getVersionNumber(), row.getLockVersion(), State.valueOf(row.getStatus()),
            new RevisionInput(row.getName(), row.getDescription(), row.getCraftNotes(), row.getLicenseId(), row.getAssetId(), row.getEvidenceAssetId(),
                row.getRegionCode(), LicenseTerms.Channel.valueOf(row.getChannelCode()), story(row)), row.getContentHash(), row.getReviewReason());
    }
    private PublicCard card(CultureElementVersion row) { return new PublicCard(row.getId().toString(), row.getElementId().toString(), row.getName(), row.getDescription(), story(row), row.getContentHash()); }
    private void validate(Object value) { if (value == null || !validator.validate(value).isEmpty()) invalid(); }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }
    private static void positive(Long id) { if (id == null || id <= 0) invalid(); }
    private static void cursor(Long id) { if (id == null || id < 0) invalid(); }
    private static void scope(String region, LicenseTerms.Channel channel) { if (region == null || !region.matches("[A-Z]{2}(-[A-Z0-9]{1,6})?") || channel == null) invalid(); }
    private static void invalid() { throw new NailBusinessException(NailErrorCode.CULTURE_INPUT_INVALID); }
    private static void missing() { throw new NailBusinessException(NailErrorCode.CULTURE_NOT_FOUND); }
    private static void conflict() { throw new NailBusinessException(NailErrorCode.CULTURE_CONTENT_CONFLICT); }
}
