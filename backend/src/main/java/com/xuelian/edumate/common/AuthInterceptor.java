package com.xuelian.edumate.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;

/** 认证与角色校验拦截器：解析 Bearer Token（兼容 SSE 的 ?token= 传参）。 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtService jwtService;

    /** 这些前缀允许匿名访问；带 Token 时仍解析出当前用户（用于个性化数据，如学生掌握度）。 */
    private static final String[] OPTIONAL_AUTH_PREFIXES = {"/api/meta/"};

    public AuthInterceptor(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String header = request.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
        if (token == null || token.isBlank()) {
            token = request.getParameter("token");
        }
        boolean optional = isOptionalAuth(request.getRequestURI());
        if (token == null || token.isBlank()) {
            if (optional) {
                return true;
            }
            throw BizException.unauthorized("未登录或登录已过期");
        }
        try {
            CurrentUser.set(jwtService.parse(token));
        } catch (Exception e) {
            if (optional) {
                return true;
            }
            throw BizException.unauthorized("登录已过期，请重新登录");
        }

        if (handler instanceof HandlerMethod method) {
            RequireRole required = method.getMethodAnnotation(RequireRole.class);
            if (required == null) {
                required = method.getBeanType().getAnnotation(RequireRole.class);
            }
            if (required != null) {
                String role = CurrentUser.require().role();
                boolean allowed = Arrays.asList(required.value()).contains(role);
                if (!allowed) {
                    throw BizException.forbidden("当前角色无权访问该功能");
                }
            }
        }
        return true;
    }

    private boolean isOptionalAuth(String uri) {
        if (uri == null) {
            return false;
        }
        for (String prefix : OPTIONAL_AUTH_PREFIXES) {
            if (uri.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        CurrentUser.clear();
    }
}