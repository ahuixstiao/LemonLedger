package com.ledger.api.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.context.model.SaRequest;
import cn.dev33.satoken.stp.StpUtil;
import com.ledger.api.security.AuthPolicy;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 登录鉴权配置。
 *
 * <p>后台接口要求管理员角色；前台接口要求登录，员工可查看并可认领工单，
 * 编辑/删除等写操作仅管理员可调用。角色由 {@code sys_user.role} 提供，
 * 通过 {@link com.ledger.api.security.SysUserStpInterface} 交给 Sa-Token 校验。</p>
 *
 * <p>未登录时拦截器抛 {@link cn.dev33.satoken.exception.NotLoginException}，
 * 由 {@code GlobalExceptionHandler} 翻译成统一的 401 返回，前端据此跳登录页。</p>
 *
 * @author ahui
 * @since 2026-11-29
 */
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> {
                    StpUtil.checkLogin();
                    StpUtil.checkRole(AuthPolicy.ROLE_ADMIN);
                }))
                .addPathPatterns("/admin/**")
                .excludePathPatterns(
                        "/admin/auth/login",
                        // 样板图片是公开资源：前台工单页与压花图片页直接引图，
                        // 浏览器 img 标签不携带 token，这里放行读取接口。
                        "/admin/factoryStyle/imageView/**",
                        // 模具图片同理：后台列表里的缩略图走 img 标签，不带 token。
                        "/admin/moldFee/imageView/**"
                );

        registry.addInterceptor(new SaInterceptor(handle -> {
                    StpUtil.checkLogin();
                    if (StpUtil.hasRole(AuthPolicy.ROLE_ADMIN)) {
                        return;
                    }
                    StpUtil.checkRole(AuthPolicy.ROLE_EMPLOYEE);
                    SaRequest request = SaHolder.getRequest();
                    if (AuthPolicy.isAdminOnlyEmpEndpoint(request.getMethod(), request.getRequestPath())) {
                        StpUtil.checkRole(AuthPolicy.ROLE_ADMIN);
                    }
                }))
                .addPathPatterns("/emp/**")
                .excludePathPatterns("/emp/auth/login");
    }
}
