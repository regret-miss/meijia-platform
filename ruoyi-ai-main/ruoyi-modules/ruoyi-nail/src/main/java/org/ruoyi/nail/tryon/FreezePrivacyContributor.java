package org.ruoyi.nail.tryon;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.privacy.ConsumerDataContributor;
import org.ruoyi.nail.handprofile.HandObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Map;

/** 原图由既有hand-object隐私生命周期擦除，本域只清理独立任务和mask。 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix="nail.tryon.freeze",name="enabled",havingValue="true")
@Transactional(propagation=Propagation.MANDATORY)
public class FreezePrivacyContributor implements ConsumerDataContributor, org.ruoyi.nail.consumer.merge.ConsumerMergeGuard {
    private final FreezeRepository repo;
    private final FreezeService service;
    private final HandObjectMapper objects;
    public String domain(){return "tryon-freeze";}
    public Object exportData(Long owner){return repo.owned(owner).stream().map(service::view).toList();}
    public List<String> deletionBlockers(Long owner){
        var tasks=repo.owned(owner);repo.cancelOwner(owner);
        for(var t:tasks)objects.retire(t.getObjectId());
        return List.of(); // hand-profile contributor already blocks until every stored object is deleted.
    }
    public Map<String,Integer> erase(Long owner){return Map.of("tryonFreezeTasks",repo.erase(owner));}
    public List<String> blockers(Long target,Long source){
        return java.util.stream.Stream.concat(repo.owned(target).stream(),repo.owned(source).stream())
            .anyMatch(t->service.view(t).status()!=FreezeTypes.Status.EXPIRED)
            ?List.of("TRYON_FREEZE_OWNERSHIP_REVIEW"):List.of();
    }
}
