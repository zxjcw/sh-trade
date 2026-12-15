package com.shiguangji.modules.trade;

import com.shiguangji.common.config.AppProperties;
import com.shiguangji.common.entity.AppUser;
import com.shiguangji.common.entity.Arbitration;
import com.shiguangji.common.entity.DeliveryRecord;
import com.shiguangji.common.entity.Item;
import com.shiguangji.common.entity.ItemHistory;
import com.shiguangji.common.entity.TradeOrder;
import com.shiguangji.common.exception.BizException;
import com.shiguangji.common.mapper.AppUserMapper;
import com.shiguangji.common.mapper.ArbitrationMapper;
import com.shiguangji.common.mapper.BountyMapper;
import com.shiguangji.common.mapper.CreditRecordMapper;
import com.shiguangji.common.mapper.DeliveryRecordMapper;
import com.shiguangji.common.mapper.ItemHistoryMapper;
import com.shiguangji.common.mapper.ItemMapper;
import com.shiguangji.common.mapper.PickupPointMapper;
import com.shiguangji.common.mapper.ReviewMapper;
import com.shiguangji.common.mapper.TradeOrderMapper;
import com.shiguangji.modules.exchange.ExchangeService;
import com.shiguangji.modules.notification.NotificationService;
import com.shiguangji.modules.payment.LedgerService;
import com.shiguangji.modules.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderServiceTest {

    @Mock
    private TradeOrderMapper orderMapper;
    @Mock
    private ItemMapper itemMapper;
    @Mock
    private ItemHistoryMapper historyMapper;
    @Mock
    private ReviewMapper reviewMapper;
    @Mock
    private CreditRecordMapper creditRecordMapper;
    @Mock
    private DeliveryRecordMapper deliveryMapper;
    @Mock
    private PickupPointMapper pickupPointMapper;
    @Mock
    private BountyMapper bountyMapper;
    @Mock
    private AppUserMapper userMapper;
    @Mock
    private ArbitrationMapper arbitrationMapper;
    @Mock
    private ExchangeService exchangeService;
    @Mock
    private OrderAssembler assembler;
    @Mock
    private LedgerService ledgerService;
    @Mock
    private NotificationService notificationService;
    @Mock
    private UserService userService;

    private OrderService service;

    @BeforeEach
    void setUp() {
        service = new OrderService(orderMapper, itemMapper, historyMapper, reviewMapper, creditRecordMapper,
                deliveryMapper, pickupPointMapper, bountyMapper, userMapper, arbitrationMapper, exchangeService,
                assembler, ledgerService, notificationService, userService, properties());
    }

    @Test
    void complete_exchangeOrder_skipsLedgerAndWritesExchangeHistory() {
        TradeOrder order = order("SO20261201001", "exchange", BigDecimal.ZERO, "pending_confirm");
        order.setPlanId(1L);
        Item item = item(9L, "locked");
        when(itemMapper.selectById(9L)).thenReturn(item);
        when(userMapper.selectById(3L)).thenReturn(user(3L, "苏梨"));
        when(userMapper.selectById(5L)).thenReturn(user(5L, "顾言"));
        when(creditRecordMapper.selectCount(any())).thenReturn(0L);

        service.complete(order);

        verify(ledgerService, never()).sellerPayout(anyString(), anyLong(), any());
        assertEquals("completed", order.getTradeStatus());
        verify(historyMapper).insert(org.mockito.ArgumentMatchers.<ItemHistory>argThat(
                history -> "exchange".equals(history.getEventType())));
        verify(exchangeService).onExchangeOrderCompleted(order);
    }

    @Test
    void complete_cashOrder_paysSeller() {
        TradeOrder order = order("SO20261201002", "normal", new BigDecimal("45.00"), "pending_confirm");
        when(itemMapper.selectById(9L)).thenReturn(item(9L, "locked"));
        when(userMapper.selectById(3L)).thenReturn(user(3L, "苏梨"));
        when(userMapper.selectById(5L)).thenReturn(user(5L, "顾言"));
        when(creditRecordMapper.selectCount(any())).thenReturn(0L);

        service.complete(order);

        verify(ledgerService).sellerPayout(eq("SO20261201002"), eq(5L), any());
        verify(historyMapper).insert(org.mockito.ArgumentMatchers.<ItemHistory>argThat(
                history -> "deal".equals(history.getEventType())));
        verify(exchangeService, never()).onExchangeOrderCompleted(any());
    }

    @Test
    void aftersale_unpaidOrder_isRejected() {
        TradeOrder order = order("SO20261201003", "normal", new BigDecimal("45.00"), "pending_payment");
        order.setPaidAt(null);
        when(userService.current()).thenReturn(user(3L, "苏梨"));
        when(orderMapper.selectById("SO20261201003")).thenReturn(order);
        when(orderMapper.lockByOrderNo("SO20261201003")).thenReturn(order);

        BizException ex = assertThrows(BizException.class,
                () -> service.aftersale("SO20261201003", new OrderService.AfterSaleRequest("描述不符", "图")));

        assertTrue(ex.getMessage().contains("未支付"));
        verifyNoInteractions(ledgerService);
    }

    @Test
    void aftersale_exchangeOrder_isRejected() {
        TradeOrder order = order("SO20261201004", "exchange", BigDecimal.ZERO, "pending_delivery");
        order.setPaidAt(LocalDateTime.now());
        when(userService.current()).thenReturn(user(3L, "苏梨"));
        when(orderMapper.selectById("SO20261201004")).thenReturn(order);
        when(orderMapper.lockByOrderNo("SO20261201004")).thenReturn(order);

        BizException ex = assertThrows(BizException.class,
                () -> service.aftersale("SO20261201004", new OrderService.AfterSaleRequest("描述不符", null)));

        assertTrue(ex.getMessage().contains("置换"));
        verifyNoInteractions(ledgerService);
    }

    @Test
    void sellerAgreeAfterSale_refundsAndReopensItem() {
        TradeOrder order = order("SO20261201005", "normal", new BigDecimal("22.00"), "pending_confirm");
        order.setAfterSaleStatus("refunding");
        when(userService.current()).thenReturn(user(5L, "顾言"));
        when(orderMapper.selectById("SO20261201005")).thenReturn(order);
        when(orderMapper.lockByOrderNo("SO20261201005")).thenReturn(order);
        when(itemMapper.selectById(9L)).thenReturn(item(9L, "locked"));

        service.agreeAfterSale("SO20261201005");

        verify(ledgerService).refundToBuyer(eq("SO20261201005"), eq(3L), any());
        verify(ledgerService, never()).chargebackSeller(anyString(), anyLong(), any());
        verify(itemMapper).updateById(org.mockito.ArgumentMatchers.<Item>argThat(
                item -> "on_sale".equals(item.getStatus())));
        assertEquals("refunded", order.getAfterSaleStatus());
        assertEquals("cancelled", order.getTradeStatus());
        assertNotNull(order.getCancelledAt());
    }

    @Test
    void sellerRejectAfterSale_createsArbitrationWithReason() {
        TradeOrder order = order("SO20261201006", "normal", new BigDecimal("22.00"), "pending_confirm");
        order.setAfterSaleStatus("refunding");
        order.setAfterSaleReason("描述不符（凭证：图）");
        when(userService.current()).thenReturn(user(5L, "顾言"));
        when(orderMapper.selectById("SO20261201006")).thenReturn(order);
        when(orderMapper.lockByOrderNo("SO20261201006")).thenReturn(order);

        service.rejectAfterSale("SO20261201006");

        verify(arbitrationMapper).insert(org.mockito.ArgumentMatchers.<Arbitration>argThat(arbitration ->
                "pending".equals(arbitration.getStatus())
                        && "order".equals(arbitration.getObjectType())
                        && "SO20261201006".equals(arbitration.getObjectId())
                        && arbitration.getEvidence().contains("描述不符")));
        verify(orderMapper).updateById(org.mockito.ArgumentMatchers.<TradeOrder>argThat(
                updated -> "arbitrating".equals(updated.getAfterSaleStatus())));
    }

    @Test
    void meetup_requiresValidTimeAndPlace() {
        TradeOrder order = deliveryOrder("meetup", 5L);
        assertThrows(BizException.class, () -> service.meetup(order.getOrderNo(),
                new OrderService.MeetupRequest("2026-02-30 15:00", "图书馆")));
        assertThrows(BizException.class, () -> service.meetup(order.getOrderNo(),
                new OrderService.MeetupRequest("2026-12-20 15:00", "  ")));
        verifyNoInteractions(deliveryMapper, notificationService);
    }

    @Test
    void verify_requiresBuyerAndAnAppointment() {
        TradeOrder order = deliveryOrder("meetup", 5L);
        assertThrows(BizException.class, () -> service.verify(order.getOrderNo()));
        verifyNoInteractions(deliveryMapper);
        when(userService.current()).thenReturn(user(3L, "买家"));
        assertThrows(BizException.class, () -> service.verify(order.getOrderNo()));
        assertEquals("pending_delivery", order.getTradeStatus());
        verifyNoInteractions(ledgerService, notificationService);
    }

    @Test
    void inbound_retryKeepsOriginalPickupCode() {
        TradeOrder order = deliveryOrder("pickup", 5L);
        DeliveryRecord record = new DeliveryRecord();
        record.setDeliveryId(1L);
        record.setInboundTime(LocalDateTime.now().minusMinutes(1));
        record.setPickupCode("008321");
        when(deliveryMapper.selectOne(any())).thenReturn(record);

        service.inbound(order.getOrderNo());

        assertEquals("008321", record.getPickupCode());
        assertEquals("pending_delivery", order.getTradeStatus());
        verify(deliveryMapper, never()).updateById(any(DeliveryRecord.class));
        verifyNoInteractions(notificationService);
    }

    @Test
    void outbound_beforeArrivalDoesNotStartCountdown() {
        TradeOrder order = deliveryOrder("pickup", 3L);
        assertThrows(BizException.class, () -> service.outbound(order.getOrderNo()));
        assertEquals("pending_delivery", order.getTradeStatus());
        verifyNoInteractions(notificationService, ledgerService);
    }

    @Test
    void disputeBlocksBothManualAndAutomaticPayout() {
        TradeOrder order = deliveryOrder("meetup", 3L);
        order.setTradeStatus("pending_confirm");
        order.setConfirmDeadline(LocalDateTime.now().minusSeconds(1));
        for (String status : new String[]{"refunding", "arbitrating"}) {
            order.setAfterSaleStatus(status);
            assertThrows(BizException.class, () -> service.confirm(order.getOrderNo()));
            service.completeBySystem(order.getOrderNo());
        }
        assertEquals("pending_confirm", order.getTradeStatus());
        verifyNoInteractions(ledgerService, historyMapper);
    }

    @Test
    void autoConfirm_rechecksDeadlineAndCancellationAfterLock() {
        TradeOrder order = deliveryOrder("meetup", 3L);
        order.setTradeStatus("pending_confirm");
        order.setConfirmDeadline(LocalDateTime.now().plusMinutes(1));
        service.completeBySystem(order.getOrderNo());
        order.setTradeStatus("cancelled");
        order.setConfirmDeadline(LocalDateTime.now().minusMinutes(1));
        service.completeBySystem(order.getOrderNo());
        verifyNoInteractions(ledgerService, historyMapper);
    }

    private TradeOrder deliveryOrder(String method, Long actorId) {
        TradeOrder order = order("SO20261201007", "normal", BigDecimal.TEN, "pending_delivery");
        order.setDeliveryMethod(method);
        when(userService.current()).thenReturn(user(actorId, "测试用户"));
        when(orderMapper.lockByOrderNo(order.getOrderNo())).thenReturn(order);
        return order;
    }

    private static TradeOrder order(String orderNo, String type, BigDecimal amount, String tradeStatus) {
        TradeOrder order = new TradeOrder();
        order.setOrderNo(orderNo);
        order.setOrderType(type);
        order.setAmount(amount);
        order.setTradeStatus(tradeStatus);
        order.setAfterSaleStatus("none");
        order.setBuyerId(3L);
        order.setSellerId(5L);
        order.setItemId(9L);
        order.setPaidAt(LocalDateTime.now());
        return order;
    }

    private static Item item(Long itemId, String status) {
        Item item = new Item();
        item.setItemId(itemId);
        item.setStatus(status);
        item.setTitle("测试物品");
        return item;
    }

    private static AppUser user(Long id, String nickname) {
        AppUser user = new AppUser();
        user.setUserId(id);
        user.setNickname(nickname);
        user.setBalance(BigDecimal.ZERO);
        return user;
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
