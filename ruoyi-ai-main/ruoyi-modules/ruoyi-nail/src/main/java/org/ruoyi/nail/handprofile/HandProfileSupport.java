package org.ruoyi.nail.handprofile;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import static org.ruoyi.nail.handprofile.HandProfileTypes.*;

/** Shared validation and ownership invariants; callers own transaction boundaries. */
public class HandProfileSupport {
    private final ConsumerIdentityMapper identities;
    private final Validator validator;
    private final ObjectMapper json;
    private final Clock clock;
    public HandProfileSupport(ConsumerIdentityMapper identities, Validator validator, ObjectMapper json, Clock clock) {
        this.identities=identities; this.validator=validator; this.json=json; this.clock=clock;
    }
    public void owner(ConsumerPrincipal principal) {
        if(principal==null || principal.consumerId()==null) invalid();
        tenant(principal.tenantId());
        principal.requireAccount(identities.lockConsumer(principal.consumerId()));
        if(identities.hasMembership(principal.consumerId(), principal.tenantId())!=1) missing();
    }
    public void activeOwner(Long owner) {
        var row=identities.lockConsumer(owner);
        if(row==null || !"ACTIVE".equals(row.getStatus())) missing();
    }
    public void validate(Object input) { if(input==null || !validator.validate(input).isEmpty()) invalid(); }
    public List<Size> sizes(MeasurementInput input) {
        validate(input);
        if(input.sizes().stream().anyMatch(Objects::isNull) || input.sizes().stream().map(Size::finger).distinct().count()!=10) invalid();
        return input.sizes().stream().sorted(Comparator.comparing(Size::finger))
            .map(s->new Size(s.finger(),s.widthMm().setScale(2),s.lengthMm().setScale(2))).toList();
    }
    public String encode(Object value) {
        try{return json.writeValueAsString(value);} catch(JsonProcessingException e){throw new IllegalStateException("Hand profile serialization failed");}
    }
    public Snapshot decode(String value) {
        try{return canonical(json.readValue(value,Snapshot.class));} catch(JsonProcessingException e){throw new IllegalStateException("Hand snapshot is corrupt");}
    }
    public String hash(Object value) { return digest(encode(value instanceof Snapshot snapshot?canonical(snapshot):value).getBytes(StandardCharsets.UTF_8)); }
    private Snapshot canonical(Snapshot value) {
        // MySQL JSON normalizes decimal notation. Hash the sizing meaning with a fixed mm scale.
        return new Snapshot(value.profileId(),value.measurementId(),value.calibrationId(),value.source(),
            value.sizes().stream().sorted(Comparator.comparing(Size::finger))
                .map(s->new Size(s.finger(),s.widthMm().setScale(2),s.lengthMm().setScale(2))).toList(),value.photoIds());
    }
    public static String digest(byte[] value) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException("SHA-256 unavailable");}
    }
    public LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);}
    public static void tenant(String tenant){if(tenant==null || !tenant.matches("[A-Za-z0-9_-]{1,20}")) invalid();}
    public static void positive(Long id){if(id==null||id<=0) invalid();}
    public static void invalid(){throw new NailBusinessException(NailErrorCode.HAND_PROFILE_INPUT_INVALID);}
    public static void missing(){throw new NailBusinessException(NailErrorCode.HAND_PROFILE_NOT_FOUND);}
    public static void conflict(){throw new NailBusinessException(NailErrorCode.HAND_PROFILE_STATE_CONFLICT);}
}
