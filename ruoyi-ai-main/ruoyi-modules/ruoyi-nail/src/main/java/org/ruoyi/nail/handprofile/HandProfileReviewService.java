package org.ruoyi.nail.handprofile;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.ruoyi.nail.consumer.mapper.ConsumerAccessMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.annotation.*;
import java.util.List;
import static org.ruoyi.nail.handprofile.HandProfileRows.*;
import static org.ruoyi.nail.handprofile.HandProfileTypes.*;
import static org.ruoyi.nail.handprofile.HandProfileSupport.*;

/** Operator commands use server tenant context and their own auditable idempotency receipts. */
@Transactional(isolation=Isolation.READ_COMMITTED,rollbackFor=Exception.class)
public class HandProfileReviewService {
    private final HandProfileMapper mapper;
    private final HandProfileSupport support;
    private final HandProfileQueries queries;
    private final ConsumerIdentityMapper identities;
    private final ConsumerAccessMapper access;
    private final ConsumerConsentService consents;
    public HandProfileReviewService(HandProfileMapper mapper,HandProfileSupport support,HandProfileQueries queries,
        ConsumerIdentityMapper identities,ConsumerAccessMapper access,ConsumerConsentService consents){
        this.mapper=mapper;this.support=support;this.queries=queries;this.identities=identities;this.access=access;this.consents=consents;
    }
    public record QueueItem(String id,String consumerId,int version) { }
    public List<QueueItem> queue(String tenant,Long after){
        tenant(tenant);if(after==null||after<0)invalid();
        return mapper.queue(tenant,after).stream().map(r->new QueueItem(r.getId().toString(),r.getConsumerId().toString(),r.getVersion())).toList();
    }
    public ProfileView get(String tenant,Long actor,Long id,String requestId){
        positive(actor);NailRequestIds.requireValid(requestId);var row=lock(tenant,id);
        audit(row,actor,requestId,"REVIEW_HAND_PROFILE");return queries.view(row);
    }
    public ProfileView measure(String tenant,Long actor,Long id,MeasurementInput input,String requestId){
        support.sizes(input);if(input.source()!=MeasurementSource.STORE)invalid();
        var row=lock(tenant,id);var action=command(tenant,actor,requestId,"MEASURE",id,input);
        if(action.getResourceId()==null){
            queries.editable(row,input.version());
            var measurement=new Measurement();measurement.setId(IdWorker.getId());measurement.setTenantId(tenant);measurement.setProfileId(id);
            measurement.setSource("STORE");measurement.setRecordedBy(actor);mapper.insertMeasurement(measurement);
            for(var size:support.sizes(input))mapper.insertSize(measurement.getId(),size);
            row.setMeasurementId(measurement.getId());queries.draft(row);finish(row,actor,requestId,action,"STORE_MEASUREMENT");
        }
        return queries.view(mapper.profile(tenant,id));
    }
    public ProfileView calibrate(String tenant,Long actor,Long id,CalibrationInput input,String requestId){
        support.validate(input);var row=lock(tenant,id);var action=command(tenant,actor,requestId,"CALIBRATE",id,input);
        if(action.getResourceId()!=null)return queries.view(row);
        queries.expected(row,input.version());
        if(!"SUBMITTED".equals(row.getStatus())||!input.measurementId().equals(row.getMeasurementId()))conflict();
        var measurement=mapper.measurement(tenant,id,row.getMeasurementId());if(measurement==null)conflict();
        var review=new Calibration();review.setId(IdWorker.getId());review.setTenantId(tenant);review.setProfileId(id);
        review.setMeasurementId(row.getMeasurementId());review.setResult(input.result().name());review.setNotes(input.notes());review.setCalibratedBy(actor);
        if(input.result()==CalibrationResult.PASS){
            consents.requirePhotoConsent(row.getConsumerId());queries.completePhotos(row);
            var sizes=mapper.sizes(row.getMeasurementId());
            support.sizes(new MeasurementInput(row.getVersion(),MeasurementSource.valueOf(measurement.getSource()),sizes));
            var snapshot=new Snapshot(id.toString(),row.getMeasurementId().toString(),review.getId().toString(),measurement.getSource(),sizes,
                queries.photos(row).stream().map(p->p.getId().toString()).toList());
            mapper.insertCalibration(review);
            var version=new Version();version.setId(IdWorker.getId());version.setTenantId(tenant);version.setProfileId(id);
            version.setVersionNumber(mapper.nextVersion(tenant,id));version.setMeasurementId(row.getMeasurementId());version.setCalibrationId(review.getId());
            version.setSnapshotJson(support.encode(snapshot));version.setSnapshotHash(support.hash(snapshot));mapper.insertVersion(version);
            row.setCandidateVersionId(version.getId());row.setStatus("AWAITING_CONFIRMATION");
        }else{mapper.insertCalibration(review);row.setStatus(input.result().name());row.setCandidateVersionId(null);}
        queries.save(row);finish(row,actor,requestId,action,"CALIBRATE_HAND_PROFILE");
        return queries.view(mapper.profile(tenant,id));
    }
    private Profile lock(String tenant,Long id){
        tenant(tenant);positive(id);var initial=mapper.profile(tenant,id);if(initial==null)missing();
        support.activeOwner(initial.getConsumerId());var row=mapper.lockProfile(tenant,id);
        if(row==null||!row.getConsumerId().equals(initial.getConsumerId()))conflict();return row;
    }
    private Action command(String tenant,Long actor,String request,String operation,Long id,Object input){
        positive(actor);NailRequestIds.requireValid(request);String hash=support.hash(List.of(operation,id,input));
        mapper.reserveAction(IdWorker.getId(),tenant,actor,request,hash);var action=mapper.action(tenant,actor,request);
        if(!hash.equals(action.getPayloadHash()))throw new org.ruoyi.nail.shared.exception.NailBusinessException(org.ruoyi.nail.shared.exception.NailErrorCode.REQUEST_ID_CONFLICT);
        return action;
    }
    private void finish(Profile row,Long actor,String request,Action action,String purpose){
        if(mapper.finishAction(action.getId(),row.getId())!=1)conflict();
        identities.recordActivity(row.getConsumerId());audit(row,actor,request,purpose);
    }
    private void audit(Profile row,Long actor,String request,String purpose){
        access.append(IdWorker.getId(),row.getConsumerId(),row.getTenantId(),"ADMIN",actor,"HAND_PROFILE",row.getId(),purpose,request);
    }
}
