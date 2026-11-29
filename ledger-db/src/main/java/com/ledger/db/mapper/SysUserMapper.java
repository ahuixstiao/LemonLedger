package com.ledger.db.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ledger.db.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * <p>
 * 后台登录用户表 Mapper 接口
 * </p>
 *
 * @author ahui
 * @since 2026-11-29
 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    /**
     * 按登录账号查用户，绕过逻辑删除自动条件。
     *
     * <p>停用的账号（flag=1）也要能查出来，由登录逻辑区分「密码错误」和「账号已停用」。</p>
     *
     * @param username 登录账号
     * @return 用户实体，查不到返回 null
     */
    @Select("SELECT * FROM sys_user WHERE username = #{username} LIMIT 1")
    SysUser selectByUsernameIgnoreFlag(@Param("username") String username);
}
