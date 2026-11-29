package com.ledger.common.dto.admin;

import lombok.Data;

import javax.validation.constraints.NotBlank;

/**
 * 后台登录请求参数。
 *
 * @author ahui
 * @since 2026-11-29
 */
@Data
public class AdminLoginDTO {

    /**
     * 登录账号。
     */
    @NotBlank(message = "账号不能为空")
    private String username;

    /**
     * 密码。
     */
    @NotBlank(message = "密码不能为空")
    private String password;
}
