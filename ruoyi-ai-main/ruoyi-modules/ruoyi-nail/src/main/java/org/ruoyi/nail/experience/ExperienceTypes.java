package org.ruoyi.nail.experience;

import jakarta.validation.constraints.*;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.*;

/** Versioned API vocabulary shared by the admin and consumer adapters. IDs are strings. */
public final class ExperienceTypes {
    private ExperienceTypes() {}
    public static final String DISCLAIMER = "3D 模型仅用于视觉体验，不代表实物尺寸或生产结构";
    public enum Model { SQUARE_SHORT,SQUARE_MEDIUM,SQUARE_LONG,OVAL_SHORT,OVAL_MEDIUM,OVAL_LONG,ALMOND_SHORT,ALMOND_MEDIUM,ALMOND_LONG,COFFIN_MEDIUM,STILETTO_LONG,ROUND_SHORT }
    public enum Material { GLOSS,MATTE,GOLD,GLITTER,RELIEF }
    public enum Policy { QUICK, AUTO, HERO }
    public enum EventType { LOAD_SUCCEEDED,LOAD_FAILED,ASSET_SWAP_SUCCEEDED,FALLBACK_USED,GYRO_ENTERED,XR_ENTERED }
    public enum Mode { ORBIT,GYRO,WEBXR }
    public enum Quality { STANDARD,LITE }
    public enum Status {
        QUICK_BUILDING,QUICK_READY,ENHANCEMENT_QUEUED,ENHANCEMENT_SUBMITTING,ENHANCEMENT_RUNNING,
        DOWNLOADING,VALIDATING,REVIEW_PENDING,PUBLISHED,FALLBACK_READY,FAILED_FINAL;
        public boolean terminal() { return Set.of(REVIEW_PENDING,PUBLISHED,FALLBACK_READY,FAILED_FINAL).contains(this); }
    }
    public record Create(@NotNull @Positive Long designId, @NotNull Model baseModel,
                         @NotNull Material material, @NotNull Policy enhancementPolicy,
                         @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) SourceRegion sourceRegion) {
        public Create(Long designId,Model baseModel,Material material,Policy enhancementPolicy) {
            this(designId,baseModel,material,enhancementPolicy,null);
        }
    }
    /** 人工确认的轮廓；坐标相对于 EXIF 校正后的整幅源图，范围 0~1。 */
    public record SourceRegion(boolean confirmed,List<List<Double>> points) {
        public boolean valid() {
            if(!confirmed || points==null || points.size()<3 || points.size()>128)return false;
            for(var p:points)if(p==null || p.size()!=2 || p.stream().anyMatch(v->v==null||!Double.isFinite(v)||v<0||v>1))return false;
            double area=0;
            for(int i=0;i<points.size();i++) {
                var a=points.get(i);var b=points.get((i+1)%points.size());
                if(Math.hypot(a.get(0)-b.get(0),a.get(1)-b.get(1))<1e-8)return false;
                area+=a.get(0)*b.get(1)-b.get(0)*a.get(1);
                for(int j=i+1;j<points.size();j++) {
                    if(j==i+1 || (i==0&&j==points.size()-1))continue;
                    var c=points.get(j);var d=points.get((j+1)%points.size());
                    if((cross(a,b,c)*cross(a,b,d)<0&&cross(c,d,a)*cross(c,d,b)<0)||on(a,b,c)||on(a,b,d)||on(c,d,a)||on(c,d,b))return false;
                }
            }
            return Math.abs(area)>=1e-8;
        }
        private static double cross(List<Double> a,List<Double> b,List<Double> c) {
            return (b.get(0)-a.get(0))*(c.get(1)-a.get(1))-(b.get(1)-a.get(1))*(c.get(0)-a.get(0));
        }
        private static boolean on(List<Double> a,List<Double> b,List<Double> p) {
            return Math.abs(cross(a,b,p))<1e-12&&p.get(0)>=Math.min(a.get(0),b.get(0))&&p.get(0)<=Math.max(a.get(0),b.get(0))&&p.get(1)>=Math.min(a.get(1),b.get(1))&&p.get(1)<=Math.max(a.get(1),b.get(1));
        }
    }
    public record Review(boolean approved, @NotBlank @Size(max=500) String note) {}
    public record Retry(@NotBlank @Size(max=300) String reason) {}
    public record Event(@NotNull EventType eventType,@NotNull Mode mode,@NotNull Quality qualityTier,@Min(0) @Max(600000) int durationMs) {}
    public record Owner(String tenantId,Long consumerId,long sessionEpoch) {
        public Owner(String tenantId,Long consumerId) { this(tenantId,consumerId,0); }
    }
    @Data public static class Task {
        private String id,tenantId,requestId,requestHash,configJson,sourceKey,sourceSha256;
        private Long consumerId,designId;
        private Status status;
        private int version,progress,retryCount;
        private String quickAssetId,enhancedAssetId,providerTaskId,errorCode;
        private LocalDateTime startedAt,updatedAt;
    }
    public record TaskView(String taskId,String designId,Status status,int progress,String quickAssetId,
                           String enhancedAssetId,String fallbackPosterUrl,String message,boolean canRetry,
                           Create configuration,LocalDateTime createdAt) {}
    public record Asset(String id,String tenantId,String taskId,String assetType,String reviewStatus,String manifestJson) {}
    public record Design(String designId,String title,String posterUrl,String nailShape,String finish) {}
}
