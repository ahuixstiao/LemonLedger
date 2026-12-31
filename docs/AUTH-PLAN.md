# LemonLedger 后台登录鉴权方案（Sa-Token）

> 状态：**后台登录已实施并验收通过**（2026-11-29）；**2026-12-30 已扩展为员工前台登录 + 角色鉴权**（见第 8 节）。用户拍板项（初始版）：单角色 / 前台不拦 / 初始账号 admin+admin123 / Redis 持久化 / token 7 天 / 暂不做账号管理页。初始版全部 10 项验收实测通过（含重启不丢会话、停用账号拦截、前台不受影响、前端守卫跳转），详见 `CHANGES.md` 第 41 节。部署镜像 2.25，Redis 服务 redis:7-alpine 上线。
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

## 8. 2026-12-30 扩展：员工前台登录与角色鉴权

> 需求：给项目首页加上账号密码登录；员工登录后只能查看工单和认领工单，不能编辑、删除；员工账号 `user` / `user000`；鉴权继续使用项目已集成的 Sa-Token，不引入其他鉴权方式。上文第 1–6 节的“单角色 / 前台不拦”为 2026-11-29 初始方案记录，已由本节取代。

### 8.1 角色与权限规则

- `sys_user.role` 正式启用：`admin` = 管理员，`employee` = 前台员工；其他未知角色登录时报错并拒绝。
- 通过 `SysUserStpInterface` 实现 Sa-Token 的 `StpInterface.getRoleList`，角色来源为 `sys_user.role`（按登录 id 读取，账号停用/删除后角色为空）；角色判断仍由 `StpUtil.checkRole` / `hasRole` 完成。
- 后台 `/admin/**`：必须登录且为 `admin`；保留 `/admin/auth/login` 及样板图片 `imageView` 接口放行。管理员登录接口额外校验 `admin` 角色，员工不能从后台登录入口登录。
- 前台 `/emp/**`：必须登录；除 `GET` 外，仅 `POST /emp/job/claim`（认领工单）与 `POST /emp/auth/logout`（退出登录）对 `employee` 放行，其余非 GET 一律要求 `admin`。已登录管理员可正常使用前后台全部接口。
- 权限判定规则集中在 `AuthPolicy`，由 `SaTokenConfig` 的两段 `SaInterceptor` 调用；未登录 `NotLoginException` 返回 401，无角色 `NotRoleException` 返回 403（HTTP 仍 200，按 `Result.status` 判断）。

### 8.2 账号与迁移

- 新增 `deploy/migrate-0.0.21-employee-auth.sql`，同时更新 `ledger.sql` 的 `sys_user` 表注释及种子数据：保留 `admin` 管理员账号，并幂等插入前台员工账号 `user` / `user000`（BCrypt 哈希，昵称「员工」，角色 `employee`，`flag=0`）。
- 已部署库执行一次该迁移即可；`sys_user` 无结构变更，仅补充账号和注释。

### 8.3 接口

- 新增 `EmployeeAuthController`（`controller/employee/EmployeeAuthController.java`）：
  - `POST /emp/auth/login`：`{username, password}`，BCrypt 校验、`flag` 启用校验、角色必须为 `admin` 或 `employee`，成功后 `StpUtil.login(userId)`，返回 `{tokenName, tokenValue, user:{id, username, nickname, role}}`。
  - `GET /emp/auth/me`：返回当前登录用户；角色不受支持或账号停用时注销并返回 401。
  - `POST /emp/auth/logout`：注销当前会话。
- 其余 `/emp/**` 接口地址与业务行为不变，管理员不受影响；员工仅保留查询与认领能力。

### 8.4 前端

- 新增前台登录页 `view/Home/Login.vue`（路由 `/login`）；与后台 `/admin/login` 分别登录，前台页提供管理员登录入口，后台登录页提供返回生产中心入口。
- 路由守卫：`/`、`/workOrder`、`/samples` 需登录；未登录按区域跳 `/login` 或 `/admin/login` 并带 `redirect`；员工访问 `/admin/**` 返回首页；已登录用户访问对应登录页时回到所属首页。
- `base/auth.js` 统一提供登录态读写、角色判断与登出；`request.js` 的 401 处理按当前路由区分前后台登录页。`FrontShell.vue` 显示当前账号与角色并提供退出登录；管理员在前台顶栏还会看到与后台「返回生产中心」对应的「返回后台」入口，点击进入 `/admin/dashboard`，员工不显示该入口。
- `Home.vue`、`HomeTable.vue`、`JobWorkOrder.vue`、`WorkOrderTable.vue` 增加 `canManage` 暴露，员工在首页/工单页不渲染新增、编辑、删除入口，也不注册管理员快捷键；管理员界面保持原样（增删改 + 认领均可使用）。
- 前端隐藏入口仅用于界面体验，真正的权限边界在后端 Sa-Token 角色校验。

### 8.5 验证与部署

- 自动化：`mvn -q clean package` 通过，包含 `AuthPolicyTest`、`SysUserStpInterfaceTest`、`GlobalExceptionHandlerTest` 等共 74 项单元测试，0 失败/错误/跳过；前端构建成功并打入应用。
- 实库接口：验证员工登录/查询/认领、员工编辑/删除/保存/后台接口均 403、管理员全量可用、账号停用/未知角色/未登录/退出后旧 token 行为；临时测试数据已清理。
- 浏览器（Edge）：验证未登录拦截、员工登录、首页与工单页无编辑删除、认领成功、管理员登录与添加工单、移动端 390px 布局、token 失效自动跳登录页；脚本与控制台错误 0。
- 镜像：`docker-compose.yml` 更新为 `794862853/lemonledger:2.53`，应用容器已重建并通过健康检查；镜像已推送 Docker Hub。
