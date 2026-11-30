package org.ruoyi.nail.testsupport;

import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;

import javax.sql.DataSource;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

/** Fresh schema per test class, with Docker by default and an explicit local MySQL 8 test instance fallback. */
public final class IsolatedMySqlDatabase implements AutoCloseable {
    private final MySQLContainer<?> container;
    private final String serverUrl;
    private final String schema;
    private final DataSource dataSource;

    private IsolatedMySqlDatabase(MySQLContainer<?> container, String serverUrl, String schema, DataSource dataSource) {
        this.container = container;
        this.serverUrl = serverUrl;
        this.schema = schema;
        this.dataSource = dataSource;
    }

    public static IsolatedMySqlDatabase start() {
        String localPort = System.getProperty("nail.test.mysql.localPort");
        if (localPort == null) {
            var container = new MySQLContainer<>(System.getProperty("nail.test.mysql.image", "mysql:8.0.43"));
            // 时基必须钉死，否则「服务端生成的时间」与「Java 生成的时间」会差 8 小时：容器里的 MySQL
            // 跑在 UTC（镜像默认），JVM 在 Asia/Shanghai，而 Testcontainers 给的 JDBC URL 不声明时区 ——
            // Connector/J 默认 connectionTimeZone=LOCAL，会把 DEFAULT CURRENT_TIMESTAMP(3) 的 UTC 数字
            // 当成本地墙上时间读回来。PromisedShipTimeMySqlTest 就是被这个坑住的：实测 createTime 比真实
            // 时刻早 8 小时（delta = 3 天 + 8 小时，断言只容忍 5 分钟）。这里两头一起声明：环境变量把服务端
            // 钉在 UTC，URL 把连接时区也声明成 UTC。下面 localPort 分支（宿主 MySQL 在 +08:00）不声明，
            // 走 LOCAL 反而是一致的，不要顺手给它也加上。
            container.withEnv("TZ", "UTC");
            container.start();
            grantLockInspection(container);
            return new IsolatedMySqlDatabase(container, null, null,
                new DriverManagerDataSource(withUtcTimeZone(container.getJdbcUrl()), container.getUsername(), container.getPassword()));
        }
        int port = Integer.parseInt(localPort);
        if (port < 1024 || port > 65535 || port == 3306) {
            throw new IllegalArgumentException("Use a dedicated non-default local test port");
        }
        // Never read application credentials, accept remote hosts or accept an existing schema name.
        String url = "jdbc:mysql://127.0.0.1:" + port + "/?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
        String schema = "nail_test_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = DriverManager.getConnection(url, "root", ""); var statement = connection.createStatement()) {
            String version = connection.getMetaData().getDatabaseProductVersion();
            if (!version.startsWith("8.0.")) throw new IllegalStateException("Integration tests require MySQL 8.0, found " + version);
            statement.execute("CREATE DATABASE `" + schema + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot create isolated MySQL test schema", failure);
        }
        String jdbcUrl = url.replace("/?", "/" + schema + "?");
        return new IsolatedMySqlDatabase(null, url, schema, new DriverManagerDataSource(jdbcUrl, "root", ""));
    }

    public DataSource dataSource() { return dataSource; }

    /**
     * 并发用例要靠 performance_schema 观察"真的出现了行锁等待"，而容器默认业务账号读不了这两张表
     * （实测报 `SELECT command denied to user 'test' for table 'data_lock_waits'`，三处锁等待用例
     * 因此被跳过式失败）。这里用 root 连接补上读取权限：SELECT 给 performance_schema，PROCESS 是
     * MySQL 8 读 data_locks/data_lock_waits 的硬性要求。只影响一次性测试容器。
     */
    private static void grantLockInspection(MySQLContainer<?> container) {
        // 必须走容器内的 root 客户端：容器的 JDBC 连接是业务账号，它自己没资格 GRANT
        // （试过 container.createConnection("") —— 那仍是 'test'，会报 Access denied to performance_schema）
        String user = container.getUsername();
        String sql = "GRANT SELECT ON `performance_schema`.* TO '" + user + "'@'%'; "
            + "GRANT PROCESS ON *.* TO '" + user + "'@'%'; FLUSH PRIVILEGES;";
        try {
            var result = container.execInContainer("mysql", "-uroot", "-p" + container.getPassword(), "-e", sql);
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("Cannot grant performance_schema lock inspection: " + result.getStderr());
            }
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot grant performance_schema lock inspection to the test user", failure);
        }
    }

    /**
     * 把连接时区声明成 UTC（和容器里的服务端一致）。放在最后追加，确保压过 URL 里可能已有的同义参数
     * （Connector/J 8 里 {@code serverTimezone} 就是 {@code connectionTimeZone} 的别名，后出现的生效）。
     */
    private static String withUtcTimeZone(String jdbcUrl) {
        return jdbcUrl + (jdbcUrl.contains("?") ? "&" : "?") + "connectionTimeZone=UTC";
    }

    @Override public void close() {
        if (container != null) { container.stop(); return; }
        if (schema == null || !schema.matches("nail_test_[a-f0-9]{32}")) throw new IllegalStateException("Invalid test schema");
        try (var connection = DriverManager.getConnection(serverUrl, "root", ""); var statement = connection.createStatement()) {
            // Only the unpredictable schema created by this fixture can be dropped.
            statement.execute("DROP DATABASE IF EXISTS `" + schema + "`");
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot clean isolated MySQL test schema", failure);
        }
    }
}
