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
 * 仅 prod：按 app.bootstrap.* 配置创建初始管理员，幂等。
 * 生产库不加载演示数据，没有这个入口就无法登录管理端。
 */
@Slf4j
@Component
@Profile("prod")
@RequiredArgsConstructor
public class AdminBootstrapInitializer implements ApplicationRunner {

    private final AppProperties properties;
    private final AppUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        AppProperties.Bootstrap bootstrap = properties.bootstrap();
        if (bootstrap == null || !Boolean.TRUE.equals(bootstrap.enabled())) {
            return;
        }
        String username = bootstrap.adminUsername();
        String password = bootstrap.adminPassword();
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            log.warn("app.bootstrap.enabled=true 但未配置 APP_ADMIN_USERNAME / APP_ADMIN_PASSWORD，跳过管理员创建");
            return;
        }
        Long exists = userMapper.selectCount(new LambdaQueryWrapper<AppUser>()
                .eq(AppUser::getUsername, username.trim()));
        if (exists != null && exists > 0) {
            log.info("管理员账号 {} 已存在，跳过 bootstrap", username);
            return;
        }
        AppUser admin = new AppUser();
        admin.setUsername(username.trim());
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
        log.info("已创建初始管理员账号 {}", username);
    }
}
