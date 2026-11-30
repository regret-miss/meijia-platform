package org.ruoyi.nail.tryon;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.controller.ConsumerResponseAdvice;
import org.ruoyi.nail.consumer.security.*;
import org.ruoyi.nail.shared.exception.NailExceptionHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("dev")
class ConsumerFreezeControllerTest {
    final FreezeService service=mock(FreezeService.class);
    final ConsumerPrincipal owner=new ConsumerPrincipal(7L,"tenant-a","h5",3);
    @SuppressWarnings("unchecked") MockMvc mvc(){
        ObjectProvider<FreezeService> services=mock(ObjectProvider.class);when(services.getIfAvailable()).thenReturn(service);
        ObjectProvider<ConsumerSessions> sessions=mock(ObjectProvider.class);var facade=mock(ConsumerSessions.class);
        when(sessions.getObject()).thenReturn(facade);when(facade.current()).thenReturn(owner);
        return MockMvcBuilders.standaloneSetup(new ConsumerFreezeController(services,sessions)).setControllerAdvice(new NailExceptionHandler(),new ConsumerResponseAdvice()).build();
    }
    @Test void missingConfirmationNeverReachesService() throws Exception {
        mvc().perform(multipart("/open/nail/tryon/freeze-tasks").file(new MockMultipartFile("frame","frame.png","image/png",FreezeServiceTest.frame())).param("assetId","asset-1").header("X-Request-Id","freeze-http-0001"))
            .andExpect(status().is4xxClientError());verifyNoInteractions(service);
    }
    @Test void multipartAndPollingCarryOnlyCurrentSessionOwner() throws Exception {
        mvc().perform(multipart("/open/nail/tryon/freeze-tasks").file(new MockMultipartFile("frame","frame.png","image/png",FreezeServiceTest.frame())).param("assetId","asset-1").param("confirmed","true").header("X-Request-Id","freeze-http-0001").requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE,owner))
            .andExpect(status().isOk());
        verify(service).create(eq(owner),eq("freeze-http-0001"),eq("asset-1"),eq(true),any(),eq("image/png"));
        mvc().perform(get("/open/nail/tryon/freeze-tasks/task-1").requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE,owner)).andExpect(status().isOk());verify(service).get(owner,"task-1");
    }
}
