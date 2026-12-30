package com.ledger.api.security;

import com.ledger.db.entity.SysUser;
import com.ledger.db.service.ISysUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SysUserStpInterfaceTest {

    private final ISysUserService sysUserService = mock(ISysUserService.class);
    private final SysUserStpInterface stpInterface = new SysUserStpInterface(sysUserService);

    @Test
    @DisplayName("角色提供器：从 sys_user.role 返回当前有效账号的角色")
    void returnsRoleFromActiveUser() {
        SysUser admin = user(1, "admin");
        SysUser employee = user(2, "employee");
        when(sysUserService.getById(1)).thenReturn(admin);
        when(sysUserService.getById(2)).thenReturn(employee);

        assertEquals(Collections.singletonList("admin"), stpInterface.getRoleList(1L, "login"));
        assertEquals(Collections.singletonList("employee"), stpInterface.getRoleList("2", "login"));
        assertTrue(stpInterface.getPermissionList(1L, "login").isEmpty());
    }

    @Test
    @DisplayName("角色提供器：停用账号、未知角色或非法 loginId 都返回空角色")
    void returnsEmptyForDisabledOrUnknownUser() {
        when(sysUserService.getById(3)).thenReturn(null);
        when(sysUserService.getById(4)).thenReturn(user(4, "guest"));
        when(sysUserService.getById(5)).thenReturn(user(5, null));

        assertTrue(stpInterface.getRoleList(3L, "login").isEmpty());
        assertTrue(stpInterface.getRoleList(4L, "login").isEmpty());
        assertTrue(stpInterface.getRoleList(5L, "login").isEmpty());
        assertTrue(stpInterface.getRoleList("not-a-number", "login").isEmpty());
        assertTrue(stpInterface.getRoleList(null, "login").isEmpty());
    }

    private SysUser user(int id, String role) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setRole(role);
        return user;
    }
}
