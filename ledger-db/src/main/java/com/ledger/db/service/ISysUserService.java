package com.ledger.db.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.ledger.db.entity.SysUser;

/**
 * <p>
 * 后台登录用户表 服务类
 * </p>
 *
 * @author ahui
 * @since 2026-11-29
 */
public interface ISysUserService extends IService<SysUser> {

    /**
     * 按登录账号查用户（绕过逻辑删除）。
     *
     * @param username 登录账号
     * @return 用户实体，查不到返回 null
     */
    SysUser getByUsername(String username);

    /**
     * 更新密码（BCrypt 密文，由调用方加密）。
     *
     * @param id           用户 id
     * @param passwordHash 新密码 BCrypt 密文
     */
    void updatePasswordHash(Integer id, String passwordHash);
}
