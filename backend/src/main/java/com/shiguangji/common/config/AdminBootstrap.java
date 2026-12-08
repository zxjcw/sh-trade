package com.shiguangji.common.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shiguangji.common.entity.AppUser;
import com.shiguangji.common.mapper.AppUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 生产环境首次启动创建管理员账号。
 * 只读取环境变量，不在代码或 SQL 中写死密码。
 */
@Slf4j
@Component
@Profile("prod")
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {

    private final AppProperties properties;
    private final AppUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        AppProperties.Bootstrap bootstrap = properties.bootstrap();
        if (bootstrap == null || !Boolean.TRUE.equals(bootstrap.enabled())) {
            return;
        }

        String username = trimToNull(bootstrap.adminUsername());
        String password = bootstrap.adminPassword();
        if (username == null || password == null || password.isBlank()) {
            log.warn("APP_BOOTSTRAP_ENABLED=true，但 APP_ADMIN_USERNAME / APP_ADMIN_PASSWORD 未配置，跳过管理员初始化");
            return;
        }
        if (password.length() < 8) {
            log.warn("APP_ADMIN_PASSWORD 少于 8 位，拒绝初始化管理员；请修改 .env 后重启");
            return;
        }

        Long exists = userMapper.selectCount(new LambdaQueryWrapper<AppUser>()
                .eq(AppUser::getUsername, username));
        if (exists != null && exists > 0) {
            log.info("管理员账号 {} 已存在，跳过初始化", username);
            return;
        }

        AppUser admin = new AppUser();
        admin.setUsername(username);
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setNickname("校方管理员");
        admin.setRole("admin");
        admin.setVerifyStatus("verified");
        admin.setCreditScore(100);
        admin.setBanned(false);
        admin.setBalance(BigDecimal.ZERO);
        admin.setCreatedAt(LocalDateTime.now());
        admin.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(admin);

        log.info("已创建初始管理员账号：{}（请登录后尽快修改密码）", username);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
