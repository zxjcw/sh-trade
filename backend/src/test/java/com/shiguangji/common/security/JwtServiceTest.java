package com.shiguangji.common.security;

import com.shiguangji.common.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class JwtServiceTest {

    private final JwtService service = new JwtService(new AppProperties("./uploads",
            null,
            new AppProperties.Jwt("0123456789abcdef0123456789abcdef0123456789abcdef", Duration.ofHours(1)),
            null,
            null));

    @Test
    void issueAndParse_roundTripsLoginUser() {
        String token = service.issue(new LoginUser(7L, "student", "student"));
        LoginUser parsed = service.parse(token);

        assertNotNull(parsed);
        assertEquals(7L, parsed.id());
        assertEquals("student", parsed.username());
        assertEquals("student", parsed.role());
    }

    @Test
    void parse_invalidToken_returnsNull() {
        assertNull(service.parse("not-a-jwt"));
        assertNull(service.parse(""));
    }
}
