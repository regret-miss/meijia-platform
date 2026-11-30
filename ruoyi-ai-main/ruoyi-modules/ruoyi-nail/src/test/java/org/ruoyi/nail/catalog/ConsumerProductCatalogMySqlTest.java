package org.ruoyi.nail.catalog;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.StringValue;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.ruoyi.nail.catalog.mapper.ConsumerCatalogMapper;
import org.ruoyi.nail.catalog.service.ConsumerCatalogService;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 消费者商品目录的租户边界与可售性过滤。测试容器里注册了"无关管理端租户"的行拦截器，
 * 用来证明目录查询只受显式租户参数约束，不会被管理端租户上下文改写。
 */
@Tag("dev")
class ConsumerProductCatalogMySqlTest {
    private static final String TENANT = "tenant-a";
    private static final String OTHER_TENANT = "tenant-b";
    private static IsolatedMySqlDatabase database;
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;
    private static ConsumerCatalogService catalog;

    @BeforeAll static void start() {
        database = IsolatedMySqlDatabase.start();
        try {
            context = new AnnotationConfigApplicationContext(Config.class);
            jdbc = new JdbcTemplate(context.getBean(DataSource.class));
            new ResourceDatabasePopulator(
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V001__nail_p0_schema.sql")))
                .execute(context.getBean(DataSource.class));
            catalog = context.getBean(ConsumerCatalogService.class);
        } catch (RuntimeException failure) {
            database.close();
            throw failure;
        }
    }

    @AfterAll static void stop() {
        if (context != null) context.close();
        if (database != null) database.close();
    }

    @BeforeEach void clean() {
        jdbc.update("DELETE FROM nail_product_sku");
        jdbc.update("DELETE FROM nail_product");
    }

    @Test void catalogOnlyExposesTheCallersTenantAndSkipsProductsWithoutASellableSku() {
        seedProduct(TENANT, 900001L, "0");
        seedSku(TENANT, 900001L, 900011L, "0", 1990L);
        seedSku(TENANT, 900001L, 900012L, "0", 2990L);
        seedProduct(TENANT, 900002L, "1"); // 已下架商品
        seedSku(TENANT, 900002L, 900021L, "0", 990L);
        seedProduct(TENANT, 900003L, "0"); // 没有任何 SKU
        seedProduct(OTHER_TENANT, 900004L, "0");
        seedSku(OTHER_TENANT, 900004L, 900041L, "0", 100L);

        var page = catalog.list(TENANT, null);
        assertEquals(1, page.items().size());
        var card = page.items().get(0);
        assertEquals(900001L, card.productId());
        assertEquals("穿戴甲900001", card.name());
        assertEquals("非遗手作", card.description());
        assertEquals(2, card.skuCount());
        assertEquals(1990L, card.minPriceCent());
        assertEquals(2990L, card.maxPriceCent());
        assertNull(page.nextAfterId());
    }

    @Test void inactiveSkusAreExcludedFromBothThePriceRangeAndTheDetail() {
        seedProduct(TENANT, 900011L, "0");
        seedSku(TENANT, 900011L, 900111L, "0", 1990L);
        seedSku(TENANT, 900011L, 900112L, "1", 500L);

        var detail = catalog.detail(TENANT, 900011L);
        assertEquals(1, detail.product().skuCount());
        assertEquals(1990L, detail.product().minPriceCent());
        assertEquals(List.of(900111L), detail.skus().stream().map(sku -> sku.skuId()).toList());
        assertEquals("经典款", detail.skus().get(0).name());
        assertEquals(1990L, detail.skus().get(0).priceCent());
        assertEquals(5, detail.skus().get(0).stockQuantity());
    }

    @Test void otherTenantsAndUnpublishedProductsReadAsNotFound() {
        seedProduct(OTHER_TENANT, 900021L, "0");
        seedSku(OTHER_TENANT, 900021L, 900211L, "0", 100L);
        seedProduct(TENANT, 900022L, "1");
        seedSku(TENANT, 900022L, 900221L, "0", 100L);

        var foreign = assertThrows(NailBusinessException.class, () -> catalog.detail(TENANT, 900021L));
        assertEquals(NailErrorCode.CATALOG_ITEM_NOT_FOUND, foreign.getErrorCode());
        var unpublished = assertThrows(NailBusinessException.class, () -> catalog.detail(TENANT, 900022L));
        assertEquals(NailErrorCode.CATALOG_ITEM_NOT_FOUND, unpublished.getErrorCode());
    }

    @Test void aFullPageReturnsACursorThatResumesWithoutRepeatingRows() {
        for (int index = 0; index < 21; index++) {
            long productId = 910000L + index;
            seedProduct(TENANT, productId, "0");
            seedSku(TENANT, productId, productId * 10, "0", 100L);
        }

        var first = catalog.list(TENANT, null);
        assertEquals(20, first.items().size());
        assertEquals("910019", first.nextAfterId());
        var second = catalog.list(TENANT, Long.parseLong(first.nextAfterId()));
        assertEquals(List.of(910020L), second.items().stream().map(card -> card.productId()).toList());
        assertNull(second.nextAfterId());
        // 非法游标按"从头开始"处理，不报错。
        assertEquals(20, catalog.list(TENANT, -1L).items().size());
    }

    private static void seedProduct(String tenant, long productId, String status) {
        jdbc.update("""
            INSERT INTO nail_product (id, tenant_id, product_code, name, product_type, description, status)
            VALUES (?, ?, ?, ?, 'GOODS', '非遗手作', ?)
            """, productId, tenant, "P" + productId, "穿戴甲" + productId, status);
    }

    private static void seedSku(String tenant, long productId, long skuId, String status, long priceCent) {
        jdbc.update("""
            INSERT INTO nail_product_sku (id, tenant_id, product_id, sku_code, name, price_cent, stock_quantity, status)
            VALUES (?, ?, ?, ?, '经典款', ?, 5, ?)
            """, skuId, tenant, productId, "S" + skuId, priceCent, status);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Config {
        @Bean DataSource dataSource() { return database.dataSource(); }
        @Bean PlatformTransactionManager transactionManager(DataSource ds) { return new DataSourceTransactionManager(ds); }

        @Bean SqlSessionFactory factory(DataSource ds) throws Exception {
            var configuration = new MybatisConfiguration();
            configuration.setMapUnderscoreToCamelCase(true);
            configuration.addMapper(ConsumerCatalogMapper.class);
            var interceptor = new MybatisPlusInterceptor();
            interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
                @Override public Expression getTenantId() { return new StringValue("unrelated-admin-tenant"); }
            }));
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(ds);
            factory.setConfiguration(configuration);
            factory.setPlugins(interceptor);
            return factory.getObject();
        }

        @Bean ConsumerCatalogMapper mapper(SqlSessionFactory factory) {
            return new SqlSessionTemplate(factory).getMapper(ConsumerCatalogMapper.class);
        }

        @Bean ConsumerCatalogService catalog(ConsumerCatalogMapper mapper) { return new ConsumerCatalogService(mapper, null); }
    }
}