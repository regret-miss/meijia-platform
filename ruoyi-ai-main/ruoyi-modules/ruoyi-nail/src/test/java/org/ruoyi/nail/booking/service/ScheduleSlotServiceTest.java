package org.ruoyi.nail.booking.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ruoyi.nail.booking.config.BookingProperties;
import org.ruoyi.nail.booking.domain.NailScheduleSlot;
import org.ruoyi.nail.booking.dto.CreateScheduleSlotRequest;
import org.ruoyi.nail.booking.lock.BookingLockExecutor;
import org.ruoyi.nail.booking.mapper.NailScheduleSlotMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ScheduleSlotServiceTest {

    private static final String REQUEST_ID = "slot-create-00001";

    @Mock
    private NailScheduleSlotMapper slotMapper;
    @Mock
    private TenantFeatureGuard featureGuard;
    @Mock
    private BookingLockExecutor lockExecutor;

    private BookingProperties bookingProperties;
    private ScheduleSlotService service;

    @BeforeAll
    static void metadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "scheduleSlotTest");
        assistant.setCurrentNamespace("scheduleSlotTest");
        TableInfoHelper.initTableInfo(assistant, NailScheduleSlot.class);
    }

    @BeforeEach
    void setUp() {
        bookingProperties = new BookingProperties();
        bookingProperties.setMaxSlotCapacity(3);
        when(featureGuard.requireFeature("nail.booking")).thenReturn("tenant-a");
        service = new ScheduleSlotService(slotMapper, featureGuard, lockExecutor, bookingProperties);
    }

    @Test
    void capacityExceedingMaxIsRejected() {
        CreateScheduleSlotRequest over = request(10L);
        over.setCapacity(4);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.create(REQUEST_ID, over));

        assertEquals(NailErrorCode.BOOKING_INPUT_INVALID, error.getErrorCode());
        verify(slotMapper, never()).insert(any(NailScheduleSlot.class));
    }

    @Test
    void overlappingTechnicianSlotIsRejected() {
        when(lockExecutor.execute(anyString(), any())).thenAnswer(invocation ->
            ((Supplier<?>) invocation.getArgument(1)).get());
        when(slotMapper.selectCount(any())).thenReturn(1L);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.create(REQUEST_ID, request(10L)));

        assertEquals(NailErrorCode.BOOKING_SLOT_CONFLICT, error.getErrorCode());
        verify(slotMapper, never()).insert(any(NailScheduleSlot.class));
    }

    @Test
    void sameRequestAndPayloadReturnsExistingSlot() {
        CreateScheduleSlotRequest request = request(10L);
        NailScheduleSlot existing = new NailScheduleSlot();
        existing.setId(55L);
        existing.setRequestHash(BookingRequestHasher.schedule(request));
        existing.setCapacity(1);
        existing.setBookedCount(0);
        when(slotMapper.selectOne(any(), org.mockito.ArgumentMatchers.eq(false))).thenReturn(existing);

        assertEquals(55L, service.create(REQUEST_ID, request).getId());

        verify(lockExecutor, never()).execute(anyString(), any());
        verify(slotMapper, never()).insert(any(NailScheduleSlot.class));
    }

    @Test
    void sameRequestWithDifferentPayloadIsConflict() {
        NailScheduleSlot existing = new NailScheduleSlot();
        existing.setRequestHash("different");
        when(slotMapper.selectOne(any(), org.mockito.ArgumentMatchers.eq(false))).thenReturn(existing);

        NailBusinessException error = assertThrows(NailBusinessException.class,
            () -> service.create(REQUEST_ID, request(10L)));

        assertEquals(NailErrorCode.BOOKING_REQUEST_CONFLICT, error.getErrorCode());
    }

    private static CreateScheduleSlotRequest request(Long technicianId) {
        CreateScheduleSlotRequest request = new CreateScheduleSlotRequest();
        request.setTechnicianId(technicianId);
        request.setStartTime(Date.from(Instant.now().plus(1, ChronoUnit.DAYS)));
        request.setEndTime(Date.from(Instant.now().plus(1, ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS)));
        request.setCapacity(1);
        return request;
    }
}
