package com.ledger.db.impl;

import com.ledger.db.entity.SysUser;
import com.ledger.db.mapper.SysUserMapper;
import com.ledger.db.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * <p>
 * 后台登录用户表 服务实现类
 * </p>
 *
 * @author ahui
 * @since 2026-11-29
 */
@Service
@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class SysUserServiceImpl extends LedgerServiceImpl<SysUserMapper, SysUser> implements ISysUserService {

    private final SysUserMapper sysUserMapper;

    /**
     * 按登录账号查用户（绕过逻辑删除，停用账号也能查出来）。
     *
     * @param username 登录账号
     * @return 用户实体，查不到返回 null
     */
    @Override
    public SysUser getByUsername(String username) {
        return sysUserMapper.selectByUsernameIgnoreFlag(username);
    }

    /**
     * 更新密码：MyBatis-Plus 的 updateById 只更新非 null 字段，这里只带 id 和密文。
     */
    @Override
    public void updatePasswordHash(Integer id, String passwordHash) {
        SysUser update = new SysUser();
        update.setId(id);
        update.setPasswordHash(passwordHash);
        sysUserMapper.updateById(update);
    }
}
