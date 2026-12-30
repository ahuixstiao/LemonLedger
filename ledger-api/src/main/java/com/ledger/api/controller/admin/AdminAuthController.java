package com.ledger.api.controller.admin;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.ledger.api.security.AuthPolicy;
import com.ledger.common.dto.admin.AdminLoginDTO;
import com.ledger.common.dto.admin.ChangePasswordDTO;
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
 * 后台登录鉴权接口。
 *
 * <p>方案与验收清单见 {@code docs/AUTH-PLAN.md}。
 * 密码用 hutool 的 BCrypt 校验，明文不落库、不落日志。</p>
 *
 * @author ahui
 * @since 2026-11-29
 */
@RestController
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@RequestMapping("/admin/auth")
@Slf4j
public class AdminAuthController {

    private final ISysUserService sysUserService;

    /**
     * 登录：校验账号密码后签发 token。
     *
     * @param loginDTO 账号 + 密码
     * @return token 与用户信息
     */
    @PostMapping("/login")
    public Result<Object> login(@Valid @RequestBody AdminLoginDTO loginDTO) {
        SysUser user = sysUserService.getByUsername(loginDTO.getUsername().trim());
        if (user == null || !BCrypt.checkpw(loginDTO.getPassword(), user.getPasswordHash())) {
            // 查不到和密码错用同一条消息，不泄露账号是否存在
            return Result.fail("账号或密码不正确");
        }
        if (user.getFlag() != null && user.getFlag() == 1) {
            return Result.fail("账号已停用，请联系管理员");
        }
        if (!AuthPolicy.isAdmin(user.getRole())) {
            return Result.fail("该账号不是管理员账号，请从首页登录");
        }

        StpUtil.login(user.getId());
        return Result.ok("登录成功", buildTokenData(user));
    }

    /**
     * 当前登录人信息：前端刷新页面后用来恢复登录态。
     *
     * @return 用户信息
     */
    @GetMapping("/me")
    public Result<Object> me() {
        long loginId = StpUtil.getLoginIdAsLong();
        SysUser user = sysUserService.getById(loginId);
        // 查不到：已被删除或停用（逻辑删除自动过滤），顺手踢掉登录态
        if (user == null) {
            StpUtil.logout();
            return Result.unauthorized("登录已失效，请重新登录");
        }
        return Result.ok(buildUserMap(user));
    }

    /**
     * 退出登录。
     *
     * @return result
     */
    @PostMapping("/logout")
    public Result<Object> logout() {
        StpUtil.logout();
        return Result.ok();
    }

    /**
     * 修改密码：校验旧密码后更新为新密码，并登出当前会话要求重新登录。
     *
     * @param changePasswordDTO 旧密码 + 新密码
     * @return result
     */
    @PostMapping("/changePassword")
    public Result<Object> changePassword(@Valid @RequestBody ChangePasswordDTO changePasswordDTO) {
        long loginId = StpUtil.getLoginIdAsLong();
        SysUser user = sysUserService.getById(loginId);
        if (user == null) {
            StpUtil.logout();
            return Result.unauthorized("登录已失效，请重新登录");
        }
        if (!BCrypt.checkpw(changePasswordDTO.getOldPassword(), user.getPasswordHash())) {
            return Result.fail("旧密码不正确");
        }
        if (BCrypt.checkpw(changePasswordDTO.getNewPassword(), user.getPasswordHash())) {
            return Result.fail("新密码不能与旧密码相同");
        }
        sysUserService.updatePasswordHash(user.getId(), BCrypt.hashpw(changePasswordDTO.getNewPassword()));
        // 改完密码把当前会话登出，前端引导用新密码重新登录
        StpUtil.logout();
        return Result.ok("密码修改成功，请重新登录");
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
        userMap.put("role", user.getRole());
        return userMap;
    }
}
