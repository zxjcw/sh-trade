package com.shiguangji.modules.notification;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NotificationServiceTest {

    @Test
    void normalizesBusinessAliasesToDatabaseEnums() {
        assertEquals("bounty_match", NotificationService.normalizeType("bounty"));
        assertEquals("exchange_invite", NotificationService.normalizeType("exchange"));
        assertEquals("aftersale_result", NotificationService.normalizeType("aftersale"));
        assertEquals("arbitration_accepted", NotificationService.normalizeType("arbitration_accepted"));
        assertEquals("arbitration_result", NotificationService.normalizeType("arbitration"));
        assertEquals("verification", NotificationService.normalizeType("verification"));
        assertEquals("order_completed", NotificationService.normalizeType("order"));
        assertEquals("order_completed", NotificationService.normalizeType(null));
    }
}
