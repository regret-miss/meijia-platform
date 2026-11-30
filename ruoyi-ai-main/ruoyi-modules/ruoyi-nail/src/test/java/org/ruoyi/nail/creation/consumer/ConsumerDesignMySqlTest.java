package org.ruoyi.nail.creation.consumer;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.mapper.*;
import org.ruoyi.nail.consumer.security.*;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.domain.enums.CreativeMode;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.mapper.CreationResultMapper;
import org.ruoyi.nail.creation.job.CreationGenerationWorker;
import org.ruoyi.nail.creation.provider.MockImageGenerationProvider;
import org.ruoyi.nail.creation.media.*;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.ruoyi.nail.creation.service.*;
import org.ruoyi.nail.culture.config.*;
import org.ruoyi.nail.culture.domain.LicenseTerms;
import org.ruoyi.nail.culture.mapper.*;
import org.ruoyi.nail.culture.media.CulturePrivateStorage;
import org.ruoyi.nail.culture.service.*;
import org.ruoyi.nail.handprofile.*;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.springframework.context.annotation.*;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.ruoyi.nail.creation.consumer.ConsumerDesignTypes.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.mysql", matches="true")
class ConsumerDesignMySqlTest {
    static IsolatedMySqlDatabase database;
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc;
    static ConsumerDesignSessionService sessions;
    static DesignVersionService versions;
    static TransactionTemplate tx;
    static RecordingDispatcher dispatcher;
    static final ConsumerPrincipal OWNER = new ConsumerPrincipal(10L,"tenant-a","h5");
    static String key() { return UUID.randomUUID().toString(); }

    @BeforeAll static void start() {
        database = IsolatedMySqlDatabase.start();
        jdbc = new JdbcTemplate(database.dataSource());
        var migrations = List.of("V001__nail_p0_schema.sql", "V002__creation_single_monolith.sql", "V008__creation_result_review_adoption.sql",
            "V031__consumer_identity_and_consent.sql", "V032__culture_licensing.sql", "V045__culture_content.sql",
            "V046__hand_profile_versioning.sql", "V047__consumer_design_sessions.sql", "V048__design_versions_and_reviews.sql",
            "V049__design_generation_attempts.sql", "V050__creation_result_audit_department.sql", "V051__design_ai_budget_and_handoff.sql");
        var populator = new ResourceDatabasePopulator();
        migrations.forEach(path -> populator.addScript(new FileSystemResource("../../docs/script/sql/nail/" + path)));
        populator.execute(database.dataSource());
        jdbc.execute("CREATE TABLE sys_tenant(tenant_id VARCHAR(20) PRIMARY KEY,status CHAR(1),del_flag CHAR(1),expire_time DATETIME NULL)");
        context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("fixture", Map.of("nail.consumer.enabled","true")));
        context.register(Config.class);
        context.refresh();
        sessions = context.getBean(ConsumerDesignSessionService.class);
        versions = context.getBean(DesignVersionService.class);
        dispatcher = context.getBean(RecordingDispatcher.class);
        tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    }

    @AfterAll static void stop() {
        if (context != null) context.close();
        if (database != null) database.close();
    }

    @BeforeEach void seed() {
        for (String table : List.of("nail_design_handoff","nail_design_ai_call","nail_design_ai_budget","nail_design_review","nail_design_version","nail_design_attempt","nail_consumer_design_session",
            "nail_creation_result","nail_creation_task","nail_hand_profile_version","nail_hand_calibration","nail_hand_measurement_size",
            "nail_hand_measurement","nail_hand_profile","nail_consumer_mutation","nail_consumer_tenant","nail_consumer",
            "nail_story_card","nail_culture_element_version","nail_culture_asset","nail_culture_element","nail_culture_usage_log",
            "nail_culture_action","nail_culture_license_scope","nail_culture_license","nail_culture_ip","sys_tenant")) jdbc.update("DELETE FROM " + table);
        jdbc.update("INSERT INTO nail_consumer(id,display_name) VALUES(10,'owner'),(11,'other')");
        jdbc.update("INSERT INTO nail_consumer_tenant(consumer_id,tenant_id) VALUES(10,'tenant-a'),(10,'tenant-b'),(11,'tenant-a')");
        jdbc.update("INSERT INTO sys_tenant VALUES('tenant-a','0','0',NULL),('tenant-b','0','0',NULL)");
        jdbc.update("INSERT INTO nail_hand_profile(id,tenant_id,consumer_id,status,confirmed_version_id) VALUES(20,'tenant-a',10,'CONFIRMED',50)");
        jdbc.update("INSERT INTO nail_hand_measurement(id,tenant_id,profile_id,source,recorded_by) VALUES(30,'tenant-a',20,'KIT',10)");
        jdbc.update("INSERT INTO nail_hand_calibration VALUES(40,'tenant-a',20,30,'PASS','reviewed',100)");
        var sizes = Arrays.stream(HandProfileTypes.Finger.values()).map(f -> new HandProfileTypes.Size(f,new BigDecimal("12.30"),new BigDecimal("18.20"))).toList();
        var sizing = new HandProfileTypes.Snapshot("20","30","40","KIT",sizes,List.of("60","61"));
        var support = context.getBean(HandProfileSupport.class);
        jdbc.update("INSERT INTO nail_hand_profile_version(id,tenant_id,profile_id,version_number,measurement_id,calibration_id,snapshot_json,snapshot_hash,confirmed_time) VALUES(50,'tenant-a',20,1,30,40,?,?,CURRENT_TIMESTAMP)",support.encode(sizing),support.hash(sizing));
        dispatcher.calls.set(0); dispatcher.fail = false;
        context.getBean(CreationProperties.class).setEnabled(true);
        context.getBean(CreationProperties.class).setMockMode(CreationProperties.MockMode.SUCCESS);
        context.getBean(ConsumerDesignProperties.class).setMaxAttemptsPerSession(3);
        var budget = new ConsumerDesignProperties.Budget();
        budget.setDailyLimitCent(1000); budget.setDailyMaxCalls(100);
        budget.setModelCostCent(Map.of("mock",Map.of("mock-nail-v1",10)));
        context.getBean(ConsumerDesignProperties.class).setBudgets(Map.of("tenant-a",budget));
        context.getBean(CultureProperties.class).setSites(Map.of("h5",new CultureProperties.PublicationScope("CN-HN",LicenseTerms.Channel.H5)));
    }

    Create input(Long culture) { return new Create(50L,culture,"湘绣花卉与现代甲型",CreativeMode.DESIGN_BOARD,"SHORT_ALMOND","1:1","2K",Finish.PEARL,DesignStyle.MINIMALIST,Palette.JADE); }
    SessionView create() { return sessions.create(OWNER,input(null),key()); }
    long complete(SessionView session) {
        long resultId = session.taskId() + 1;
        jdbc.update("UPDATE nail_creation_task SET status='SUCCEEDED' WHERE id=?", session.taskId());
        jdbc.update("INSERT INTO nail_creation_result(id,tenant_id,task_id,object_key,sha256,mime_type,file_size,width,height) VALUES(?,'tenant-a',?,'private/design/result.png',?,'image/png',100,128,128)",resultId,session.taskId(),"a".repeat(64));
        return resultId;
    }
    Candidate approve(long resultId) {
        versions.review("tenant-a",100L,resultId,ReviewKind.CULTURE,new Review(0,Decision.APPROVE,"文化审核通过"),key());
        return versions.review("tenant-a",101L,resultId,ReviewKind.CRAFT,new Review(1,Decision.APPROVE,"工艺可制作"),key());
    }

    @Test void concurrentCreateDispatchesOneCommittedTaskAndReplaysReceipt() throws Exception {
        String request = key();
        var pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<String>> work = new ArrayList<>();
            for (int i=0;i<8;i++) work.add(() -> sessions.create(OWNER,input(null),request).id());
            Set<String> ids = new HashSet<>();
            for (var future : pool.invokeAll(work)) ids.add(future.get(20,TimeUnit.SECONDS));
            assertEquals(1,ids.size());
            assertEquals(1,dispatcher.calls.get());
            assertEquals(1,count("nail_consumer_design_session"));
            assertEquals(1,count("nail_creation_task"));
            assertEquals(1,count("nail_consumer_mutation"));
            var changed = new Create(50L,null,"另一个设计",CreativeMode.DESIGN_BOARD,"SQUARE","1:1","2K",null,null,null);
            assertThrows(NailBusinessException.class,() -> sessions.create(OWNER,changed,request));
            assertEquals(1,count("nail_creation_task"));
        } finally { pool.shutdownNow(); }
    }

    @Test void rollbackNeverDispatchesAndQueueSurvivesDispatchRejection() {
        tx.executeWithoutResult(status -> { create(); assertEquals(0,dispatcher.calls.get()); status.setRollbackOnly(); });
        assertEquals(0,count("nail_creation_task"));
        assertEquals(0,count("nail_consumer_design_session"));
        assertEquals(0,dispatcher.calls.get());
        dispatcher.fail = true;
        var row = create();
        assertEquals("QUEUED", row.status());
        assertEquals(1,count("nail_creation_task"));
        var recoverable = context.getBean(CreationTaskMapper.class).selectRecoverableTasks(new Date(),10);
        assertEquals(row.taskId(),recoverable.get(0).getId());
    }

    @Test void staleSessionWrongOwnerSiteAndUnconfirmedSizingFailBeforeSubmission() {
        assertThrows(NailBusinessException.class,() -> sessions.create(new ConsumerPrincipal(11L,"tenant-a","h5"),input(null),key()));
        assertThrows(NailBusinessException.class,() -> sessions.create(new ConsumerPrincipal(10L,"tenant-a","missing"),input(null),key()));
        assertThrows(NailBusinessException.class,() -> sessions.create(new ConsumerPrincipal(10L,"tenant-b","h5"),input(null),key()));
        jdbc.update("UPDATE nail_hand_profile_version SET confirmed_time=NULL");
        assertThrows(NailBusinessException.class,() -> create());
        jdbc.update("UPDATE nail_consumer SET session_epoch=1 WHERE id=10");
        assertThrows(NailBusinessException.class,() -> create());
        assertEquals(0,count("nail_creation_task"));
        assertEquals(0,dispatcher.calls.get());
    }

    @Test void dualReviewIsRequiredAndConfirmationSurvivesGenerationStatusProjection() {
        var session = create(); long id = complete(session);
        jdbc.update("UPDATE nail_creation_result SET review_status='ADOPTED' WHERE id=?",id);
        assertFalse(sessions.get(OWNER,Long.valueOf(session.id())).candidates().get(0).confirmable());
        assertThrows(NailBusinessException.class,() -> versions.confirm(OWNER,id,new Command(0),key()));
        String cultureKey = key();
        var review = new Review(0,Decision.APPROVE,"来源核验通过");
        var cultural = versions.review("tenant-a",100L,id,ReviewKind.CULTURE,review,cultureKey);
        assertFalse(cultural.confirmable());
        assertNull(sessions.get(OWNER,Long.valueOf(session.id())).candidates().get(0).previewUrl());
        assertThrows(NailBusinessException.class,() -> versions.confirm(OWNER,id,new Command(1),key()));
        assertEquals(cultural,versions.review("tenant-a",100L,id,ReviewKind.CULTURE,review,cultureKey));
        versions.review("tenant-a",101L,id,ReviewKind.CRAFT,new Review(1,Decision.APPROVE,"可制作"),key());
        String confirmKey = key();
        var confirmed = versions.confirm(OWNER,id,new Command(2),confirmKey);
        assertEquals("CONFIRMED",confirmed.status());
        assertEquals("SUCCEEDED",confirmed.taskStatus());
        assertTrue(confirmed.candidates().get(0).confirmed());
        assertFalse(confirmed.candidates().get(0).confirmable());
        assertEquals(confirmed,versions.confirm(OWNER,id,new Command(2),confirmKey));
        assertEquals(2,count("nail_design_review"));
    }

    @Test void reviewAndResultOwnershipCannotBeForged() {
        var session = create(); long id = complete(session);
        assertThrows(NailBusinessException.class,() -> sessions.get(new ConsumerPrincipal(11L,"tenant-a","h5"),Long.valueOf(session.id())));
        assertTrue(versions.queue("tenant-b",0L).isEmpty());
        assertThrows(NailBusinessException.class,() -> versions.review("tenant-b",100L,id,ReviewKind.CRAFT,new Review(0,Decision.APPROVE,"wrong tenant"),key()));
        approve(id);
        assertThrows(NailBusinessException.class,() -> versions.confirm(new ConsumerPrincipal(11L,"tenant-a","h5"),id,new Command(2),key()));
        assertNull(jdbc.queryForObject("SELECT confirmed_time FROM nail_design_version WHERE id=?",java.sql.Timestamp.class,id));
    }

    @Test void rejectedOrTamperedResultsCannotBeConfirmed() {
        var session = create(); long id = complete(session);
        versions.review("tenant-a",100L,id,ReviewKind.CULTURE,new Review(0,Decision.REJECT,"文化含义不符"),key());
        assertThrows(NailBusinessException.class,() -> versions.review("tenant-a",100L,id,ReviewKind.CULTURE,new Review(1,Decision.APPROVE,"覆盖决定"),key()));
        versions.review("tenant-a",101L,id,ReviewKind.CRAFT,new Review(1,Decision.APPROVE,"工艺通过"),key());
        assertThrows(NailBusinessException.class,() -> versions.confirm(OWNER,id,new Command(2),key()));
        long other = complete(create()); approve(other);
        jdbc.update("UPDATE nail_creation_result SET sha256=? WHERE id=?","b".repeat(64),other);
        assertThrows(NailBusinessException.class,() -> versions.confirm(OWNER,other,new Command(2),key()));
    }

    @Test void staleReviewsAndRequestKeyReuseLeaveAuditUnchanged() {
        long id = complete(create()); String request = key();
        versions.review("tenant-a",100L,id,ReviewKind.CULTURE,new Review(0,Decision.APPROVE,"通过"),request);
        assertThrows(NailBusinessException.class,() -> versions.review("tenant-a",101L,id,ReviewKind.CRAFT,new Review(0,Decision.APPROVE,"旧版本"),key()));
        assertThrows(NailBusinessException.class,() -> versions.review("tenant-a",100L,id,ReviewKind.CRAFT,new Review(1,Decision.APPROVE,"复用请求"),request));
        assertEquals(1,count("nail_design_review"));
    }

    @Test void concurrentReviewAndConfirmationReplayOnlyOneDecision() throws Exception {
        long id = complete(create()); String request = key();
        var input = new Review(0,Decision.APPROVE,"文化通过");
        var pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Integer>> reviews = new ArrayList<>();
            for (int i=0;i<6;i++) reviews.add(() -> versions.review("tenant-a",100L,id,ReviewKind.CULTURE,input,request).version());
            for (var future : pool.invokeAll(reviews)) assertEquals(1,future.get(20,TimeUnit.SECONDS));
            versions.review("tenant-a",101L,id,ReviewKind.CRAFT,new Review(1,Decision.APPROVE,"工艺通过"),key());
            String confirmation = key();
            List<Callable<String>> confirmations = new ArrayList<>();
            for (int i=0;i<6;i++) confirmations.add(() -> versions.confirm(OWNER,id,new Command(2),confirmation).status());
            for (var future : pool.invokeAll(confirmations)) assertEquals("CONFIRMED",future.get(20,TimeUnit.SECONDS));
            assertEquals(2,count("nail_design_review"));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM nail_consumer_mutation WHERE operation='DESIGN_VERSION_CONFIRM'",Integer.class));
        } finally { pool.shutdownNow(); }
    }

    @Test void approvedCultureUsesSiteScopeIncludesConstraintsAndRevocationBlocksConfirmation() throws Exception {
        long culture = publishedCulture(true); var session = sessions.create(OWNER,input(culture),key());
        String prompt = jdbc.queryForObject("SELECT prompt_compiled FROM nail_creation_task WHERE id=?",String.class,session.taskId());
        assertTrue(prompt.contains("不适用于浮雕"));
        assertTrue(prompt.contains("测试文化故事"));
        assertFalse(prompt.contains("photoIds"));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM nail_culture_usage_log WHERE subject_type='DESIGN' AND usage_purpose='AI_ADAPT'",Integer.class));
        long id = complete(session); approve(id);
        jdbc.update("UPDATE nail_culture_license SET status='REVOKED'");
        assertThrows(NailBusinessException.class,() -> versions.confirm(OWNER,id,new Command(2),key()));
        assertEquals("QUEUED",jdbc.queryForObject("SELECT status FROM nail_consumer_design_session WHERE id=?",String.class,Long.valueOf(session.id())));
    }

    @Test void saleLicenseDoesNotImplyAiAdaptationAndWrongChannelIsDenied() throws Exception {
        long noAi = publishedCulture(false);
        assertThrows(NailBusinessException.class,() -> sessions.create(OWNER,input(noAi),key()));
        long culture = publishedCulture(true);
        context.getBean(CultureProperties.class).setSites(Map.of("h5",new CultureProperties.PublicationScope("CN-HN",LicenseTerms.Channel.WECHAT_MINI)));
        assertThrows(NailBusinessException.class,() -> sessions.create(OWNER,input(culture),key()));
        assertEquals(0,dispatcher.calls.get());
    }

    private SessionView revise(SessionView session, Create input, String request) {
        return context.getBean(DesignRevisionService.class).revise(OWNER,Long.valueOf(session.id()),
            new Revision(session.version(),input,"调整设计细节"),request);
    }

    @Test void revisionsKeepSnapshotsAndReviewsButSupersedeOldConfirmation() {
        var first = create(); long oldResult = complete(first); approve(oldResult);
        String original = jdbc.queryForObject("SELECT result_snapshot FROM nail_design_version WHERE id=?",String.class,oldResult);
        var changed = new Create(50L,null,"改用靛蓝与银色",CreativeMode.DESIGN_BOARD,"SQUARE","1:1","2K",Finish.CHROME,DesignStyle.MINIMALIST,Palette.INDIGO);
        var second = revise(first,changed,key());
        assertEquals(first.id(),second.id());
        assertNotEquals(first.taskId(),second.taskId());
        assertEquals(2,second.history().size());
        assertEquals(changed.prompt(),second.prompt());
        assertEquals(first.prompt(),second.history().get(0).prompt());
        assertFalse(second.history().get(0).current());
        assertFalse(second.history().get(0).candidates().get(0).confirmable());
        assertEquals("SUPERSEDED",second.history().get(0).candidates().get(0).availability());
        assertThrows(NailBusinessException.class,() -> versions.confirm(OWNER,oldResult,new Command(2),key()));
        assertThrows(NailBusinessException.class,() -> versions.review("tenant-a",100L,oldResult,ReviewKind.CULTURE,new Review(2,Decision.APPROVE,"旧轮次"),key()));
        assertEquals(original,jdbc.queryForObject("SELECT result_snapshot FROM nail_design_version WHERE id=?",String.class,oldResult));
        long fresh = complete(second);
        assertFalse(sessions.get(OWNER,Long.valueOf(first.id())).candidates().get(0).confirmable());
        approve(fresh);
        assertEquals("CONFIRMED",versions.confirm(OWNER,fresh,new Command(2),key()).status());
        assertEquals(4,count("nail_design_review"));
        assertEquals(2,count("nail_design_attempt"));
    }

    @Test void concurrentRevisionRequestsCreateOnlyOneNewRound() throws Exception {
        var first = create(); complete(first); String request = key();
        var pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Long>> commands = new ArrayList<>();
            for (int i=0;i<8;i++) commands.add(() -> revise(first,input(null),request).taskId());
            Set<Long> taskIds = new HashSet<>();
            for (var future : pool.invokeAll(commands)) taskIds.add(future.get(20,TimeUnit.SECONDS));
            assertEquals(1,taskIds.size());
            assertEquals(2,count("nail_design_attempt"));
            assertEquals(2,count("nail_creation_task"));
            assertEquals(2,dispatcher.calls.get());
            assertThrows(NailBusinessException.class,() -> context.getBean(DesignRevisionService.class).revise(OWNER,
                Long.valueOf(first.id()),new Revision(first.version(),input(null),"同一请求更改原因"),request));
            assertEquals(2,count("nail_design_attempt"));
        } finally { pool.shutdownNow(); }
    }

    @Test void busyStaleForeignAndConfirmedSessionsCannotBeRevised() {
        var first = create();
        assertThrows(NailBusinessException.class,() -> revise(first,input(null),key()));
        jdbc.update("UPDATE nail_creation_task SET status='RUNNING' WHERE id=?",first.taskId());
        assertThrows(NailBusinessException.class,() -> revise(first,input(null),key()));
        long result = complete(first);
        var revisions = context.getBean(DesignRevisionService.class);
        assertThrows(NailBusinessException.class,() -> revisions.revise(new ConsumerPrincipal(11L,"tenant-a","h5"),
            Long.valueOf(first.id()),new Revision(first.version(),input(null),"别人的设计"),key()));
        assertThrows(NailBusinessException.class,() -> revisions.revise(OWNER,Long.valueOf(first.id()),new Revision(0,input(null),"旧版本"),key()));
        approve(result); var confirmed = versions.confirm(OWNER,result,new Command(2),key());
        assertThrows(NailBusinessException.class,() -> revise(confirmed,input(null),key()));
        assertEquals(1,count("nail_design_attempt"));
    }

    @Test void attemptLimitDoesNotConsumeAnotherRoundAndReplayStillWorks() {
        var first = create(); complete(first);
        var second = revise(first,input(null),key()); complete(second);
        String request = key(); var third = revise(second,input(null),request); complete(third);
        assertEquals(0,third.attemptsRemaining());
        var error = assertThrows(NailBusinessException.class,() -> revise(third,input(null),key()));
        assertEquals(org.ruoyi.nail.shared.exception.NailErrorCode.DESIGN_REVISION_LIMIT,error.getErrorCode());
        assertEquals(third.taskId(),revise(second,input(null),request).taskId());
        assertEquals(3,count("nail_creation_task"));
        assertEquals(3,count("nail_design_attempt"));
        assertEquals(3,dispatcher.calls.get());
    }

    @Test void failedRoundCanBeRevisedAndHistoricalTaskLookupIsOwnerScoped() throws Exception {
        String request = key(); var first = sessions.create(OWNER,input(null),request);
        jdbc.update("UPDATE nail_creation_task SET status='FAILED',error_message='api_key=provider-secret https://private.invalid/image' WHERE id=?",first.taskId());
        var second = revise(first,input(null),key());
        var historical = sessions.task(OWNER,first.taskId());
        assertEquals("FAILED",historical.status());
        assertFalse(historical.current());
        String json = context.getBean(ObjectMapper.class).writeValueAsString(historical);
        assertFalse(json.contains("provider-secret"));
        assertFalse(json.contains("private.invalid"));
        assertThrows(NailBusinessException.class,() -> sessions.task(new ConsumerPrincipal(11L,"tenant-a","h5"),first.taskId()));
        assertThrows(NailBusinessException.class,() -> sessions.task(new ConsumerPrincipal(10L,"tenant-b","h5"),second.taskId()));
        // The task alias returns the original task on creation replay even if the session now has another round.
        var controller = new ConsumerCreationController(sessions);
        assertEquals(first.taskId().toString(),controller.create(OWNER,request,input(null)).getData().taskId());
        assertEquals(2,count("nail_creation_task"));
    }

    @Test void revisionRollbackPreservesCurrentRoundAndNoDispatchEscapes() {
        var first = create(); complete(first);
        tx.executeWithoutResult(status -> { revise(first,input(null),key()); assertEquals(1,dispatcher.calls.get()); status.setRollbackOnly(); });
        assertEquals(first.taskId(),sessions.get(OWNER,Long.valueOf(first.id())).taskId());
        assertEquals(1,count("nail_creation_task"));
        assertEquals(1,count("nail_design_attempt"));
        assertEquals(1,dispatcher.calls.get());
    }

    @Test void revisionRevalidatesCultureAndRevokedHistoryDoesNotHideNewRound() throws Exception {
        long culture = publishedCulture(true);
        var first = sessions.create(OWNER,input(culture),key()); long old = complete(first); approve(old);
        jdbc.update("UPDATE nail_culture_license SET status='REVOKED'");
        assertThrows(NailBusinessException.class,() -> revise(first,input(culture),key()));
        var second = revise(first,input(null),key());
        var oldCandidate = second.history().get(0).candidates().get(0);
        assertEquals("LICENSE_UNAVAILABLE",oldCandidate.availability());
        assertNull(oldCandidate.previewUrl());
        assertFalse(oldCandidate.confirmable());
        assertNull(second.cultureElementVersionId());
        assertEquals("QUEUED",second.status());
        assertEquals(2,count("nail_design_attempt"));
    }

    @Test void everyCultureRevisionRecordsItsOwnUseAndTamperedPreviewIsBlocked() throws Exception {
        long culture = publishedCulture(true); var first = sessions.create(OWNER,input(culture),key()); complete(first);
        var second = revise(first,input(culture),key());
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM nail_culture_usage_log WHERE subject_type='DESIGN' AND usage_purpose='AI_ADAPT'",Integer.class));
        long id = complete(second); approve(id);
        jdbc.update("UPDATE nail_creation_result SET object_key='private/replaced.png' WHERE id=?",id);
        var candidate = sessions.get(OWNER,Long.valueOf(second.id())).candidates().get(0);
        assertNull(candidate.previewUrl());
        assertFalse(candidate.confirmable());
        assertEquals("RESULT_UNAVAILABLE",candidate.availability());
        assertThrows(NailBusinessException.class,() -> versions.confirm(OWNER,id,new Command(2),key()));
    }

    @Test void mockProviderWorkerPersistsRealResultsThroughRevisionAndConfirmation() {
        var properties = context.getBean(CreationProperties.class);
        var worker = new CreationGenerationWorker(context.getBean(CreationTaskMapper.class),context.getBean(CreationResultMapper.class),
            List.of(new MockImageGenerationProvider(properties)),context.getBean(Media.class),properties,new CreationImagePostProcessor(),
            List.of(context.getBean(DesignBudgetPolicy.class)));
        var first = create();
        worker.dispatch("tenant-a",first.taskId());
        var generated = sessions.get(OWNER,Long.valueOf(first.id()));
        assertEquals("SUCCEEDED",generated.taskStatus(),() -> jdbc.queryForObject("SELECT error_message FROM nail_creation_task WHERE id=?",String.class,first.taskId()));
        long result = Long.parseLong(generated.candidates().get(0).id());
        approve(result);
        String oldHash = jdbc.queryForObject("SELECT sha256 FROM nail_creation_result WHERE id=?",String.class,result);
        var second = revise(generated,input(null),key());
        properties.setMockMode(CreationProperties.MockMode.FAILURE);
        worker.dispatch("tenant-a",second.taskId());
        var failed = sessions.get(OWNER,Long.valueOf(first.id()));
        assertEquals("FAILED",failed.taskStatus());
        var third = revise(failed,input(null),key());
        properties.setMockMode(CreationProperties.MockMode.SUCCESS);
        worker.dispatch("tenant-a",third.taskId());
        var finalRound = sessions.get(OWNER,Long.valueOf(first.id()));
        long finalResult = Long.parseLong(finalRound.candidates().get(0).id());
        approve(finalResult);
        assertEquals("CONFIRMED",versions.confirm(OWNER,finalResult,new Command(2),key()).status());
        assertEquals(oldHash,jdbc.queryForObject("SELECT sha256 FROM nail_creation_result WHERE id=?",String.class,result));
        assertEquals(2,count("nail_creation_result"));
        worker.dispatch("tenant-a",third.taskId());
        assertEquals(2,count("nail_creation_result"));
    }

    long publishedCulture(boolean allowAi) throws Exception {
        var licensing = context.getBean(CultureLicenseService.class);
        var assets = context.getBean(CultureAssetService.class);
        var content = context.getBean(CultureContentService.class);
        long ip = Long.parseLong(licensing.registerIp("tenant-a",1L,new CultureLicenseService.IpRegistration("湘绣","测试权利人","测试授权"),key()));
        var output = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(128,128,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",output);
        var image = assets.upload("tenant-a",1L,ip,CultureContentTypes.AssetKind.IMAGE,output.toByteArray(),"image/png",key());
        var evidence = assets.upload("tenant-a",1L,ip,CultureContentTypes.AssetKind.LICENSE_FILE,"%PDF-1.7\nfixture\n%%EOF".getBytes(),"application/pdf",key());
        for (var asset : List.of(image,evidence)) assets.review("tenant-a",2L,Long.valueOf(asset.id()),new CultureContentTypes.AssetReview(CultureContentTypes.Decision.APPROVE,"核验通过"),key());
        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        var license = licensing.registerLicense("tenant-a",1L,ip,new LicenseTerms("contract",evidence.sha256(),now.minusSeconds(3600),now.plusSeconds(3600),true,allowAi,false,false,"权利人",0,Set.of("CN"),Set.of(LicenseTerms.Channel.H5)),key());
        var element = content.create("tenant-a",1L,new CultureContentTypes.ElementInput(ip,key()),key());
        var draft = content.revise("tenant-a",1L,Long.valueOf(element.id()),new CultureContentTypes.RevisionInput("花卉","已审核纹样","不适用于浮雕",Long.valueOf(license.id()),Long.valueOf(image.id()),Long.valueOf(evidence.id()),"CN-HN",LicenseTerms.Channel.H5,new CultureContentTypes.Story("湘绣","测试文化故事","测试出处","测试权利人")),key());
        long id = Long.parseLong(draft.id());
        var pending = content.submit("tenant-a",1L,id,new CultureContentTypes.VersionCommand(0,"提交"),key());
        content.review("tenant-a",2L,id,new CultureContentTypes.Review(pending.version(),CultureContentTypes.Decision.APPROVE,"发布"),key());
        return id;
    }

    int count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM " + table,Integer.class); }

    static class RecordingDispatcher implements CreationTaskDispatcher {
        final AtomicInteger calls = new AtomicInteger(); boolean fail;
        public void dispatch(String tenant, Long id) {
            // A distinct connection proves the task committed before dispatch, not merely that it was inserted.
            try (var connection = database.dataSource().getConnection(); var statement = connection.prepareStatement("SELECT COUNT(*) FROM nail_creation_task WHERE tenant_id=? AND id=?")) {
                statement.setString(1,tenant); statement.setLong(2,id);
                try (var rs = statement.executeQuery()) { rs.next(); assertEquals(1,rs.getInt(1)); }
            } catch (java.sql.SQLException e) { throw new IllegalStateException(e); }
            calls.incrementAndGet();
            if (fail) throw new IllegalStateException("queue unavailable");
        }
    }
    static class Media implements CreationMediaStorage, CulturePrivateStorage {
        final Map<String,byte[]> objects = new ConcurrentHashMap<>();
        public StoredCreationMedia storeResult(String tenant,Long task,Long result,GeneratedImage image) {
            String key = "private/" + tenant + "/" + task + "/" + result + ".png";
            put(key,image.bytes(),image.mimeType());
            return new StoredCreationMedia(key,"");
        }
        public String resolvePreviewUrl(String key) { return "/test-preview"; }
        public byte[] readResult(String key,long max) { return objects.get(key); }
        public void put(String key,byte[] data,String mime) { objects.put(key,data.clone()); }
        public byte[] read(String key,int max) { return objects.get(key).clone(); }
        public void delete(String key) { objects.remove(key); }
    }

    @Configuration(proxyBeanMethods=false)
    @EnableTransactionManagement(proxyTargetClass=true)
    @Import({ConsumerDesignConfiguration.class,CultureConfiguration.class})
    static class Config {
        @Bean org.ruoyi.common.core.utils.SpringUtils springUtils() { return new org.ruoyi.common.core.utils.SpringUtils(); }
        @Bean DataSource ds() { return database.dataSource(); }
        @Bean PlatformTransactionManager transactionManager(DataSource ds) { return new DataSourceTransactionManager(ds); }
        @Bean ObjectMapper json() { return new ObjectMapper().findAndRegisterModules(); }
        @Bean(destroyMethod="close") ValidatorFactory validation() { return Validation.buildDefaultValidatorFactory(); }
        @Bean Validator validator(ValidatorFactory factory) { return factory.getValidator(); }
        @Bean SqlSessionFactory factory(DataSource ds) throws Exception {
            var configuration = new MybatisConfiguration(); configuration.setMapUnderscoreToCamelCase(true);
            for (var type : List.of(ConsumerIdentityMapper.class,ConsumerMutationMapper.class,HandProfileMapper.class,CreationTaskMapper.class,CreationResultMapper.class,CultureMapper.class,CultureContentMapper.class)) configuration.addMapper(type);
            var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(ds); factory.setConfiguration(configuration); return factory.getObject();
        }
        @Bean ConsumerIdentityMapper identities(SqlSessionFactory f) { return new SqlSessionTemplate(f).getMapper(ConsumerIdentityMapper.class); }
        @Bean ConsumerMutationMapper mutationMapper(SqlSessionFactory f) { return new SqlSessionTemplate(f).getMapper(ConsumerMutationMapper.class); }
        @Bean HandProfileMapper hands(SqlSessionFactory f) { return new SqlSessionTemplate(f).getMapper(HandProfileMapper.class); }
        @Bean CreationTaskMapper tasks(SqlSessionFactory f) { return new SqlSessionTemplate(f).getMapper(CreationTaskMapper.class); }
        @Bean CreationResultMapper results(SqlSessionFactory f) { return new SqlSessionTemplate(f).getMapper(CreationResultMapper.class); }
        @Bean CultureMapper cultures(SqlSessionFactory f) { return new SqlSessionTemplate(f).getMapper(CultureMapper.class); }
        @Bean CultureContentMapper contents(SqlSessionFactory f) { return new SqlSessionTemplate(f).getMapper(CultureContentMapper.class); }
        @Bean ConsumerMutationService mutations(ConsumerIdentityMapper identities,ConsumerMutationMapper mapper) { return new ConsumerMutationService(identities,mapper); }
        @Bean HandProfileSupport handSupport(ConsumerIdentityMapper identities,Validator validator,ObjectMapper json) { return new HandProfileSupport(identities,validator,json,Clock.systemUTC()); }
        @Bean ConsumerSiteResolver sites(ConsumerIdentityMapper identities) {
            var properties = new ConsumerProperties(); var site = new ConsumerProperties.Site(); site.setTenantId("tenant-a"); properties.setSites(Map.of("h5",site)); return new ConsumerSiteResolver(properties,identities);
        }
        @Bean CreationProperties creationProperties() { var properties = new CreationProperties(); properties.setEnabled(true); return properties; }
        @Bean CreationPromptCompiler prompts(CreationProperties properties) { return new CreationPromptCompiler(properties); }
        @Bean RecordingDispatcher dispatcher() { return new RecordingDispatcher(); }
        @Bean Media media() { return new Media(); }
        @Bean StyleImageValidator images() { return new StyleImageValidator(); }
    }
}
