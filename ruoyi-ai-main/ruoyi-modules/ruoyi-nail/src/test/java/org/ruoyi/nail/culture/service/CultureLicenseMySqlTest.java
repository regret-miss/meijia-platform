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
class CultureLicenseMySqlTest {
    private static IsolatedMySqlDatabase database;
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;
    private static CultureLicenseService service;
    private static TransactionTemplate transaction;
    private static final Instant NOW = Instant.parse("2026-09-10T00:00:00Z");

    @BeforeAll static void start() {
        database = IsolatedMySqlDatabase.start();
        try {
            context = new AnnotationConfigApplicationContext(Config.class);
            jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            new ResourceDatabasePopulator(new FileSystemResource("../../docs/script/sql/nail/V032__culture_licensing.sql"))
                .execute(context.getBean(DataSource.class));
            service = context.getBean(CultureLicenseService.class);
            transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        } catch (RuntimeException failure) { database.close(); throw failure; }
    }
    @AfterAll static void stop() { if (context != null) context.close(); if (database != null) database.close(); }
    @BeforeEach void clean() {
        for (String table : List.of("nail_culture_usage_log", "nail_culture_action", "nail_culture_license_scope", "nail_culture_license", "nail_culture_ip"))
            jdbc.update("DELETE FROM " + table);
    }

    private Long ip() { return Long.valueOf(service.registerIp("tenant-a", 1L,
        new CultureLicenseService.IpRegistration("测试湘绣", "测试权利人", "仅用于测试；非商业授权"), "culture-ip-create-0001")); }
    private LicenseTerms terms(boolean sale) {
        return new LicenseTerms("test-contract", "a".repeat(64), NOW.minusSeconds(3600), NOW.plusSeconds(86400),
            sale, true, false, false, "注明测试权利人", 500, Set.of("CN"), Set.of(LicenseTerms.Channel.H5));
    }
    private CultureLicenseService.LicenseView license(Long ip) {
        return service.registerLicense("tenant-a", 1L, ip, terms(true), "culture-license-0001");
    }

    @Test void concurrentRegistrationReplaysOneVersionAndRejectsChangedTerms() throws Exception {
        Long ip = ip();
        var executor = Executors.newFixedThreadPool(6);
        try {
            var tasks = IntStream.range(0, 12).<Callable<String>>mapToObj(i -> () -> license(ip).id()).toList();
            Set<String> ids = new HashSet<>();
            for (var result : executor.invokeAll(tasks)) ids.add(result.get(15, TimeUnit.SECONDS));
            assertEquals(1, ids.size());
        } finally { executor.shutdownNow(); }
        assertEquals(1, service.licenses("tenant-a", ip).size());
        assertThrows(NailBusinessException.class, () -> service.registerLicense("tenant-a", 1L, ip, terms(false), "culture-license-0001"));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM nail_culture_action", Integer.class));
    }

    @Test void licensesAppendImmutableVersionsAndCannotCrossTenants() {
        Long ip = ip(); var original = license(ip);
        var updated = service.registerLicense("tenant-a", 1L, ip, terms(false), "culture-license-0002");
        assertEquals(1, original.version()); assertEquals(2, updated.version());
        assertEquals(List.of(original), service.licenses("tenant-a", ip, 2));
        assertTrue(service.licenses("tenant-a", ip, 1).isEmpty());
        assertThrows(NailBusinessException.class, () -> service.licenses("tenant-a", ip, 0));
        assertNotEquals(original.termsHash(), updated.termsHash());
        assertEquals(original.terms(), service.getLicense("tenant-a", Long.valueOf(original.id())).terms());
        assertThrows(NailBusinessException.class, () -> service.getLicense("tenant-b", Long.valueOf(original.id())));
        assertThrows(NailBusinessException.class, () -> service.registerLicense("tenant-b", 1L, ip, terms(true), "culture-license-0003"));
        assertTrue(service.listIps("tenant-b", 0L).isEmpty());
        assertTrue(service.licenses("tenant-b", ip).isEmpty());
    }

    @Test void revokedLicenseBlocksNewUsageAndKeepsExistingSnapshotAndIdempotency() {
        var registered = license(ip()); Long id = Long.valueOf(registered.id());
        transaction.executeWithoutResult(status -> use(id, 100L));
        service.revoke("tenant-a", 1L, id, CultureLicenseService.RevocationReason.RIGHTS_HOLDER_REQUEST, "culture-revoke-0001");
        assertThrows(NailBusinessException.class, () -> transaction.executeWithoutResult(status -> use(id, 101L)));
        transaction.executeWithoutResult(status -> use(id, 100L));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_culture_usage_log", Integer.class));
        var historical = service.usages("tenant-a", LicenseTerms.Subject.ORDER, 100L).get(0);
        assertEquals(registered.termsHash(), historical.termsHash());
        assertEquals(registered.terms(), service.getLicense("tenant-a", id).terms());
        assertThrows(NailBusinessException.class, () -> transaction.executeWithoutResult(status -> service.recordUsage(
            "tenant-a", id, LicenseTerms.Subject.ORDER, 100L, LicenseTerms.Purpose.SELL, "CN-HN", LicenseTerms.Channel.H5)));
        assertThrows(NailBusinessException.class, () -> service.requireAllowed("tenant-a", id, LicenseTerms.Purpose.SELL, "CN", LicenseTerms.Channel.H5));
    }

    @Test void usageCannotCommitOutsideBusinessTransactionOrSurviveItsRollback() {
        Long id = Long.valueOf(license(ip()).id());
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class, () -> use(id, 100L));
        transaction.executeWithoutResult(status -> { use(id, 100L); status.setRollbackOnly(); });
        assertTrue(service.usages("tenant-a", LicenseTerms.Subject.ORDER, 100L).isEmpty());
    }

    @Test void usageAndRevocationSerializeOnTheSameLicenseRow() throws Exception {
        Long id = Long.valueOf(license(ip()).id());
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var use = executor.submit(() -> transaction.executeWithoutResult(status -> {
                use(id, 100L); entered.countDown();
                try { assertTrue(release.await(10, TimeUnit.SECONDS)); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IllegalStateException(interrupted); }
            }));
            assertTrue(entered.await(10, TimeUnit.SECONDS));
            var revoke = executor.submit(() -> service.revoke("tenant-a", 1L, id,
                CultureLicenseService.RevocationReason.CONTRACT_TERMINATED, "culture-revoke-0001"));
            release.countDown(); use.get(15, TimeUnit.SECONDS); revoke.get(15, TimeUnit.SECONDS);
            assertEquals(1, service.usages("tenant-a", LicenseTerms.Subject.ORDER, 100L).size());
            assertThrows(NailBusinessException.class, () -> transaction.executeWithoutResult(status -> use(id, 101L)));
        } finally { release.countDown(); executor.shutdownNow(); }
    }

    @Test void expiryWarningAndScopeGuardsUseUtcAndNeverGrantTrainingFromAiPermission() {
        Long id = Long.valueOf(license(ip()).id());
        assertEquals(1, service.expiring("tenant-a", 1).size());
        assertTrue(service.expiring("tenant-b", 30).isEmpty());
        assertThrows(NailBusinessException.class, () -> service.requireAllowed("tenant-a", id, LicenseTerms.Purpose.TRAIN, "CN", LicenseTerms.Channel.H5));
        assertThrows(NailBusinessException.class, () -> service.requireAllowed("tenant-a", id, LicenseTerms.Purpose.SELL, "CN", LicenseTerms.Channel.STORE));
        assertThrows(NailBusinessException.class, () -> service.requireAllowed("tenant-a", id, LicenseTerms.Purpose.SELL, "US", LicenseTerms.Channel.H5));
    }

    private void use(Long license, Long order) {
        service.recordUsage("tenant-a", license, LicenseTerms.Subject.ORDER, order, LicenseTerms.Purpose.SELL, "CN", LicenseTerms.Channel.H5);
    }

    @Configuration(proxyBeanMethods=false) @EnableTransactionManagement
    static class Config {
        @Bean DataSource dataSource() { return database.dataSource(); }
        @Bean PlatformTransactionManager transactionManager(DataSource ds) { return new DataSourceTransactionManager(ds); }
        @Bean SqlSessionFactory factory(DataSource ds) throws Exception {
            var configuration = new MybatisConfiguration(); configuration.setMapUnderscoreToCamelCase(true);
            configuration.addMapper(CultureMapper.class);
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
    }
}
