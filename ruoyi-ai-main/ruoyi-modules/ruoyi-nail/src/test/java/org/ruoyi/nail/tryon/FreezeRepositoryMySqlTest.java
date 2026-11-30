package org.ruoyi.nail.tryon;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
@EnabledIfSystemProperty(named="nail.test.mysql",matches="true")
class FreezeRepositoryMySqlTest {
    static IsolatedMySqlDatabase db;static JdbcTemplate jdbc;static FreezeRepository repo;static TransactionTemplate tx;
    @BeforeAll static void init(){
        db=IsolatedMySqlDatabase.start();
        var original=(org.springframework.jdbc.datasource.DriverManagerDataSource)db.dataSource();
        // 会话时区+08、JDBC声明UTC、JVM本地时区，专门覆盖DATETIME裸值的跨时区退场。
        var dataSource=new org.springframework.jdbc.datasource.DriverManagerDataSource(original.getUrl()+"&sessionVariables=time_zone='%2B08:00'",original.getUsername(),original.getPassword());
        jdbc=new JdbcTemplate(dataSource);repo=new FreezeRepository(jdbc);tx=new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        new ResourceDatabasePopulator(new FileSystemResource("../../docs/script/sql/nail/V046__hand_profile_versioning.sql"),new FileSystemResource("../../docs/script/sql/nail/V070__tryon_freeze_task.sql")).execute(db.dataSource());
        jdbc.execute("CREATE TABLE nail_consumer(id BIGINT PRIMARY KEY,status VARCHAR(20))");jdbc.update("INSERT INTO nail_consumer VALUES (7,'ACTIVE')");
    }
    @AfterAll static void close(){if(db!=null)db.close();}
    static FreezeTypes.Task task(){
        var t=new FreezeTypes.Task();t.setId(UUID.randomUUID().toString());t.setTenantId("tenant-a");t.setConsumerId(7L);t.setObjectId(9L);t.setAssetId("asset-1");t.setRequestId(UUID.randomUUID().toString());t.setRequestHash("a".repeat(64));t.setSourceSha256("b".repeat(64));t.setStoredSha256("c".repeat(64));t.setImageWidth(720);t.setImageHeight(960);t.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusHours(1));t.setStatus(FreezeTypes.Status.QUEUED);return t;
    }
    @Test void durableLeaseIdempotencyOwnershipExpiryAndPrivacyCas(){
        repo.checkSchema();var t=task();tx.executeWithoutResult(s->{repo.lockQuota("tenant-a");repo.insert(t);});
        assertTrue(java.time.Duration.between(t.getExpiresAt(),repo.get("tenant-a",7L,t.getId()).getExpiresAt()).abs().compareTo(java.time.Duration.ofMillis(1))<=0);
        assertTrue(repo.active("tenant-a")>0);assertTrue(repo.due().stream().anyMatch(row->row.getId().equals(t.getId())));
        assertEquals(t.getId(),repo.byRequest("tenant-a",7L,t.getRequestId()).getId());assertNull(repo.get("tenant-a",8L,t.getId()));assertNull(repo.get("tenant-b",7L,t.getId()));
        var old=repo.get("tenant-a",7L,t.getId());assertTrue(repo.claim(t));assertFalse(repo.claim(old));
        t.setStatus(FreezeTypes.Status.DONE);t.setResultJson("{\"nails\":[]}");assertTrue(repo.save(t,0));
        var expired=task();repo.insert(expired);jdbc.update("UPDATE nail_tryon_freeze_task SET expires_at=DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 1 SECOND) WHERE id=?",expired.getId());repo.expire();
        assertEquals(FreezeTypes.Status.EXPIRED,repo.get("tenant-a",7L,expired.getId()).getStatus());assertFalse(repo.claim(expired));
        var pending=task();repo.insert(pending);assertTrue(repo.claim(pending));repo.cancelOwner(7L);
        pending.setStatus(FreezeTypes.Status.DONE);pending.setResultJson("{\"nails\":[]}");assertFalse(repo.save(pending,0),"账号擦除后迟到结果不得复活");
        assertNull(repo.get("tenant-a",7L,t.getId()).getResultJson());
    }
}
