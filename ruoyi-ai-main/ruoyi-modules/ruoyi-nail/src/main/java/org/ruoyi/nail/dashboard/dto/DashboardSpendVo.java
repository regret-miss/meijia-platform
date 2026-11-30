package org.ruoyi.nail.dashboard.dto;

import java.math.BigDecimal;

public record DashboardSpendVo(long amountCent, long customerCount, long transactionCount,
                               BigDecimal averageCustomerSpendCent) {
}
