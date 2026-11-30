package org.ruoyi.nail.tryon;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.experience.ExperienceService;
import org.ruoyi.nail.experience.ExperienceTypes;
import org.ruoyi.nail.handprofile.*;
import org.ruoyi.nail.measure.MeasureConfiguration;
import org.ruoyi.nail.shared.exception.*;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;
import static org.ruoyi.nail.tryon.FreezeTypes.*;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.tryon.freeze",name="enabled",havingValue="true")
public class FreezeService {
    private final FreezeRepository repo;
    private final HandProfileSupport support;
    private final HandPhotoImage images;
    private final HandObjectLifecycle lifecycle;
    private final HandObjectMapper objects;
    private final HandProfileStorage storage;
    private final ConsumerConsentService consents;
    private final ExperienceService experiences;
    private final MeasureConfiguration.Properties model;
    private final ObjectMapper json;

    @jakarta.annotation.PostConstruct
    public void checkStartup(){
        if(!model.isEnabled()||!java.nio.file.Files.isRegularFile(java.nio.file.Path.of(model.getModelPath())))
            throw new IllegalStateException("定格精修开启前须配置已验证的RF-DETR模型");
        repo.checkSchema();
    }

    @Transactional(rollbackFor=Exception.class)
    public View create(ConsumerPrincipal owner,String key,String assetId,boolean confirmed,byte[] frame,String mime) {
        support.owner(owner); consents.requirePhotoConsent(owner.consumerId()); NailRequestIds.requireValid(key);
        if(!model.isEnabled()) throw new NailBusinessException(NailErrorCode.TRYON_FREEZE_DISABLED);
        if(!confirmed||assetId==null||!assetId.matches("[A-Za-z0-9-]{1,36}")||frame==null||frame.length<24||frame.length>HandPhotoImage.MAX_BYTES
            ||frame[0]!=(byte)0x89||frame[1]!='P'||frame[2]!='N'||frame[3]!='G') invalid();
        // PNG的IHDR在解码前给出宽高，先收紧定格帧预算，不能先解码超大压缩图片。
        var header=java.nio.ByteBuffer.wrap(frame);
        int width=header.getInt(16),height=header.getInt(20);
        if(width<128||height<128||width>1920||height>1920) invalid();
        var clean=images.sanitize(frame,mime);
        if(clean.width()>1920||clean.height()>1920) invalid();
        var manifest=experiences.manifest(new ExperienceTypes.Owner(owner.tenantId(),owner.consumerId(),owner.sessionEpoch()),assetId,false);
        if("TRIPO_HERO".equals(manifest.path("assetType").asText())) invalid();
        String digest=HandProfileSupport.digest(frame),hash=support.hash(List.of(assetId,digest));
        var existing=repo.byRequest(owner.tenantId(),owner.consumerId(),key);
        if(existing!=null){
            if(!hash.equals(existing.getRequestHash())) throw new NailBusinessException(NailErrorCode.TRYON_FREEZE_REQUEST_CONFLICT);
            return view(existing);
        }
        repo.lockQuota(owner.tenantId());
        if(repo.active(owner.tenantId())>=model.getMaxActivePerTenant()) throw new NailBusinessException(NailErrorCode.TRYON_FREEZE_BUSY);
        Long objectId=lifecycle.stage(owner);
        var object=objects.lock(objectId);
        if(object==null||!"STAGED".equals(object.getStatus())) invalid();
        storage.put(object.getObjectKey(),clean.bytes(),"image/jpeg");
        // 沿用现有短期STAGED的一小时寿命，独立于手部档案的长期照片。
        if(objects.activate(objectId,object.getExpiresAt())!=1) invalid();
        Task t=new Task(); t.setId(UUID.randomUUID().toString()); t.setTenantId(owner.tenantId()); t.setConsumerId(owner.consumerId());
        t.setObjectId(objectId); t.setAssetId(assetId); t.setRequestId(key); t.setRequestHash(hash);
        t.setSourceSha256(digest); t.setStoredSha256(clean.digest()); t.setImageWidth(clean.width()); t.setImageHeight(clean.height());
        t.setExpiresAt(object.getExpiresAt()); t.setStatus(Status.QUEUED); repo.insert(t); return view(t);
    }
    @Transactional
    public View get(ConsumerPrincipal owner,String id) {
        support.owner(owner); consents.requirePhotoConsent(owner.consumerId());
        var t=repo.get(owner.tenantId(),owner.consumerId(),id);
        if(t==null) throw new NailBusinessException(NailErrorCode.TRYON_FREEZE_NOT_FOUND);
        return view(t);
    }
    public View view(Task t) {
        Status status=t.getExpiresAt().isAfter(support.now())?t.getStatus():Status.EXPIRED;
        Result result=null;
        if(status==Status.DONE&&t.getResultJson()!=null) {
            try {result=json.readValue(t.getResultJson(),Result.class);}catch(JsonProcessingException e){throw new IllegalStateException("定格结果格式异常",e);}
        }
        String message=switch(status){
            case QUEUED -> "等待精修"; case RUNNING -> "正在识别指甲边缘"; case DONE -> "定格精修完成，仅供视觉预览";
            case EXPIRED -> "定格结果已过期，请重新定格";
            case FAILED_FINAL -> "RETAKE_PHOTO".equals(t.getErrorCode())?"请重拍：手背朝向镜头，五枚指甲完整入镜，避免遮挡和杂乱背景":"定格精修暂时失败，可继续实时试戴或查看3D";
        };
        return new View(t.getId(),t.getAssetId(),status,t.getProgress(),t.getSourceSha256(),t.getExpiresAt(),result,message);
    }
    private static void invalid(){throw new NailBusinessException(NailErrorCode.TRYON_FREEZE_INPUT_INVALID);}
}
