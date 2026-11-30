package org.ruoyi.nail.handprofile;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.ruoyi.nail.consumer.service.ConsumerMutationService.Receipt;
import org.springframework.transaction.annotation.*;
import java.util.List;
import static org.ruoyi.nail.handprofile.HandProfileRows.*;
import static org.ruoyi.nail.handprofile.HandProfileTypes.*;
import static org.ruoyi.nail.handprofile.HandProfileSupport.*;

/** Consumer commands always lock/check the account before touching the profile and object rows. */
@Transactional(isolation=Isolation.READ_COMMITTED,rollbackFor=Exception.class)
public class HandProfileService {
    private final HandProfileMapper mapper;
    private final ConsumerMutationService mutations;
    private final ConsumerConsentService consents;
    private final HandProfileSupport support;
    private final HandProfileQueries queries;
    public HandProfileService(HandProfileMapper mapper,ConsumerMutationService mutations,ConsumerConsentService consents,
                              HandProfileSupport support,HandProfileQueries queries){
        this.mapper=mapper;this.mutations=mutations;this.consents=consents;this.support=support;this.queries=queries;
    }
    public ProfileView current(ConsumerPrincipal owner){
        support.owner(owner);var row=mapper.current(owner.tenantId(),owner.consumerId());
        return row==null?null:queries.view(row);
    }
    public ProfileView create(ConsumerPrincipal owner,String requestId){
        support.owner(owner);consents.requirePhotoConsent(owner.consumerId());
        var receipt=mutations.execute(owner,"HAND_CREATE",requestId,support.hash(List.of(owner.tenantId(),owner.siteKey(),"CREATE")),()->{
            var row=mapper.current(owner.tenantId(),owner.consumerId());
            if(row==null){row=new Profile();row.setId(IdWorker.getId());row.setTenantId(owner.tenantId());row.setConsumerId(owner.consumerId());mapper.insertProfile(row);}
            return new Receipt(row.getId().toString(),0);
        });
        return queries.view(queries.owned(owner,Long.valueOf(receipt.resourceId())));
    }
    public ProfileView submitMeasurement(ConsumerPrincipal owner,Long id,MeasurementInput input,String requestId){
        support.owner(owner);positive(id);var sizes=support.sizes(input);
        if(input.source()!=MeasurementSource.KIT)invalid(); // Only operator endpoint may attest an in-store measurement.
        mutations.execute(owner,"HAND_MEASURE",requestId,support.hash(List.of(owner.tenantId(),id,input.version(),input.source(),sizes)),()->{
            var row=queries.owned(owner,id);queries.editable(row,input.version());
            var measurement=new Measurement();measurement.setId(IdWorker.getId());measurement.setTenantId(owner.tenantId());measurement.setProfileId(id);
            measurement.setSource("KIT");measurement.setRecordedBy(owner.consumerId());mapper.insertMeasurement(measurement);
            for(var size:sizes)mapper.insertSize(measurement.getId(),size);
            row.setMeasurementId(measurement.getId());queries.draft(row);
            return new Receipt(id.toString(),input.version()+1);
        });
        return queries.view(queries.owned(owner,id));
    }
    public ProfileView submit(ConsumerPrincipal owner,Long id,VersionCommand input,String requestId){
        support.owner(owner);positive(id);support.validate(input);consents.requirePhotoConsent(owner.consumerId());
        mutations.execute(owner,"HAND_SUBMIT",requestId,support.hash(List.of(owner.tenantId(),id,input)),()->{
            var row=queries.owned(owner,id);queries.editable(row,input.version());queries.completePhotos(row);
            if(row.getMeasurementId()==null||mapper.sizes(row.getMeasurementId()).size()!=10)conflict();
            row.setStatus("SUBMITTED");queries.save(row);return new Receipt(id.toString(),input.version()+1);
        });
        return queries.view(queries.owned(owner,id));
    }
    public VersionView version(ConsumerPrincipal owner,Long id){
        support.owner(owner);positive(id);var row=mapper.version(owner.tenantId(),id);if(row==null)missing();
        queries.owned(owner,row.getProfileId());return queries.version(row);
    }
    public VersionView confirm(ConsumerPrincipal owner,Long id,VersionCommand input,String requestId){
        support.owner(owner);positive(id);support.validate(input);
        mutations.execute(owner,"HAND_CONFIRM",requestId,support.hash(List.of(owner.tenantId(),id,input)),()->{
            var version=mapper.version(owner.tenantId(),id);if(version==null)missing();
            var row=queries.owned(owner,version.getProfileId());queries.expected(row,input.version());
            if(!"AWAITING_CONFIRMATION".equals(row.getStatus())||!id.equals(row.getCandidateVersionId()))conflict();
            queries.version(version); // Verify snapshot before attesting it.
            if(mapper.confirm(owner.tenantId(),id,support.now())!=1)conflict();
            row.setStatus("CONFIRMED");row.setConfirmedVersionId(id);row.setCandidateVersionId(null);queries.save(row);
            return new Receipt(id.toString(),input.version()+1);
        });
        return version(owner,id);
    }
}
