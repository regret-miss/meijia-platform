package org.ruoyi.nail.ordermessage;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionTemplate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.ruoyi.nail.notification.mapper.NailOutboxMapper;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.ordermessage.mapper.NailOrderConversationMapper;
import org.ruoyi.nail.ordermessage.service.ConversationService;
import org.ruoyi.nail.ordermessage.service.OrderMessageAttachmentStorage;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.List;

/** Order-message fixture over the real V052/V054/V055 migrations plus the V058 outbox. */
abstract class OrderMessageMySqlTestSupport {

    protected static IsolatedMySqlDatabase database;
    protected static AnnotationConfigApplicationContext context;
    protected static JdbcTemplate jdbc;
    protected static TransactionTemplate tx;
    protected static ConversationService conversations;
    protected static OrderMessageAttachmentStorage attachments;

    protected static final String TENANT = "tenant-a";
    protected static final long CONSUMER_A = 9001L;
    protected static final long CONSUMER_B = 9002L;
    protected static final long OPERATOR = 7001L;
    /** 附件对象的测试替身：断言"确实写进了对象存储"和"读回来的是同一份字节"。 */
    protected static final org.ruoyi.nail.testsupport.InMemoryPrivateObjectStore STORE =
        new org.ruoyi.nail.testsupport.InMemoryPrivateObjectStore();

    @BeforeAll
    static void startDatabase() {
        database = IsolatedMySqlDatabase.start();
        try {
            context = new AnnotationConfigApplicationContext(TestConfig.class);
            jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            tx = context.getBean(TransactionTemplate.class);
            jdbc.execute("CREATE TABLE sys_tenant (tenant_id VARCHAR(20) PRIMARY KEY, status CHAR(1), del_flag CHAR(1), expire_time DATETIME)");
            jdbc.update("INSERT INTO sys_tenant VALUES ('tenant-a', '0', '0', NULL), ('tenant-b', '0', '0', NULL)");
            new ResourceDatabasePopulator(
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V001__nail_p0_schema.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V031__consumer_identity_and_consent.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V046__hand_profile_versioning.sql"))
            ).execute(context.getBean(DataSource.class));
            // V047 carries the tenant/id unique key the V052 FK requires; apply just that ALTER here
            // because the full V047 also needs the culture chain replaced by the stubs below.
            jdbc.execute("ALTER TABLE nail_hand_profile_version ADD UNIQUE KEY uk_hand_version_tenant_id(tenant_id,id)");
            // Minimal stub of the consumer design-session contract (normally V047/V048); V052 holds
            // an FK against it, so the stub must exist before the trade migration.
            jdbc.execute("""
                CREATE TABLE nail_consumer_design_session (
                 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, consumer_id BIGINT NOT NULL, status VARCHAR(24) NOT NULL,
                 PRIMARY KEY(id), UNIQUE KEY uk_stub_session(tenant_id,id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
            jdbc.execute("""
                CREATE TABLE nail_design_version (
                 id BIGINT NOT NULL, tenant_id VARCHAR(20) NOT NULL, session_id BIGINT NOT NULL,
                 culture_review VARCHAR(16) NOT NULL DEFAULT 'PENDING', craft_review VARCHAR(16) NOT NULL DEFAULT 'PENDING',
                 confirmed_time DATETIME(3) NULL, result_snapshot JSON NULL, snapshot_hash CHAR(64) NOT NULL,
                 PRIMARY KEY(id), UNIQUE KEY uk_stub_version(tenant_id,id),
                 CONSTRAINT fk_stub_version_session FOREIGN KEY(tenant_id,session_id)
                    REFERENCES nail_consumer_design_session(tenant_id,id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
            // V055 FKs nail_order (V052) only; V054 (assignment/artisan) is needed for the artisan
            // participant resolution and also depends on V052 alone.
            new ResourceDatabasePopulator(
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V052__trade_order_snapshots.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V054__artisan_assignment.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V055__order_conversation.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V058__notification_outbox.sql"))
            ).execute(context.getBean(DataSource.class));
            conversations = context.getBean(ConversationService.class);
            attachments = context.getBean(OrderMessageAttachmentStorage.class);
        } catch (RuntimeException failure) {
            database.close();
            throw failure;
        }
    }

    @AfterAll
    static void stopDatabase() {
        if (context != null) context.close();
        if (database != null) database.close();
    }

    protected void cleanData() {
        STORE.clear();
        for (String table : List.of("nail_message_read_cursor", "nail_order_message", "nail_order_conversation",
            "nail_assignment_event", "nail_order_assignment", "nail_artisan_skill", "nail_artisan_capacity",
            "nail_artisan", "nail_order_transition", "nail_order_item", "nail_order", "nail_quote",
            "nail_outbox_event", "nail_design_version", "nail_consumer_design_session",
            "nail_hand_profile_version", "nail_hand_calibration", "nail_hand_measurement", "nail_hand_profile")) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    protected long seedOrder(long consumerId, String requestKey) {
        long orderId = IdWorker.getId();
        jdbc.update("""
            INSERT INTO nail_order (id, tenant_id, consumer_id, order_no, short_no, item_amount, total_amount,
            price_snapshot, create_request_id) VALUES (?, ?, ?, ?, ?, 10000, 10000, '{}', ?)
            """, orderId, TENANT, consumerId, "NO" + orderId, Long.toString(orderId, 36).toUpperCase(), requestKey);
        return orderId;
    }

    /** Seeds a certified artisan plus the ACCEPTED assignment; returns the artisan user id. */
    protected long seedAcceptedArtisan(long orderId, long artisanId, long userId, String key) {
        jdbc.update("""
            INSERT INTO nail_artisan (id, tenant_id, user_id, display_name, status, create_request_id)
            VALUES (?, ?, ?, '技师', 'ACTIVE', ?)
            """, artisanId, TENANT, userId, "ar-" + key);
        jdbc.update("""
            INSERT INTO nail_order_assignment (id, tenant_id, order_id, artisan_id, attempt, status,
            offer_request_id, deadline_time, respond_time) VALUES (?, ?, ?, ?, 1, 'ACCEPTED', ?, NOW(3) + INTERVAL 1 DAY, NOW(3))
            """, IdWorker.getId(), TENANT, orderId, artisanId, "offer-" + key);
        return userId;
    }

    protected int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TestConfig {
        @Bean DataSource dataSource() { return database.dataSource(); }
        @Bean PlatformTransactionManager transactionManager(DataSource dataSource) { return new DataSourceTransactionManager(dataSource); }
        @Bean TransactionTemplate transactionTemplate(PlatformTransactionManager manager) { return new TransactionTemplate(manager); }
        @Bean ObjectMapper json() { return new ObjectMapper().findAndRegisterModules(); }

        @Bean SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
            var configuration = new MybatisConfiguration();
            configuration.setMapUnderscoreToCamelCase(true);
            for (var mapper : List.of(NailOrderConversationMapper.class, NailOutboxMapper.class)) {
                configuration.addMapper(mapper);
            }
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(dataSource);
            factory.setConfiguration(configuration);
            return factory.getObject();
        }

        @Bean NailOrderConversationMapper conversationMapper(SqlSessionFactory factory) {
            return new SqlSessionTemplate(factory).getMapper(NailOrderConversationMapper.class);
        }
        @Bean NailOutboxMapper outboxMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(NailOutboxMapper.class); }
        @Bean OutboxWriter outboxWriter(NailOutboxMapper mapper, ObjectMapper json) { return new OutboxWriter(mapper, json); }
        /** 附件存储本身不依赖 OSS 配置即可构造；对象读写走内存存储，因此上传/读取的真实路径也能被测到。
         * 用参数注入而不是在别的 @Bean 方法里互调：本类 proxyBeanMethods=false，互调会各自 new 出不同实例。 */
        @Bean org.ruoyi.nail.shared.storage.PrivateObjectStore objectStore() { return STORE; }
        @Bean OrderMessageAttachmentStorage attachmentStorage(org.ruoyi.nail.shared.storage.PrivateObjectStore store) {
            return new OrderMessageAttachmentStorage(store);
        }
        @Bean ConversationService conversationService(NailOrderConversationMapper mapper, OutboxWriter outbox,
            OrderMessageAttachmentStorage attachments, ObjectMapper json) {
            return new ConversationService(mapper, outbox, attachments, json);
        }
    }
}
