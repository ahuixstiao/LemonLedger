# LemonLedger 后台登录鉴权方案（Sa-Token）

> 状态：**已实施并验收通过**（2026-11-29）。用户拍板项：单角色 / 前台不拦 / 初始账号 admin+admin123 / Redis 持久化 / token 7 天 / 暂不做账号管理页。全部 10 项验收实测通过（含重启不丢会话、停用账号拦截、前台不受影响、前端守卫跳转），详见 `CHANGES.md` 第 41 节。部署镜像 2.25，Redis 服务 redis:7-alpine 上线。
> 框架：Sa-Token v1.46.0（`sa-token-spring-boot-starter` + `sa-token-redis-template`，兼容 Spring Boot 2.7.18 / JDK 17）。

## 0. 现状盘点（已核对代码）

| 项 | 现状 |
|---|---|
| 后端接口 | `/admin/**`（后台 16 个 Controller）、`/emp/**`（前台工人工单端）、`/lemonLedgerImages/**`（静态图片）、其余 SPA 路由由 `WebController` 转发 `index.html` |
| 用户体系 | **无**：`ledger.sql` 共 12 张业务表，没有用户表；全项目无 login/password 痕迹 |
| 拦截器先例 | `IdempotencyConfig` 已用 `WebMvcConfigurer.addInterceptors` 注册幂等拦截器，Sa-Token 拦截器同模式注册 |
| 统一返回 | `com.ledger.common.result.Result`：`{status, message, data}`，成功 200 / 失败 500 |
| 全局异常 | `GlobalExceptionHandler`（@RestControllerAdvice）已处理 BizException、参数校验、DuplicateKey 等 |
| 前端 | Vue3 + Element Plus + Vant；`ledger-view/src/base/request.js` 单例 axios（已有请求拦截器：清空参数 + 幂等头）；`router.js` 里 `/admin` 是后台区（14 个子页），前台 3 页无鉴权 |
| 部署 | nginx（`/api/` → `lemonledger:8080/`）+ docker-compose（lemonledger/mysql/nginx 三容器，网络 lemonledger_network）；生产 `VITE_BASE_URL=/api`；数据源配置在 `ledger-db/src/main/resources/application-db.yml`，Docker 用环境变量覆盖 |
| 可用密码库 | 已依赖 hutool-all 5.8.39，自带 `cn.hutool.crypto.digest.BCrypt`，**不需要**新增 spring-security 依赖 |
| 迁移先例 | `deploy/migrate-0.0.X.sql` 系列 + `UPGRADE-CHECKLIST.md`，新迁移按此命名 |

## 1. 方案总览（已确认版）

```
┌─────────────┐  POST /admin/auth/login   ┌──────────────────────────────┐
│  登录页      │ ─────────────────────────> │ AuthController               │
│  Login.vue  │ <── token + 用户信息 ────── │  校验账号密码(BCrypt)         │
└─────────────┘                            │  StpUtil.login(userId)       │
       │ 存 localStorage                    │  会话写入 Redis               │
       ▼                                    └──────────────────────────────┘
┌─────────────┐  后续请求带 header           ┌──────────────────────────────┐
│  后台页面    │  lemon-token: xxx ─────────> │ SaInterceptor (/admin/**)    │
│  Admin.vue  │                             │  StpUtil.checkLogin()        │
└─────────────┘                             │  （单角色，不用注解鉴权）       │
       ▲ 401 跳登录页                        └──────────────────────────────┘
```

确认的决策：
- **单角色**：只做登录校验，不启用 `@SaCheckRole`；`sys_user.role` 字段保留做将来扩展。
- **前台不拦**：`/emp/**`、`/`、`/workOrder`、`/samples` 不受影响。
- **初始账号**：`admin` / `admin123`（BCrypt 存储；文档提醒首登后可改，改密页面二期可选）。
- **Redis 持久化**：`sa-token-redis-template`（官方推荐方案）+ docker-compose 加 redis:7 服务；后端重启登录态不丢。
- token 走 **Header**（`lemon-token`），不用 Cookie，nginx 零改动。
- token 有效期 7 天；同账号可多地登录、每次登录独立 token。

## 2. 数据库改动（ledger.sql + 增量迁移）

### 2.1 新表 `sys_user`

```sql
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `username`      VARCHAR(50)  NOT NULL                COMMENT '登录账号',
  `password_hash` VARCHAR(100) NOT NULL                COMMENT 'BCrypt 哈希',
  `nickname`      VARCHAR(50)  NOT NULL                COMMENT '显示名',
  `role`          VARCHAR(20)  NOT NULL DEFAULT 'admin' COMMENT '角色（预留，当前单角色不启用校验）',
  `status`        TINYINT      NOT NULL DEFAULT 1      COMMENT '1=正常 0=停用',
  `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='后台登录用户';
```

- 种子管理员：`INSERT INTO sys_user (username, password_hash, nickname, role) VALUES ('admin', '<BCrypt哈希>', '管理员', 'admin');`
- 哈希由 hutool `BCrypt.hashpw("admin123")` 生成后写入（实施时真实生成，不存明文）。
- 落地两份：`ledger.sql` 末尾追加（新装库直接用）；`deploy/migrate-0.0.8-auth.sql`（已部署库增量执行）。

### 2.2 实体 / Mapper / Service（ledger-db，照现有写法）

```
ledger-db/src/main/java/com/ledger/db/
├── entity/SysUser.java              # @TableName("sys_user")
├── mapper/SysUserMapper.java        # extends BaseMapper<SysUser>
└── service/ISysUserService.java     # getByUsername(String) → LambdaQuery
```

## 3. 后端改动（ledger-api）

### 3.1 依赖（已加）

- 根 `pom.xml` `<dependencyManagement>`：`sa-token-spring-boot-starter`、`sa-token-redis-template`（版本 `${saToken.version}`=1.46.0）。
- `ledger-api/pom.xml`：`sa-token-spring-boot-starter`、`sa-token-redis-template`、`spring-boot-starter-data-redis`、`commons-pool2`。
- 注意：v1.46.0 的 `sa-token-redis-template` 使用 Redis 6.0+ 的 `SET KEEPTTL`，docker 用 **redis:7** 即可。

### 3.2 配置（application.yml 已加）

```yaml
spring:
  redis:
    host: ${SPRING_REDIS_HOST:127.0.0.1}
    port: ${SPRING_REDIS_PORT:6379}
    database: ${SPRING_REDIS_DATABASE:1}
    timeout: 5s
    lettuce:
      pool:
        max-active: 20
        max-idle: 10
        min-idle: 2

sa-token:
  token-name: lemon-token
  timeout: 604800
  active-timeout: -1
  is-concurrent: true
  is-share: false
  token-style: uuid
  is-log: false
  is-read-cookie: false
  is-print: false
```

### 3.3 鉴权拦截器（新类 `config/SaTokenConfig.java`）

```java
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 后台全部接口需要登录；登录接口放行；单角色，不用注解鉴权
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/admin/**")
                .excludePathPatterns("/admin/auth/login");
    }
}
```

### 3.4 登录控制器（新类 `controller/admin/auth/AdminAuthController.java`）

- `POST /admin/auth/login` `{username, password}` → 查库 → `BCrypt.checkpw` → `status==1` → `StpUtil.login(user.getId())` → 返回 `{tokenName, tokenValue, user:{id, username, nickname, role}}`。
- `GET /admin/auth/me` → `StpUtil.getLoginIdAsLong()` 查当前登录人（前端刷新恢复用）；账号被删/停用时顺手 `StpUtil.logout()`。
- `POST /admin/auth/logout` → `StpUtil.logout()`。
- 登录失败返回业务 message（前端 `ElMessage` 弹提示）。

### 3.5 统一返回与全局异常

- `Result` 增加 `public static <T> Result<T> unauthorized(String message)`（status=401 业务码；HTTP 仍 200，前端按 body.status 判断）。
- `GlobalExceptionHandler` 增加：

```java
@ExceptionHandler(NotLoginException.class)
public Result<Object> handleNotLogin(NotLoginException e) {
    return Result.unauthorized("未登录或登录已过期");
}
```

## 4. 前端改动（ledger-view）

### 4.1 `base/request.js`
- 请求拦截器：localStorage 有 `lemon-token` 就注入 `config.headers['lemon-token']`。
- 响应拦截器：`body.status === 401` → 清 token/用户缓存 → 跳 `/admin/login?redirect=<当前路径>`。

### 4.2 `router/router.js`
- `/admin` 路由加 `meta: { requiresAuth: true }`。
- 新增 `/admin/login` 路由（独立全屏页，不进 Admin 布局）。
- `router.beforeEach`：后台区无 token → 跳登录页（带 redirect）；已登录访问登录页 → 回看板。

### 4.3 新页面 `view/Admin/Login.vue`
- 风格照 `docs/UI-PAGE-TEMPLATE.md`：左品牌区（LemonLedger + 一句说明），右登录卡（账号/密码/登录按钮/回车提交）。
- 成功后存 `lemon-token` + `lemon-user`，跳 redirect 页或看板。

### 4.4 `view/Admin/Admin.vue`
- 顶栏 `admin-topbar__meta` 加用户名下拉 + 「退出登录」（调 logout → 清缓存 → 跳登录页）。
- `onMounted` 无 `lemon-user` 时调 `GET /admin/auth/me` 恢复。

## 5. 实施顺序（执行中）

| 步骤 | 内容 | 状态 |
|---|---|---|
| ① | ledger.sql 加 sys_user 表；deploy/migrate-0.0.8-auth.sql；生成 BCrypt 种子 | 待做 |
| ② | ledger-db 加 SysUser entity/mapper/service | 待做 |
| ③ | pom 依赖 + application.yml 配置 | ✅ 已完成 |
| ④ | SaTokenConfig + Result.unauthorized + 全局异常 handler | 待做 |
| ⑤ | AdminAuthController（login/me/logout） | 待做 |
| ⑥ | 前端 request.js / router.js / Login.vue / Admin.vue | 待做 |
| ⑦ | 角色注解：**已确认单角色，跳过** | — |
| ⑧ | docker-compose 加 redis:7；构建、部署、走验收清单 | 待做 |

## 6. 验收清单

1. 未登录访问 `/admin/dashboard` → 自动跳 `/admin/login?redirect=...`。
2. 错误密码 → 弹「账号或密码不正确」；空输入前端校验拦截。
3. 正确登录 → 进看板；**刷新页面不掉登录**（token 在 localStorage）。
4. 停用账号登录 → 「账号已停用」。
5. 直接 curl `/admin/dashboard/summary`（无 header）→ `{status:401,...}`；伪造 token 同。
6. 退出登录 → 再访问后台任意页 → 跳登录页。
7. 前台 `/`、`/workOrder`、`/samples` 和所有 `/emp/**` 接口不受影响。
8. 员工扫码认领等前台写操作回归正常（幂等拦截器与鉴权拦截器共存无冲突）。
9. **后端容器重启 → 登录态不丢**（Redis 持久化生效）。
10. redis 容器重启/数据卷在 → 登录态仍不丢；`docker exec redis redis-cli keys 'lemon-token*'` 能看到会话键。

## 7. 可选项（默认不做，用户要再加）

- **登录失败限流 / 封禁**：Sa-Token 自带 `StpUtil.disable` 封禁 API，可加「连续错 5 次封 10 分钟」。
- **改密页 / 首登强制改密**：`/admin/auth/password` 接口 + 页面（二期）。
- **账号管理页**：增删/停用/重置密码（用户已确认暂不做，SQL 维护）。
- **操作日志**：Sa-Token 全局侦听器记录登录/退出事件。
