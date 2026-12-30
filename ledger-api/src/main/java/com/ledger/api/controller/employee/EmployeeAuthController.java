package com.ledger.api.controller.employee;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.ledger.api.security.AuthPolicy;
import com.ledger.common.dto.admin.AdminLoginDTO;
import com.ledger.common.result.Result;
import com.ledger.db.entity.SysUser;
import com.ledger.db.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 前台登录鉴权接口（管理员与员工共用，角色决定后续可执行的操作）。
 *
 * @author ahui
 * @since 2026-12-30
 */
@RestController
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@RequestMapping("/emp/auth")
@Slf4j
public class EmployeeAuthController {

    private final ISysUserService sysUserService;

    @PostMapping("/login")
    public Result<Object> login(@Valid @RequestBody AdminLoginDTO loginDTO) {
        SysUser user = sysUserService.getByUsername(loginDTO.getUsername().trim());
        if (user == null || !BCrypt.checkpw(loginDTO.getPassword(), user.getPasswordHash())) {
            return Result.fail("账号或密码不正确");
        }
        if (user.getFlag() != null && user.getFlag() == 1) {
            return Result.fail("账号已停用，请联系管理员");
        }
        if (!AuthPolicy.isSupportedRole(user.getRole())) {
            return Result.fail("账号未配置可用角色，请联系管理员");
        }

        StpUtil.login(user.getId());
        return Result.ok("登录成功", buildTokenData(user));
    }

    @GetMapping("/me")
    public Result<Object> me() {
        long loginId = StpUtil.getLoginIdAsLong();
        SysUser user = sysUserService.getById(loginId);
        if (user == null || !AuthPolicy.isSupportedRole(user.getRole())) {
            StpUtil.logout();
            return Result.unauthorized("登录已失效，请重新登录");
        }
        return Result.ok(buildUserMap(user));
    }

    @PostMapping("/logout")
    public Result<Object> logout() {
        StpUtil.logout();
        return Result.ok();
    }

    private Map<String, Object> buildTokenData(SysUser user) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tokenName", StpUtil.getTokenName());
        data.put("tokenValue", StpUtil.getTokenValue());
        data.put("user", buildUserMap(user));
        return data;
    }

    private Map<String, Object> buildUserMap(SysUser user) {
        Map<String, Object> userMap = new LinkedHashMap<>();
        userMap.put("id", user.getId());
        userMap.put("username", user.getUsername());
        userMap.put("nickname", user.getNickname());
        userMap.put("role", user.getRole().trim());
        return userMap;
    }
}
