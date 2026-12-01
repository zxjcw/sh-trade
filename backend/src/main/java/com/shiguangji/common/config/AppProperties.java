package com.shiguangji.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * app.* 配置：上传目录、超时策略、JWT、业务上限。
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String uploadDir,
        Timeout timeout,
        Jwt jwt,
        Limits limits,
        Bootstrap bootstrap
) {

    public record Timeout(
            Duration orderPay,
            Duration autoConfirm,
            Duration reviewWindow,
            Duration aftersaleClaim,
            Duration aftersaleReply,
            Duration exchangeConfirm
    ) {
    }

    public record Jwt(String secret, Duration expiration) {
    }

    public record Limits(Integer rechargeMax, Integer maxOpenBounties, Integer bountyTolerance) {
    }

    /** 仅 prod 使用：首次启动创建管理员账号。 */
    public record Bootstrap(Boolean enabled, String adminUsername, String adminPassword) {
    }
}
