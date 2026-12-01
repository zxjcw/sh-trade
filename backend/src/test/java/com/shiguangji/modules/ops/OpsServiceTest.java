package com.shiguangji.modules.ops;

import com.shiguangji.common.dto.Dtos.ItemDto;
import com.shiguangji.common.entity.AppUser;
import com.shiguangji.common.entity.Arbitration;
import com.shiguangji.common.entity.Item;
import com.shiguangji.common.entity.ItemHistory;
import com.shiguangji.common.entity.Review;
import com.shiguangji.common.entity.TradeOrder;
import com.shiguangji.common.mapper.AppUserMapper;
import com.shiguangji.common.mapper.ArbitrationMapper;
import com.shiguangji.common.mapper.AuditRecordMapper;
import com.shiguangji.common.mapper.BountyMapper;
import com.shiguangji.common.mapper.CreditRecordMapper;
import com.shiguangji.common.mapper.ItemHistoryMapper;
import com.shiguangji.common.mapper.ItemMapper;
import com.shiguangji.common.mapper.ReportMapper;
import com.shiguangji.common.mapper.ReviewMapper;
import com.shiguangji.common.mapper.TradeOrderMapper;
import com.shiguangji.common.security.LoginUser;
import com.shiguangji.modules.item.ItemAssembler;
import com.shiguangji.modules.notification.NotificationService;
import com.shiguangji.modules.payment.LedgerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OpsServiceTest {

    @Mock
    private ItemMapper itemMapper;
    @Mock
    private ItemHistoryMapper historyMapper;
    @Mock
    private AuditRecordMapper auditRecordMapper;
    @Mock
    private ArbitrationMapper arbitrationMapper;
    @Mock
    private ReviewMapper reviewMapper;
    @Mock
    private TradeOrderMapper orderMapper;
    @Mock
    private BountyMapper bountyMapper;
    @Mock
    private CreditRecordMapper creditRecordMapper;
    @Mock
    private AppUserMapper userMapper;
    @Mock
    private ReportMapper reportMapper;
    @Mock
    private ItemAssembler assembler;
    @Mock
    private NotificationService notificationService;
    @Mock
    private LedgerService ledgerService;

    private OpsService service;

    @BeforeEach
    void setUp() {
        service = new OpsService(itemMapper, historyMapper, auditRecordMapper, arbitrationMapper, reviewMapper,
                orderMapper, bountyMapper, creditRecordMapper, userMapper, reportMapper, assembler,
                notificationService, ledgerService);
        LoginUser loginUser = new LoginUser(10L, "operator", "operator");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                loginUser, null, List.of(new SimpleGrantedAuthority("ROLE_OPERATOR"))));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void resolveBuyer_revertsCompletedItemToSeller() {
        Arbitration arbitration = new Arbitration();
        arbitration.setArbitrationId(1L);
        arbitration.setApplicantId(1L);
        arbitration.setObjectType("order");
        arbitration.setObjectId("SO20261201001");
        arbitration.setArbitrationType("售后纠纷");
        arbitration.setStatus("pending");

        TradeOrder order = new TradeOrder();
        order.setOrderNo("SO20261201001");
        order.setOrderType("normal");
        order.setAmount(new BigDecimal("45.00"));
        order.setTradeStatus("completed");
        order.setAfterSaleStatus("none");
        order.setBuyerId(1L);
        order.setSellerId(2L);
        order.setItemId(5L);
        order.setPaidAt(LocalDateTime.now());
        order.setCompletedAt(LocalDateTime.now());

        Item item = new Item();
        item.setItemId(5L);
        item.setStatus("completed");
        item.setCurrentHolderId(1L);

        AppUser anyUser = new AppUser();
        anyUser.setUserId(2L);
        anyUser.setNickname("卖家");
        anyUser.setBalance(BigDecimal.ZERO);

        when(arbitrationMapper.selectById(1L)).thenReturn(arbitration);
        when(orderMapper.selectById("SO20261201001")).thenReturn(order);
        when(orderMapper.lockByOrderNo("SO20261201001")).thenReturn(order);
        when(itemMapper.selectById(5L)).thenReturn(item);
        when(reviewMapper.selectList(any())).thenReturn(List.<Review>of());
        when(creditRecordMapper.selectCount(any())).thenReturn(0L);
        when(userMapper.selectById(anyLong())).thenReturn(anyUser);

        service.resolve(1L, new OpsService.ResolveRequest("buyer", "核实一致"));

        verify(ledgerService).chargebackSeller(eq("SO20261201001"), eq(2L), any());
        verify(ledgerService).refundToBuyer(eq("SO20261201001"), eq(1L), any());
        verify(itemMapper).updateById(org.mockito.ArgumentMatchers.<Item>argThat(
                updated -> updated.getCurrentHolderId() == 2L && "on_sale".equals(updated.getStatus())));
        verify(historyMapper).insert(org.mockito.ArgumentMatchers.<ItemHistory>argThat(
                history -> "return".equals(history.getEventType())));
        assertEquals("refunded", order.getAfterSaleStatus());
    }

    @Test
    void pendingItems_usesBatchAssembly() {
        Item item = new Item();
        item.setItemId(1L);
        when(itemMapper.selectList(any())).thenReturn(List.of(item));
        when(assembler.toDtoList(any(), any())).thenReturn(List.<ItemDto>of());

        service.pendingItems();

        verify(assembler).toDtoList(any(), eq(10L));
    }
}
