package org.ruoyi.nail.handprofile;

import org.ruoyi.nail.consumer.privacy.ConsumerDataContributor;
import org.ruoyi.nail.consumer.merge.ConsumerMergeGuard;
import org.springframework.transaction.annotation.*;
import java.util.*;

/** Privacy worker already owns all account locks. External deletion completes before database erasure. */
public class HandProfilePrivacyContributor implements ConsumerDataContributor, ConsumerMergeGuard {
    private final HandProfilePrivacyMapper privacy;
    private final HandProfileMapper mapper;
    private final HandObjectMapper objects;
    private final HandProfileQueries queries;
    public HandProfilePrivacyContributor(HandProfilePrivacyMapper privacy,HandProfileMapper mapper,HandObjectMapper objects,HandProfileQueries queries){this.privacy=privacy;this.mapper=mapper;this.objects=objects;this.queries=queries;}
    public String domain(){return "hand-profile";}
    @Transactional(propagation=Propagation.MANDATORY)
    public Object exportData(Long owner){
        return Map.of("profiles",privacy.profiles(owner).stream().map(queries::view).toList(),
            "measurements",privacy.measurements(owner).stream().map(m->Map.of("id",m.getId().toString(),"source",m.getSource(),"sizes",mapper.sizes(m.getId()))).toList(),
            "versions",privacy.versions(owner).stream().map(queries::version).toList(),
            "calibrations",privacy.calibrations(owner).stream().map(c->Map.of("id",c.getId().toString(),"result",c.getResult(),"notes",c.getNotes(),"measurementId",c.getMeasurementId().toString())).toList(),
            "photos",privacy.photos(owner).stream().map(queries::photoView).toList());
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public List<String> deletionBlockers(Long owner){
        if(objects.remaining(owner)==0)return List.of();
        objects.retireOwner(owner);
        return List.of("HAND_PHOTO_ERASURE_PENDING");
    }
    @Transactional(propagation=Propagation.MANDATORY,rollbackFor=Exception.class)
    public Map<String,Integer> erase(Long owner){
        if(objects.remaining(owner)!=0)throw new IllegalStateException("Hand object erasure has not finished");
        var counts=new LinkedHashMap<String,Integer>();
        counts.put("versions",privacy.eraseVersions(owner));counts.put("calibrations",privacy.eraseCalibrations(owner));
        counts.put("sizes",privacy.eraseSizes(owner));counts.put("measurements",privacy.eraseMeasurements(owner));
        counts.put("photos",privacy.erasePhotos(owner));counts.put("actions",privacy.eraseActions(owner));counts.put("profiles",privacy.eraseProfiles(owner));
        return counts;
    }
    public List<String> blockers(Long target,Long source){
        return privacy.profiles(target).isEmpty()&&privacy.profiles(source).isEmpty()?List.of():List.of("HAND_PROFILE_OWNERSHIP_REVIEW");
    }
}
