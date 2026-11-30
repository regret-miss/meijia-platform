package org.ruoyi.nail.culture.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import net.sf.jsqlparser.expression.StringValue;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.ruoyi.nail.culture.domain.LicenseTerms;
import org.ruoyi.nail.culture.mapper.CultureMapper;
import org.ruoyi.nail.culture.mapper.CultureContentMapper;
import org.ruoyi.nail.culture.media.CulturePrivateStorage;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import static org.ruoyi.nail.culture.service.CultureContentTypes.*;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.springframework.context.annotation.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import javax.sql.DataSource;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.mysql", matches="true")
class CultureContentMySqlTest {
    private static IsolatedMySqlDatabase database;
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;
    private static CultureLicenseService service;
    private static TransactionTemplate transaction;
    private static CultureContentService content;
    private static CultureAssetService assets;
    private static MemoryStorage storage;
    private static final Instant NOW = Instant.parse("2026-09-10T00:00:00Z");

    @BeforeAll static void start() {
        database = IsolatedMySqlDatabase.start();
        try {
            context = new AnnotationConfigApplicationContext(Config.class);
            jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            new ResourceDatabasePopulator(new FileSystemResource("../../docs/script/sql/nail/V032__culture_licensing.sql"), new FileSystemResource("../../docs/script/sql/nail/V045__culture_content.sql"))
                .execute(context.getBean(DataSource.class));
            service = context.getBean(CultureLicenseService.class);
            content = context.getBean(CultureContentService.class);
            assets = context.getBean(CultureAssetService.class);
            storage = context.getBean(MemoryStorage.class);
            transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        } catch (RuntimeException failure) { database.close(); throw failure; }
    }
    @AfterAll static void stop() { if (context != null) context.close(); if (database != null) database.close(); }
    @BeforeEach void clean() {
        for (String table : List.of("nail_story_card", "nail_culture_element_version", "nail_culture_asset", "nail_culture_element", "nail_culture_usage_log", "nail_culture_action", "nail_culture_license_scope", "nail_culture_license", "nail_culture_ip"))
            jdbc.update("DELETE FROM " + table);
        storage.objects.clear(); storage.failDisplay = false;
    }

    private static String request() { return UUID.randomUUID().toString(); }
    private Long ip() { return Long.valueOf(service.registerIp("tenant-a", 1L,
        new CultureLicenseService.IpRegistration("湘绣样例", "测试权利人", "测试数据，不代表商用授权"), request())); }
    private byte[] image() throws Exception {
        var output = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(128,128,java.awt.image.BufferedImage.TYPE_INT_RGB), "png", output);
        return output.toByteArray();
    }
    private record Fixture(Long ip, Long element, Long license, Long image, Long evidence, RevisionView draft) { }
    private Fixture fixture(boolean sale, boolean approveAssets) throws Exception {
        Long ip = ip();
        var image = assets.upload("tenant-a", 1L, ip, AssetKind.IMAGE, image(), "image/png", request());
        var evidence = assets.upload("tenant-a", 1L, ip, AssetKind.LICENSE_FILE, "%PDF-1.7\nfixture\n%%EOF".getBytes(java.nio.charset.StandardCharsets.UTF_8), "application/pdf", request());
        if (approveAssets) {
            assets.review("tenant-a", 2L, Long.valueOf(image.id()), new AssetReview(Decision.APPROVE, "图片来源与表现内容核验通过"), request());
            assets.review("tenant-a", 2L, Long.valueOf(evidence.id()), new AssetReview(Decision.APPROVE, "授权原件核验通过"), request());
        }
        var license = service.registerLicense("tenant-a", 1L, ip,
            new LicenseTerms("fixture-contract", evidence.sha256(), NOW.minusSeconds(3600), NOW.plusSeconds(3600),
                sale, true, false, false, "测试权利人", 500, Set.of("CN"), Set.of(LicenseTerms.Channel.H5)), request());
        var element = content.create("tenant-a", 1L, new ElementInput(ip, "sample-" + request()), request());
        var input = new RevisionInput("湘绣花纹", "来自测试文献的纹样", "不适用于浮雕", Long.valueOf(license.id()),
            Long.valueOf(image.id()), Long.valueOf(evidence.id()), "CN-HN", LicenseTerms.Channel.H5,
            new Story("湘绣故事", "这是用于验证的文化故事。", "测试文献第一章", "测试权利人"));
        var draft = content.revise("tenant-a", 1L, Long.valueOf(element.id()), input, request());
        return new Fixture(ip, Long.valueOf(element.id()), Long.valueOf(license.id()), Long.valueOf(image.id()), Long.valueOf(evidence.id()), draft);
    }
    private RevisionView submit(Fixture fixture) {
        return content.submit("tenant-a", 1L, Long.valueOf(fixture.draft().id()), new VersionCommand(0,"提交审核"), request());
    }
    private RevisionView publish(Fixture fixture) {
        var submitted = submit(fixture);
        return content.review("tenant-a", 2L, Long.valueOf(submitted.id()), new Review(submitted.version(), Decision.APPROVE,"核验通过"), request());
    }

    @Test void publicationRecordsEvidenceAndOnlyExposesDerivative() throws Exception {
        var f = fixture(true, true);
        assertTrue(content.catalog("tenant-a", "CN-HN", LicenseTerms.Channel.H5, 0L).items().isEmpty());
        var published = publish(f);
        assertEquals(State.PUBLISHED, published.state());
        assertEquals(2, published.version());
        var publicCard = content.catalog("tenant-a", "CN-HN", LicenseTerms.Channel.H5, 0L).items().get(0);
        assertEquals(f.draft().content().story(), publicCard.story());
        var image = content.displayImage("tenant-a", Long.valueOf(published.id()), "CN-HN", LicenseTerms.Channel.H5);
        assertEquals(0xff, image[0] & 255); assertEquals(0xd8, image[1] & 255);
        var evidence = service.usages("tenant-a", LicenseTerms.Subject.ELEMENT, Long.valueOf(published.id()));
        assertEquals(1, evidence.size()); assertEquals("SELL", evidence.get(0).purpose());
        String json = new ObjectMapper().writeValueAsString(publicCard);
        assertFalse(json.contains("original")); assertFalse(json.contains("contract")); assertFalse(json.contains("licenseId"));
    }

    @Test void displayOnlyAndUnreviewedAssetsCannotBePublished() throws Exception {
        for (var f : List.of(fixture(false, true), fixture(true, false))) {
            var submitted = submit(f);
            assertThrows(NailBusinessException.class, () -> content.review("tenant-a", 2L, Long.valueOf(submitted.id()),
                new Review(1, Decision.APPROVE, "尝试发布"), request()));
            assertEquals(State.REVIEW, content.get("tenant-a", Long.valueOf(submitted.id())).state());
            assertTrue(service.usages("tenant-a", LicenseTerms.Subject.ELEMENT, Long.valueOf(submitted.id())).isEmpty());
        }
    }

    @Test void revokedOrExpiredLicenseStopsCatalogDetailAndImageWithoutChangingHistory() throws Exception {
        var f = fixture(true, true); var published = publish(f); Long id = Long.valueOf(published.id());
        service.revoke("tenant-a", 2L, f.license(), CultureLicenseService.RevocationReason.RIGHTS_HOLDER_REQUEST, request());
        assertTrue(content.catalog("tenant-a", "CN-HN", LicenseTerms.Channel.H5, 0L).items().isEmpty());
        assertThrows(NailBusinessException.class, () -> content.publicCard("tenant-a", id, "CN-HN", LicenseTerms.Channel.H5));
        assertThrows(NailBusinessException.class, () -> content.displayImage("tenant-a", id, "CN-HN", LicenseTerms.Channel.H5));
        assertEquals(published.contentHash(), content.get("tenant-a", id).contentHash());
        assertEquals(1, service.usages("tenant-a", LicenseTerms.Subject.ELEMENT, id).size());
        var expired = fixture(true, true); var old = publish(expired);
        jdbc.update("UPDATE nail_culture_license SET valid_from=?,valid_until=? WHERE id=?", LocalDateTime.ofInstant(NOW.minusSeconds(7200),ZoneOffset.UTC),
            LocalDateTime.ofInstant(NOW,ZoneOffset.UTC), expired.license());
        assertTrue(content.catalog("tenant-a", "CN-HN", LicenseTerms.Channel.H5, 0L).items().isEmpty());
        assertThrows(NailBusinessException.class, () -> content.publicCard("tenant-a", Long.valueOf(old.id()), "CN-HN", LicenseTerms.Channel.H5));
    }

    @Test void concurrentPublishingReplaysOnceAndRejectsStaleCommand() throws Exception {
        var f = fixture(true, true); var submitted = submit(f); Long id = Long.valueOf(submitted.id()); String key = request();
        var input = new Review(1,Decision.APPROVE,"并发发布"); var executor = Executors.newFixedThreadPool(4);
        try {
            var tasks = IntStream.range(0,8).<Callable<RevisionView>>mapToObj(i -> () -> content.review("tenant-a", 2L,id,input,key)).toList();
            for (var result : executor.invokeAll(tasks)) assertEquals(State.PUBLISHED,result.get(15,TimeUnit.SECONDS).state());
        } finally { executor.shutdownNow(); }
        assertEquals(1, service.usages("tenant-a", LicenseTerms.Subject.ELEMENT,id).size());
        assertThrows(NailBusinessException.class, () -> content.review("tenant-a",2L,id,new Review(1,Decision.REJECT,"不同内容"),key));
        assertThrows(NailBusinessException.class, () -> content.retire("tenant-a",2L,id,new VersionCommand(1,"旧版本"),request()));
    }

    @Test void replacementRetiresPreviousRevisionAndPreservesItsStory() throws Exception {
        var f = fixture(true,true); var first = publish(f);
        var next = content.revise("tenant-a",1L,f.element(),f.draft().content(),request());
        content.submit("tenant-a",1L,Long.valueOf(next.id()),new VersionCommand(0,"送审"),request());
        content.review("tenant-a",2L,Long.valueOf(next.id()),new Review(1,Decision.APPROVE,"批准"),request());
        assertEquals(State.RETIRED,content.get("tenant-a",Long.valueOf(first.id())).state());
        assertEquals(first.content(),content.get("tenant-a",Long.valueOf(first.id())).content());
        assertEquals(List.of(next.id()),content.catalog("tenant-a","CN-HN",LicenseTerms.Channel.H5,0L).items().stream().map(PublicCard::id).toList());
        assertEquals(1,content.versions("tenant-a",f.element(),2).size());
    }

    @Test void outerRollbackRestoresPublicationAndRemovesUsageAndCommand() throws Exception {
        var f=fixture(true,true); var submitted=submit(f); String key=request();
        transaction.executeWithoutResult(status -> {
            content.review("tenant-a",2L,Long.valueOf(submitted.id()),new Review(1,Decision.APPROVE,"批准"),key);
            status.setRollbackOnly();
        });
        assertEquals(State.REVIEW,content.get("tenant-a",Long.valueOf(submitted.id())).state());
        assertTrue(service.usages("tenant-a",LicenseTerms.Subject.ELEMENT,Long.valueOf(submitted.id())).isEmpty());
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM nail_culture_action WHERE request_id=?",Integer.class,key));
    }

    @Test void ownershipAndIndependentReviewAreEnforced() throws Exception {
        var f=fixture(true,false); Long id=Long.valueOf(f.draft().id());
        assertThrows(NailBusinessException.class, () -> assets.review("tenant-a",1L,f.image(),new AssetReview(Decision.APPROVE,"自己审核"),request()));
        submit(f);
        assertThrows(NailBusinessException.class, () -> content.review("tenant-a",1L,id,new Review(1,Decision.APPROVE,"自己审核"),request()));
        assertThrows(NailBusinessException.class, () -> content.get("tenant-b",id));
        assertThrows(NailBusinessException.class, () -> assets.downloadOriginal("tenant-b",2L,f.evidence(),request()));
        assertTrue(assets.list("tenant-b",f.ip(),0L).isEmpty());
        assertThrows(NailBusinessException.class, () -> content.publicCard("tenant-a",id,"CN-HN",LicenseTerms.Channel.STORE));
    }

    @Test void uploadRollbackCleansStoredBytesAndRejectsForgedImages() throws Exception {
        Long ip=ip(); byte[] bytes=image();
        transaction.executeWithoutResult(status -> { assets.upload("tenant-a",1L,ip,AssetKind.IMAGE,bytes,"image/png",request()); status.setRollbackOnly(); });
        assertTrue(storage.objects.isEmpty()); assertTrue(assets.list("tenant-a",ip,0L).isEmpty());
        storage.failDisplay=true;
        assertThrows(IllegalStateException.class, () -> assets.upload("tenant-a",1L,ip,AssetKind.IMAGE,bytes,"image/png",request()));
        assertTrue(storage.objects.isEmpty());
        assertThrows(NailBusinessException.class, () -> assets.upload("tenant-a",1L,ip,AssetKind.IMAGE,"fake".getBytes(),"image/png",request()));
    }

    /** 分流按内容判定：客户端不发类型或发 octet-stream 时，授权原件 PDF 仍须走归档分支。 */
    @Test void assetRoutingFollowsContentNotDeclaredMime() throws Exception {
        Long ip=ip();
        byte[] pdf="%PDF-1.7\nfixture\n%%EOF".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var archived=assets.upload("tenant-a",1L,ip,AssetKind.LICENSE_FILE,pdf,"application/octet-stream",request());
        assertEquals("application/pdf",archived.mimeType());
        assertEquals(1,storage.objects.size(),"PDF 归档不应生成图片派生件");
        assertArrayEquals(pdf,assets.downloadOriginal("tenant-a",2L,Long.valueOf(archived.id()),request()).bytes());
        // 声明为图片却送来 PDF 内容必须被拒，否则图片类型会被用于归档非图片内容。
        assertThrows(NailBusinessException.class,
            () -> assets.upload("tenant-a",1L,ip,AssetKind.IMAGE,pdf,"application/pdf",request()));
    }

    @Test void uploadReplayAndOriginalDownloadAreAuditedWithoutObjectKeyProjection() throws Exception {
        Long ip=ip(); byte[] bytes=image(); String key=request();
        var first=assets.upload("tenant-a",1L,ip,AssetKind.IMAGE,bytes,"image/png",key);
        assertEquals(first,assets.upload("tenant-a",1L,ip,AssetKind.IMAGE,bytes,"image/png",key));
        assertEquals(2,storage.objects.size());
        assertArrayEquals(bytes,assets.downloadOriginal("tenant-a",2L,Long.valueOf(first.id()),request()).bytes());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM nail_culture_action WHERE operation='READ_ORIGINAL'",Integer.class));
        assertFalse(new ObjectMapper().writeValueAsString(first).contains("tenant/"));
    }

    static class MemoryStorage implements CulturePrivateStorage {
        final Map<String, byte[]> objects = new ConcurrentHashMap<>();
        boolean failDisplay;
        public void put(String key, byte[] bytes, String type) {
            if (failDisplay && key.endsWith("display.jpg")) throw new IllegalStateException("storage unavailable");
            objects.put(key, bytes.clone());
        }
        public byte[] read(String key, int limit) { return objects.get(key).clone(); }
        public void delete(String key) { objects.remove(key); }
    }

    @Configuration(proxyBeanMethods=false) @EnableTransactionManagement
    static class Config {
        @Bean DataSource dataSource() { return database.dataSource(); }
        @Bean PlatformTransactionManager transactionManager(DataSource ds) { return new DataSourceTransactionManager(ds); }
        @Bean SqlSessionFactory factory(DataSource ds) throws Exception {
            var configuration = new MybatisConfiguration(); configuration.setMapUnderscoreToCamelCase(true);
            configuration.addMapper(CultureMapper.class); configuration.addMapper(CultureContentMapper.class);
            var interceptor = new MybatisPlusInterceptor();
            interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
                @Override public net.sf.jsqlparser.expression.Expression getTenantId() { return new StringValue("unrelated-admin-tenant"); }
            }));
            var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(ds); factory.setConfiguration(configuration);
            factory.setPlugins(interceptor); return factory.getObject();
        }
        @Bean CultureMapper mapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(CultureMapper.class); }
        @Bean(destroyMethod="close") ValidatorFactory validation() { return Validation.buildDefaultValidatorFactory(); }
        @Bean Validator validator(ValidatorFactory factory) { return factory.getValidator(); }
        @Bean CultureLicenseService service(CultureMapper mapper, Validator validator) {
            return new CultureLicenseService(mapper, validator, new ObjectMapper().findAndRegisterModules(), Clock.fixed(NOW, ZoneOffset.UTC));
        }
        @Bean CultureContentMapper contentMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(CultureContentMapper.class); }
        @Bean MemoryStorage storage() { return new MemoryStorage(); }
        @Bean CultureCommands commands(CultureMapper mapper) { return new CultureCommands(mapper, new ObjectMapper().findAndRegisterModules()); }
        @Bean CultureAssetService assets(CultureContentMapper mapper, CultureMapper cultures, CultureCommands commands, MemoryStorage storage, Validator validator) {
            return new CultureAssetService(mapper, cultures, commands, storage, new StyleImageValidator(), validator);
        }
        @Bean CultureContentService content(CultureContentMapper mapper, CultureMapper cultures, CultureLicenseService licenses,
                                           CultureCommands commands, MemoryStorage storage, Validator validator) {
            return new CultureContentService(mapper, cultures, licenses, commands, storage, validator, Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }
}

