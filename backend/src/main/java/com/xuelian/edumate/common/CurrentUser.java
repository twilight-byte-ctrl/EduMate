package com.xuelian.edumate.common;

/** 当前登录用户（ThreadLocal，请求结束清理）。 */
public final class CurrentUser {

    public record User(long id, String username, String name, String role) {
    }

    private static final ThreadLocal<User> HOLDER = new ThreadLocal<>();

    private CurrentUser() {
    }

    public static void set(User user) {
        HOLDER.set(user);
    }

    public static User get() {
        return HOLDER.get();
    }

    public static User require() {
        User user = HOLDER.get();
        if (user == null) {
            throw BizException.unauthorized("请先登录");
        }
        return user;
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static boolean hasRole(String role) {
        User user = HOLDER.get();
        return user != null && role.equals(user.role());
    }
}