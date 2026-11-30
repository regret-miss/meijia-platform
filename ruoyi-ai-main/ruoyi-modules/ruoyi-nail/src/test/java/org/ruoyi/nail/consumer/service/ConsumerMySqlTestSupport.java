package org.ruoyi.nail.consumer.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.StringValue;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.mybatis.spring.SqlSessionTemplate;
import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import org.ruoyi.nail.consumer.mapper.*;
import org.ruoyi.nail.consumer.merge.*;
import org.ruoyi.nail.consumer.privacy.*;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.springframework.context.annotation.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.*;

/** Shared fixture for real migration/ownership/concurrency tests. Never reads application datasource configuration. */
abstract class ConsumerMySqlTestSupport {
    protected static IsolatedMySqlDatabase database;
    protected static AnnotationConfigApplicationContext context;
    protected static JdbcTemplate jdbc;
    protected static ConsumerIdentityService service;

    @BeforeAll static void startDatabase() {
        database = IsolatedMySqlDatabase.start();
        try {
            context = new AnnotationConfigApplicationContext(TestConfig.class);
            jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            jdbc.execute("CREATE TABLE sys_tenant (tenant_id VARCHAR(20) PRIMARY KEY, status CHAR(1), del_flag CHAR(1), expire_time DATETIME)");
            jdbc.update("INSERT INTO sys_tenant VALUES ('tenant-a', '0', '0', NULL), ('tenant-b', '0', '0', NULL)");
            new ResourceDatabasePopulator(new FileSystemResource(Path.of("../../docs/script/sql/nail/V031__consumer_identity_and_consent.sql")))
                .execute(context.getBean(DataSource.class));
            new ResourceDatabasePopulator(new FileSystemResource(Path.of("../../docs/script/sql/nail/V043__experience_3d.sql")))
                .execute(context.getBean(DataSource.class));
            service = context.getBean(ConsumerIdentityService.class);
        } catch (RuntimeException failure) { database.close(); throw failure; }
    }

    @AfterAll static void stopDatabase() { if (context != null) context.close(); if (database != null) database.close(); }

    @BeforeEach void cleanDatabase() {
        for (String table : List.of("nail_experience_3d_artifact", "nail_experience_3d_event", "nail_experience_3d_audit",
            "nail_experience_3d_asset", "nail_experience_3d_task", "nail_experience_3d_design_grant",
            "nail_consumer_merge_execution", "nail_consumer_merge_membership_item", "nail_consumer_merge_identity_item", "nail_consumer_merge_identity_batch",
            "nail_consumer_merge_address_item", "nail_consumer_merge_address_batch", "nail_consumer_merge_action", "nail_consumer_merge_request", "nail_consumer_merge_proof_identity", "nail_consumer_merge_proof",
            "nail_consumer_privacy_action", "nail_consumer_data_request", "nail_consumer_data_access",
            "nail_consumer_address", "nail_consumer_mutation", "nail_consumer_consent", "nail_agreement", "nail_consumer_login_log",
            "nail_consumer_tenant", "nail_consumer_identity", "nail_consumer")) jdbc.update("DELETE FROM " + table);
        var contributor = context.getBean(TestContributor.class);
        contributor.block = false; contributor.failErasure = false; contributor.failExport = false;
        contributor.blockOwner = null; contributor.failErasureOwner = null;
    }

    protected int count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class); }
    protected static VerifiedIdentity phone(String phone) { return new VerifiedIdentity(VerifiedIdentity.Type.PHONE, "CN", phone); }

    static class TestContributor implements ConsumerDataContributor {
        boolean block;
        boolean failErasure;
        boolean failExport;
        Long blockOwner;
        Long failErasureOwner;
        @Override public String domain() { return "test-domain"; }
        @Override public Object exportData(Long owner) {
            if (failExport) throw new IllegalStateException("Export unavailable");
            return Map.of("consumerId", owner.toString());
        }
        @Override public List<String> deletionBlockers(Long owner) { return block || owner.equals(blockOwner) ? List.of("ORDER_ACTIVE") : List.of(); }
        @Override public Map<String, Integer> erase(Long owner) {
            if (failErasure || owner.equals(failErasureOwner)) throw new IllegalStateException("Simulated domain transaction failure");
            return Map.of("removed", 0);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TestConfig {
        @Bean org.ruoyi.nail.experience.ExperienceMergeGuard experienceData(DataSource source) {
            return new org.ruoyi.nail.experience.ExperienceMergeGuard(new JdbcTemplate(source));
        }
        @Bean ConsumerMergeGuards mergeGuards(org.ruoyi.nail.experience.ExperienceMergeGuard experience) {
            return new ConsumerMergeGuards(List.of(experience),List.of("experience"));
        }
        @Bean ConsumerMergePrivacyMapper mergePrivacyMapper(SqlSessionFactory factory) {
            return new SqlSessionTemplate(factory).getMapper(ConsumerMergePrivacyMapper.class);
        }
        @Bean ConsumerPrivacyScopeService privacyScopeService(ConsumerIdentityMapper identities, ConsumerMergePrivacyMapper merges) {
            return new ConsumerPrivacyScopeService(identities, merges);
        }
        @Bean ConsumerMergeExecutionMapper mergeExecutionMapper(SqlSessionFactory factory) {
            return new SqlSessionTemplate(factory).getMapper(ConsumerMergeExecutionMapper.class);
        }
        @Bean ConsumerMergeExecutionService mergeExecution(ConsumerMergeScopeLocks locks, ConsumerMergeAssessmentService assessments,
            ConsumerMergeIdentityTransfer identities, ConsumerMergeAddressTransfer addresses, ConsumerMergeCommands commands,
            ConsumerMergeMapper requests, ConsumerMergeExecutionMapper mapper, ConsumerMergeAssessmentMapper facts, ConsumerDataCipher cipher, ConsumerMergeGuards guards) {
            return new ConsumerMergeExecutionService(locks, assessments, identities, addresses, commands, requests, mapper, facts, cipher, guards);
        }
        @Bean ConsumerMergeIdentityMapper mergeIdentityMapper(SqlSessionFactory factory) {
            return new SqlSessionTemplate(factory).getMapper(ConsumerMergeIdentityMapper.class);
        }
        @Bean ConsumerMergeScopeLocks mergeScopeLocks(ConsumerIdentityMapper identities, ConsumerMergeMapper requests) {
            return new ConsumerMergeScopeLocks(identities, requests);
        }
        @Bean ConsumerMergeIdentityTransfer mergeIdentityTransfer(ConsumerMergeScopeLocks locks, ConsumerMergeIdentityMapper mapper,
            ConsumerDataCipher cipher) {
            return new ConsumerMergeIdentityTransfer(locks, mapper, cipher);
        }
        @Bean ConsumerMergeAddressMapper mergeAddressMapper(SqlSessionFactory factory) {
            return new SqlSessionTemplate(factory).getMapper(ConsumerMergeAddressMapper.class);
        }
        @Bean ConsumerMergeAddressTransfer mergeAddressTransfer(ConsumerMergeAddressMapper addresses, ConsumerIdentityMapper identities,
            ConsumerMergeMapper requests, ConsumerDataCipher cipher) {
            return new ConsumerMergeAddressTransfer(addresses, identities, requests, cipher);
        }
        @Bean ConsumerMergeAssessmentMapper mergeAssessmentMapper(SqlSessionFactory factory) {
            return new SqlSessionTemplate(factory).getMapper(ConsumerMergeAssessmentMapper.class);
        }
        @Bean ConsumerMergeAssessmentService mergeAssessments(ConsumerMergeMapper requests, ConsumerIdentityMapper identities,
            ConsumerMergeAssessmentMapper facts, ConsumerDataCipher cipher, ConsumerMergeGuards guards) {
            return new ConsumerMergeAssessmentService(requests, identities, facts, cipher, java.time.Clock.systemUTC(), guards);
        }
        @Bean ConsumerMergeMapper mergeMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(ConsumerMergeMapper.class); }
        @Bean ConsumerMergeCommands mergeCommands(ConsumerMergeMapper mapper) { return new ConsumerMergeCommands(mapper); }
        @Bean ConsumerMergeProofService mergeProofs(ConsumerMergeMapper mapper, ConsumerIdentityMapper identities,
            ConsumerMergeCommands commands, ConsumerDataCipher cipher) {
            return new ConsumerMergeProofService(mapper, identities, commands, cipher, java.time.Clock.systemUTC());
        }
        @Bean ConsumerMergeRequestService mergeRequests(ConsumerMergeMapper mapper, ConsumerIdentityMapper identities,
            ConsumerMergeCommands commands, ConsumerMergeProofService proofs, ConsumerDataCipher cipher) {
            return new ConsumerMergeRequestService(mapper, identities, commands, proofs, cipher, java.time.Clock.systemUTC());
        }
        @Bean ConsumerMergePrivacyContributor mergePrivacy(ConsumerMergeMapper mapper, ConsumerMergeAddressMapper addresses,
            ConsumerMergeIdentityMapper identities, ConsumerMergePrivacyMapper lifecycle) {
            return new ConsumerMergePrivacyContributor(mapper, addresses, identities, lifecycle, java.time.Clock.systemUTC());
        }
        @Bean DataSource dataSource() { return database.dataSource(); }
        @Bean PlatformTransactionManager transactionManager(DataSource dataSource) { return new DataSourceTransactionManager(dataSource); }
        @Bean SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
            var configuration = new MybatisConfiguration();
            configuration.setMapUnderscoreToCamelCase(true);
            for (var mapper : List.of(ConsumerIdentityMapper.class, ConsumerConsentMapper.class, ConsumerAddressMapper.class,
                ConsumerAccessMapper.class, ConsumerMutationMapper.class, ConsumerPrivacyMapper.class, ConsumerMergeMapper.class,
                ConsumerMergeAssessmentMapper.class, ConsumerMergeAddressMapper.class, ConsumerMergeIdentityMapper.class,
                ConsumerMergeExecutionMapper.class, ConsumerMergePrivacyMapper.class)) configuration.addMapper(mapper);
            var interceptor = new MybatisPlusInterceptor();
            interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
                @Override public Expression getTenantId() { return new StringValue("unrelated-admin-tenant"); }
            }));
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(dataSource);
            factory.setConfiguration(configuration);
            factory.setPlugins(interceptor);
            return factory.getObject();
        }
        @Bean ConsumerIdentityMapper identityMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(ConsumerIdentityMapper.class); }
        @Bean ConsumerConsentMapper consentMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(ConsumerConsentMapper.class); }
        @Bean ConsumerAddressMapper addressMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(ConsumerAddressMapper.class); }
        @Bean ConsumerAccessMapper accessMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(ConsumerAccessMapper.class); }
        @Bean ConsumerMutationMapper mutationMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(ConsumerMutationMapper.class); }
        @Bean ConsumerPrivacyMapper privacyMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(ConsumerPrivacyMapper.class); }
        @Bean ObjectMapper json() { return new ObjectMapper().findAndRegisterModules(); }
        @Bean ConsumerProperties properties() { return new ConsumerProperties(); }
        @Bean ConsumerDataCipher cipher() {
            byte[] key = new byte[32]; Arrays.fill(key, (byte) 9);
            return new ConsumerDataCipher(Base64.getEncoder().encodeToString(key), Base64.getEncoder().encodeToString(new byte[32]));
        }
        @Bean ConsumerIdentityService identities(ConsumerIdentityMapper mapper, ConsumerDataCipher cipher) { return new ConsumerIdentityService(mapper, cipher); }
        @Bean ConsumerAuthAuditService authAudit(ConsumerIdentityMapper mapper) { return new ConsumerAuthAuditService(mapper); }
        @Bean ConsumerAgreementService agreements(ConsumerConsentMapper mapper) { return new ConsumerAgreementService(mapper); }
        @Bean ConsumerConsentService consents(ConsumerConsentMapper mapper, ConsumerIdentityMapper identities, ConsumerDataCipher cipher) {
            return new ConsumerConsentService(mapper, identities, cipher);
        }
        @Bean ConsumerMutationService mutations(ConsumerIdentityMapper identities, ConsumerMutationMapper mapper) {
            return new ConsumerMutationService(identities, mapper);
        }
        @Bean ConsumerAddressService addresses(ConsumerAddressMapper mapper, ConsumerAccessMapper access,
            ConsumerMutationService mutations, ConsumerDataCipher cipher, ObjectMapper json) {
            return new ConsumerAddressService(mapper, access, mutations, cipher, json);
        }
        @Bean ConsumerDataContributor accountData(ConsumerIdentityMapper identities, ConsumerPrivacyMapper mapper,
            ConsumerAddressMapper addresses, ConsumerAddressService service, ConsumerDataCipher cipher) {
            return new ConsumerAccountDataContributor(identities, mapper, addresses, service, cipher);
        }
        @Bean TestContributor testContributor() { return new TestContributor(); }
        @Bean ConsumerPrivacyService privacy(ConsumerPrivacyMapper mapper, ConsumerAccessMapper access,
            ConsumerMutationService mutations, ConsumerDataCipher cipher) {
            return new ConsumerPrivacyService(mapper, access, mutations, cipher);
        }
        @Bean ConsumerPrivacyProcessor processor(ConsumerPrivacyMapper mapper,
            ConsumerAccessMapper access, ConsumerDataCipher cipher, ObjectMapper json, ConsumerProperties properties,
            List<ConsumerDataContributor> contributors, ConsumerPrivacyScopeService scopes) {
            return new ConsumerPrivacyProcessor(mapper, access, cipher, json, properties, contributors, scopes);
        }
    }
}
