package com.wjs.rag.domain.security;

import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * 已认证用户上下文：租户、用户、最小 ABAC 部门标签（与 JWT 声明一致）。
 */
public class AppPrincipal implements UserDetails, Serializable {

    private final Long userId;
    private final Long tenantId;
    private final String username;
    /** 用户所属部门；用于与 chunk metadata.dept 做可见性判断 */
    private final String dept;

    public AppPrincipal(Long userId, Long tenantId, String username, String dept) {
        this.userId = userId;
        this.tenantId = tenantId;
        this.username = username;
        this.dept = dept;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getTenantId() {
        return tenantId;
    }

    /** Spring Security 要求与登录名一致 */
    @Override
    public String getUsername() {
        return username;
    }

    public String getDept() {
        return dept;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
