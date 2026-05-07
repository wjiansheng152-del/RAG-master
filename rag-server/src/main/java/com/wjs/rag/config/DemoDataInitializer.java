package com.wjs.rag.config;

import com.wjs.rag.domain.model.AppUserEntity;
import com.wjs.rag.domain.model.TenantEntity;
import com.wjs.rag.infrastructure.persistence.AppUserRepository;
import com.wjs.rag.infrastructure.persistence.TenantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 本地演示账号：租户 default、用户 demo / demo123，部门 HR（可改为 ALL）。
 */
@Component
@Order(10)
@RequiredArgsConstructor
public class DemoDataInitializer implements ApplicationRunner {

    private final TenantRepository tenantRepository;
    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        if (tenantRepository.count() > 0) {
            return;
        }
        TenantEntity tenant = new TenantEntity();
        tenant.setCode("default");
        tenant = tenantRepository.save(tenant);

        AppUserEntity user = new AppUserEntity();
        user.setTenant(tenant);
        user.setUsername("demo");
        user.setPasswordHash(passwordEncoder.encode("demo123"));
        user.setDept("HR");
        appUserRepository.save(user);
    }
}
