package org.ruoyi.nail.reception.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 回归评测单条执行结果。
 *
 * <p>passed = 路由匹配 且 回复相似度达标 且 轨迹断言无违规；
 * trajectoryViolations 是轨迹断言（路径/预算/转人工契约）的违规描述，
 * error 非空表示该条执行过程异常（不计通过）。</p>
 */
@Data
@Builder
public class ReceptionEvalResultVo {
    private Long caseId;
    private String questionMasked;
    private String expectedRoute;
    private String actualRoute;
    private boolean routeMatched;
    private double replySimilarity;
    private boolean passed;
    /** 轨迹断言违规列表（空 = 路径符合护栏）。 */
    private List<String> trajectoryViolations;
    /** 实际回复的掩码摘录（最多 200 字符），供人工复核。 */
    private String actualReplyMasked;
    private long latencyMs;
    private String error;
}