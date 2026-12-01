package com.shiguangji.modules.exchange;

import com.shiguangji.common.config.AppProperties;
import com.shiguangji.common.entity.ExchangeIntent;
import com.shiguangji.common.entity.ExchangePlan;
import com.shiguangji.common.entity.TradeOrder;
import com.shiguangji.common.mapper.AppUserMapper;
import com.shiguangji.common.mapper.ExchangeIntentMapper;
import com.shiguangji.common.mapper.ExchangePlanMapper;
import com.shiguangji.common.mapper.ItemImageMapper;
import com.shiguangji.common.mapper.ItemMapper;
import com.shiguangji.common.mapper.TradeOrderMapper;
import com.shiguangji.modules.item.ItemAssembler;
import com.shiguangji.modules.notification.NotificationService;
import com.shiguangji.modules.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Duration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ExchangeServiceTest {

    @Mock
    private ExchangeIntentMapper intentMapper;
    @Mock
    private ExchangePlanMapper planMapper;
    @Mock
    private ItemMapper itemMapper;
    @Mock
    private ItemImageMapper imageMapper;
    @Mock
    private TradeOrderMapper orderMapper;
    @Mock
    private AppUserMapper userMapper;
    @Mock
    private ItemAssembler assembler;
    @Mock
    private UserService userService;
    @Mock
    private NotificationService notificationService;

    private ExchangeService service;

    @BeforeEach
    void setUp() {
        service = new ExchangeService(intentMapper, planMapper, itemMapper, imageMapper, orderMapper, userMapper,
                assembler, userService, notificationService, properties());
    }

    @Test
    void onExchangeOrderCompleted_marksPlanCompletedAndNotifiesBothParticipants() {
        ExchangePlan plan = new ExchangePlan();
        plan.setPlanId(1L);
        plan.setRingType(2);
        plan.setStatus("active");
        plan.setIntentAId(11L);
        plan.setIntentBId(12L);

        ExchangeIntent intentA = new ExchangeIntent();
        intentA.setIntentId(11L);
        intentA.setUserId(3L);
        ExchangeIntent intentB = new ExchangeIntent();
        intentB.setIntentId(12L);
        intentB.setUserId(5L);

        TradeOrder order = new TradeOrder();
        order.setPlanId(1L);

        when(planMapper.selectById(1L)).thenReturn(plan);
        when(orderMapper.selectCount(any())).thenReturn(0L);
        when(intentMapper.selectById(11L)).thenReturn(intentA);
        when(intentMapper.selectById(12L)).thenReturn(intentB);

        service.onExchangeOrderCompleted(order);

        verify(planMapper).updateById(org.mockito.ArgumentMatchers.<ExchangePlan>argThat(
                updated -> "completed".equals(updated.getStatus())));
        verify(notificationService, times(2)).send(anyLong(), anyString(), anyString(), any(), anyString(), any());
    }

    @Test
    void onExchangeOrderCompleted_keepsPlanActiveWhileOtherOrdersRemain() {
        ExchangePlan plan = new ExchangePlan();
        plan.setPlanId(1L);
        plan.setRingType(3);
        plan.setStatus("active");
        plan.setIntentAId(11L);
        plan.setIntentBId(12L);
        plan.setIntentCId(13L);

        when(planMapper.selectById(1L)).thenReturn(plan);
        when(orderMapper.selectCount(any())).thenReturn(1L);

        TradeOrder order = new TradeOrder();
        order.setPlanId(1L);

        service.onExchangeOrderCompleted(order);

        verify(planMapper, org.mockito.Mockito.never()).updateById(any(ExchangePlan.class));
    }

    private static AppProperties properties() {
        return new AppProperties("./uploads",
                new AppProperties.Timeout(Duration.ofSeconds(30), Duration.ofMinutes(10), Duration.ofMinutes(10),
                        Duration.ofMinutes(5), Duration.ofMinutes(2), Duration.ofMinutes(10)),
                new AppProperties.Jwt("0123456789abcdef0123456789abcdef0123456789abcdef", Duration.ofDays(7)),
                new AppProperties.Limits(5000, 3, 20),
                null);
    }
}
