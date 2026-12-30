package com.ledger.api.security;

import cn.dev33.satoken.stp.StpInterface;
import com.ledger.db.entity.SysUser;
import com.ledger.db.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * 让 Sa-Token 从 sys_user.role 读取当前登录账号的角色。
 *
 * <p>每次校验都会通过 {@code getById} 查询有效用户（逻辑删除/停用会被过滤），
 * 因此被停用的账号即使还持有 token 也无法再通过角色校验。</p>
 *
 * @author ahui
 * @since 2026-12-30
 */
@Component
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class SysUserStpInterface implements StpInterface {

    private final ISysUserService sysUserService;

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        SysUser user = findActiveUser(loginId);
        if (user == null || !AuthPolicy.isSupportedRole(user.getRole())) {
            return Collections.emptyList();
        }
        return Collections.singletonList(user.getRole().trim());
    }

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        return Collections.emptyList();
    }

    private SysUser findActiveUser(Object loginId) {
        if (loginId == null) {
            return null;
        }
        try {
            return sysUserService.getById(Integer.valueOf(String.valueOf(loginId)));
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
