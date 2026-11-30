package org.ruoyi.nail.handprofile;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import org.apache.ibatis.annotations.Mapper;
import java.time.LocalDateTime;
import java.util.List;
import static org.ruoyi.nail.handprofile.HandProfileRows.*;

/** Consumer predicates are explicit; admin tenant interceptors must not rewrite platform privacy queries. */
@Mapper
@InterceptorIgnore(tenantLine="true")
public interface HandProfileMapper {
    @Insert("INSERT INTO nail_hand_profile(id,tenant_id,consumer_id) VALUES(#{id},#{tenantId},#{consumerId})") int insertProfile(Profile row);
    @Select("SELECT * FROM nail_hand_profile WHERE tenant_id=#{tenant} AND consumer_id=#{owner}") Profile current(@Param("tenant") String tenant,@Param("owner") Long owner);
    @Select("SELECT * FROM nail_hand_profile WHERE tenant_id=#{tenant} AND id=#{id}") Profile profile(@Param("tenant") String tenant,@Param("id") Long id);
    @Select("SELECT * FROM nail_hand_profile WHERE tenant_id=#{tenant} AND id=#{id} FOR UPDATE")
    @Options(flushCache=Options.FlushCachePolicy.TRUE,useCache=false)
    Profile lockProfile(@Param("tenant") String tenant,@Param("id") Long id);
    @Update("UPDATE nail_hand_profile SET status=#{status},version=version+1,measurement_id=#{measurementId},candidate_version_id=#{candidateVersionId},confirmed_version_id=#{confirmedVersionId} WHERE tenant_id=#{tenantId} AND id=#{id} AND version=#{version}") int updateProfile(Profile row);
    @Select("SELECT * FROM nail_hand_profile WHERE tenant_id=#{tenant} AND status='SUBMITTED' AND id>#{after} ORDER BY id LIMIT 100") List<Profile> queue(@Param("tenant") String tenant,@Param("after") Long after);
    @Insert("INSERT INTO nail_hand_photo(id,tenant_id,profile_id,hand_side,active,sha256,byte_size,width,height,quality_hint) VALUES(#{id},#{tenantId},#{profileId},#{handSide},1,#{sha256},#{byteSize},#{width},#{height},#{qualityHint})") int insertPhoto(Photo row);
    @Select("SELECT p.* FROM nail_hand_photo p JOIN nail_hand_object o ON o.id=p.id WHERE p.tenant_id=#{tenant} AND p.profile_id=#{profile} AND p.active=1 AND o.status='ACTIVE' AND o.expires_at>#{now} ORDER BY p.hand_side") List<Photo> photos(@Param("tenant") String tenant,@Param("profile") Long profile,@Param("now") LocalDateTime now);
    @Select("SELECT * FROM nail_hand_photo WHERE tenant_id=#{tenant} AND id=#{id}") Photo photo(@Param("tenant") String tenant,@Param("id") Long id);
    @Update("UPDATE nail_hand_photo SET active=0 WHERE tenant_id=#{tenant} AND profile_id=#{profile} AND hand_side=#{side} AND active=1") int retireSide(@Param("tenant") String tenant,@Param("profile") Long profile,@Param("side") String side);
    @Insert("INSERT INTO nail_hand_measurement(id,tenant_id,profile_id,source,recorded_by) VALUES(#{id},#{tenantId},#{profileId},#{source},#{recordedBy})") int insertMeasurement(Measurement row);
    @Insert("INSERT INTO nail_hand_measurement_size(measurement_id,finger,width_mm,length_mm) VALUES(#{id},#{size.finger},#{size.widthMm},#{size.lengthMm})") int insertSize(@Param("id") Long id,@Param("size") HandProfileTypes.Size size);
    @Select("SELECT finger,width_mm,length_mm FROM nail_hand_measurement_size WHERE measurement_id=#{id} ORDER BY finger") List<HandProfileTypes.Size> sizes(@Param("id") Long id);
    @Select("SELECT * FROM nail_hand_measurement WHERE tenant_id=#{tenant} AND profile_id=#{profile} AND id=#{id}") Measurement measurement(@Param("tenant") String tenant,@Param("profile") Long profile,@Param("id") Long id);
    @Insert("INSERT INTO nail_hand_calibration(id,tenant_id,profile_id,measurement_id,result,notes,calibrated_by) VALUES(#{id},#{tenantId},#{profileId},#{measurementId},#{result},#{notes},#{calibratedBy})") int insertCalibration(Calibration row);
    @Insert("INSERT INTO nail_hand_profile_version(id,tenant_id,profile_id,version_number,measurement_id,calibration_id,snapshot_json,snapshot_hash) VALUES(#{id},#{tenantId},#{profileId},#{versionNumber},#{measurementId},#{calibrationId},#{snapshotJson},#{snapshotHash})") int insertVersion(Version row);
    @Select("SELECT COALESCE(MAX(version_number),0)+1 FROM nail_hand_profile_version WHERE tenant_id=#{tenant} AND profile_id=#{profile}") int nextVersion(@Param("tenant") String tenant,@Param("profile") Long profile);
    @Select("SELECT * FROM nail_hand_profile_version WHERE tenant_id=#{tenant} AND id=#{id}") Version version(@Param("tenant") String tenant,@Param("id") Long id);
    @Update("UPDATE nail_hand_profile_version SET confirmed_time=#{now} WHERE tenant_id=#{tenant} AND id=#{id} AND confirmed_time IS NULL") int confirm(@Param("tenant") String tenant,@Param("id") Long id,@Param("now") LocalDateTime now);
    @Insert("INSERT INTO nail_hand_action(id,tenant_id,actor_id,request_id,payload_hash) VALUES(#{id},#{tenant},#{actor},#{request},#{hash}) ON DUPLICATE KEY UPDATE id=id") int reserveAction(@Param("id") Long id,@Param("tenant") String tenant,@Param("actor") Long actor,@Param("request") String request,@Param("hash") String hash);
    @Select("SELECT * FROM nail_hand_action WHERE tenant_id=#{tenant} AND actor_id=#{actor} AND request_id=#{request} FOR UPDATE") Action action(@Param("tenant") String tenant,@Param("actor") Long actor,@Param("request") String request);
    @Update("UPDATE nail_hand_action SET resource_id=#{resource} WHERE id=#{id} AND resource_id IS NULL") int finishAction(@Param("id") Long id,@Param("resource") Long resource);

    /** 隐私擦除：查该消费者所有待删除对象的私有路径（object_key 非空且未删除）。 */
    @Select("""
        SELECT object_key FROM nail_hand_object
        WHERE consumer_id = #{consumerId} AND object_key IS NOT NULL AND status <> 'DELETED'
        """)
    List<String> objectKeys(@Param("consumerId") Long consumerId);

    /** 隐私擦除：把该消费者的照片标记为删除（active=0），返回受影响行数。 */
    @Update("""
        UPDATE nail_hand_photo
        SET active = 0
        WHERE profile_id IN (SELECT id FROM nail_hand_profile WHERE consumer_id = #{consumerId})
        """)
    int markPhotosDeleted(@Param("consumerId") Long consumerId);
}
