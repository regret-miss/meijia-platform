package org.ruoyi.nail.experience;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.*;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import static org.ruoyi.nail.experience.ExperienceTypes.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("dev")
@org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class ExperienceMySqlTest {
    static IsolatedMySqlDatabase db;static JdbcTemplate jdbc;static ExperienceRepository repo;static ExperienceService service;static TransactionTemplate tx;
    static Owner admin=new Owner("tenant-a",null),alice=new Owner("tenant-a",101L),bob=new Owner("tenant-a",102L);
    static Create input=new Create(501L,Model.ALMOND_MEDIUM,Material.RELIEF,Policy.AUTO);
    @BeforeAll static void init(){
        db=IsolatedMySqlDatabase.start();jdbc=new JdbcTemplate(db.dataSource());
        new ResourceDatabasePopulator(new FileSystemResource(Path.of("../../docs/script/sql/nail/V043__experience_3d.sql"))).execute(db.dataSource());
        jdbc.execute("CREATE TABLE sys_tenant (tenant_id VARCHAR(20) PRIMARY KEY)");jdbc.update("INSERT INTO sys_tenant VALUES ('tenant-a'),('tenant-b')");
        jdbc.execute("CREATE TABLE nail_consumer (id BIGINT PRIMARY KEY,status VARCHAR(20),session_epoch BIGINT DEFAULT 0,version INT DEFAULT 0)");
        jdbc.update("INSERT INTO nail_consumer(id,status) VALUES (101,'ACTIVE'),(102,'ACTIVE')");
        jdbc.execute("CREATE TABLE nail_creation_result (id BIGINT PRIMARY KEY,tenant_id VARCHAR(20),object_key VARCHAR(100),sha256 VARCHAR(64),review_status VARCHAR(20),del_flag CHAR(1))");
        jdbc.update("INSERT INTO nail_creation_result VALUES (501,'tenant-a','source.png',?,'ADOPTED','0')",ExperienceService.digest("source"));
        repo=new ExperienceRepository(jdbc);var props=new ExperienceConfiguration.Properties();props.setEnabled(true);props.setMaxActivePerTenant(10);
        var media=mock(CreationMediaStorage.class);when(media.resolvePreviewUrl(anyString())).thenAnswer(a->"https://signed.invalid/"+a.getArgument(0));
        service=new ExperienceService(repo,props,media,new ObjectMapper().registerModule(new JavaTimeModule()),jdbc);
        tx=new TransactionTemplate(new DataSourceTransactionManager(db.dataSource()));repo.grant("tenant-a",501L,101L);
    }
    @AfterAll static void close(){if(db!=null)db.close();}
    @Test void concurrentIdempotencyProducesOneTaskAndRejectsDifferentPayload() throws Exception {
        String key=UUID.randomUUID().toString();var pool=Executors.newFixedThreadPool(2);
        try{var first=pool.submit(()->tx.execute(s->service.create(alice,key,input)));var second=pool.submit(()->tx.execute(s->service.create(alice,key,input)));
            assertEquals(first.get().taskId(),second.get().taskId());assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM nail_experience_3d_task WHERE request_id=?",Integer.class,key));
            assertThrows(RuntimeException.class,()->tx.execute(s->service.create(alice,key,new Create(501L,Model.ROUND_SHORT,Material.GLOSS,Policy.QUICK))));
        }finally{pool.shutdownNow();}
    }
    @Test void tenantAndConsumerCannotReadOrCreateOthersTasks(){
        TaskView t=tx.execute(s->service.create(alice,UUID.randomUUID().toString(),input));
        assertThrows(RuntimeException.class,()->service.get(bob,t.taskId()));assertThrows(RuntimeException.class,()->service.get(new Owner("tenant-b",101L),t.taskId()));
        assertThrows(RuntimeException.class,()->tx.execute(s->service.create(bob,UUID.randomUUID().toString(),input)));
        assertEquals(t.taskId(),service.get(admin,t.taskId()).taskId());
    }
    @Test void staleWorkerCannotOverwriteNewerLease(){
        var view=tx.execute(s->service.create(alice,UUID.randomUUID().toString(),input));Task a=repo.get("tenant-a",view.taskId()),b=repo.get("tenant-a",view.taskId());
        assertTrue(repo.claim(a));assertFalse(repo.claim(b));a.setStatus(Status.QUICK_READY);assertTrue(repo.save(a,0));b.setStatus(Status.FAILED_FINAL);assertFalse(repo.save(b,0));assertEquals(Status.QUICK_READY,repo.get("tenant-a",view.taskId()).getStatus());
    }
    @Test void pendingAssetStaysPrivateAndReviewDoesNotRemoveQuickFallback(){
        TaskView view=tx.execute(s->service.create(alice,UUID.randomUUID().toString(),input));Task t=repo.get("tenant-a",view.taskId());
        String quick=UUID.randomUUID().toString(),hero=UUID.randomUUID().toString();String manifest="{\"standard\":{\"objectKey\":\"standard.glb\"},\"lite\":{\"objectKey\":\"lite.glb\"}}";
        repo.insertAsset(new Asset(quick,"tenant-a",t.getId(),"QUICK_TEXTURED","APPROVED",manifest));repo.insertAsset(new Asset(hero,"tenant-a",t.getId(),"TRIPO_HERO","PENDING",manifest));
        t.setQuickAssetId(quick);t.setEnhancedAssetId(hero);t.setStatus(Status.REVIEW_PENDING);assertTrue(repo.save(t,0));
        assertNull(service.get(alice,t.getId()).enhancedAssetId());assertThrows(RuntimeException.class,()->service.manifest(alice,hero,false));assertThrows(RuntimeException.class,()->service.manifest(alice,hero,true));
        assertNotNull(service.manifest(admin,hero,true));tx.executeWithoutResult(s->service.review(admin,hero,new Review(false,"装饰粘连"),1L));
        assertEquals(quick,service.get(alice,t.getId()).quickAssetId());assertEquals(Status.FALLBACK_READY,service.get(alice,t.getId()).status());
        assertThrows(RuntimeException.class,()->tx.executeWithoutResult(s->service.review(admin,hero,new Review(true,"过期操作"),1L)));
        var retry=tx.execute(s->service.retry(alice,t.getId(),new Retry("顾客主动重试")));assertEquals(Status.ENHANCEMENT_QUEUED,retry.status());assertThrows(RuntimeException.class,()->tx.execute(s->service.retry(alice,t.getId(),new Retry("重复点击"))));
    }
    @Test void eventValidationRejectsNegativeAndExcessiveDurations(){try(var validator=new LocalValidatorFactoryBean()){validator.afterPropertiesSet();assertFalse(validator.validate(new Event(EventType.LOAD_FAILED,Mode.ORBIT,Quality.LITE,-1)).isEmpty());assertFalse(validator.validate(new Event(EventType.LOAD_FAILED,Mode.ORBIT,Quality.LITE,900000)).isEmpty());}}

    @Test void oldSessionCannotCreateAfterMergeAndRejectedWriteLeavesNoTask(){
        String key=UUID.randomUUID().toString();
        jdbc.update("UPDATE nail_consumer SET session_epoch=1 WHERE id=101");
        try {
            assertThrows(org.ruoyi.nail.shared.exception.NailBusinessException.class,()->tx.execute(s->service.create(alice,key,input)));
            assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM nail_experience_3d_task WHERE request_id=?",Integer.class,key));
        } finally {jdbc.update("UPDATE nail_consumer SET session_epoch=0 WHERE id=101");}
    }
}
