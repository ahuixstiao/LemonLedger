package com.ledger.api.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 登录鉴权配置。
 *
 * <p>后台接口全部要求登录；登录接口放行。当前是单角色，
 * 不启用 {@code @SaCheckRole} 注解校验，只做「有没有登录」这道闸。</p>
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
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/admin/**")
                .excludePathPatterns(
                        "/admin/auth/login",
                        // 样板图片是公开资源：前台工单页与压花图片页直接引图，
                        // 浏览器 img 标签不携带 token，这里放行读取接口。
                        "/admin/factoryStyle/imageView/**",
                        // 模具图片同理：后台列表里的缩略图走 img 标签，不带 token。
                        "/admin/moldFee/imageView/**"
                );
    }
}
