package com.wjs.rag.infrastructure.security;

import com.wjs.rag.config.JwtProperties;
import com.wjs.rag.domain.security.AppPrincipal;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * JWT 签发与解析（HS256）；声明中含 tenantId、userId、dept 供检索过滤使用。
 */
@Component
public class JwtService {

    private final JwtProperties props;

    public JwtService(JwtProperties props) {
        this.props = props;
    }

    public String createAccessToken(AppPrincipal principal) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(props.getAccessMinutes() * 60);
        SecretKey key = Keys.hmacShaKeyFor(props.getSecret().getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(principal.getUsername())
                .claim("uid", principal.getUserId())
                .claim("tid", principal.getTenantId())
                .claim("dept", principal.getDept())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();
    }

    public AppPrincipal parse(String token) {
        SecretKey key = Keys.hmacShaKeyFor(props.getSecret().getBytes(StandardCharsets.UTF_8));
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        Long uid = claims.get("uid", Long.class);
        Long tid = claims.get("tid", Long.class);
        String dept = claims.get("dept", String.class);
        if (dept == null) {
            dept = "ALL";
        }
        return new AppPrincipal(uid, tid, claims.getSubject(), dept);
    }
}
