package org.ruoyi.nail.measure;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.handprofile.HandProfileStorage;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.ruoyi.nail.measure.MeasureTypes.*;

/**
 * 测量链的端到端集成测试（真模型 + 真照片 + 真 MySQL）：
 * V069 建表 → 建任务（幂等 + 照片归属）→ worker 跑 RF-DETR 解码 → 几何/毫米结果 → confirm 落确认态。
 *
 * <p>门控两个系统属性（沿用本模块既有惯例）：
 * <ul>
 *   <li>{@code -Dnail.test.mysql=true}：需要 Docker（testcontainers MySQL）</li>
 *   <li>{@code -Dnail.test.measure.model=<onnx 路径>}：缺失时整个类跳过，不拖累常规构建</li>
 * </ul>
 * 照片目录默认 {@code G:\desktop\nail}，可用 {@code -Dnail.test.measure.photoDir=} 覆盖；
 * 取目录内排序后的第一张 jpg（确定性，且不依赖具体文件名）。
 */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
@EnabledIfSystemProperty(named = "nail.test.measure.model", matches = ".+")
class MeasureChainMySqlTest {
    static IsolatedMySqlDatabase db;
    static JdbcTemplate jdbc;
    static MeasureRepository repo;
    static MeasureService service;
    static MeasureWorker worker;
    static MemoryStorage storage;
    static TransactionTemplate tx;
    static final Owner ALICE = new Owner("tenant-a", 101L, 0L);
    static final Owner BOB = new Owner("tenant-a", 102L, 0L);
    /** 1000px 对应 85.6mm（银行卡宽），标定后 pixelsPerMm = 11.682…，便于断言换算链路。 */
    static final Calibration CALIBRATION = new Calibration(100, 100, 1100, 100, 85.6);
    static byte[] photo;

    static String key() { return UUID.randomUUID().toString(); }

    @BeforeAll static void init() throws Exception {
        Path source = Path.of(System.getProperty("nail.test.measure.photoDir", "G:\\desktop\\nail"));
        try (var files = Files.list(source)) {
            photo = Files.readAllBytes(files.filter(p -> p.toString().endsWith(".jpg")).sorted().findFirst().orElseThrow());
        }
        db = IsolatedMySqlDatabase.start();
        jdbc = new JdbcTemplate(db.dataSource());
        new ResourceDatabasePopulator(
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V046__hand_profile_versioning.sql")),
                new FileSystemResource(Path.of("../../docs/script/sql/nail/V069__measure_task.sql")))
                .execute(db.dataSource());
        jdbc.execute("CREATE TABLE sys_tenant (tenant_id VARCHAR(20) PRIMARY KEY)");
        jdbc.update("INSERT INTO sys_tenant VALUES ('tenant-a'),('tenant-b')");
        jdbc.execute("CREATE TABLE nail_consumer (id BIGINT PRIMARY KEY,status VARCHAR(20),session_epoch BIGINT DEFAULT 0,version INT DEFAULT 0)");
        jdbc.update("INSERT INTO nail_consumer(id,status) VALUES (101,'ACTIVE'),(102,'ACTIVE')");

        repo = new MeasureRepository(jdbc);
        var props = new MeasureConfiguration.Properties();
        props.setEnabled(true);
        props.setMaxActivePerTenant(20);
        props.setModelPath(System.getProperty("nail.test.measure.model"));
        // 同意链已在 HandProfileMySqlTest 覆盖，这里只关心测量链本身
        var consents = mock(ConsumerConsentService.class);
        service = new MeasureService(repo, props, consents,
                new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules(), jdbc);
        storage = new MemoryStorage();
        tx = new TransactionTemplate(new DataSourceTransactionManager(db.dataSource()));
        worker = new MeasureWorker(repo, service, props, storage, new DataSourceTransactionManager(db.dataSource()));
    }

    @AfterAll static void close() {
        if (worker != null) worker.close();
        if (db != null) db.close();
    }

    @BeforeEach void clean() {
        for (String table : List.of("nail_measure_audit", "nail_measure_task", "nail_hand_photo",
                "nail_hand_object", "nail_hand_profile")) jdbc.update("DELETE FROM " + table);
        storage.objects.clear();
    }

    /** 直接造一行"已上传的照片"：档案 + 对象（ACTIVE、未过期）+ 照片，字节放内存存储。 */
    Long givenPhoto(long consumerId) {
        jdbc.update("INSERT INTO nail_hand_profile(id,tenant_id,consumer_id) VALUES (9001,'tenant-a',?)", consumerId);
        jdbc.update("INSERT INTO nail_hand_object(id,tenant_id,consumer_id,object_key,status,expires_at) "
                + "VALUES (9002,'tenant-a',?, 'hand/9002.jpg','ACTIVE',DATE_ADD(NOW(3),INTERVAL 30 DAY))", consumerId);
        jdbc.update("INSERT INTO nail_hand_photo(id,tenant_id,profile_id,hand_side,active,sha256,byte_size,width,height,quality_hint) "
                + "VALUES (9002,'tenant-a',9001,'LEFT',1,REPEAT('a',64),?,0,0,'CHECK_ALL_FIVE_FINGERS')", photo.length);
        storage.objects.put("hand/9002.jpg", photo);
        return 9002L;
    }

    private TaskView createAndRun(Owner owner, Mode mode, Calibration calibration) {
        var created = tx.execute(s -> service.create(owner, key(), new Create(9002L, mode, calibration)));
        var task = repo.get(owner.tenantId(), created.taskId());
        assertTrue(repo.claim(task), "worker 应能抢到租约");
        worker.process(task);
        return service.get(owner, created.taskId());
    }

    @Test
    @DisplayName("真照片 + 拖线标定 → 出毫米结果，且毫米与像素严格同源")
    void realPhotoProducesCalibratedMillimetres() throws Exception {
        givenPhoto(101L);
        var view = createAndRun(ALICE, Mode.MANUAL, CALIBRATION);

        assertEquals(Status.DONE, view.status(), "失败原因：" + view.message());
        assertNotNull(view.resultJson());
        var result = new com.fasterxml.jackson.databind.ObjectMapper().readValue(view.resultJson(), ResultView.class);
        double expectedPixelsPerMm = Math.hypot(1000, 0) / 85.6;
        assertEquals(expectedPixelsPerMm, result.pixelsPerMm(), 1e-6, "pixelsPerMm 只能由后端从用户线段算出");
        assertFalse(result.needsCalibration());
        assertFalse(result.flags().contains("NEEDS_CALIBRATION"));

        assertFalse(result.nails().isEmpty(), "真实照片应至少检出一枚指甲");
        // 诊断输出：排障时要一眼看到"这张照片检出了几枚、像素多大"
        System.out.printf("[measure] %dB 真照片 → 检出 %d 枚 | 原图 %d×%d | pixelsPerMm=%.4f | 首枚 %.1f×%.1f px%n",
                photo.length, result.nails().size(), result.imageWidth(), result.imageHeight(),
                result.pixelsPerMm(), result.nails().get(0).widthPx(), result.nails().get(0).lengthPx());
        for (var nail : result.nails()) {
            assertTrue(nail.score() > 0 && nail.score() <= 1);
            assertTrue(nail.widthPx() > 0 && nail.lengthPx() > 0);
            assertEquals(64 * 64, nail.maskWidth() * nail.maskHeight());
            assertEquals(512, Base64.getDecoder().decode(nail.maskBits()).length, "64×64 位图应打包为 512 字节");
            assertTrue(nail.maskAreaPx() > 0, "mask 必须有前景像素");
            // 毫米必须严格等于"像素 ÷ 后端标定"，不允许前端参与换算
            assertEquals(nail.widthPx() / result.pixelsPerMm(), nail.widthMm(), 0.01);
            assertEquals(nail.lengthPx() / result.pixelsPerMm(), nail.lengthMm(), 0.01);
        }
    }

    @Test
    @DisplayName("不带标定 → 只给几何并要求前端补标定，不给毫米")
    void withoutCalibrationReturnsGeometryAndAsksForCalibration() throws Exception {
        givenPhoto(101L);
        var view = createAndRun(ALICE, Mode.HIGH_PRECISION, null);

        assertEquals(Status.DONE, view.status(), "失败原因：" + view.message());
        var result = new com.fasterxml.jackson.databind.ObjectMapper().readValue(view.resultJson(), ResultView.class);
        assertNull(result.pixelsPerMm());
        assertTrue(result.needsCalibration());
        assertTrue(result.flags().contains("NEEDS_CALIBRATION"));
        assertFalse(result.nails().isEmpty());
        assertTrue(result.nails().stream().allMatch(n -> n.widthMm() == null && n.lengthMm() == null),
                "没有标定就不该出现任何毫米值");
    }

    @Test
    @DisplayName("别人的照片不能拿来测（越权在 create 就被拦，且不留任务行）")
    void foreignConsumerCannotMeasureSomeoneElsesPhoto() {
        givenPhoto(101L);
        assertThrows(org.ruoyi.common.core.exception.ServiceException.class,
                () -> tx.execute(s -> service.create(BOB, key(), new Create(9002L, Mode.MANUAL, CALIBRATION))));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM nail_measure_task", Integer.class));
    }

    @Test
    @DisplayName("照片过期 → 任务以 PHOTO_UNAVAILABLE 收尾，不产出半成品结果")
    void expiredPhotoEndsTaskAsUnavailable() {
        givenPhoto(101L);
        jdbc.update("UPDATE nail_hand_object SET expires_at='2000-01-01' WHERE id=9002");
        var view = createAndRun(ALICE, Mode.MANUAL, CALIBRATION);
        assertEquals(Status.FAILED_FINAL, view.status());
        assertNull(view.resultJson());
        assertEquals("照片已失效或被删除，请重新上传后再测", view.message());
    }

    @Test
    @DisplayName("confirm 只生效一次：advisory → 确认态，重复确认与未完成确认都被拒")
    void confirmIsSingleShot() throws Exception {
        givenPhoto(101L);
        var created = tx.execute(s -> service.create(ALICE, key(), new Create(9002L, Mode.MANUAL, CALIBRATION)));

        var sizes = tenSizes("12.30", "18.20");
        assertThrows(RuntimeException.class,
                () -> tx.execute(s -> service.confirm(ALICE, key(), new Confirm(created.taskId(), sizes))),
                "未完成的任务不能确认");

        var task = repo.get("tenant-a", created.taskId());
        assertTrue(repo.claim(task));
        worker.process(task);
        var confirmed = tx.execute(s -> service.confirm(ALICE, key(), new Confirm(created.taskId(), sizes)));
        assertNotNull(confirmed.confirmedAt());
        assertNotNull(confirmed.confirmedJson());
        assertTrue(confirmed.confirmedJson().contains("RIGHT_LITTLE"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_measure_audit WHERE action='CONFIRMED'", Integer.class));
        assertThrows(RuntimeException.class,
                () -> tx.execute(s -> service.confirm(ALICE, key(), new Confirm(created.taskId(), tenSizes("13.00", "18.20")))),
                "换成别的尺寸再确认必须被拒");
    }

    @Test
    @DisplayName("confirm 重放幂等：同一批尺寸（含 12.3 与 12.30 这类写法差异）重试按成功返回")
    void confirmReplayIsIdempotent() throws Exception {
        givenPhoto(101L);
        var created = tx.execute(s -> service.create(ALICE, key(), new Create(9002L, Mode.MANUAL, CALIBRATION)));
        var task = repo.get("tenant-a", created.taskId());
        assertTrue(repo.claim(task));
        worker.process(task);

        var first = tx.execute(s -> service.confirm(ALICE, key(), new Confirm(created.taskId(), tenSizes("12.30", "18.20"))));
        assertNotNull(first.confirmedAt());
        // 客户端超时重试：同一个请求重发一次，必须成功返回原确认结果而不是报错
        var replay = tx.execute(s -> service.confirm(ALICE, key(), new Confirm(created.taskId(), tenSizes("12.30", "18.20"))));
        assertEquals(first.confirmedAt(), replay.confirmedAt());
        assertEquals(first.confirmedJson(), replay.confirmedJson());
        // 小数写法不同但数值相等（12.3 == 12.30）也算同一次确认
        var sameValue = tx.execute(s -> service.confirm(ALICE, key(), new Confirm(created.taskId(), tenSizes("12.3", "18.2"))));
        assertEquals(first.confirmedAt(), sameValue.confirmedAt());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_measure_audit WHERE action='CONFIRMED'", Integer.class),
                "重放不该再记一次确认审计");
    }

    @Test
    @DisplayName("瞬时故障退避重试，业务性失败直接定终态")
    void transientFailuresRetryAndTerminalOnesFailFast() throws Exception {
        givenPhoto(101L);
        // 存储读抛 IO 异常 → 非业务性 → 第一次应回到 QUEUED 并累计 retry_count
        storage.failingReads = true;
        var created = tx.execute(s -> service.create(ALICE, key(), new Create(9002L, Mode.MANUAL, CALIBRATION)));
        var task = repo.get("tenant-a", created.taskId());
        assertTrue(repo.claim(task));
        worker.process(task);
        var afterFirst = service.get(ALICE, created.taskId());
        assertEquals(Status.QUEUED, afterFirst.status(), "瞬时故障不该直接把任务判死");
        assertEquals(1, jdbc.queryForObject("SELECT retry_count FROM nail_measure_task WHERE id=?", Integer.class, created.taskId()));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_measure_audit WHERE action='RETRY'", Integer.class));

        // 重试用尽后落 FAILED_FINAL
        storage.failingReads = false;
        for (int attempt = 0; attempt < 3; attempt += 1) {
            var retry = repo.get("tenant-a", created.taskId());
            if (retry.getStatus() == Status.DONE || retry.getStatus() == Status.FAILED_FINAL) break;
            jdbc.update("UPDATE nail_measure_task SET next_run_at=NOW(3) WHERE id=?", created.taskId());
            storage.failingReads = true;
            assertTrue(repo.claim(retry));
            worker.process(retry);
        }
        assertEquals(Status.FAILED_FINAL, service.get(ALICE, created.taskId()).status());

        // 业务性失败（照片过期）一次就定终态，不浪费重试
        storage.failingReads = false;
        jdbc.update("UPDATE nail_hand_object SET expires_at='2000-01-01' WHERE id=9002");
        var second = tx.execute(s -> service.create(ALICE, key(), new Create(9002L, Mode.MANUAL, CALIBRATION)));
        var secondTask = repo.get("tenant-a", second.taskId());
        assertTrue(repo.claim(secondTask));
        worker.process(secondTask);
        assertEquals(Status.FAILED_FINAL, service.get(ALICE, second.taskId()).status());
        assertEquals(0, jdbc.queryForObject("SELECT retry_count FROM nail_measure_task WHERE id=?", Integer.class, second.taskId()));
    }

    private static java.util.List<SizeInput> tenSizes(String width, String length) {
        return Arrays.stream(org.ruoyi.nail.handprofile.HandProfileTypes.Finger.values())
                .map(f -> new SizeInput(f, new java.math.BigDecimal(width), new java.math.BigDecimal(length))).toList();
    }

    @Test
    @DisplayName("幂等：同一 X-Request-Id 复用任务，换个参数则报冲突")
    void createIsIdempotentPerRequestId() {
        givenPhoto(101L);
        String request = key();
        var first = tx.execute(s -> service.create(ALICE, request, new Create(9002L, Mode.MANUAL, CALIBRATION)));
        var again = tx.execute(s -> service.create(ALICE, request, new Create(9002L, Mode.MANUAL, CALIBRATION)));
        assertEquals(first.taskId(), again.taskId());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM nail_measure_task", Integer.class));
        assertThrows(RuntimeException.class,
                () -> tx.execute(s -> service.create(ALICE, request, new Create(9002L, Mode.HIGH_PRECISION, null))),
                "同一幂等键换参数应当被拒");
    }

    static class MemoryStorage implements HandProfileStorage {
        final Map<String, byte[]> objects = new ConcurrentHashMap<>();
        /** 模拟对象存储抖动：读抛非业务异常，用于验证退避重试而不是直接判死。 */
        volatile boolean failingReads;
        public void put(String key, byte[] bytes, String mime) { objects.put(key, bytes.clone()); }
        public byte[] read(String key, int maximumBytes) {
            if (failingReads) throw new IllegalStateException("object store unavailable");
            byte[] found = objects.get(key);
            return found == null ? null : found.clone();
        }
        public void delete(String key) { objects.remove(key); }
    }
}