package org.ruoyi.nail.measure;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.nail.handprofile.HandPhotoImage;
import org.ruoyi.nail.handprofile.HandProfileStorage;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.awt.image.BufferedImage;
import java.util.*;
import java.util.concurrent.*;

import static org.ruoyi.nail.measure.MeasureGeometry.*;
import static org.ruoyi.nail.measure.MeasureTypes.*;

/**
 * 测量 worker（形态对齐 ExperienceWorker）：定时抢任务 → 读对象存储里的照片 →
 * EXIF 校正 + RF-DETR 前向 + min-area rect → 毫米换算（pixelsPerMM 唯一来源在后端）→ 结果落库。
 * 单阶段管线：QUEUED 一次跑完到 DONE/FAILED_FINAL，无外部供应商所以不需要多状态机。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MeasureWorker {
    private final MeasureRepository repo;
    private final MeasureService service;
    private final MeasureConfiguration.Properties config;
    private final HandProfileStorage storage;
    private final PlatformTransactionManager transactions;
    private final Semaphore slots = new Semaphore(2);
    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "nail-measure");
        t.setDaemon(true);
        return t;
    });

    /** 模型会话懒加载：模型文件可能晚于服务上线，首次用到才建；失败不重试加载直到进程重启。 */
    private volatile MeasureDecoder decoder;
    private final Object decoderLock = new Object();

    @Scheduled(fixedDelayString = "${nail.measure.poll-ms:500}")
    public void tick() {
        if (!config.isEnabled()) return;
        for (Task t : repo.due()) {
            if (!slots.tryAcquire()) break;
            if (!repo.claim(t)) {
                slots.release();
                continue;
            }
            try {
                executor.execute(() -> {
                    try {
                        process(t);
                    } finally {
                        slots.release();
                    }
                });
            } catch (RejectedExecutionException e) {
                slots.release();
                repo.save(t, 5);
            }
        }
    }

    public void process(Task t) {
        try {
            ResultView result = run(t);
            t.setProgress(100);
            t.setResultJson(service.write(result));
            t.setStatus(Status.DONE);
            finish(t, 0);
            repo.audit(t, "COMPLETED", result.nails().size() + " detections");
        } catch (Exception failure) {
            String code = failure.getMessage() != null && failure.getMessage().matches("[A-Z_]{1,64}")
                    ? failure.getMessage() : "PROCESSING_FAILED";
            // 业务性失败（照片没了/没检出甲/模型没就绪）再跑也一样，直接定终态；
            // 其它（IO 抖动、内存吃紧、连接被断）退避重试几次，避免一次瞬时故障把用户的测量判死。
            boolean terminal = TERMINAL_FAILURES.contains(code);
            if (!terminal && t.getRetryCount() < config.getMaxRetries()) {
                t.setRetryCount(t.getRetryCount() + 1);
                t.setErrorCode(code);
                t.setStatus(Status.QUEUED);
                t.setProgress(0);
                finish(t, 5 * t.getRetryCount());
                repo.audit(t, "RETRY", code);
                log.warn("measure task {} retry {}/{} after {}", t.getId(), t.getRetryCount(),
                        config.getMaxRetries(), code, failure);
                return;
            }
            t.setErrorCode(code);
            t.setStatus(Status.FAILED_FINAL);
            t.setProgress(100);
            finish(t, 0);
            repo.audit(t, "FAILED", code);
            log.warn("measure task {} ended with {}", t.getId(), code, failure);
        }
    }

    /** 重试没有意义的错误码：再跑一次的结果不会变。 */
    private static final Set<String> TERMINAL_FAILURES =
            Set.of("PHOTO_UNAVAILABLE", "NO_DETECTION", "MODEL_UNAVAILABLE");

    private ResultView run(Task t) throws Exception {
        Create input = service.read(t.getConfigJson(), Create.class);
        // 有效/未过期/归属三个条件在 SQL 里判完，这里只面对 null（见 MeasureRepository.usablePhotoKey）
        String objectKey = repo.usablePhotoKey(t.getTenantId(), t.getPhotoId(), t.getConsumerId());
        if (objectKey == null) throw new IllegalStateException("PHOTO_UNAVAILABLE");
        byte[] bytes = storage.read(objectKey, HandPhotoImage.MAX_BYTES);
        if (bytes == null || bytes.length == 0) throw new IllegalStateException("PHOTO_UNAVAILABLE");

        BufferedImage image = MeasureDecoder.readImage(bytes);
        Double pixelsPerMm = input.calibration() == null ? null : pixelsPerMm(
                input.calibration().x1(), input.calibration().y1(),
                input.calibration().x2(), input.calibration().y2(), input.calibration().knownMm());

        List<MeasureDecoder.Detection> detections = new ArrayList<>(decoder().detect(image));
        if (detections.isEmpty()) throw new IllegalStateException("NO_DETECTION");
        detections.sort(Comparator.comparingDouble((MeasureDecoder.Detection d) -> d.score).reversed());
        if (detections.size() > config.getMaxDetections()) {
            detections = detections.subList(0, config.getMaxDetections());
        }

        List<String> flags = new ArrayList<>();
        List<NailView> nails = new ArrayList<>();
        int index = 0;
        for (MeasureDecoder.Detection d : detections) {
            Rect rect = minAreaRect(d.mask, d.maskWidth, d.maskHeight);
            if (rect == null || rect.minSide() <= 0) continue;
            Double widthMm = pixelsPerMm == null ? null : round2(rect.minSide() / pixelsPerMm);
            Double lengthMm = pixelsPerMm == null ? null : round2(rect.maxSide() / pixelsPerMm);
            if (widthMm != null && (widthMm < NAIL_WIDTH_MIN_MM || widthMm > NAIL_WIDTH_MAX_MM)) {
                if (!flags.contains("WIDTH_OUT_OF_RANGE")) flags.add("WIDTH_OUT_OF_RANGE");
            }
            nails.add(new NailView(index++, round3(d.score),
                    List.of((double) d.box[0], (double) d.box[1], (double) d.box[2], (double) d.box[3]),
                    round3(rect.minSide()), round3(rect.maxSide()), round3(rect.angleDeg()),
                    widthMm, lengthMm,
                    64, 64,
                    maskBits(d.mask, d.maskWidth, d.maskHeight, d.box, image.getWidth(), image.getHeight(), 64),
                    d.maskArea()));
        }
        if (nails.isEmpty()) throw new IllegalStateException("NO_DETECTION");
        if (pixelsPerMm == null) flags.add("NEEDS_CALIBRATION");
        return new ResultView(image.getWidth(), image.getHeight(), pixelsPerMm,
                pixelsPerMm == null, List.copyOf(flags), List.copyOf(nails));
    }

    private MeasureDecoder decoder() throws Exception {
        MeasureDecoder local = decoder;
        if (local != null) return local;
        synchronized (decoderLock) {
            if (decoder == null) {
                try {
                    decoder = new MeasureDecoder(java.nio.file.Path.of(config.getModelPath()),
                            (float) config.getScoreThreshold());
                } catch (Exception e) {
                    // 模型文件缺失/损坏按业务失败出账，不让 worker 线程反复撞 IO
                    throw new IllegalStateException("MODEL_UNAVAILABLE");
                }
            }
            return decoder;
        }
    }

    /** §4 L2 只复用分割会话，不建立测量任务或写入毫米尺寸。 */
    public List<MeasureDecoder.Detection> detectForTryon(BufferedImage image) throws Exception {
        if (!config.isEnabled()) throw new IllegalStateException("MODEL_UNAVAILABLE");
        return decoder().detect(image);
    }

    private static double round2(double value) { return Math.round(value * 100) / 100.0; }
    private static double round3(double value) { return Math.round(value * 1000) / 1000.0; }

    private void finish(Task t, int delay) {
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            if (!repo.save(t, delay)) tx.setRollbackOnly();
        });
    }

    @PreDestroy
    public void close() {
        executor.shutdown();
        try {
            if (decoder != null) decoder.close();
        } catch (Exception ignored) {
        }
    }
}
