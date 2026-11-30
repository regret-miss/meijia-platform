package org.ruoyi.nail.tryon;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.handprofile.*;
import org.ruoyi.nail.measure.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@Tag("dev")
class FreezeWorkerTest {
    @Test void validFrameProducesOnlyPixelMasksAndPhotoRevocationPreventsLateResult() throws Exception {
        try(MockedStatic<TenantHelper> tenants=mockStatic(TenantHelper.class)){
            tenants.when(()->TenantHelper.dynamic(anyString(),any(Runnable.class))).thenAnswer(i->{((Runnable)i.getArgument(1)).run();return null;});
            for(boolean revoked:new boolean[]{false,true}){
                var repo=mock(FreezeRepository.class);var storage=mock(HandProfileStorage.class);var model=mock(MeasureWorker.class);var consents=mock(ConsumerConsentService.class);
                var config=new MeasureConfiguration.Properties();var json=new ObjectMapper();
                var worker=new FreezeWorker(repo,storage,model,config,consents,json);
                try{
                    var output=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(400,400,BufferedImage.TYPE_INT_RGB),"png",output);
                    byte[] image=output.toByteArray();var t=new FreezeTypes.Task();t.setTenantId("tenant-a");t.setConsumerId(7L);t.setImageWidth(400);t.setImageHeight(400);t.setStoredSha256(HandProfileSupport.digest(image));
                    when(repo.usableObject(t)).thenReturn("private/frame",revoked?null:"private/frame");when(storage.read(anyString(),anyInt())).thenReturn(image);
                    when(model.detectForTryon(any())).thenReturn(FreezeGeometryTest.five(400,400));
                    worker.process(t);
                    if(revoked){assertEquals(FreezeTypes.Status.FAILED_FINAL,t.getStatus());assertNull(t.getResultJson());}
                    else{assertEquals(FreezeTypes.Status.DONE,t.getStatus());var result=json.readTree(t.getResultJson());assertEquals(5,result.path("nails").size());assertFalse(t.getResultJson().contains("widthMm"));assertFalse(t.getResultJson().contains("pixelsPerMm"));}
                    verify(repo).save(t,0);
                }finally{worker.close();}
            }
        }
    }
    @Test void integrityFailureDoesNotInvokeModelAndTransientIoRetriesOnlyUpToConfiguredLimit(){
        var repo=mock(FreezeRepository.class);var storage=mock(HandProfileStorage.class);var model=mock(MeasureWorker.class);var consents=mock(ConsumerConsentService.class);
        var worker=new FreezeWorker(repo,storage,model,new MeasureConfiguration.Properties(),consents,new ObjectMapper());
        try(MockedStatic<TenantHelper> tenants=mockStatic(TenantHelper.class)){
            tenants.when(()->TenantHelper.dynamic(anyString(),any(Runnable.class))).thenAnswer(i->{((Runnable)i.getArgument(1)).run();return null;});
            var t=new FreezeTypes.Task();t.setTenantId("tenant-a");t.setConsumerId(7L);t.setStoredSha256("expected");
            when(repo.usableObject(t)).thenReturn("private/frame");when(storage.read(anyString(),anyInt())).thenReturn(new byte[]{1});
            worker.process(t);assertEquals(FreezeTypes.Status.FAILED_FINAL,t.getStatus());verifyNoInteractions(model);
            when(storage.read(anyString(),anyInt())).thenThrow(new IllegalStateException("temporary IO"));
            worker.process(t);assertEquals(FreezeTypes.Status.QUEUED,t.getStatus());assertEquals(1,t.getRetryCount());
            t.setRetryCount(2);worker.process(t);assertEquals(FreezeTypes.Status.FAILED_FINAL,t.getStatus());
        }finally{worker.close();}
    }
}
