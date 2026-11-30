package org.ruoyi.nail.experience;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.ruoyi.nail.experience.ExperienceTypes.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
class ExperienceSourceRegionTest {
    private final ObjectMapper json=new ObjectMapper();
    private final SourceRegion region=new SourceRegion(true,List.of(List.of(.1,.1),List.of(.8,.1),List.of(.8,.9),List.of(.1,.9)));

    @Test void oldConfigurationSerializationAndRequestHashStayCompatible() throws Exception {
        String old="{\"designId\":501,\"baseModel\":\"SQUARE_SHORT\",\"material\":\"GLOSS\",\"enhancementPolicy\":\"QUICK\"}";
        Create input=json.readValue(old,Create.class);
        assertNull(input.sourceRegion());assertEquals(old,json.writeValueAsString(input));
        assertEquals(ExperienceService.digest("101:"+old),ExperienceService.digest("101:"+json.writeValueAsString(input)));
    }

    @Test void confirmedSelectionSurvivesTaskConfigurationAndWorkerRequest() throws Exception {
        Create input=new Create(501L,Model.SQUARE_SHORT,Material.GLOSS,Policy.QUICK,region);
        Create restored=json.readValue(json.writeValueAsString(input),Create.class);
        assertEquals(region,restored.sourceRegion());
        var builder=new ExperienceAssetBuilder(new ExperienceConfiguration.Properties(),mock(CreationMediaStorage.class),json,mock(ExperienceRepository.class));
        for(String kind:List.of("QUICK_TEXTURED","RELIEF_ENHANCED")) {
            var request=builder.workerRequest(restored,kind,Path.of("source.png"),Path.of("out"));
            assertEquals(json.valueToTree(region),request.get("sourceRegion"));
            assertEquals("source.png",request.path("input").asText());
        }
        assertFalse(builder.workerRequest(new Create(501L,Model.SQUARE_SHORT,Material.GLOSS,Policy.QUICK),"QUICK_TEXTURED",Path.of("source.png"),Path.of("out")).has("sourceRegion"));
        assertThrows(IllegalArgumentException.class,()->builder.workerRequest(input,"TRIPO_HERO",Path.of("source.glb"),Path.of("out")));
    }

    @Test void invalidOrUnconfirmedSelectionsAreRejectedBeforeDatabaseWrites() {
        var repo=mock(ExperienceRepository.class);var jdbc=mock(JdbcTemplate.class);
        var props=new ExperienceConfiguration.Properties();props.setEnabled(true);
        var service=new ExperienceService(repo,props,mock(CreationMediaStorage.class),json,jdbc);
        for(SourceRegion bad:List.of(new SourceRegion(false,region.points()),new SourceRegion(true,List.of(List.of(0.,0.),List.of(1.,1.),List.of(0.,1.),List.of(1.,0.))),new SourceRegion(true,List.of(List.of(-.1,0.),List.of(1.,0.),List.of(1.,1.))),new SourceRegion(true,List.of(List.of(0.,0.),List.of(Double.NaN,0.),List.of(1.,1.))))) {
            assertFalse(bad.valid());
            assertThrows(RuntimeException.class,()->service.create(new Owner("tenant-a",101L),UUID.randomUUID().toString(),new Create(501L,Model.SQUARE_SHORT,Material.GLOSS,Policy.QUICK,bad)));
        }
        assertThrows(RuntimeException.class,()->service.create(new Owner("tenant-a",101L),UUID.randomUUID().toString(),new Create(501L,Model.SQUARE_SHORT,Material.GLOSS,Policy.HERO,region)));
        verifyNoInteractions(repo,jdbc);
    }

    @Test void differentSelectionsChangeIdempotencyPayload() throws Exception {
        var first=new Create(501L,Model.SQUARE_SHORT,Material.GLOSS,Policy.QUICK,region);
        var second=new Create(501L,Model.SQUARE_SHORT,Material.GLOSS,Policy.QUICK,new SourceRegion(true,List.of(List.of(.2,.1),List.of(.8,.1),List.of(.8,.9),List.of(.2,.9))));
        assertNotEquals(ExperienceService.digest(json.writeValueAsString(first)),ExperienceService.digest(json.writeValueAsString(second)));
    }

    @Test void createPersistsConfirmedRegionAndRepeatedRequestReusesTask() {
        var repo=mock(ExperienceRepository.class);var jdbc=mock(JdbcTemplate.class);
        var props=new ExperienceConfiguration.Properties();props.setEnabled(true);
        var service=new ExperienceService(repo,props,mock(CreationMediaStorage.class),json,jdbc);
        var owner=new Owner("tenant-a",101L);String key=UUID.randomUUID().toString();
        when(repo.granted(owner,501L)).thenReturn(true);
        when(jdbc.queryForList(anyString(),eq("tenant-a"),eq(501L))).thenReturn(List.of(Map.of("object_key","source.png","sha256","source-hash")));
        Task[] stored=new Task[1];
        doAnswer(call->{stored[0]=call.getArgument(0);stored[0].setStatus(Status.QUICK_BUILDING);return null;}).when(repo).insert(any());
        when(repo.get(eq("tenant-a"),anyString())).thenAnswer(call->stored[0]);
        var input=new Create(501L,Model.SQUARE_SHORT,Material.GLOSS,Policy.QUICK,region);
        var first=service.create(owner,key,input);
        assertEquals(region,first.configuration().sourceRegion());
        assertEquals("source.png",stored[0].getSourceKey());assertEquals("source-hash",stored[0].getSourceSha256());
        when(repo.byRequest("tenant-a",key)).thenAnswer(call->stored[0]);
        assertEquals(first.taskId(),service.create(owner,key,input).taskId());
        assertThrows(RuntimeException.class,()->service.create(owner,key,new Create(501L,Model.SQUARE_SHORT,Material.GLOSS,Policy.QUICK)));
        verify(repo,times(1)).insert(any());
    }
}
