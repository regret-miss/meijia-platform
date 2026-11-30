package org.ruoyi.nail.fulfillment;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionTemplate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.ruoyi.nail.artisan.config.ArtisanProperties;
import org.ruoyi.nail.artisan.mapper.NailArtisanMapper;
import org.ruoyi.nail.artisan.mapper.NailAssignmentMapper;
import org.ruoyi.nail.artisan.service.ArtisanService;
import org.ruoyi.nail.artisan.service.AssignmentService;
import org.ruoyi.nail.fulfillment.config.FulfillmentProperties;
import org.ruoyi.nail.fulfillment.mapper.NailFulfillmentMapper;
import org.ruoyi.nail.fulfillment.mapper.NailShipmentMapper;
import org.ruoyi.nail.fulfillment.sla.NailFulfillmentSlaMapper;
import org.ruoyi.nail.fulfillment.sla.NailFulfillmentSlaService;
import org.ruoyi.nail.fulfillment.service.FulfillmentService;
import org.ruoyi.nail.notification.mapper.NailOutboxMapper;
import org.ruoyi.nail.notification.service.OutboxWriter;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.ruoyi.nail.trade.mapper.NailOrderMapper;
import org.ruoyi.nail.trade.mapper.NailQuoteMapper;
import org.ruoyi.nail.trade.mapper.TradeCatalogMapper;
import org.ruoyi.nail.trade.service.NailOrderStateService;
import org.ruoyi.nail.trade.service.OrderService;
import org.ruoyi.nail.trade.service.QuoteService;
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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Artisan/fulfillment fixture over the real V031/V046/V052/V054/V056 migrations plus the same
 * design-version stub contract the trade fixture uses. Artisan tests (org.ruoyi.nail.artisan)
 * extend this support class so both domains share one migration chain.
 */
public abstract class FulfillmentMySqlTestSupport {

    protected static IsolatedMySqlDatabase database;
    protected static AnnotationConfigApplicationContext context;
    protected static JdbcTemplate jdbc;
    protected static TransactionTemplate tx;
    protected static QuoteService quotes;
    protected static OrderService orders;
    protected static NailOrderStateService states;
    protected static AssignmentService assignments;
    protected static FulfillmentService fulfillment;
    protected static NailFulfillmentSlaService fulfillmentSlas;

    protected static final String TENANT = "tenant-a";
    protected static final long CONSUMER = 9001L;
    protected static final long ARTISAN_ID = 7001L;
    protected static final long ARTISAN_USER = 7101L;

    protected long skuId;
    protected long designId;
    protected long handId;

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
            new ResourceDatabasePopulator(
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V052__trade_order_snapshots.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V054__artisan_assignment.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V056__fulfillment_logistics.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V058__notification_outbox.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V065__configurable_notification_aftersale_and_promise.sql"))
            ).execute(context.getBean(DataSource.class));
            seedFixedData();
            quotes = context.getBean(QuoteService.class);
            orders = context.getBean(OrderService.class);
            states = context.getBean(NailOrderStateService.class);
            assignments = context.getBean(AssignmentService.class);
            fulfillment = context.getBean(FulfillmentService.class);
            fulfillmentSlas = context.getBean(NailFulfillmentSlaService.class);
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

    private static void seedFixedData() {
        jdbc.update("INSERT INTO nail_consumer (id, display_name, status) VALUES (?, '测试用户', 'ACTIVE')", CONSUMER);
        jdbc.update("INSERT INTO nail_consumer_address (id, consumer_id, tenant_id, payload_cipher) VALUES (8001, ?, ?, 'cipher-address-payload')",
            CONSUMER, TENANT);
    }

    protected void cleanData() {
        // Children first: production tasks and shipments reference orders/assignments/artisans.
        for (String table : List.of("nail_logistics_event", "nail_quality_item", "nail_quality_inspection",
            "nail_production_progress", "nail_production_task", "nail_shipment",
            "nail_assignment_event", "nail_order_assignment", "nail_artisan_capacity", "nail_artisan_skill",
            "nail_artisan",
            "nail_order_transition", "nail_order_item", "nail_order", "nail_quote", "nail_outbox_event",
            "nail_fulfillment_sla",
            "nail_product_sku", "nail_product", "nail_design_version",
            "nail_consumer_design_session", "nail_hand_profile_version", "nail_hand_calibration",
            "nail_hand_measurement", "nail_hand_profile")) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    /** Common base seed: one sku, one confirmed design version and one confirmed sizing version. */
    protected void seedBase() {
        cleanData();
        skuId = seedSku("SKU-F08", 19900L);
        designId = seedDesignVersion(true);
        handId = seedHandVersion();
    }

    protected long seedSku(String skuCode, long priceCent) {
        long productId = 7000L + Math.abs(skuCode.hashCode()) % 1000;
        jdbc.update("INSERT INTO nail_product (id, tenant_id, product_code, name, product_type, status) VALUES (?, ?, ?, '穿戴甲', 'GOODS', '0')",
            productId, TENANT, "P" + productId);
        long skuId = productId * 10 + 1;
        jdbc.update("INSERT INTO nail_product_sku (id, tenant_id, product_id, sku_code, name, price_cent, stock_quantity, status) VALUES (?, ?, ?, ?, '经典款', ?, 100, '0')",
            skuId, TENANT, productId, skuCode, priceCent);
        return skuId;
    }

    protected long seedDesignVersion(boolean confirmed) {
        jdbc.update("INSERT INTO nail_consumer_design_session (id, tenant_id, consumer_id, status) VALUES (6001, ?, ?, 'CONFIRMED')",
            TENANT, CONSUMER);
        jdbc.update("""
            INSERT INTO nail_design_version (id, tenant_id, session_id, culture_review, craft_review, confirmed_time, result_snapshot, snapshot_hash)
            VALUES (6101, ?, 6001, ?, ?, ?, '{}', 'hash-design')
            """, TENANT, confirmed ? "APPROVE" : "PENDING", confirmed ? "APPROVE" : "PENDING",
            confirmed ? jdbc.queryForObject("SELECT NOW(3)", java.util.Date.class) : null);
        return 6101L;
    }

    protected long seedHandVersion() {
        jdbc.update("INSERT INTO nail_hand_profile (id, tenant_id, consumer_id, status) VALUES (5001, ?, ?, 'CONFIRMED')", TENANT, CONSUMER);
        jdbc.update("INSERT INTO nail_hand_measurement (id, tenant_id, profile_id, source, recorded_by) VALUES (50011, ?, 5001, 'KIT', ?)",
            TENANT, CONSUMER);
        jdbc.update("INSERT INTO nail_hand_calibration (id, tenant_id, profile_id, measurement_id, result, notes, calibrated_by) VALUES (50012, ?, 5001, 50011, 'PASS', 'ok', 1)",
            TENANT);
        jdbc.update("""
            INSERT INTO nail_hand_profile_version (id, tenant_id, profile_id, version_number, measurement_id, calibration_id, snapshot_json, snapshot_hash, confirmed_time)
            VALUES (5101, ?, 5001, 1, 50011, 50012, '{}', 'hash-hand', CURRENT_TIMESTAMP(3))
            """, TENANT);
        return 5101L;
    }

    protected long seedArtisan(long artisanId, long userId, String status) {
        jdbc.update("""
            INSERT INTO nail_artisan (id, tenant_id, user_id, display_name, status, create_request_id)
            VALUES (?, ?, ?, '测试美甲师', ?, ?)
            """, artisanId, TENANT, userId, status, "seed-" + artisanId);
        return artisanId;
    }

    protected void seedCapacity(long artisanId, int capacity, int used) {
        jdbc.update("""
            INSERT INTO nail_artisan_capacity (id, tenant_id, artisan_id, work_date, capacity, used)
            VALUES (?, ?, ?, ?, ?, ?)
            """, artisanId * 100 + 1, TENANT, artisanId, java.sql.Date.valueOf(LocalDate.now(ZoneOffset.UTC)),
            capacity, used);
    }

    /** Creates an order and pays it: CONFIRMED + PAID + UNASSIGNED, ready for dispatch. */
    protected long createPaidOrder(String requestId) {
        var quote = quotes.create(TENANT, CONSUMER, new QuoteService.QuoteRequest(
            List.of(new QuoteService.QuoteLine(skuId, 1))));
        long orderId = orders.create(TENANT, CONSUMER,
            new OrderService.CreateRequest(quote.quoteId(), designId, handId, 8001L), requestId)
            .view().order().getId();
        states.markPaid(TENANT, orderId, "paid-" + requestId);
        return orderId;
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
            for (var mapper : List.of(NailOrderMapper.class, NailQuoteMapper.class, TradeCatalogMapper.class,
                NailOutboxMapper.class, NailArtisanMapper.class, NailAssignmentMapper.class,
                NailFulfillmentMapper.class, NailShipmentMapper.class, NailFulfillmentSlaMapper.class)) {
                configuration.addMapper(mapper);
            }
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(dataSource);
            factory.setConfiguration(configuration);
            return factory.getObject();
        }

        @Bean NailOrderMapper orderMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(NailOrderMapper.class); }
        @Bean NailQuoteMapper quoteMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(NailQuoteMapper.class); }
        @Bean TradeCatalogMapper catalogMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(TradeCatalogMapper.class); }
        @Bean NailOutboxMapper outboxMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(NailOutboxMapper.class); }
        @Bean NailArtisanMapper artisanMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(NailArtisanMapper.class); }
        @Bean NailAssignmentMapper assignmentMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(NailAssignmentMapper.class); }
        @Bean NailFulfillmentMapper fulfillmentMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(NailFulfillmentMapper.class); }
        @Bean NailShipmentMapper shipmentMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(NailShipmentMapper.class); }
        @Bean NailFulfillmentSlaMapper fulfillmentSlaMapper(SqlSessionFactory factory) { return new SqlSessionTemplate(factory).getMapper(NailFulfillmentSlaMapper.class); }
        @Bean NailFulfillmentSlaService fulfillmentSlaService(NailFulfillmentSlaMapper slas) { return new NailFulfillmentSlaService(slas); }
        @Bean OutboxWriter outboxWriter(NailOutboxMapper mapper, ObjectMapper json) { return new OutboxWriter(mapper, json); }
        @Bean QuoteService quoteService(TradeCatalogMapper catalog, NailQuoteMapper quotes, ObjectMapper json) { return new QuoteService(catalog, quotes, json); }
        @Bean NailOrderStateService stateService(NailOrderMapper orders, OutboxWriter outbox,
            NailFulfillmentSlaService slas) {
            return new NailOrderStateService(orders, outbox, slas);
        }
        @Bean OrderService orderService(NailOrderMapper orders, TradeCatalogMapper catalog, QuoteService quotes,
            NailOrderStateService states, OutboxWriter outbox, PlatformTransactionManager transactionManager) {
            return new OrderService(orders, catalog, quotes, states, outbox, transactionManager);
        }
        @Bean ArtisanService artisanService(NailArtisanMapper artisans, NailAssignmentMapper assignments) {
            return new ArtisanService(artisans, assignments);
        }
        @Bean AssignmentService assignmentService(NailArtisanMapper artisans, NailAssignmentMapper assignments,
            NailOrderStateService states, OutboxWriter outbox, PlatformTransactionManager transactionManager) {
            return new AssignmentService(artisans, assignments, states, outbox, new ArtisanProperties(), transactionManager);
        }
        @Bean FulfillmentService fulfillmentService(NailFulfillmentMapper tasks, NailShipmentMapper shipments,
            NailArtisanMapper artisans, NailAssignmentMapper assignments, NailOrderStateService states,
            OutboxWriter outbox, ObjectMapper json, PlatformTransactionManager transactionManager) {
            return new FulfillmentService(tasks, shipments, artisans, assignments, states, outbox, json,
                new FulfillmentProperties(), transactionManager);
        }
    }
}
