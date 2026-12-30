package com.xiaofu.common;
public final class CurrentUser {
    private static final ThreadLocal<Principal> LOCAL = new ThreadLocal<>();
    public record Principal(String id, String role) {}
    public static void set(String id, String role) { LOCAL.set(new Principal(id, role)); }
    public static String id() { return LOCAL.get().id(); }
    public static void clear() { LOCAL.remove(); }
}
