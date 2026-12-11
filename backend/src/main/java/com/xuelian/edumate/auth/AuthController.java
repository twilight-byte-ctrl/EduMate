package com.xuelian.edumate.auth;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.AuditService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuditService auditService;

    public AuthController(AuthService authService, AuditService auditService) {
        this.authService = authService;
        this.auditService = auditService;
    }

    @PostMapping("/login")
    public ApiResult login(@Valid @RequestBody AuthDtos.LoginRequest request) {
        return ApiResult.ok(authService.login(request));
    }

    @PostMapping("/register")
    public ApiResult register(@Valid @RequestBody AuthDtos.RegisterRequest request) {
        return ApiResult.ok(authService.register(request));
    }

    @GetMapping("/me")
    public ApiResult me() {
        return ApiResult.ok(authService.me());
    }

    @PostMapping("/password")
    public ApiResult changePassword(@Valid @RequestBody AuthDtos.PasswordRequest request) {
        return ApiResult.ok(Map.of("changed", authService.changePassword(request)));
    }

    @PostMapping("/logout")
    public ApiResult logout() {
        auditService.log("LOGOUT", "app_user", "退出登录");
        return ApiResult.ok();
    }
}