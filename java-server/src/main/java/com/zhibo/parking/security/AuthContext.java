package com.zhibo.parking.security;

import com.zhibo.parking.common.AppException;

public final class AuthContext {

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(CurrentUser user) {
        HOLDER.set(user);
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static CurrentUser get() {
        return HOLDER.get();
    }

    public static CurrentUser require() {
        CurrentUser user = get();
        if (user == null) {
            throw new AppException(401, "未登录");
        }
        return user;
    }
}
