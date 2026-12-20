package com.ledger.api.audit;

import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledger.common.result.Result;
import com.ledger.db.entity.AuditLog;
import com.ledger.db.entity.SysUser;
import com.ledger.db.service.IAuditLogService;
import com.ledger.db.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 统一审计所有控制器的非只读请求（当前均为财务/基础资料写入、图片上传及后台鉴权操作）。
 *
 * <p>审计记录只追加：记录操作人/匿名终端、请求动作、脱敏参数、可可靠关联 ID 时的变更前后
 * 数据库行与真实成败。失败的业务操作也记录；审计自身写库失败只告警，不改变已发生的业务结果。</p>
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class FinancialAuditAspect {

    private static final String ANONYMOUS = "ANONYMOUS";
    private static final String ADMIN = "ADMIN";
    private static final String SUCCESS = "SUCCESS";
    private static final String FAILURE = "FAILURE";

    private final IAuditLogService auditLogService;
    private final ISysUserService sysUserService;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final Environment environment;

    @Around("execution(public * com.ledger.api.controller..*(..))")
    public Object audit(ProceedingJoinPoint joinPoint) throws Throwable {
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        HttpServletRequest request = attributes == null ? null : attributes.getRequest();
        if (request == null || isReadOnly(request.getMethod())) {
            return joinPoint.proceed();
        }

        long started = System.nanoTime();
        AuditLog entry = begin(joinPoint, request);
        Object result = null;
        Throwable failure = null;
        try {
            result = joinPoint.proceed();
            return result;
        } catch (Throwable throwable) {
            failure = throwable;
            throw throwable;
        } finally {
            finish(entry, joinPoint, request, result, failure, started);
        }
    }

    private boolean isReadOnly(String method) {
        return "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)
                || "OPTIONS".equalsIgnoreCase(method) || "TRACE".equalsIgnoreCase(method);
    }

    private AuditLog begin(ProceedingJoinPoint joinPoint, HttpServletRequest request) {
        AuditLog entry = new AuditLog();
        entry.setRequestId(UUID.randomUUID().toString().replace("-", ""));
        entry.setOccurredAt(LocalDateTime.now());
        entry.setHttpMethod(request.getMethod().toUpperCase(Locale.ROOT));
        entry.setRequestPath(truncate(request.getRequestURI(), 255));
        entry.setAction(truncate(actionOf(request), 160));
        entry.setClientIp(truncate(clientIp(request), 64));

        String loginUsername = loginUsername(request, joinPoint);
        entry.setActorType(ANONYMOUS);
        entry.setActorName(null);
        try {
            if (StpUtil.isLogin()) {
                String loginId = StpUtil.getLoginIdAsString();
                entry.setActorType(ADMIN);
                entry.setActorId(truncate(loginId, 64));
                entry.setActorName(adminName(loginId));
            }
        } catch (Exception exception) {
            // 在非 Sa-Token 上下文或未登录请求下按匿名终端记录。
        }
        if (ANONYMOUS.equals(entry.getActorType())) {
            entry.setActorName(anonymousName(request));
            if (loginUsername != null) {
                // 失败的登录尝试单独标明所尝试的账号，不记录口令或 token。
                entry.setActorType("LOGIN_ATTEMPT");
                entry.setActorName(truncate(loginUsername, 128));
            }
        }

        ResourceRef resource = resolveResource(request, joinPoint);
        entry.setResourceType(resource.type);
        entry.setResourceId(resource.id == null ? null : String.valueOf(resource.id));
        entry.setPayloadJson(payloadJson(joinPoint, request));
        if (resource.table != null && resource.id != null) {
            entry.setBeforeJson(readRow(resource.table, resource.id));
        }
        return entry;
    }

    private void finish(AuditLog entry, ProceedingJoinPoint joinPoint, HttpServletRequest request,
                        Object result, Throwable failure, long started) {
        try {
            entry.setDurationMs((int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - started) / 1_000_000L));
            boolean success = failure == null;
            if (result instanceof Result) {
                Result<?> response = (Result<?>) result;
                entry.setResultStatus(response.getStatus());
                entry.setSummary(truncate(cleanText(response.getMessage()), 512));
                if (response.getStatus() == null || response.getStatus() != 200) {
                    success = false;
                    if (entry.getErrorDetail() == null) {
                        entry.setErrorDetail(truncate(cleanText(response.getMessage()), 1024));
                    }
                }
            } else if (failure == null) {
                entry.setResultStatus(HttpServletResponse.SC_OK);
            }
            if (failure != null) {
                entry.setOutcome(FAILURE);
                entry.setResultStatus(500);
                Throwable root = failure;
                while (root.getCause() != null && root.getCause() != root) {
                    root = root.getCause();
                }
                entry.setErrorDetail(truncate(scrubError(root.getClass().getSimpleName() + ": " + root.getMessage()), 1024));
                if (entry.getSummary() == null) {
                    entry.setSummary(truncate(scrubError(root.getMessage()), 512));
                }
            } else {
                entry.setOutcome(success ? SUCCESS : FAILURE);
            }

            String path = request.getRequestURI();
            if ("/admin/auth/login".equals(path) && success) {
                try {
                    String loginId = StpUtil.getLoginIdAsString();
                    entry.setActorType(ADMIN);
                    entry.setActorId(truncate(loginId, 64));
                    entry.setActorName(truncate(loginUsername(request, joinPoint), 128));
                } catch (Exception ignored) {
                    // 登录成功但会话读取异常时保留登录尝试标识，不影响登录响应。
                }
            }

            ResourceRef resource = resolveResource(request, joinPoint);
            if (success && resource.table != null && resource.id != null) {
                entry.setAfterJson(readRow(resource.table, resource.id));
            }
            auditLogService.record(entry);
        } catch (Throwable auditFailure) {
            // 不把审计持久化故障混同于业务失败，使用带 requestId 的错误日志留排查线索。
            log.error("审计日志写入失败 requestId={} action={}", entry.getRequestId(), entry.getAction(), auditFailure);
            if (failure != null) {
                log.error("原业务异常 requestId={}", entry.getRequestId(), failure);
            }
        }
    }

    private String actionOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            uri = "";
        }
        String normalized = uri.replaceAll("/\\d+(?=/|$)", "/{id}");
        return request.getMethod().toUpperCase(Locale.ROOT) + " " + normalized;
    }

    private String clientIp(HttpServletRequest request) {
        String realIp = request.getHeader("X-Real-IP");
        if (hasText(realIp)) {
            return realIp.trim();
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (hasText(forwarded)) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        return request.getRemoteAddr();
    }

    private String adminName(String loginId) {
        try {
            SysUser user = sysUserService.getById(Integer.valueOf(loginId));
            if (user != null) {
                String username = hasText(user.getUsername()) ? user.getUsername() : ("管理员#" + loginId);
                return truncate(hasText(user.getNickname()) ? username + "（" + user.getNickname() + "）" : username, 128);
            }
        } catch (Exception ignored) {
            // 用户查询失败时仍记录已认证的登录 ID。
        }
        return "管理员#" + loginId;
    }

    private String anonymousName(HttpServletRequest request) {
        String device = request.getHeader("X-Device-Id");
        if (device != null && device.matches("[A-Za-z0-9_-]{8,64}")) {
            return "终端:" + device;
        }
        String raw = nullToEmpty(request.getRemoteAddr()) + "|" + nullToEmpty(request.getHeader("User-Agent"));
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                hex.append(String.format("%02x", hash[i] & 0xff));
            }
            return "匿名终端:" + hex;
        } catch (Exception ignored) {
            return "匿名终端";
        }
    }

    /** 仅登录接口取提交的 username 作为失败尝试标识；不读取口令字段。 */
    private String loginUsername(HttpServletRequest request, ProceedingJoinPoint joinPoint) {
        if (!"/admin/auth/login".equals(request.getRequestURI())) {
            return null;
        }
        for (Object arg : joinPoint.getArgs()) {
            if (arg == null || arg instanceof ServletRequest || arg instanceof ServletResponse) {
                continue;
            }
            try {
                Method getter = arg.getClass().getMethod("getUsername");
                Object value = getter.invoke(arg);
                if (value instanceof String && hasText((String) value)) {
                    return cleanText((String) value).trim();
                }
            } catch (Exception ignored) {
                // 非登录 DTO 不含 username。
            }
        }
        return null;
    }

    private String payloadJson(ProceedingJoinPoint joinPoint, HttpServletRequest request) {
        try {
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            String[] names = signature.getParameterNames();
            Object[] args = joinPoint.getArgs();
            Map<String, Object> payload = new LinkedHashMap<>();
            for (int i = 0; i < args.length; i++) {
                Object arg = args[i];
                if (arg instanceof ServletRequest || arg instanceof ServletResponse) {
                    continue;
                }
                String name = names != null && names.length == args.length ? names[i] : "arg" + i;
                payload.put(name, sanitize(arg));
            }
            if (!request.getParameterMap().isEmpty()) {
                Map<String, Object> parameters = new LinkedHashMap<>();
                request.getParameterMap().forEach((key, values) -> {
                    if (isSensitiveKey(key)) {
                        parameters.put(key, "[REDACTED]");
                    } else {
                        parameters.put(key, sanitize(values));
                    }
                });
                payload.put("queryOrForm", parameters);
            }
            String json = objectMapper.writeValueAsString(payload);
            return json.length() > 20000 ? json.substring(0, 20000) + "…[truncated]" : json;
        } catch (Exception exception) {
            return "{\"_serialization_error\":\"" + exception.getClass().getSimpleName() + "\"}";
        }
    }

    private Object sanitize(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof MultipartFile) {
            MultipartFile file = (MultipartFile) value;
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("fileName", truncate(cleanText(file.getOriginalFilename()), 200));
            metadata.put("sizeBytes", file.getSize());
            metadata.put("declaredContentType", truncate(cleanText(file.getContentType()), 100));
            return metadata;
        }
        if (value instanceof byte[]) {
            return "[binary " + ((byte[]) value).length + " bytes]";
        }
        if (value instanceof CharSequence || value instanceof Number || value instanceof Boolean
                || value instanceof Character || value instanceof Enum || value instanceof java.time.temporal.TemporalAccessor
                || value instanceof java.math.BigDecimal) {
            return value;
        }
        if (value instanceof Map) {
            Map<String, Object> safe = new LinkedHashMap<>();
            ((Map<?, ?>) value).forEach((key, item) -> {
                String keyText = String.valueOf(key);
                safe.put(keyText, isSensitiveKey(keyText) ? "[REDACTED]" : sanitize(item));
            });
            return safe;
        }
        if (value instanceof Iterable) {
            List<Object> list = new ArrayList<>();
            for (Object item : (Iterable<?>) value) {
                list.add(sanitize(item));
            }
            return list;
        }
        if (value.getClass().isArray()) {
            List<Object> list = new ArrayList<>();
            int length = java.lang.reflect.Array.getLength(value);
            for (int i = 0; i < length; i++) {
                list.add(sanitize(java.lang.reflect.Array.get(value, i)));
            }
            return list;
        }
        try {
            JsonNode node = objectMapper.valueToTree(value);
            return sanitizeNode(node);
        } catch (Exception ignored) {
            return "[" + value.getClass().getSimpleName() + "]";
        }
    }

    private Object sanitizeNode(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            Map<String, Object> safe = new LinkedHashMap<>();
            node.fields().forEachRemaining(field -> safe.put(field.getKey(),
                    isSensitiveKey(field.getKey()) ? "[REDACTED]" : sanitizeNode(field.getValue())));
            return safe;
        }
        if (node.isArray()) {
            List<Object> list = new ArrayList<>();
            node.forEach(item -> list.add(sanitizeNode(item)));
            return list;
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return node.asText();
    }

    private boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String lower = key.toLowerCase(Locale.ROOT);
        return lower.contains("password") || lower.contains("passwd") || lower.equals("pwd")
                || lower.contains("passwordhash") || lower.contains("token") || lower.contains("secret")
                || lower.contains("authorization") || lower.contains("cookie") || lower.contains("credential");
    }

    /** 表名只来自此固定映射，绝不接受客户端输入、实体类名或任意 SQL 标识符。 */
    private ResourceRef resolveResource(HttpServletRequest request, ProceedingJoinPoint joinPoint) {
        String path = request.getRequestURI();
        if (path == null) {
            return ResourceRef.none();
        }
        if (path.startsWith("/admin/auth/")) {
            return new ResourceRef("ADMIN_ACCOUNT", null, null);
        }
        String type = null;
        String table = null;
        if (path.startsWith("/admin/factoryBill/excel/")) {
            type = "BILL_EXPORT";
        } else if (path.startsWith("/admin/factoryBill")) {
            type = "FACTORY_BILL";
            table = "factory_bill";
        } else if (path.startsWith("/admin/settlement")) {
            type = "SETTLEMENT";
            table = "factory_bill_settlement";
        } else if (path.startsWith("/admin/factoryStyle") || path.startsWith("/emp/factoryStyle")) {
            type = "FACTORY_STYLE";
            table = "factory_style";
        } else if (path.startsWith("/admin/moldFee") || path.startsWith("/emp/moldFee")) {
            type = "MOLD_FEE";
            table = "factory_mold_fee";
        } else if (path.startsWith("/admin/factoryPieceRate") || path.startsWith("/emp/factoryPieceRate")) {
            type = "FACTORY_PIECE_RATE";
            table = "factory_piece_rate";
        } else if (path.startsWith("/admin/factory") || path.startsWith("/emp/factory")) {
            type = "FACTORY";
            table = "factory";
        } else if (path.startsWith("/admin/jobPieceRate")) {
            type = "JOB_PIECE_RATE";
            table = "job_piece_rate";
        } else if (path.startsWith("/admin/jobCategory")) {
            type = "JOB_CATEGORY";
            table = "job_category";
        } else if (path.startsWith("/admin/jobMode")) {
            type = "JOB_MODE";
            table = "job_mode";
        } else if (path.startsWith("/admin/employee") || path.startsWith("/admin/emp")) {
            type = "EMPLOYEE";
            table = "employee";
        } else if (path.startsWith("/emp/workOrder")) {
            type = "WORK_ORDER";
            table = "job_work_order";
        } else if (path.startsWith("/emp/job")) {
            type = "JOB";
            table = "job";
        } else if (path.startsWith("/admin/batch")) {
            type = "BATCH";
            table = "batch";
        } else if (path.startsWith("/admin/backup")) {
            type = "BACKUP";
        } else {
            type = "OPERATION";
        }
        Integer id = extractId(request, type, joinPoint);
        if (id == null && "BILL_EXPORT".equals(type)) {
            id = trailingInteger(path);
        }
        return new ResourceRef(type, table, id);
    }

    private Integer extractId(HttpServletRequest request, String type, ProceedingJoinPoint joinPoint) {
        // 图片路由 /{id}/image、删除 /{id} 等：路径第一个数字段是资源ID。
        if (!"BILL_EXPORT".equals(type)) {
            Integer fromPath = trailingInteger(request.getRequestURI());
            if (fromPath != null) {
                return fromPath;
            }
        }
        if ("BILL_EXPORT".equals(type)) {
            return null;
        }
        // 更新接口通常把实体 ID 放在 JSON 请求对象里；只从控制器方法实参读取简单 id 属性，
        // 不从 query string、请求头或任意嵌套字段猜测资源 ID。
        for (Object arg : joinPoint.getArgs()) {
            if (arg == null || arg instanceof ServletRequest || arg instanceof ServletResponse
                    || arg instanceof MultipartFile) {
                continue;
            }
            try {
                Method getter = arg.getClass().getMethod("getId");
                Object value = getter.invoke(arg);
                if (value instanceof Number) {
                    long numeric = ((Number) value).longValue();
                    if (numeric > 0 && numeric <= Integer.MAX_VALUE) {
                        return (int) numeric;
                    }
                }
            } catch (Exception ignored) {
                // 非实体参数没有简单 id 读取方法。
            }
        }
        return null;
    }

    private Integer trailingInteger(String path) {
        if (path == null) {
            return null;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("/(\\d+)(?:/|$)").matcher(path + "/");
        if (matcher.find()) {
            try {
                return Integer.valueOf(matcher.group(1));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private String readRow(String table, Integer id) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("SELECT * FROM `" + table + "` WHERE id = ?", id);
            return rows.isEmpty() ? null : objectMapper.writeValueAsString(rows.get(0));
        } catch (Exception exception) {
            log.warn("审计读取数据库行失败 table={} id={} requestId", table, id, exception);
            return null;
        }
    }

    private String cleanText(String value) {
        if (value == null) {
            return null;
        }
        return value.replaceAll("[\\r\\n\\t]+", " ").trim();
    }

    private String scrubError(String value) {
        String safe = cleanText(value);
        if (safe == null) {
            return null;
        }
        return safe.replaceAll("(?i)(password|passwd|pwd|token|authorization|secret)\\s*[=:]\\s*\\S+", "$1=[REDACTED]");
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static final class ResourceRef {
        private final String type;
        private final String table;
        private final Integer id;

        private ResourceRef(String type, String table, Integer id) {
            this.type = type;
            this.table = table;
            this.id = id;
        }

        private static ResourceRef none() {
            return new ResourceRef("OPERATION", null, null);
        }
    }
}
