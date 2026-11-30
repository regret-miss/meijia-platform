package org.ruoyi.nail.reception.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.ruoyi.common.tenant.core.TenantEntity;

import java.util.Date;

/**
 * 接待回归评测执行结果（V059）。每次重放一条回归用例追加一行，
 * 供复盘失败漏斗与路由质量趋势；表缺失时评测服务自动降级为不落库。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("nail_reception_eval_result")
public class NailReceptionEvalResult extends TenantEntity {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private Long caseId;
    private String questionMasked;
    private String expectedRoute;
    private String actualRoute;
    private Boolean routeMatched;
    private Double replySimilarity;
    private Boolean passed;
    private String trajectoryViolationsJson;
    private String actualReplyMasked;
    private Long latencyMs;
    private String error;
    private Date evalTime;
}