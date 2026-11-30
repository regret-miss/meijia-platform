package org.ruoyi.nail.measure;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.exception.ServiceException;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.handprofile.HandProfileTypes;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

import static org.ruoyi.nail.measure.MeasureTypes.*;

/**
 * 测量任务服务：create（幂等 + 照片归属 + 照片同意）/ get（轮询）/ confirm（advisory → 确认态）。
 * 红线（§5.3）：AI 结果永远 advisory；pixelsPerMM 换算唯一入口在后端；本服务不做任何订单写入。
 */
@Service
@RequiredArgsConstructor
public class MeasureService {
    private final MeasureRepository repo;
    private final MeasureConfiguration.Properties config;
    private final ConsumerConsentService consents;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;

    public void enabled() {
        if (!config.isEnabled()) throw new ServiceException("AI 测量暂未启用");
    }

    @Transactional
    public TaskView create(Owner owner, String requestId, Create input) {
        enabled();
        String key = NailRequestIds.requireValid(requestId);
        if (input.mode() == Mode.MANUAL && input.calibration() == null) {
            throw new ServiceException("手动校准模式需要提供已知长度线段");
        }
        repo.lockConsumer(owner);
        String hash = digest(owner.consumerId() + ":" + write(input));
        // 租户行串行化准入与幂等判定，含并发请求（与 experience 同一口径）
        jdbc.queryForObject("SELECT tenant_id FROM sys_tenant WHERE tenant_id=? FOR UPDATE", String.class, owner.tenantId());
        Task existing = repo.byRequest(owner.tenantId(), key);
        if (existing != null) {
            if (!hash.equals(existing.getRequestHash())) throw new ServiceException("请求标识已用于其他测量参数");
            return view(requireTask(owner, existing.getId()));
        }
        consents.requirePhotoConsent(owner.consumerId());
        Long photoOwner = repo.photoOwner(owner.tenantId(), input.photoId());
        if (photoOwner == null || !photoOwner.equals(owner.consumerId())) {
            throw new ServiceException("照片不存在或无权访问");
        }
        if (active(owner.tenantId()) >= config.getMaxActivePerTenant()) {
            throw new ServiceException("正在处理的测量较多，请稍后重试");
        }
        Task t = new Task();
        t.setId(UUID.randomUUID().toString());
        t.setTenantId(owner.tenantId());
        t.setConsumerId(owner.consumerId());
        t.setPhotoId(input.photoId());
        t.setRequestId(key);
        t.setRequestHash(hash);
        t.setMode(input.mode());
        t.setConfigJson(write(input));
        repo.insert(t);
        repo.audit(t, "CREATED", input.mode().name());
        return view(repo.get(owner.tenantId(), t.getId()));
    }

    public Task requireTask(Owner owner, String id) {
        enabled();
        Task t = repo.get(owner.tenantId(), id);
        if (t == null || !owner.consumerId().equals(t.getConsumerId())) throw new ServiceException("测量任务不存在或无权访问");
        return t;
    }

    public TaskView get(Owner owner, String id) {
        return view(requireTask(owner, id));
    }

    public TaskView view(Task t) {
        return new TaskView(t.getId(), t.getPhotoId(), t.getMode(), t.getStatus(), t.getProgress(),
                t.getResultJson(), t.getConfirmedJson(), t.getConfirmedAt(), false, message(t), t.getStartedAt());
    }

    private String message(Task t) {
        if (t.getErrorCode() != null) {
            return switch (t.getErrorCode()) {
                case "MODEL_UNAVAILABLE" -> "AI 测量模型未就绪，请稍后重试";
                case "PHOTO_UNAVAILABLE" -> "照片已失效或被删除，请重新上传后再测";
                case "NO_DETECTION" -> "未在照片中检出指甲，请在自然光下重拍（五指入镜、避免遮挡）";
                default -> "测量未能完成，请稍后重试";
            };
        }
        return switch (t.getStatus()) {
            case QUEUED, RUNNING -> "正在测量…";
            case DONE -> t.getConfirmedAt() == null ? "测量完成，结果仅供参考，请逐指确认" : "已确认，可继续选码下单";
            default -> "测量任务已结束";
        };
    }

    private int active(String tenant) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM nail_measure_task WHERE tenant_id=? AND status IN ('QUEUED','RUNNING')",
                Integer.class, tenant);
    }

    /**
     * 确认：advisory → 用户确认态（§5.3）。只做确认记录与审计，不写订单；
     * 一次确认的甲数 1~10、甲面不得重复；最终用于下单的十指快照仍由手部档案域把关。
     *
     * <p><b>重放幂等</b>：客户端按 X-Request-Id 重试是常态（网络超时后无法判断是否已成功）。
     * 已确认且提交内容与首次完全一致时按成功返回原任务，只有内容不同才判冲突——
     * 否则用户会在"其实已经成功"的情况下看到一个报错。
     */
    @Transactional
    public TaskView confirm(Owner owner, String requestId, Confirm input) {
        enabled();
        NailRequestIds.requireValid(requestId);
        repo.lockConsumer(owner);
        Task t = requireTask(owner, input.taskId());
        if (t.getStatus() != Status.DONE || t.getResultJson() == null) throw new ServiceException("测量尚未完成，无法确认");
        Set<HandProfileTypes.Finger> seen = EnumSet.noneOf(HandProfileTypes.Finger.class);
        for (SizeInput size : input.sizes()) {
            if (!seen.add(size.finger())) throw new ServiceException("甲面重复：" + size.finger());
        }
        if (t.getConfirmedAt() != null) {
            if (sameSizes(t.getConfirmedJson(), input.sizes())) return view(t);
            throw new ServiceException("该任务已确认过其他尺寸，请刷新后查看");
        }
        String confirmed = write(input.sizes());
        if (!repo.confirm(t, confirmed)) throw new ServiceException("任务状态已变化，请刷新后重试");
        repo.audit(t, "CONFIRMED", input.sizes().size() + " sizes");
        // 回读持久化状态再投影：DATETIME(3) 只存到毫秒，直接用内存里的时间会让
        // "首次确认"与"重放/轮询"返回不同的 confirmedAt —— 同一接口两次调用必须一致。
        return view(repo.get(owner.tenantId(), t.getId()));
    }

    /** 与已确认内容比对：按甲面配对、BigDecimal 用 compareTo（12.3 与 12.30 视为同一尺寸）。 */
    private boolean sameSizes(String storedJson, List<SizeInput> submitted) {
        if (storedJson == null) return false;
        List<SizeInput> stored = read(storedJson, new TypeReference<List<SizeInput>>() {});
        if (stored.size() != submitted.size()) return false;
        Map<HandProfileTypes.Finger, SizeInput> byFinger = new HashMap<>();
        for (SizeInput size : stored) byFinger.put(size.finger(), size);
        for (SizeInput size : submitted) {
            SizeInput other = byFinger.get(size.finger());
            if (other == null) return false;
            if (other.widthMm().compareTo(size.widthMm()) != 0) return false;
            if (other.lengthMm().compareTo(size.lengthMm()) != 0) return false;
        }
        return true;
    }

    public String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("测量数据序列化失败");
        }
    }

    <T> T read(String value, Class<T> type) {
        try {
            return json.readValue(value, type);
        } catch (Exception e) {
            throw new IllegalStateException("测量数据已损坏");
        }
    }

    <T> T read(String value, TypeReference<T> type) {
        try {
            return json.readValue(value, type);
        } catch (Exception e) {
            throw new IllegalStateException("测量数据已损坏");
        }
    }

    static String digest(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
