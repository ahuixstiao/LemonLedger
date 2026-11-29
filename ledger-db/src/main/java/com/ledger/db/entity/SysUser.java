package com.ledger.db.entity;

import com.ledger.common.entity.ParentEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * <p>
 * 后台登录用户表
 * </p>
 *
 * <p>登录鉴权见 {@code docs/AUTH-PLAN.md}（Sa-Token）。
 * 当前是单角色，{@code role} 只做预留，不启用 {@code @SaCheckRole} 校验。</p>
 *
 * @author ahui
 * @since 2026-11-29
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysUser extends ParentEntity {

    @Serial
    private static final long serialVersionUID = -7865921410582352341L;

    /**
     * 登录账号
     */
    private String username;

    /**
     * 密码哈希（BCrypt，明文永不落库）
     */
    private String passwordHash;

    /**
     * 显示名
     */
    private String nickname;

    /**
     * 角色（预留：admin 等，当前单角色不启用校验）
     */
    private String role;
}
