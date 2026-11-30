package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.ruoyi.nail.consumer.domain.ConsumerMutation;

@InterceptorIgnore(tenantLine = "true")
public interface ConsumerMutationMapper {
    @Select("SELECT * FROM nail_consumer_mutation WHERE consumer_id = #{owner} AND request_id = #{requestId}")
    ConsumerMutation find(@Param("owner") Long owner, @Param("requestId") String requestId);

    @Insert("""
        INSERT INTO nail_consumer_mutation (consumer_id, request_id, operation, request_hash, resource_id, result_version)
        VALUES (#{consumerId}, #{requestId}, #{operation}, #{requestHash}, #{resourceId}, #{resultVersion})
        """)
    int insert(ConsumerMutation mutation);
}
