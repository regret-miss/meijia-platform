package org.ruoyi.nail.consumer.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.consumer.domain.ConsumerAddress;
import java.util.List;

@InterceptorIgnore(tenantLine = "true")
public interface ConsumerAddressMapper {
    @Select("""
        SELECT id, consumer_id, tenant_id, payload_cipher, is_default, version FROM nail_consumer_address
        WHERE consumer_id = #{owner} AND deleted = 0 ORDER BY is_default DESC, id DESC LIMIT 20
        """)
    List<ConsumerAddress> list(@Param("owner") Long owner);

    @Select("SELECT id, consumer_id, tenant_id, payload_cipher, is_default, version FROM nail_consumer_address WHERE id = #{id} AND consumer_id = #{owner} AND deleted = 0")
    ConsumerAddress find(@Param("owner") Long owner, @Param("id") Long id);

    @Select("SELECT COUNT(*) FROM nail_consumer_address WHERE consumer_id = #{owner} AND deleted = 0")
    int count(@Param("owner") Long owner);

    @Insert("""
        INSERT INTO nail_consumer_address (id, consumer_id, tenant_id, payload_cipher, is_default, version)
        VALUES (#{id}, #{consumerId}, #{tenantId}, #{payloadCipher}, #{isDefault}, #{version})
        """)
    int insert(ConsumerAddress address);

    @Update("""
        UPDATE nail_consumer_address SET payload_cipher = #{payloadCipher}, is_default = #{isDefault}, version = version + 1
        WHERE id = #{id} AND consumer_id = #{consumerId} AND deleted = 0 AND version = #{version}
        """)
    int update(ConsumerAddress address);

    @Update("UPDATE nail_consumer_address SET is_default = 0, version = version + 1 WHERE consumer_id = #{owner} AND id != #{exceptId} AND deleted = 0 AND is_default = 1")
    int clearDefault(@Param("owner") Long owner, @Param("exceptId") Long exceptId);

    @Update("""
        UPDATE nail_consumer_address SET payload_cipher = '', is_default = 0, deleted = 1, version = version + 1
        WHERE id = #{id} AND consumer_id = #{owner} AND deleted = 0 AND version = #{version}
        """)
    int delete(@Param("owner") Long owner, @Param("id") Long id, @Param("version") int version);

    @Update("UPDATE nail_consumer_address SET is_default = 1, version = version + 1 WHERE consumer_id = #{owner} AND id = #{id} AND deleted = 0")
    int promoteDefault(@Param("owner") Long owner, @Param("id") Long id);

    @Update("UPDATE nail_consumer_address SET payload_cipher = '', is_default = 0, deleted = 1, version = version + 1 WHERE consumer_id = #{owner} AND deleted = 0")
    int erase(@Param("owner") Long owner);
}
