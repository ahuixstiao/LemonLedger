package com.ledger.api.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthPolicyTest {

    @Test
    @DisplayName("角色识别：只接受 admin / employee，忽略首尾空格")
    void recognizesSupportedRoles() {
        assertTrue(AuthPolicy.isAdmin("admin"));
        assertTrue(AuthPolicy.isAdmin(" admin "));
        assertTrue(AuthPolicy.isEmployee("employee"));
        assertTrue(AuthPolicy.isSupportedRole("employee"));
        assertFalse(AuthPolicy.isSupportedRole("guest"));
        assertFalse(AuthPolicy.isSupportedRole(""));
        assertFalse(AuthPolicy.isSupportedRole(null));
    }

    @Test
    @DisplayName("员工前台权限：所有 GET 放行，写操作只放行认领与退出登录")
    void employeeEndpointRules() {
        assertFalse(AuthPolicy.isAdminOnlyEmpEndpoint("GET", "/emp/workOrder"));
        assertFalse(AuthPolicy.isAdminOnlyEmpEndpoint("get", "/emp/list"));
        assertFalse(AuthPolicy.isAdminOnlyEmpEndpoint("POST", "/emp/job/claim"));
        assertFalse(AuthPolicy.isAdminOnlyEmpEndpoint("POST", "/emp/auth/logout"));
        assertFalse(AuthPolicy.isAdminOnlyEmpEndpoint("POST", "/emp/job/claim/"));

        assertTrue(AuthPolicy.isAdminOnlyEmpEndpoint("POST", "/emp/workOrder"));
        assertTrue(AuthPolicy.isAdminOnlyEmpEndpoint("PUT", "/emp/job/update"));
        assertTrue(AuthPolicy.isAdminOnlyEmpEndpoint("DELETE", "/emp/job/delete/1"));
        assertTrue(AuthPolicy.isAdminOnlyEmpEndpoint("POST", "/emp/job/save"));
        assertTrue(AuthPolicy.isAdminOnlyEmpEndpoint("POST", "/emp/job/claim/../save"));
    }
}
