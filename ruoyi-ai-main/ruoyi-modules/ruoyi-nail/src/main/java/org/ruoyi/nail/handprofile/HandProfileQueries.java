package org.ruoyi.nail.handprofile;

import java.util.List;
import java.util.Objects;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import static org.ruoyi.nail.handprofile.HandProfileRows.*;
import static org.ruoyi.nail.handprofile.HandProfileTypes.*;
import static org.ruoyi.nail.handprofile.HandProfileSupport.*;

/** Domain projections exclude private object keys and retain decimal measurements. */
public class HandProfileQueries {
    private final HandProfileMapper mapper;
    private final HandProfileSupport support;
    public HandProfileQueries(HandProfileMapper mapper,HandProfileSupport support){this.mapper=mapper;this.support=support;}
    public Profile owned(ConsumerPrincipal owner,Long id){
        positive(id);var row=mapper.lockProfile(owner.tenantId(),id);
        if(row==null||!Objects.equals(row.getConsumerId(),owner.consumerId()))missing();return row;
    }
    public ProfileView view(Profile row){
        return new ProfileView(row.getId().toString(),row.getStatus(),row.getVersion(),text(row.getMeasurementId()),
            row.getMeasurementId()==null?List.of():mapper.sizes(row.getMeasurementId()),text(row.getCandidateVersionId()),text(row.getConfirmedVersionId()),
            photos(row).stream().map(this::photoView).toList());
    }
    public PhotoView photoView(Photo row){return new PhotoView(row.getId().toString(),Side.valueOf(row.getHandSide()),row.getSha256(),row.getByteSize(),row.getWidth(),row.getHeight(),row.getQualityHint());}
    public List<Photo> photos(Profile row){return mapper.photos(row.getTenantId(),row.getId(),support.now());}
    public VersionView version(Version row){
        if(row==null)missing();
        var snapshot=support.decode(row.getSnapshotJson());
        if(!support.hash(snapshot).equals(row.getSnapshotHash()))throw new IllegalStateException("Hand sizing snapshot integrity failed");
        return new VersionView(row.getId().toString(),row.getVersionNumber(),row.getConfirmedTime()!=null,row.getSnapshotHash(),snapshot);
    }
    public void completePhotos(Profile row){if(photos(row).stream().map(Photo::getHandSide).distinct().count()!=2)conflict();}
    public void editable(Profile row,int version){
        expected(row,version);
        if(!List.of("DRAFT","RETAKE_PHOTO","REMEASURE","CONFIRMED").contains(row.getStatus()))conflict();
    }
    public void expected(Profile row,int version){if(row.getVersion()!=version)conflict();}
    public void save(Profile row){if(mapper.updateProfile(row)!=1)conflict();}
    public void draft(Profile row){row.setStatus("DRAFT");row.setCandidateVersionId(null);save(row);}
    private static String text(Long id){return id==null?null:id.toString();}
}
