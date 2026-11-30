package org.ruoyi.nail.tryon;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.experience.ExperienceService;
import org.ruoyi.nail.handprofile.*;
import org.ruoyi.nail.measure.MeasureConfiguration;
import org.ruoyi.nail.shared.exception.*;
import java.nio.ByteBuffer;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class FreezeServiceTest {
    final FreezeRepository repo=mock(FreezeRepository.class);
    final HandProfileSupport support=mock(HandProfileSupport.class);
    final HandPhotoImage images=mock(HandPhotoImage.class);
    final HandObjectLifecycle lifecycle=mock(HandObjectLifecycle.class);
    final HandObjectMapper objects=mock(HandObjectMapper.class);
    final HandProfileStorage storage=mock(HandProfileStorage.class);
    final ConsumerConsentService consents=mock(ConsumerConsentService.class);
    final ExperienceService experiences=mock(ExperienceService.class);
    final MeasureConfiguration.Properties model=new MeasureConfiguration.Properties();
    final ObjectMapper json=new ObjectMapper();
    final ConsumerPrincipal owner=new ConsumerPrincipal(7L,"tenant-a","h5",3);
    final LocalDateTime now=LocalDateTime.of(2026,10,12,12,0);
    final FreezeService service=new FreezeService(repo,support,images,lifecycle,objects,storage,consents,experiences,model,json);
    FreezeServiceTest(){
        model.setEnabled(true);when(support.now()).thenReturn(now);when(support.hash(any())).thenReturn("request-hash");
        when(images.sanitize(any(),any())).thenReturn(new HandPhotoImage.Sanitized(new byte[]{1},"stored-hash",720,960,"CHECK_ALL_FIVE_FINGERS"));
        when(experiences.manifest(any(),anyString(),eq(false))).thenReturn(json.createObjectNode().put("assetType","QUICK_TEXTURED"));
    }
    static byte[] frame(){byte[] b=new byte[24];b[0]=(byte)0x89;b[1]='P';b[2]='N';b[3]='G';ByteBuffer.wrap(b).putInt(16,720).putInt(20,960);return b;}
    @Test void confirmationAndPhotoConsentAreRequiredBeforeAnyStorageWrite(){
        assertThrows(NailBusinessException.class,()->service.create(owner,"freeze-test-0001","asset-1",false,frame(),"image/png"));
        verifyNoInteractions(storage,lifecycle,objects);
        doThrow(new NailBusinessException(NailErrorCode.CONSUMER_CONSENT_REQUIRED)).when(consents).requirePhotoConsent(7L);
        assertThrows(NailBusinessException.class,()->service.create(owner,"freeze-test-0002","asset-1",true,frame(),"image/png"));
        verifyNoInteractions(storage,lifecycle,objects);
    }
    @Test void oversizedPngIsRejectedBeforeDecode(){
        var data=frame();ByteBuffer.wrap(data).putInt(16,8192);
        assertThrows(NailBusinessException.class,()->service.create(owner,"freeze-test-0001","asset-1",true,data,"image/png"));
        verifyNoInteractions(images,storage);
    }
    @Test void createsIndependentTaskWithExistingShortLivedObjectAndSessionOwner(){
        when(lifecycle.stage(owner)).thenReturn(9L);
        var object=new HandProfileRows.StoredObject();object.setId(9L);object.setStatus("STAGED");object.setObjectKey("private/frame.jpg");object.setExpiresAt(now.plusHours(1));
        when(objects.lock(9L)).thenReturn(object);when(objects.activate(9L,now.plusHours(1))).thenReturn(1);
        var view=service.create(owner,"freeze-test-0001","asset-1",true,frame(),"image/png");
        assertEquals(FreezeTypes.Status.QUEUED,view.status());assertNull(view.result());assertEquals(now.plusHours(1),view.expiresAt());
        var captured=org.mockito.ArgumentCaptor.forClass(FreezeTypes.Task.class);verify(repo).insert(captured.capture());
        assertEquals(7L,captured.getValue().getConsumerId());assertEquals("tenant-a",captured.getValue().getTenantId());
        assertEquals(HandProfileSupport.digest(frame()),view.sourceSha256());verify(storage).put(eq("private/frame.jpg"),any(),eq("image/jpeg"));
        var order=inOrder(repo);order.verify(repo).lockQuota("tenant-a");order.verify(repo).active("tenant-a");order.verify(repo).insert(any());
    }
    @Test void repeatedFrameDoesNotUploadAgainAndChangedPayloadConflicts(){
        var task=new FreezeTypes.Task();task.setStatus(FreezeTypes.Status.QUEUED);task.setExpiresAt(now.plusHours(1));task.setRequestHash("request-hash");
        when(repo.byRequest("tenant-a",7L,"freeze-test-0001")).thenReturn(task);
        service.create(owner,"freeze-test-0001","asset-1",true,frame(),"image/png");verifyNoInteractions(storage,lifecycle);
        when(support.hash(any())).thenReturn("other-hash");
        var failure=assertThrows(NailBusinessException.class,()->service.create(owner,"freeze-test-0001","asset-2",true,frame(),"image/png"));
        assertEquals(NailErrorCode.TRYON_FREEZE_REQUEST_CONFLICT,failure.getErrorCode());verifyNoInteractions(storage,lifecycle);
    }
    @Test void expiredOrUnauthorizedTasksNeverReturnMask(){
        var task=new FreezeTypes.Task();task.setStatus(FreezeTypes.Status.DONE);task.setExpiresAt(now.minusSeconds(1));task.setResultJson("invalid-old-json");
        when(repo.get("tenant-a",7L,"task-1")).thenReturn(task);
        var view=service.get(owner,"task-1");assertEquals(FreezeTypes.Status.EXPIRED,view.status());assertNull(view.result());
        assertThrows(NailBusinessException.class,()->service.get(owner,"other-owner-task"));verify(repo).get("tenant-a",7L,"other-owner-task");
    }
}
