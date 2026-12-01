package com.shiguangji.modules.payment;

import com.shiguangji.common.exception.BizException;
import com.shiguangji.common.mapper.AppUserMapper;
import com.shiguangji.common.mapper.PaymentRecordMapper;
import com.shiguangji.common.mapper.PlatformAccountMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock
    private AppUserMapper userMapper;
    @Mock
    private PlatformAccountMapper platformMapper;
    @Mock
    private PaymentRecordMapper recordMapper;

    private LedgerService service;

    @BeforeEach
    void setUp() {
        service = new LedgerService(userMapper, platformMapper, recordMapper);
    }

    @Test
    void sellerPayout_zeroAmount_doesNothing() {
        service.sellerPayout("SO20261201001", 5L, BigDecimal.ZERO);
        verifyNoInteractions(userMapper, platformMapper, recordMapper);
    }

    @Test
    void refundToBuyer_zeroAmount_doesNothing() {
        service.refundToBuyer("SO20261201001", 3L, BigDecimal.ZERO);
        verifyNoInteractions(userMapper, platformMapper, recordMapper);
    }

    @Test
    void chargebackSeller_zeroAmount_doesNothing() {
        service.chargebackSeller("SO20261201001", 5L, BigDecimal.ZERO);
        verifyNoInteractions(userMapper, platformMapper, recordMapper);
    }

    @Test
    void buyerPay_zeroAmount_rejected() {
        assertThrows(BizException.class, () -> service.buyerPay("SO20261201001", 3L, BigDecimal.ZERO));
        verifyNoInteractions(userMapper, platformMapper, recordMapper);
    }
}
