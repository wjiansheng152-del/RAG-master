package com.wjs.rag.application.auth;

import com.wjs.rag.domain.model.AppUserEntity;
import com.wjs.rag.domain.model.TenantEntity;
import com.wjs.rag.domain.security.AppPrincipal;
import com.wjs.rag.infrastructure.persistence.AppUserRepository;
import com.wjs.rag.infrastructure.persistence.TenantRepository;
import com.wjs.rag.infrastructure.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 登录：校验租户 + 用户密码，签发 JWT（含 tid、uid、dept）。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final TenantRepository tenantRepository;
    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public LoginResult login(String tenantCode, String username, String password) {
        String code = tenantCode == null || tenantCode.isBlank() ? "default" : tenantCode;
        TenantEntity tenant =
                tenantRepository.findByCode(code).orElseThrow(() -> new BadCredentialsException("租户不存在"));
        AppUserEntity user = appUserRepository
                .findByTenant_IdAndUsername(tenant.getId(), username)
                .orElseThrow(() -> new BadCredentialsException("用户或密码错误"));
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BadCredentialsException("用户或密码错误");
        }
        AppPrincipal principal = new AppPrincipal(user.getId(), tenant.getId(), user.getUsername(), user.getDept());
        String token = jwtService.createAccessToken(principal);
        return new LoginResult(token);
    }

    public record LoginResult(String accessToken) {}
}
