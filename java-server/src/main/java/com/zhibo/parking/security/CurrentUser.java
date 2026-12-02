package com.zhibo.parking.security;

public record CurrentUser(long id, String username, String name, String role) {

    public boolean isAdmin() {
        return "admin".equals(role);
    }
}
