package org.ruoyi.nail.reception.mapper;

import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class ConversationHistoryMySqlTest {
    static IsolatedMySqlDatabase db;
    static SqlSessionFactory sessions;

    @BeforeAll
    static void init() {
        db = IsolatedMySqlDatabase.start();
        var jdbc = new JdbcTemplate(db.dataSource());
        jdbc.execute("""
            CREATE TABLE nail_channel_message (
              id BIGINT PRIMARY KEY, tenant_id VARCHAR(20), channel_code VARCHAR(32),
              channel_user_id BIGINT, conversation_id BIGINT, direction VARCHAR(16),
              message_type VARCHAR(20), content TEXT, reply_to_message_id BIGINT,
              received_time DATETIME, create_time DATETIME, processed_status VARCHAR(24))
            """);
        String[] states = {"PROCESSED", "SENT", "PENDING_SEND", "SEND_FAILED", "PENDING", "PROCESSING"};
        for (int i = 0; i < states.length; i++) {
            jdbc.update("INSERT INTO nail_channel_message(id,tenant_id,conversation_id,direction,content,create_time,processed_status) VALUES (?,'tenant-a',1,?,?,'2026-09-12 12:00:00',?)",
                i + 1, i == 0 || i >= 4 ? "INBOUND" : "OUTBOUND", states[i], states[i]);
        }
        jdbc.update("INSERT INTO nail_channel_message(id,tenant_id,conversation_id,direction,content,create_time,processed_status) VALUES (99,'tenant-b',1,'OUTBOUND','other tenant','2026-09-12 12:00:00','SENT')");
        Configuration config = new Configuration(new Environment("test", new JdbcTransactionFactory(), db.dataSource()));
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(NailChannelMessageMapper.class);
        sessions = new SqlSessionFactoryBuilder().build(config);
    }

    @AfterAll static void close() { if (db != null) db.close(); }

    @Test void historyContainsOnlyCompletedExchangeFromTheRequestedTenant() {
        try (var session = sessions.openSession()) {
            var rows = session.getMapper(NailChannelMessageMapper.class)
                .selectRecentByConversation("tenant-a", 1L, 60);
            assertEquals(java.util.List.of("SENT", "PROCESSED"), rows.stream().map(row -> row.getContent()).toList());
        }
    }
}
