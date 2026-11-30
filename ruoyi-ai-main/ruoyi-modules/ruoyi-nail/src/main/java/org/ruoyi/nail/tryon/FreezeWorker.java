package org.ruoyi.nail.tryon;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.handprofile.HandPhotoImage;
import org.ruoyi.nail.handprofile.HandProfileStorage;
import org.ruoyi.nail.handprofile.HandProfileSupport;
import org.ruoyi.nail.measure.MeasureConfiguration;
import org.ruoyi.nail.measure.MeasureDecoder;
import org.ruoyi.nail.measure.MeasureWorker;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.Set;
import java.util.concurrent.*;
import static org.ruoyi.nail.tryon.FreezeTypes.*;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.tryon.freeze",name="enabled",havingValue="true")
public class FreezeWorker {
    private final FreezeRepository repo;
    private final HandProfileStorage storage;
    private final MeasureWorker model;
    private final MeasureConfiguration.Properties config;
    private final ConsumerConsentService consents;
    private final ObjectMapper json;
    private final Semaphore slot=new Semaphore(1);
    private final ExecutorService executor=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"nail-tryon-freeze");t.setDaemon(true);return t;});
    @Scheduled(fixedDelay=500)
    public void tick(){
        repo.expire();
        for(Task t:repo.due()){
            if(!slot.tryAcquire())return;
            if(!repo.claim(t)){slot.release();continue;}
            try{executor.execute(()->{try{process(t);}finally{slot.release();}});}
            catch(RejectedExecutionException e){t.setStatus(Status.QUEUED);repo.save(t,5);slot.release();}
        }
    }
    public void process(Task t){
        try{
            TenantHelper.dynamic(t.getTenantId(),()->consents.requirePhotoConsent(t.getConsumerId()));
            String key=repo.usableObject(t);
            if(key==null)throw new IllegalStateException("PHOTO_UNAVAILABLE");
            byte[] bytes=storage.read(key,HandPhotoImage.MAX_BYTES);
            if(bytes==null||!t.getStoredSha256().equals(HandProfileSupport.digest(bytes)))throw new IllegalStateException("PHOTO_UNAVAILABLE");
            var image=MeasureDecoder.readImage(bytes);
            if(image.getWidth()!=t.getImageWidth()||image.getHeight()!=t.getImageHeight())throw new IllegalStateException("PHOTO_UNAVAILABLE");
            var result=FreezeGeometry.result(image.getWidth(),image.getHeight(),model.detectForTryon(image));
            // 照片撤回/账号擦除可能发生在推理期间，完成前再次校验；CAS防迟到结果复活。
            if(repo.usableObject(t)==null)throw new IllegalStateException("PHOTO_UNAVAILABLE");
            TenantHelper.dynamic(t.getTenantId(),()->consents.requirePhotoConsent(t.getConsumerId()));
            t.setResultJson(json.writeValueAsString(result));t.setProgress(100);t.setStatus(Status.DONE);repo.save(t,0);
        }catch(Exception e){
            String code=e.getMessage()!=null&&e.getMessage().matches("[A-Z_]{1,64}")?e.getMessage():"PROCESSING_FAILED";
            boolean terminal=Set.of("RETAKE_PHOTO","PHOTO_UNAVAILABLE","MODEL_UNAVAILABLE").contains(code)
                ||e instanceof org.ruoyi.nail.shared.exception.NailBusinessException;
            t.setErrorCode(code);t.setResultJson(null);
            if(!terminal&&t.getRetryCount()<config.getMaxRetries()){
                t.setRetryCount(t.getRetryCount()+1);t.setStatus(Status.QUEUED);t.setProgress(0);repo.save(t,5*t.getRetryCount());
            }else{t.setStatus(Status.FAILED_FINAL);t.setProgress(100);repo.save(t,0);}
            log.warn("tryon freeze task {} ended with {}",t.getId(),code);
        }
    }
    @PreDestroy public void close(){executor.shutdown();try{if(!executor.awaitTermination(10,TimeUnit.SECONDS))executor.shutdownNow();}catch(InterruptedException e){executor.shutdownNow();Thread.currentThread().interrupt();}}
}
