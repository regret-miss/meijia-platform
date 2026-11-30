package org.ruoyi.nail.reception.observability;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.trace.config.TraceProperties;
import org.ruoyi.common.trace.constant.TraceConstants;
import org.ruoyi.common.trace.core.TraceContext;
import org.ruoyi.common.trace.domain.TraceNode;
import org.ruoyi.common.trace.domain.TraceRun;
import org.ruoyi.common.trace.service.TraceRecordService;
import org.ruoyi.nail.reception.runtime.ReceptionAgentRuntime;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 接待链路 trace 桥：把美甲接待决策接入平台通用链路追踪（trace_run / trace_node），
 * 使接待运行的模型调用、耗时、失败原因能在平台 trace 页统一复盘。
 *
 * <p>设计约束：</p>
 * <ul>
 *   <li>traceId 复用 {@code ReceptionRun.requestId}，与接待审计表（reception_run）互相对应；</li>
 *   <li>trace 是旁路可观测能力——任何写入失败只记日志，绝不影响接待主流程；</li>
 *   <li>{@link TraceContext} 是线程级状态，{@link #finish} 必须 finally 清理，防止池化线程泄漏。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceptionTraceRecorder {

    public static final String BUSINESS_TYPE = "nail-reception";
    private static final String TRACE_NAME = "nail-reception-decide";
    private static final String NODE_NAME = "reception-decide";
    private static final String NODE_TYPE = "RECEPTION_DECIDE";

    private final TraceRecordService traceRecordService;
    private final TraceProperties traceProperties;

    /**
     * 开启一次接待决策 trace。
     *
     * @return 句柄；trace 未启用或写入失败时返回 null，调用方按禁用路径处理
     */
    public Handle start(String tenantId, Long conversationId, String traceId, String inputSummary) {
        if (!traceProperties.isEnabled()) {
            return null;
        }
        Handle handle = new Handle(traceId, System.currentTimeMillis());
        TraceRun run = new TraceRun();
        run.setTraceId(traceId);
        run.setTraceName(TRACE_NAME);
        run.setBusinessType(BUSINESS_TYPE);
        run.setBusinessId(conversationId == null ? null : String.valueOf(conversationId));
        run.setTenantId(tenantId);
        run.setStatus(TraceConstants.STATUS_RUNNING);
        run.setStartTime(new Date(handle.startMillis));
        run.setMetadata(inputSummary);
        try {
            traceRecordService.startRun(run);
            TraceContext.begin(traceId, BUSINESS_TYPE, run.getBusinessId(), null, tenantId);
            return handle;
        } catch (RuntimeException failure) {
            log.warn("Reception trace run start failed, traceId={}", traceId, failure);
            return null;
        }
    }

    /** 开始决策节点；返回 null 表示 trace 不可用（handle 为 null 或节点写入失败）。 */
    public NodeHandle beginNode(Handle handle, String inputSummary) {
        if (handle == null || TraceContext.getTraceId() == null) {
            return null;
        }
        return beginChildNode(NODE_NAME, NODE_TYPE, ReceptionAgentRuntime.class.getName(), "execute",
            inputSummary);
    }

    /** 结束决策节点并弹出节点栈。node 为 null 时为空操作。 */
    public void finishNode(Handle handle, NodeHandle node, String status, String outputSummary) {
        if (handle == null || node == null) {
            return;
        }
        try {
            traceRecordService.finishNode(handle.traceId, node.nodeId, status, null, outputSummary,
                new Date(), System.currentTimeMillis() - node.startMillis);
        } catch (RuntimeException failure) {
            log.warn("Reception trace node finish failed, traceId={}", handle.traceId, failure);
        } finally {
            TraceContext.popNode();
        }
    }

    /**
     * 分阶段子节点（Codex 事件流模式）：在活跃 trace 内开启一段命名阶段，
     * 记录分段耗时与输入/输出摘要。无活跃 trace 时为空操作，调用方无需判空。
     */
    public NodeHandle beginChildNode(String nodeName, String nodeType, String className,
                                     String methodName, String inputSummary) {
        String traceId = TraceContext.getTraceId();
        if (traceId == null) {
            return null;
        }
        NodeHandle node = new NodeHandle(UUID.randomUUID().toString().replace("-", ""),
            System.currentTimeMillis(), traceId);
        TraceNode record = new TraceNode();
        record.setTraceId(traceId);
        record.setNodeId(node.nodeId);
        record.setParentNodeId(TraceContext.currentNodeId());
        record.setDepth(TraceContext.depth());
        record.setNodeName(nodeName);
        record.setNodeType(nodeType);
        record.setClassName(className);
        record.setMethodName(methodName);
        record.setStatus(TraceConstants.STATUS_RUNNING);
        record.setStartTime(new Date(node.startMillis));
        record.setInputPayload(inputSummary);
        try {
            traceRecordService.startNode(record);
            TraceContext.pushNode(node.nodeId);
            return node;
        } catch (RuntimeException failure) {
            log.warn("Reception trace node start failed, traceId={}, nodeName={}", traceId, nodeName, failure);
            return null;
        }
    }

    /** 结束分阶段子节点（幂等，node 为 null 时为空操作）。 */
    public void finishChildNode(NodeHandle node, String status, String outputSummary) {
        if (node == null) {
            return;
        }
        try {
            traceRecordService.finishNode(node.traceId, node.nodeId, status, null, outputSummary,
                new Date(), System.currentTimeMillis() - node.startMillis);
        } catch (RuntimeException failure) {
            log.warn("Reception trace node finish failed, traceId={}, nodeId={}", node.traceId,
                node.nodeId, failure);
        } finally {
            TraceContext.popNode();
        }
    }

    /** 结束本次 trace run，并清理线程级 TraceContext。幂等：重复调用只生效一次。 */
    public void finish(Handle handle, String status, String errorMessage) {
        if (handle == null || !handle.finished.compareAndSet(false, true)) {
            return;
        }
        try {
            traceRecordService.finishRun(handle.traceId, status, errorMessage, new Date(),
                System.currentTimeMillis() - handle.startMillis);
        } catch (RuntimeException failure) {
            log.warn("Reception trace run finish failed, traceId={}", handle.traceId, failure);
        } finally {
            TraceContext.clear();
        }
    }

    // ===== 跨线程传播（agent 工具循环跑在独立线程，trace 需要显式带入） =====

    /**
     * 捕获当前线程的 trace 上下文快照；无活跃 trace 返回 null。
     * 用于把 worker 线程的 trace 传播到 agent 循环线程。
     */
    public TraceSnapshot capture() {
        String traceId = TraceContext.getTraceId();
        if (traceId == null) {
            return null;
        }
        return new TraceSnapshot(traceId, TraceContext.getBusinessType(), TraceContext.getBusinessId(),
            TraceContext.getUserId(), TraceContext.getTenantId(), TraceContext.currentNodeId());
    }

    /**
     * 在循环线程重建 trace 上下文，并把当前节点（agent-loop）恢复为父节点栈顶，
     * 使循环内产生的工具/模型子节点正确挂在 agent-loop 之下。
     * 节点深度按循环线程视角从 1 起算（无法复制 worker 的完整栈，属可接受的展示偏差）。
     */
    public void enterLoop(TraceSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        TraceContext.begin(snapshot.traceId(), snapshot.businessType(), snapshot.businessId(),
            snapshot.userId(), snapshot.tenantId());
        if (snapshot.parentNodeId() != null) {
            TraceContext.pushNode(snapshot.parentNodeId());
        }
    }

    /** 循环任务结束：清理循环线程的 TraceContext，防止池化线程泄漏到下一轮 run。 */
    public void exitLoop() {
        TraceContext.clear();
    }

    /** 跨线程 trace 传播快照。 */
    public record TraceSnapshot(String traceId, String businessType, String businessId,
                                Long userId, String tenantId, String parentNodeId) {
    }

    /** 一次接待决策的 trace 句柄。 */
    public static final class Handle {
        private final String traceId;
        private final long startMillis;
        private final AtomicBoolean finished = new AtomicBoolean(false);

        private Handle(String traceId, long startMillis) {
            this.traceId = traceId;
            this.startMillis = startMillis;
        }
    }

    /** 一次决策节点的 trace 句柄。 */
    public record NodeHandle(String nodeId, long startMillis, String traceId) {
    }
}