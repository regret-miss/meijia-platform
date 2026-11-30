package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

@InterceptorIgnore(tenantLine = "true")
public interface ConsumerAccessMapper {
    @Insert("""
        INSERT INTO nail_consumer_data_access (id, consumer_id, tenant_id, actor_type, actor_id, resource_type, resource_id, purpose, request_id)
        VALUES (#{id}, #{owner}, #{tenant}, #{actorType}, #{actorId}, #{resourceType}, #{resourceId}, #{purpose}, #{requestId})
        """)
    int append(@Param("id") Long id, @Param("owner") Long owner, @Param("tenant") String tenant,
        @Param("actorType") String actorType, @Param("actorId") Long actorId, @Param("resourceType") String resourceType,
        @Param("resourceId") Long resourceId, @Param("purpose") String purpose, @Param("requestId") String requestId);
}
