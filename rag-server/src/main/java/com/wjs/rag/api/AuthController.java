package com.wjs.rag.api;

import com.wjs.rag.api.dto.ApiResponse;
import com.wjs.rag.application.auth.AuthService;
import com.wjs.rag.application.auth.AuthService.LoginResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 登录：获取 JWT，后续请求带 Authorization: Bearer。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public ApiResponse<LoginResult> login(@Valid @RequestBody LoginRequest req) {
        LoginResult res = authService.login(req.getTenantCode(), req.getUsername(), req.getPassword());
        return ApiResponse.ok(res);
    }

    @Data
    public static class LoginRequest {
        /** 可选，默认 default */
        private String tenantCode;

        @NotBlank
        private String username;

        @NotBlank
        private String password;
    }
}
