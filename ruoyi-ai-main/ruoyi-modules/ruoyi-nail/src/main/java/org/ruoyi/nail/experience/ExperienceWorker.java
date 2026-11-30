package org.ruoyi.nail.experience;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.time.*;
import java.util.concurrent.*;
import java.io.*;
import javax.imageio.ImageIO;
import static org.ruoyi.nail.experience.ExperienceTypes.*;

@Slf4j @Component @RequiredArgsConstructor
public class ExperienceWorker {
    private final ExperienceRepository repo;
    private final ExperienceService service;
    private final ExperienceAssetBuilder builder;
    private final TripoProvider provider;
    private final ExperienceConfiguration.Properties config;
    private final PlatformTransactionManager transactions;
    private final Semaphore slots=new Semaphore(2);
    private final ExecutorService executor=Executors.newFixedThreadPool(2,r->{Thread t=new Thread(r,"nail-experience");t.setDaemon(true);return t;});
    @Scheduled(fixedDelayString="${nail.experience3d.poll-ms:1500}")
    public void tick() {
        if(!config.isEnabled())return;
        for(Task t:repo.due()) {
            if(!slots.tryAcquire())break;
            if(!repo.claim(t)){slots.release();continue;}
            try{executor.execute(()->{try{process(t);}finally{slots.release();}});}catch(RejectedExecutionException e){slots.release();repo.save(t,5);}
        }
    }
    public void process(Task t) {
        Asset asset=null;
        try {
            Create c=service.read(t.getConfigJson(),Create.class);
            switch(t.getStatus()) {
                case QUICK_BUILDING -> {asset=builder.build(t,"QUICK_TEXTURED",builder.source(t));t.setQuickAssetId(asset.id());t.setStatus(Status.QUICK_READY);t.setProgress(30);}
                case QUICK_READY -> {t.setStatus(c.enhancementPolicy()==Policy.QUICK || (c.enhancementPolicy()==Policy.AUTO&&(c.material()==Material.GLOSS||c.material()==Material.MATTE))?Status.PUBLISHED:Status.ENHANCEMENT_QUEUED);t.setProgress(t.getStatus()==Status.PUBLISHED?100:35);}
                case ENHANCEMENT_QUEUED -> {
                    if(c.enhancementPolicy()==Policy.HERO) {
                        if(!config.isTripoEnabled())throw new IOException("TRIPO_DISABLED");
                        // A crash or ambiguous HTTP response after this checkpoint requires explicit retry;
                        // it never silently spends credits on another submission.
                        if(!repo.checkpointSubmit(t))return;
                        var png=new ByteArrayOutputStream();var image=ImageIO.read(new ByteArrayInputStream(builder.source(t)));
                        if(image==null)throw new IOException("INVALID_SOURCE_IMAGE");ImageIO.write(image,"png",png);
                        t.setProviderTaskId(provider.submit(png.toByteArray()));t.setStatus(Status.ENHANCEMENT_RUNNING);t.setProgress(45);
                        repo.audit(t,"HERO_SUBMITTED",config.getTripoModelVersion(),null,null);
                    } else {asset=builder.build(t,"RELIEF_ENHANCED",builder.source(t));t.setEnhancedAssetId(asset.id());t.setStatus(Status.REVIEW_PENDING);t.setProgress(95);}
                }
                case ENHANCEMENT_SUBMITTING -> throw new IOException("TRIPO_SUBMIT_UNCERTAIN");
                case ENHANCEMENT_RUNNING, DOWNLOADING -> {
                    if(Duration.between(t.getStartedAt(),LocalDateTime.now()).toSeconds()>config.getTimeoutSeconds()+240L*(t.getRetryCount()+1))throw new IOException("TRIPO_TIMEOUT");
                    var state=provider.query(t.getProviderTaskId());String status=state.path("status").asText();
                    if("success".equals(status)) {
                        // Requery on each download retry to refresh vendor's expiring URL.
                        byte[] glb=provider.download(state);asset=builder.build(t,"TRIPO_HERO",glb);t.setEnhancedAssetId(asset.id());t.setStatus(Status.REVIEW_PENDING);t.setProgress(95);
                        repo.audit(t,"HERO_COMPLETED",config.getTripoModelVersion(),null,state.path("consumed_credits").isNumber()?state.path("consumed_credits").decimalValue():null);
                    } else if(java.util.Set.of("failed","cancelled","unknown","banned","expired").contains(status))throw new IOException("TRIPO_GENERATION_FAILED");
                    else t.setProgress(Math.max(t.getProgress(),Math.min(85,45+state.path("progress").asInt()/2)));
                }
                default -> {return;}
            }
            finish(t,asset,3);
        } catch(Exception failure) {
            String code=failure.getMessage()!=null&&failure.getMessage().matches("[A-Z_]{1,64}")?failure.getMessage():"PROCESSING_FAILED";
            if((code.equals("TRIPO_DOWNLOAD_RETRY")||code.equals("TRIPO_RATE_LIMITED")||code.equals("TRIPO_UNAVAILABLE"))&&t.getProviderTaskId()!=null
                &&Duration.between(t.getStartedAt(),LocalDateTime.now()).toMinutes()<10){t.setErrorCode(code);finish(t,null,10);return;}
            t.setErrorCode(code);t.setStatus(t.getQuickAssetId()==null?Status.FAILED_FINAL:Status.FALLBACK_READY);t.setProgress(100);
            finish(t,null,0);repo.audit(t,"FALLBACK",code,null,null);
            log.warn("3D task {} ended with {}",t.getId(),code);
        }
    }
    private void finish(Task t,Asset asset,int delay) {
        new TransactionTemplate(transactions).executeWithoutResult(tx->{
            if(!repo.save(t,delay)){tx.setRollbackOnly();return;}
            if(asset!=null)repo.insertAsset(asset);
        });
    }
    @PreDestroy public void close() {executor.shutdown();}
}
