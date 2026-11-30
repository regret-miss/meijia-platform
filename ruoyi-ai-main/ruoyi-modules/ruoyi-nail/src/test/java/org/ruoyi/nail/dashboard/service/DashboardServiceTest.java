package org.ruoyi.nail.dashboard.service;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.dashboard.config.DashboardProperties;
import org.ruoyi.nail.dashboard.dto.DashboardOverviewVo;
import org.ruoyi.nail.dashboard.dto.DashboardQuery;
import org.ruoyi.nail.dashboard.mapper.NailDashboardMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class DashboardServiceTest {
    @Mock private NailDashboardMapper dashboardMapper;
    @Mock private TenantFeatureGuard featureGuard;

    private DashboardService service;

    @BeforeEach
    void setUp() {
        DashboardProperties properties = new DashboardProperties();
        service = new DashboardService(dashboardMapper, featureGuard, properties);
    }

    @Test
    void returnsAuditableMetricNumeratorsDenominatorsAndRates() {
        when(featureGuard.requireFeature(NailConstants.FEATURE_DASHBOARD)).thenReturn("tenant-a");
        NailDashboardMapper.ReceptionRow reception = new NailDashboardMapper.ReceptionRow();
        reception.setConsultationCount(10);
        reception.setRespondedConversationCount(8);
        reception.setAverageResponseSeconds(new BigDecimal("2.345"));
        reception.setAiRespondedWithin30SecondsCount(7);
        NailDashboardMapper.ConversionRow conversion = new NailDashboardMapper.ConversionRow();
        conversion.setConsultationCustomerCount(8);
        conversion.setBookedConsultationCustomerCount(3);
        NailDashboardMapper.AppointmentRow appointments = new NailDashboardMapper.AppointmentRow();
        appointments.setAppointmentCount(6);
        appointments.setPendingOrBookedCount(2);
        appointments.setCheckedInCount(2);
        appointments.setNoShowCount(1);
        appointments.setCancelledCount(1);
        NailDashboardMapper.RetentionRow retention = new NailDashboardMapper.RetentionRow();
        retention.setNewArrivalCount(4);
        retention.setWecomNewCustomerCount(3);
        NailDashboardMapper.SpendRow spend = new NailDashboardMapper.SpendRow();
        spend.setAmountCent(120001);
        spend.setCustomerCount(3);
        spend.setTransactionCount(4);
        NailDashboardMapper.CreationRow creation = new NailDashboardMapper.CreationRow();
        creation.setReviewableResultCount(5);
        creation.setAdoptedResultCount(2);
        NailDashboardMapper.TodoRow todo = new NailDashboardMapper.TodoRow();
        todo.setOpenHandoffCount(2);
        todo.setReceptionBacklogCount(3);
        todo.setFailedTouchTaskCount(1);
        todo.setFailedCreationTaskCount(4);
        todo.setFailedKnowledgeIndexCount(5);
        todo.setOverdueUnshippedCount(6);
        when(dashboardMapper.selectReception(eq("tenant-a"), any(), any())).thenReturn(reception);
        when(dashboardMapper.selectConversion(eq("tenant-a"), any(), any())).thenReturn(conversion);
        when(dashboardMapper.selectAppointments(eq("tenant-a"), any(), any())).thenReturn(appointments);
        when(dashboardMapper.selectRetention(eq("tenant-a"), any(), any())).thenReturn(retention);
        when(dashboardMapper.selectSpend(eq("tenant-a"), any(), any())).thenReturn(spend);
        when(dashboardMapper.selectCreation(eq("tenant-a"), any(), any())).thenReturn(creation);
        when(dashboardMapper.selectTodo(eq("tenant-a"), any())).thenReturn(todo);
        DashboardQuery query = new DashboardQuery();
        query.setStartDate(LocalDate.of(2026, 8, 1));
        query.setEndDate(LocalDate.of(2026, 8, 31));

        DashboardOverviewVo overview = service.overview(query);

        assertEquals(10, overview.consultationCount());
        assertEquals(new BigDecimal("0.7000"), overview.aiResponseWithin30Seconds().rate());
        assertEquals(3, overview.consultationToAppointment().numerator());
        assertEquals(8, overview.consultationToAppointment().denominator());
        assertEquals(new BigDecimal("0.3750"), overview.consultationToAppointment().rate());
        assertEquals(new BigDecimal("0.7500"), overview.customerRetention().rate());
        assertEquals(new BigDecimal("40000.33"), overview.spending().averageCustomerSpendCent());
        assertEquals(new BigDecimal("0.4000"), overview.creationAdoption().rate());
        assertEquals(4, overview.todo().failedCreationTaskCount());
        assertEquals(6, overview.todo().overdueUnshippedCount());
        assertEquals("Asia/Shanghai", overview.timeZone());
        // 待办块是租户级的存量，必须用特性校验给出的租户查，而不是上下文外的任何租户。
        verify(dashboardMapper).selectTodo(eq("tenant-a"), any());
    }

    /**
     * 逾期未发货的判定边界只能落在 SQL 里，没有数据库就断言注解原文：口径漂移（把严格小写成小于等于、
     * 漏掉运单/取消/承诺为空的排除）会直接让这个用例失败，而不是悄悄改变指标含义。
     */
    @Test
    void overdueUnshippedPredicatePinsItsBoundaryDefinition() throws Exception {
        String sql = String.join(" ", NailDashboardMapper.class.getMethod("selectTodo", String.class, Date.class)
            .getAnnotation(Select.class).value()).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");

        // 恰好到期不算逾期：严格小于，且比较基准是 Java 传入的同一个 now，不再读库内时钟。
        assertTrue(sql.contains("o.promised_ship_time < #{now}"), "逾期必须严格小于 Java 传入的 now");
        assertFalse(sql.contains("now(3)"), "不能再依赖库内 NOW(3)：会话时区不一致会把边界整体平移");
        // 无承诺日：无法判定逾期，既不算逾期也不算准时。
        assertTrue(sql.contains("o.promised_ship_time is not null"), "无承诺日的订单必须被排除");
        // 已发货：以运单事实为准（V056 一单一运单），且必须与订单同租户。
        assertTrue(sql.contains("not exists (select 1 from nail_shipment s"), "有运单的订单不算逾期");
        assertTrue(sql.contains("s.tenant_id = o.tenant_id and s.order_id = o.id"), "运单存在性必须同租户");
        // 已取消：取消后的承诺不再产生交付义务。
        assertTrue(sql.contains("o.order_status <> 'cancelled'"), "已取消订单必须被排除");
        // 已支付：只算仍欠交付的已收款状态，未付款与已全额退款都不算。
        assertTrue(sql.contains("o.payment_status in ('paid','part_refunded')"), "只统计仍欠交付的已收款订单");
        assertTrue(sql.contains("o.tenant_id = #{tenantid}"), "必须带租户谓词");
        assertTrue(sql.contains("as `overdueunshippedcount`"), "计数列名必须与 TodoRow 字段对齐");
    }

    @Test
    void rejectsPartialAndExcessiveDateRangesBeforeDatabaseAccess() {
        when(featureGuard.requireFeature(NailConstants.FEATURE_DASHBOARD)).thenReturn("tenant-a");
        DashboardQuery partial = new DashboardQuery();
        partial.setStartDate(LocalDate.of(2026, 8, 1));
        NailBusinessException partialFailure = assertThrows(NailBusinessException.class,
            () -> service.overview(partial));

        DashboardQuery excessive = new DashboardQuery();
        excessive.setStartDate(LocalDate.of(2026, 1, 1));
        excessive.setEndDate(LocalDate.of(2026, 4, 1));
        NailBusinessException excessiveFailure = assertThrows(NailBusinessException.class,
            () -> service.overview(excessive));

        assertEquals(NailErrorCode.DASHBOARD_RANGE_INVALID, partialFailure.getErrorCode());
        assertEquals(NailErrorCode.DASHBOARD_RANGE_INVALID, excessiveFailure.getErrorCode());
        verifyNoInteractions(dashboardMapper);
    }

    @Test
    void everyDashboardQueryHasAnExplicitTenantPredicate() {
        InterceptorIgnore interceptorIgnore = NailDashboardMapper.class.getAnnotation(InterceptorIgnore.class);
        assertNotNull(interceptorIgnore);
        assertEquals("true", interceptorIgnore.tenantLine());

        Method[] methods = NailDashboardMapper.class.getDeclaredMethods();
        long selectCount = Arrays.stream(methods).filter(method -> method.isAnnotationPresent(Select.class)).count();

        assertTrue(selectCount > 0);
        Arrays.stream(methods).filter(method -> method.isAnnotationPresent(Select.class)).forEach(method -> {
            String sql = String.join(" ", method.getAnnotation(Select.class).value())
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            assertTrue(sql.contains("tenant_id = #{tenantid}"), method.getName() + " lacks tenant predicate");
        });
    }
}
