package org.ruoyi.nail.handprofile;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.*;
import java.util.List;
import static org.ruoyi.nail.handprofile.HandProfileRows.*;

@InterceptorIgnore(tenantLine="true")
@Mapper
public interface HandProfilePrivacyMapper {
    @Select("SELECT * FROM nail_hand_profile WHERE consumer_id=#{owner} ORDER BY id") List<Profile> profiles(@Param("owner") Long owner);
    @Select("SELECT m.* FROM nail_hand_measurement m JOIN nail_hand_profile p ON p.id=m.profile_id WHERE p.consumer_id=#{owner} ORDER BY m.id") List<Measurement> measurements(@Param("owner") Long owner);
    @Select("SELECT v.* FROM nail_hand_profile_version v JOIN nail_hand_profile p ON p.id=v.profile_id WHERE p.consumer_id=#{owner} ORDER BY v.id") List<Version> versions(@Param("owner") Long owner);
    @Select("SELECT c.* FROM nail_hand_calibration c JOIN nail_hand_profile p ON p.id=c.profile_id WHERE p.consumer_id=#{owner} ORDER BY c.id") List<Calibration> calibrations(@Param("owner") Long owner);
    @Select("SELECT h.* FROM nail_hand_photo h JOIN nail_hand_profile p ON p.id=h.profile_id WHERE p.consumer_id=#{owner} ORDER BY h.id") List<Photo> photos(@Param("owner") Long owner);
    @Delete("DELETE s FROM nail_hand_measurement_size s JOIN nail_hand_measurement m ON m.id=s.measurement_id JOIN nail_hand_profile p ON p.id=m.profile_id WHERE p.consumer_id=#{owner}") int eraseSizes(@Param("owner") Long owner);
    @Delete("DELETE v FROM nail_hand_profile_version v JOIN nail_hand_profile p ON p.id=v.profile_id WHERE p.consumer_id=#{owner}") int eraseVersions(@Param("owner") Long owner);
    @Delete("DELETE c FROM nail_hand_calibration c JOIN nail_hand_profile p ON p.id=c.profile_id WHERE p.consumer_id=#{owner}") int eraseCalibrations(@Param("owner") Long owner);
    @Delete("DELETE m FROM nail_hand_measurement m JOIN nail_hand_profile p ON p.id=m.profile_id WHERE p.consumer_id=#{owner}") int eraseMeasurements(@Param("owner") Long owner);
    @Delete("DELETE h FROM nail_hand_photo h JOIN nail_hand_profile p ON p.id=h.profile_id WHERE p.consumer_id=#{owner}") int erasePhotos(@Param("owner") Long owner);
    @Delete("DELETE a FROM nail_hand_action a JOIN nail_hand_profile p ON p.id=a.resource_id WHERE p.consumer_id=#{owner}") int eraseActions(@Param("owner") Long owner);
    @Delete("DELETE FROM nail_hand_profile WHERE consumer_id=#{owner}") int eraseProfiles(@Param("owner") Long owner);
}
