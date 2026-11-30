package org.ruoyi.agent.tool;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.sql.DataSource;

import org.ruoyi.agent.manager.TableSchemaManager;
import org.ruoyi.common.core.utils.SpringUtils;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.springframework.stereotype.Component;

import com.baomidou.dynamic.datasource.toolkit.DynamicDataSourceContextHolder;

import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.FromItem;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SetOperationList;
import org.ruoyi.mcp.service.core.BuiltinToolProvider;

/**
 * 执行 SQL 查询的 Tool
 * 执行指定的 SELECT SQL 查询并返回结果
 */
@Slf4j
@Component
public class ExecuteSqlQueryTool implements BuiltinToolProvider {

    // 使用延迟初始化，避免在构造函数中调用 SpringUtils.getBean()
    private DataSource getDataSource() {
        return SpringUtils.getBean(DataSource.class);
    }

    /**
     * 执行 SELECT SQL 查询
     * 只允许执行 SELECT 查询，防止恶意的数据修改操作
     *
     * @param sql 要执行的 SELECT SQL 语句，例如：SELECT * FROM sys_user
     * @return 包含查询结果的字符串
     */
    @Tool("Execute a SELECT SQL query and return the results. Example: SELECT * FROM sys_user")
    public String executeSql(String sql) {
        // 2. 手动推入数据源上下文
//        DynamicDataSourceContextHolder.push("agent");
        if (sql == null || sql.trim().isEmpty()) {
            return "Error: SQL query cannot be empty";
        }

        // 只允许执行 SELECT 查询，防止恶意操作
        String upperSql = sql.trim().toUpperCase();
        if (!upperSql.startsWith("SELECT")) {
            return "Error: Only SELECT queries are allowed for security reasons";
        }

        // 校验表白名单：未配置表时直接拒绝，已配置则校验 SQL 中引用的表
        TableSchemaManager schemaManager = SpringUtils.getBean(TableSchemaManager.class);
        List<String> allowedTables = schemaManager.getAllowedTableNames();
        if (allowedTables.isEmpty()) {
            return "Error: 当前未配置可查询的数据库表，无法执行任何SQL查询。请联系管理员配置 AGENT_ALLOWED_TABLES";
        }
        Set<String> allowedSet = allowedTables.stream()
                .map(String::toLowerCase)
                .collect(Collectors.toSet());
        Set<String> referencedTables = extractTableNames(upperSql);
        for (String table : referencedTables) {
            if (!allowedSet.contains(table.toLowerCase())) {
                return "Error: 表 " + table + " 不在允许查询的表列表中。允许查询的表: " + String.join(", ", allowedTables);
            }
        }

        try {
            DataSource dataSource = getDataSource();
            if (dataSource == null) {
                return "Error: Database datasource not configured";
            }

            try (Connection connection = dataSource.getConnection()) {
                // 租户隔离：强制为租户表注入 tenant_id 条件（解析失败 fail-closed 拒绝执行）
                String tenantSafeSql = enforceTenantIsolation(sql, connection);
                if (tenantSafeSql == null) {
                    return "Error: SQL 无法解析，为防止租户越权已拒绝执行。请使用标准 SELECT 语法";
                }

                try (PreparedStatement preparedStatement = connection.prepareStatement(tenantSafeSql);
                     ResultSet resultSet = preparedStatement.executeQuery()) {

                    ResultSetMetaData metaData = resultSet.getMetaData();

                    List<Map<String, Object>> results = new ArrayList<>();
                    int columnCount = metaData.getColumnCount();

                    // 获取列名
                    List<String> columnNames = new ArrayList<>();
                    for (int i = 1; i <= columnCount; i++) {
                        columnNames.add(metaData.getColumnName(i));
                    }

                    // 获取数据行，限制最多1000行以防止内存溢出
                    int maxRows = 1000;
                    while (resultSet.next() && results.size() < maxRows) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 1; i <= columnCount; i++) {
                            row.put(columnNames.get(i - 1), resultSet.getObject(i));
                        }
                        results.add(row);
                    }

                    return formatResults(results, columnNames);
                }
            }
        } catch (Exception e) {
            log.error("Error executing SQL: {}", sql, e);
            // 3. 必须在 finally 中清除上下文，防止污染其他请求
            DynamicDataSourceContextHolder.clear();
            return "Error: " + e.getMessage();
        } finally {
            // 3. 必须在 finally 中清除上下文，防止污染其他请求
            DynamicDataSourceContextHolder.clear();
        }
    }

    /** 表是否含 tenant_id 列的元数据缓存（key: 小写表名） */
    private final Map<String, Boolean> tenantColumnCache = new ConcurrentHashMap<>();

    /**
     * 租户隔离：解析 SQL 并为所有含 tenant_id 列的表强制追加 tenant_id = 当前租户 条件。
     *
     * <p>该工具直连 DataSource，绕过了 MyBatis-Plus 租户插件，必须在此补偿租户过滤，
     * 否则 LLM 生成的 SQL 不带 tenant_id 时会造成跨租户数据越权。
     *
     * @return 注入后的 SQL；租户未启用时原样返回；解析失败返回 null（fail-closed）
     */
    private String enforceTenantIsolation(String sql, Connection connection) {
        String tenantId = TenantHelper.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return sql;
        }
        try {
            Statement stmt = CCJSqlParserUtil.parse(sql);
            if (!(stmt instanceof Select select)) {
                return null;
            }
            boolean[] changed = {false};
            processSelect(select, tenantId, connection, changed);
            return changed[0] ? select.toString() : sql;
        } catch (Exception e) {
            log.warn("Tenant isolation injection failed, rejecting SQL: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 递归处理各级 SELECT（含 UNION 与括号子查询），为 FROM/JOIN 表注入租户条件。
     */
    private void processSelect(Select select, String tenantId, Connection connection, boolean[] changed) {
        if (select instanceof PlainSelect ps) {
            processFromItem(ps.getFromItem(), ps, tenantId, connection, changed);
            List<Join> joins = ps.getJoins();
            if (joins != null) {
                for (Join join : joins) {
                    processFromItem(join.getRightItem(), ps, tenantId, connection, changed);
                }
            }
        } else if (select instanceof SetOperationList operationList) {
            for (Select item : operationList.getSelects()) {
                processSelect(item, tenantId, connection, changed);
            }
        } else if (select instanceof ParenthesedSelect parenthesed) {
            processSelect(parenthesed.getSelect(), tenantId, connection, changed);
        }
    }

    private void processFromItem(FromItem item, PlainSelect ps, String tenantId, Connection connection, boolean[] changed) {
        if (item instanceof Table table) {
            if (tableHasTenantColumn(connection, table.getName())) {
                String ref = table.getAlias() != null ? table.getAlias().getName() : table.getFullyQualifiedName();
                EqualsTo condition = new EqualsTo(new Column(ref + ".tenant_id"), new StringValue(tenantId));
                ps.setWhere(ps.getWhere() == null ? condition : new AndExpression(ps.getWhere(), condition));
                changed[0] = true;
            }
        } else if (item instanceof ParenthesedSelect parenthesed) {
            processSelect(parenthesed.getSelect(), tenantId, connection, changed);
        } else if (item instanceof SetOperationList operationList) {
            for (Select subItem : operationList.getSelects()) {
                processSelect(subItem, tenantId, connection, changed);
            }
        }
    }

    /**
     * 通过 JDBC 元数据判断表是否含 tenant_id 列（结果缓存）。
     * 元数据不可用时按"含租户列"处理（fail-closed）。
     */
    private boolean tableHasTenantColumn(Connection connection, String tableName) {
        String simple = tableName.replace("`", "").trim();
        if (simple.contains(".")) {
            simple = simple.substring(simple.lastIndexOf('.') + 1);
        }
        String key = simple.toLowerCase();
        return tenantColumnCache.computeIfAbsent(key, t -> {
            try (ResultSet rs = connection.getMetaData().getColumns(null, null, t, "tenant_id")) {
                return rs.next();
            } catch (Exception e) {
                log.warn("Failed to inspect tenant column for table {}: {}", t, e.getMessage());
                return Boolean.TRUE;
            }
        });
    }

    /**
     * 从 SQL 中提取引用的表名（FROM / JOIN 后的标识符）
     * 覆盖 FROM t1, t2 / FROM t1 JOIN t2 / FROM `t1` 等常见写法
     */
    private Set<String> extractTableNames(String upperSql) {
        Set<String> tables = new java.util.HashSet<>();
        // 匹配 FROM 或 JOIN 后面的表名（支持反引号包裹）
        Pattern pattern = Pattern.compile("(?:FROM|JOIN)\\s+`?([A-Z0-9_]+)`?", Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(upperSql);
        while (matcher.find()) {
            tables.add(matcher.group(1));
        }
        return tables;
    }

    /**
     * 格式化查询结果
     * 返回清晰的表格格式，展示关键数据
     */
    private String formatResults(List<Map<String, Object>> results, List<String> columnNames) {
        if (results.isEmpty()) {
            return "Query executed successfully, but no results returned";
        }

        StringBuilder result = new StringBuilder();

        // 限制显示的列数和行数，避免输出过大
        int displayCols = Math.min(columnNames.size(), 8);  // 最多显示8列
        int displayRows = Math.min(results.size(), 10);     // 最多显示10行

        List<String> displayColumns = columnNames.subList(0, displayCols);

        // 构建表头
        result.append("| ");
        for (String col : displayColumns) {
            result.append(formatColumnName(col)).append(" | ");
        }
        result.append("\n");

        // 构建分隔线
        result.append("|");
        for (int i = 0; i < displayCols; i++) {
            result.append(" --- |");
        }
        result.append("\n");

        // 构建数据行
        for (int i = 0; i < displayRows; i++) {
            result.append("| ");
            Map<String, Object> row = results.get(i);
            for (String column : displayColumns) {
                Object value = row.get(column);
                String displayValue = formatValue(value);
                result.append(displayValue).append(" | ");
            }
            result.append("\n");
        }

        // 统计信息
        result.append("\n").append("Total: ").append(results.size()).append(" rows");
        if (displayRows < results.size()) {
            result.append(" (displayed ").append(displayRows).append(" rows)");
        }
        if (displayCols < columnNames.size()) {
            result.append("\nColumns: ").append(displayCols).append(" / ").append(columnNames.size());
        }

        log.info("Successfully executed SQL query, returned {} rows", results.size());
        return result.toString();
    }

    /**
     * 格式化列名，使其更易读
     */
    private String formatColumnName(String columnName) {
        // 将下划线替换为空格，首字母大写
        String formatted = columnName.replace("_", " ");
        if (formatted.length() > 15) {
            return formatted.substring(0, 12) + "...";
        }
        return formatted;
    }

    /**
     * 格式化单个值，适合表格显示
     */
    private String formatValue(Object value) {
        if (value == null) {
            return "-";
        }
        String str = value.toString();
        // 限制列宽以保持表格整洁，长文本截断
        if (str.length() > 20) {
            return str.substring(0, 17) + "...";
        }
        return str;
    }

    @Override
    public String getToolName() {
        return "execute_sql_query";
    }

    @Override
    public String getDisplayName() {
        return "执行SQL查询";
    }

    @Override
    public String getDescription() {
        return "Execute a SELECT SQL query and return the results. Example: SELECT * FROM sys_user";
    }
}
