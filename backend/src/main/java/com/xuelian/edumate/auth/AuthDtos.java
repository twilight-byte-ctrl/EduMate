package com.xuelian.edumate.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(@NotBlank(message = "用户名不能为空") String username,
                               @NotBlank(message = "密码不能为空") String password,
                               String role) {
    }

    public record RegisterRequest(@NotBlank(message = "用户名不能为空") String username,
                                  @NotBlank(message = "密码不能为空") @Size(min = 6, max = 64, message = "密码长度需为 6-64 位") String password,
                                  @NotBlank(message = "姓名不能为空") String name,
                                  @NotBlank(message = "学号不能为空") String studentNo,
                                  Long classId) {
    }

    public record PasswordRequest(@NotBlank(message = "原密码不能为空") String oldPassword,
                                  @NotBlank(message = "新密码不能为空") @Size(min = 6, max = 64, message = "密码长度需为 6-64 位") String newPassword) {
    }
}