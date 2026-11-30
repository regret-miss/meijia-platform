package org.ruoyi.nail.handprofile;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;
import java.util.List;
import org.ruoyi.nail.handprofile.HandProfileRows.StoredObject;

@InterceptorIgnore(tenantLine="true")
@Mapper
public interface HandObjectMapper {
    @Insert("INSERT INTO nail_hand_object(id,tenant_id,consumer_id,object_key,status,expires_at) VALUES(#{id},#{tenantId},#{consumerId},#{objectKey},'STAGED',#{expiresAt})") int stage(StoredObject row);
    @Select("SELECT * FROM nail_hand_object WHERE id=#{id} FOR UPDATE")
    @Options(flushCache=Options.FlushCachePolicy.TRUE,useCache=false) StoredObject lock(@Param("id") Long id);
    @Update("UPDATE nail_hand_object SET status='ACTIVE',expires_at=#{until} WHERE id=#{id} AND status='STAGED'") int activate(@Param("id") Long id,@Param("until") LocalDateTime until);
    @Update("UPDATE nail_hand_object SET status='DELETE_PENDING' WHERE id=#{id} AND status='ACTIVE'") int retire(@Param("id") Long id);
    @Update("UPDATE nail_hand_object SET status='DELETED',object_key=NULL,deleted_time=#{now} WHERE id=#{id}") int deleted(@Param("id") Long id,@Param("now") LocalDateTime now);
    @Select("SELECT id FROM nail_hand_object WHERE status='DELETE_PENDING' OR (status IN ('STAGED','ACTIVE') AND expires_at<=#{now}) ORDER BY id LIMIT 100") List<Long> due(@Param("now") LocalDateTime now);
    @Select("SELECT COUNT(*) FROM nail_hand_object WHERE consumer_id=#{owner} AND status<>'DELETED'") int remaining(@Param("owner") Long owner);
    @Update("UPDATE nail_hand_object SET status='DELETE_PENDING' WHERE consumer_id=#{owner} AND status<>'DELETED'") int retireOwner(@Param("owner") Long owner);
}
