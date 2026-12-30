package com.ledger.api.security;

/**
 * 后台管理员与前台员工的权限策略。
 *
 * <p>只做纯规则判断，便于单元测试覆盖；实际的登录态与角色校验由 Sa-Token 完成。</p>
 *
 * @author ahui
 * @since 2026-12-30
 */
public final class AuthPolicy {

    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_EMPLOYEE = "employee";

    /** 员工在前台可执行的写操作：认领工单、退出登录。 */
    public static final String EMPLOYEE_CLAIM_PATH = "/emp/job/claim";
    public static final String EMPLOYEE_LOGOUT_PATH = "/emp/auth/logout";

    private AuthPolicy() {
    }

    public static boolean isAdmin(String role) {
        return ROLE_ADMIN.equals(normalize(role));
    }

    public static boolean isEmployee(String role) {
        return ROLE_EMPLOYEE.equals(normalize(role));
    }

    public static boolean isSupportedRole(String role) {
        return isAdmin(role) || isEmployee(role);
    }

    /**
     * 前台员工是否允许该非 GET 请求。
     *
     * @param method HTTP 方法
     * @param path   请求路径（不含 query string）
     * @return true 表示员工可调用
     */
    public static boolean isEmployeeAllowedNonGet(String method, String path) {
        if (!"POST".equalsIgnoreCase(method) || path == null) {
            return false;
        }
        String normalizedPath = path.length() > 1 && path.endsWith("/")
                ? path.substring(0, path.length() - 1)
                : path;
        return EMPLOYEE_CLAIM_PATH.equals(normalizedPath) || EMPLOYEE_LOGOUT_PATH.equals(normalizedPath);
    }

    /**
     * 前台接口中是否仅管理员可调用。
     * 员工可以访问所有 GET 接口（查看工单、工资、员工等基础数据）以及认领、退出登录。
     *
     * @param method HTTP 方法
     * @param path   请求路径
     * @return true 表示必须管理员角色
     */
    public static boolean isAdminOnlyEmpEndpoint(String method, String path) {
        if ("GET".equalsIgnoreCase(method)) {
            return false;
        }
        return !isEmployeeAllowedNonGet(method, path);
    }

    private static String normalize(String role) {
        return role == null ? null : role.trim();
    }
}
