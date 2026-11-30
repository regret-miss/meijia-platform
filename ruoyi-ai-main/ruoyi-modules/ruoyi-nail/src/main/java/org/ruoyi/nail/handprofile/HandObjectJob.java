package org.ruoyi.nail.handprofile;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;

@RequiredArgsConstructor
public class HandObjectJob {
    private final HandObjectLifecycle lifecycle;
    @Scheduled(fixedDelayString="${nail.hand-profile.cleanup-delay:PT1M}")
    public void clean(){
        for(Long id:lifecycle.due())try{lifecycle.deleteDue(id);}
        catch(RuntimeException failure){org.slf4j.LoggerFactory.getLogger(HandObjectJob.class).warn("Hand object deletion deferred; id={}",id);}
    }
}
