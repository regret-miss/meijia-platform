package org.ruoyi.nail.handprofile;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.handprofile.HandProfileRows.StoredObject;
import org.springframework.transaction.annotation.*;
import java.util.List;

/** Durable object journal. Staging survives a failed business transaction; a worker retries deletion. */
public class HandObjectLifecycle {
    private final HandObjectMapper mapper;
    private final HandProfileStorage storage;
    private final HandProfileSupport support;
    public HandObjectLifecycle(HandObjectMapper mapper,HandProfileStorage storage,HandProfileSupport support){this.mapper=mapper;this.storage=storage;this.support=support;}
    @Transactional(propagation=Propagation.REQUIRES_NEW,rollbackFor=Exception.class)
    public Long stage(ConsumerPrincipal owner){
        var row=new StoredObject(); row.setId(IdWorker.getId()); row.setTenantId(owner.tenantId());row.setConsumerId(owner.consumerId());
        row.setObjectKey("tenant/"+owner.tenantId()+"/hand/"+row.getId()+".jpg");row.setExpiresAt(support.now().plusHours(1));
        mapper.stage(row);return row.getId();
    }
    @Transactional(rollbackFor=Exception.class)
    public void deleteDue(Long id){
        var row=mapper.lock(id);
        if(row==null||"DELETED".equals(row.getStatus()))return;
        if(!"DELETE_PENDING".equals(row.getStatus()) && row.getExpiresAt().isAfter(support.now()))return;
        storage.delete(row.getObjectKey());
        mapper.deleted(id,support.now());
    }
    public List<Long> due(){return mapper.due(support.now());}
}
