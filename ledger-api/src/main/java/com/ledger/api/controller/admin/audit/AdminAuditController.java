package com.ledger.api.controller.admin.audit;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.ledger.common.exception.BizException;
import com.ledger.common.result.Result;
import com.ledger.db.entity.AuditLog;
import com.ledger.db.service.IAuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 审计日志只读查询。位于 /admin/** 下，沿用后台登录拦截；
 * 不提供新增、编辑、删除接口，清理只能由系统保留期任务执行。
 */
@RestController
@RequestMapping("/admin/audit")
@RequiredArgsConstructor
public class AdminAuditController {

    private final IAuditLogService auditLogService;

    @GetMapping("/page")
    public Result<Object> queryAuditLogs(
            @RequestParam(defaultValue = "1") long currentPage,
            @RequestParam(defaultValue = "20") long pageSize,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate to) {
        if (outcome != null && !outcome.isEmpty() && !"SUCCESS".equals(outcome) && !"FAILURE".equals(outcome)) {
            throw new BizException("审计结果只能筛选成功或失败");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new BizException("审计查询开始日期不能晚于结束日期");
        }
        IPage<AuditLog> page = auditLogService.queryPage(currentPage, pageSize, action, actor, outcome,
                resourceType, resourceId, keyword,
                from == null ? null : from.atStartOfDay(),
                to == null ? null : to.plusDays(1).atStartOfDay().minusNanos(1));
        return Result.ok(page);
    }
}
