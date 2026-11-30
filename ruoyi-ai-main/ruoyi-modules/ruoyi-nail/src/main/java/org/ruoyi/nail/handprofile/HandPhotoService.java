package org.ruoyi.nail.handprofile;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.ruoyi.nail.consumer.mapper.ConsumerAccessMapper;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.ruoyi.nail.consumer.service.ConsumerMutationService.Receipt;
import org.ruoyi.nail.shared.exception.*;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.annotation.*;
import java.util.List;
import static org.ruoyi.nail.handprofile.HandProfileRows.*;
import static org.ruoyi.nail.handprofile.HandProfileTypes.*;
import static org.ruoyi.nail.handprofile.HandProfileSupport.*;

@Transactional(isolation=Isolation.READ_COMMITTED,rollbackFor=Exception.class)
public class HandPhotoService {
    private final HandProfileMapper mapper; private final HandObjectMapper objects;
    private final HandObjectLifecycle lifecycle; private final HandProfileStorage storage; private final HandPhotoImage images;
    private final HandProfileSupport support; private final HandProfileQueries queries;
    private final ConsumerConsentService consents; private final ConsumerMutationService mutations; private final ConsumerAccessMapper access;
    private final int retentionDays;
    public HandPhotoService(HandProfileMapper mapper,HandObjectMapper objects,HandObjectLifecycle lifecycle,HandProfileStorage storage,
        HandPhotoImage images,HandProfileSupport support,HandProfileQueries queries,ConsumerConsentService consents,
        ConsumerMutationService mutations,ConsumerAccessMapper access,int retentionDays){
        if(retentionDays<1||retentionDays>365)throw new IllegalArgumentException("Hand photo retention must be 1..365 days");
        this.mapper=mapper;this.objects=objects;this.lifecycle=lifecycle;this.storage=storage;this.images=images;this.support=support;
        this.queries=queries;this.consents=consents;this.mutations=mutations;this.access=access;this.retentionDays=retentionDays;
    }
    public ProfileView upload(ConsumerPrincipal owner,Long id,Side side,int version,byte[] bytes,String mime,String requestId){
        support.owner(owner);positive(id);if(side==null||version<0)invalid();consents.requirePhotoConsent(owner.consumerId());
        var sanitized=images.sanitize(bytes,mime);
        mutations.execute(owner,"HAND_PHOTO",requestId,support.hash(List.of(owner.tenantId(),id,side,version,sanitized.digest())),()->{
            var profile=queries.owned(owner,id);queries.editable(profile,version);
            Long objectId=lifecycle.stage(owner);var object=objects.lock(objectId);
            if(object==null||!"STAGED".equals(object.getStatus()))conflict();
            // The object row stays locked while the upload runs. Cleanup cannot delete it mid-write.
            storage.put(object.getObjectKey(),sanitized.bytes(),"image/jpeg");
            if(objects.activate(objectId,support.now().plusDays(retentionDays))!=1)conflict();
            for(var old:queries.photos(profile))if(side.name().equals(old.getHandSide()))objects.retire(old.getId());
            mapper.retireSide(owner.tenantId(),id,side.name());
            var photo=new Photo();photo.setId(objectId);photo.setTenantId(owner.tenantId());photo.setProfileId(id);photo.setHandSide(side.name());
            photo.setSha256(sanitized.digest());photo.setByteSize(sanitized.bytes().length);photo.setWidth(sanitized.width());photo.setHeight(sanitized.height());photo.setQualityHint(sanitized.hint());
            mapper.insertPhoto(photo);queries.draft(profile);return new Receipt(id.toString(),version+1);
        });
        return queries.view(queries.owned(owner,id));
    }
    public ProfileView delete(ConsumerPrincipal owner,Long id,Side side,int version,String requestId){
        support.owner(owner);positive(id);if(side==null||version<0)invalid();
        mutations.execute(owner,"HAND_PHOTO_DELETE",requestId,support.hash(List.of(owner.tenantId(),id,side,version)),()->{
            var row=queries.owned(owner,id);queries.expected(row,version);
            for(var photo:queries.photos(row))if(side.name().equals(photo.getHandSide()))objects.retire(photo.getId());
            mapper.retireSide(owner.tenantId(),id,side.name());queries.draft(row);return new Receipt(id.toString(),version+1);
        });
        return queries.view(queries.owned(owner,id));
    }
    public byte[] read(ConsumerPrincipal owner,Long photoId,String requestId){
        support.owner(owner);positive(photoId);NailRequestIds.requireValid(requestId);consents.requirePhotoConsent(owner.consumerId());
        var photo=mapper.photo(owner.tenantId(),photoId);if(photo==null)missing();var row=queries.owned(owner,photo.getProfileId());
        return read(row,photo,"CONSUMER",owner.consumerId(),requestId);
    }
    public byte[] readForReview(String tenant,Long actor,Long photoId,String requestId){
        tenant(tenant);positive(actor);positive(photoId);NailRequestIds.requireValid(requestId);
        var photo=mapper.photo(tenant,photoId);if(photo==null)missing();var initial=mapper.profile(tenant,photo.getProfileId());if(initial==null)missing();
        support.activeOwner(initial.getConsumerId());var row=mapper.lockProfile(tenant,photo.getProfileId());consents.requirePhotoConsent(row.getConsumerId());
        return read(row,photo,"ADMIN",actor,requestId);
    }
    private byte[] read(Profile profile,Photo photo,String actorType,Long actor,String requestId){
        var object=objects.lock(photo.getId());
        if(object==null||!"ACTIVE".equals(object.getStatus())||!object.getExpiresAt().isAfter(support.now()))throw new NailBusinessException(NailErrorCode.HAND_PHOTO_UNAVAILABLE);
        if(!object.getTenantId().equals(profile.getTenantId())||!object.getConsumerId().equals(profile.getConsumerId()))missing();
        access.append(IdWorker.getId(),profile.getConsumerId(),profile.getTenantId(),actorType,actor,"HAND_PHOTO",photo.getId(),"VIEW_HAND_PHOTO",requestId);
        return storage.read(object.getObjectKey(),HandPhotoImage.MAX_BYTES);
    }
}
