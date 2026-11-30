package org.ruoyi.nail.experience;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.exception.ServiceException;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static org.ruoyi.nail.experience.ExperienceTypes.*;

@Service @RequiredArgsConstructor
public class ExperienceService {
    private final ExperienceRepository repo;
    private final ExperienceConfiguration.Properties config;
    private final CreationMediaStorage media;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    public void enabled() {if(!config.isEnabled())throw new ServiceException("3D 体验暂未启用");}
    public List<Design> designs(Owner owner) {
        enabled();
        String sql="SELECT r.id,t.title,r.object_key,t.nail_shape,t.finish FROM nail_creation_result r JOIN nail_creation_task t ON t.id=r.task_id AND t.tenant_id=r.tenant_id WHERE r.tenant_id=? AND r.del_flag='0' AND t.del_flag='0' AND r.review_status='ADOPTED'";
        List<Object> args=new ArrayList<>();args.add(owner.tenantId());
        if(owner.consumerId()!=null) {sql+=" AND EXISTS (SELECT 1 FROM nail_experience_3d_design_grant g WHERE g.tenant_id=r.tenant_id AND g.design_id=r.id AND g.consumer_id=?)";args.add(owner.consumerId());}
        return jdbc.query(sql+" ORDER BY r.id DESC LIMIT 100",(r,n)->new Design(r.getString("id"),r.getString("title"),media.resolvePreviewUrl(r.getString("object_key")),r.getString("nail_shape"),r.getString("finish")),args.toArray());
    }
    @Transactional public TaskView create(Owner owner,String requestId,Create input) {
        enabled();String key=NailRequestIds.requireValid(requestId);
        if(input.sourceRegion()!=null) {
            if(!input.sourceRegion().valid())throw new ServiceException("请重新圈选单枚甲片并确认选区");
            if(input.enhancementPolicy()==Policy.HERO)throw new ServiceException("人工选区暂不支持高级生成，请选择快速或自动模式");
        }
        repo.lockConsumer(owner);
        String hash=digest(owner.consumerId()+":"+write(input));
        // Tenant row serializes admission and idempotency, including concurrent requests.
        repo.lockTenant(owner.tenantId());
        Task existing=repo.byRequest(owner.tenantId(),key);
        if(existing!=null) {if(!hash.equals(existing.getRequestHash()))throw new ServiceException("请求标识已用于其他设计参数");return view(requireTask(owner,existing.getId()));}
        if(!repo.granted(owner,input.designId()))throw new ServiceException("无权访问该设计");
        var source=jdbc.queryForList("SELECT object_key,sha256 FROM nail_creation_result WHERE tenant_id=? AND id=? AND review_status='ADOPTED' AND del_flag='0'",owner.tenantId(),input.designId());
        if(source.isEmpty())throw new ServiceException("请先确认并采纳二维设计");
        if(input.enhancementPolicy()==Policy.HERO && jdbc.queryForObject("""
            SELECT COUNT(*) FROM nail_experience_3d_audit a JOIN nail_experience_3d_task t ON t.id=a.task_id AND t.tenant_id=a.tenant_id
            WHERE t.tenant_id=? AND t.design_id=? AND a.action='HERO_SUBMITTED'
            """,Integer.class,owner.tenantId(),input.designId())>0)throw new ServiceException("此设计已有高级生成记录，请查看原任务；失败时可在原任务上重试");
        if(repo.active(owner.tenantId())>=config.getMaxActivePerTenant())throw new ServiceException("正在处理的体验较多，请稍后重试");
        Task t=new Task();t.setId(UUID.randomUUID().toString());t.setTenantId(owner.tenantId());t.setConsumerId(owner.consumerId());t.setDesignId(input.designId());
        t.setRequestId(key);t.setRequestHash(hash);t.setConfigJson(write(input));t.setSourceKey((String)source.get(0).get("object_key"));t.setSourceSha256((String)source.get(0).get("sha256"));
        repo.insert(t);repo.audit(t,"CREATED",input.enhancementPolicy().name(),null,null);
        repo.recordConsumerActivity(owner.consumerId());
        return view(repo.get(owner.tenantId(),t.getId()));
    }
    public Task requireTask(Owner owner,String id) {
        enabled();Task t=repo.get(owner.tenantId(),id);
        if(t==null || (owner.consumerId()!=null&&!owner.consumerId().equals(t.getConsumerId())))throw new ServiceException("体验不存在或无权访问");return t;
    }
    public TaskView get(Owner owner,String id) {return view(requireTask(owner,id));}
    public List<TaskView> list(Owner owner) {enabled();return repo.list(owner).stream().map(this::view).toList();}
    public TaskView view(Task t) {
        String enhanced=t.getEnhancedAssetId();
        if(enhanced!=null) {Asset a=repo.asset(t.getTenantId(),enhanced);if(a==null||!"APPROVED".equals(a.reviewStatus()))enhanced=null;}
        return new TaskView(t.getId(),t.getDesignId().toString(),t.getStatus(),t.getProgress(),t.getQuickAssetId(),enhanced,
            media.resolvePreviewUrl(t.getSourceKey()),message(t),t.getStatus()==Status.FALLBACK_READY&&t.getRetryCount()<config.getMaxRetries(),read(t.getConfigJson(),Create.class),t.getStartedAt());
    }
    private String message(Task t) {
        if("INVALID_SOURCE_REGION".equals(t.getErrorCode()))return "甲片选区无效，请重新圈选并确认";
        if("SOURCE_REGION_TOO_SMALL".equals(t.getErrorCode()))return "所选甲片清晰度不足，请使用选区宽高均不少于 256 像素的原图";
        if("SOURCE_REQUIRES_REVIEW".equals(t.getErrorCode()))return "设计图主体不够清晰，请使用单枚、纯背景设计重新生成";
        if("TRIPO_DISABLED".equals(t.getErrorCode()))return "高级立体展示暂未开放，快速版本可继续浏览";
        return switch(t.getStatus()) {
            case QUICK_BUILDING -> "正在制作快速 3D";
            case REVIEW_PENDING -> "高级效果等待审核，当前版本可继续浏览";
            case PUBLISHED -> "体验已就绪";
            case FALLBACK_READY -> "高级效果暂不可用，已保留快速版本";
            case FAILED_FINAL -> "暂时无法生成 3D，可继续查看二维设计";
            default -> "立体效果正在增强，当前版本可继续浏览";
        };
    }
    public ObjectNode manifest(Owner owner,String id,boolean reviewPreview) {
        Asset asset=repo.asset(owner.tenantId(),id);if(asset==null)throw new ServiceException("资产不存在");
        requireTask(owner,asset.taskId());
        if(!"APPROVED".equals(asset.reviewStatus()) && !(reviewPreview&&owner.consumerId()==null&&"PENDING".equals(asset.reviewStatus())))throw new ServiceException("资产尚未通过审核");
        ObjectNode manifest=read(asset.manifestJson(),ObjectNode.class);
        for(String tier:List.of("standard","lite")) {
            ObjectNode resource=(ObjectNode)manifest.get(tier);
            resource.put("url",media.resolvePreviewUrl(resource.remove("objectKey").asText()));
        }
        Task t=repo.get(owner.tenantId(),asset.taskId());
        manifest.put("posterUrl",media.resolvePreviewUrl(t.getSourceKey()));manifest.put("assetId",asset.id());manifest.put("assetType",asset.assetType());
        manifest.put("schemaVersion","1.0");manifest.put("disclaimer",DISCLAIMER);
        manifest.set("modes",json.valueToTree(Map.of("orbit",true,"gyro",true,"webxr",config.isWebxrEnabled())));
        manifest.set("scaleModes",json.valueToTree(List.of("REAL_SCALE","MUSEUM_SCALE")));
        return manifest;
    }
    @Transactional public void review(Owner owner,String id,Review input,Long operator) {
        Asset a=repo.asset(owner.tenantId(),id);if(a==null)throw new ServiceException("资产不存在");
        Task t=requireTask(owner,a.taskId());
        if(t.getStatus()!=Status.REVIEW_PENDING || !repo.review(owner.tenantId(),id,input,operator))throw new ServiceException("审核状态已变化，请刷新");
        t.setStatus(input.approved()?Status.PUBLISHED:Status.FALLBACK_READY);t.setProgress(100);
        if(!repo.save(t,0))throw new ServiceException("任务已更新，请重新审核");
        repo.audit(t,input.approved()?"APPROVED":"REJECTED",input.note(),operator,null);
    }
    @Transactional public TaskView retry(Owner owner,String id,Retry retry) {
        repo.lockConsumer(owner);
        Task t=requireTask(owner,id);
        if(t.getStatus()!=Status.FALLBACK_READY || t.getRetryCount()>=config.getMaxRetries())throw new ServiceException("当前任务不可重试");
        t.setStatus(Status.ENHANCEMENT_QUEUED);t.setProviderTaskId(null);t.setErrorCode(null);t.setRetryCount(t.getRetryCount()+1);t.setProgress(35);
        if(!repo.save(t,0))throw new ServiceException("任务已更新，请刷新");repo.audit(t,"RETRY",retry.reason(),null,null);repo.recordConsumerActivity(owner.consumerId());return view(repo.get(owner.tenantId(),id));
    }
    @Transactional public void grant(Owner owner,Long design,Long consumer) {
        if(owner.consumerId()!=null)throw new ServiceException("无权分配设计");
        repo.lockGrantOwner(consumer);
        if(jdbc.queryForObject("SELECT COUNT(*) FROM nail_creation_result WHERE tenant_id=? AND id=? AND review_status='ADOPTED' AND del_flag='0'",Integer.class,owner.tenantId(),design)==0)throw new ServiceException("设计未确认");
        if(jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_tenant WHERE tenant_id=? AND consumer_id=?",Integer.class,owner.tenantId(),consumer)==0)throw new ServiceException("顾客不属于当前门店");
        if(repo.grant(owner.tenantId(),design,consumer)==1)repo.recordConsumerActivity(consumer);
    }
    public void event(Owner owner,String asset,Event event) {manifest(owner,asset,false);repo.event(owner.tenantId(),asset,event);}
    public String write(Object value) {try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException("3D serialization failed");}}
    public <T>T read(String value,Class<T> type) {try{return json.readValue(value,type);}catch(Exception e){throw new IllegalStateException("3D data is invalid");}}
    public static String digest(String text) {return digest(text.getBytes(StandardCharsets.UTF_8));}
    public static String digest(byte[] bytes) {try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception e){throw new IllegalStateException(e);}}
}
