package com.ledger.db.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.db.entity.AuditLog;
import com.ledger.db.mapper.AuditLogMapper;
import com.ledger.db.service.IAuditLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 审计日志服务：写入使用独立事务，查询只读，保留期清理不接受外部请求参数。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogServiceImpl implements IAuditLogService {

    private final AuditLogMapper auditLogMapper;

    /** 默认至少保留 365 天；仅系统定时任务可按配置清理更早记录。 */
    @Value("${ledger.audit.retention-days:365}")
    private long retentionDays;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void record(AuditLog log) {
        auditLogMapper.insert(log);
    }

    @Override
    public IPage<AuditLog> queryPage(long pageNum, long pageSize, String action, String actor,
                                     String outcome, String resourceType, String resourceId,
                                     String keyword, LocalDateTime from, LocalDateTime to) {
        long safePage = Math.max(1L, pageNum);
        long safeSize = Math.min(100L, Math.max(1L, pageSize));
        LambdaQueryWrapper<AuditLog> wrapper = new LambdaQueryWrapper<AuditLog>()
                .like(StrUtil.isNotBlank(action), AuditLog::getAction, action)
                .and(StrUtil.isNotBlank(actor), w -> w.like(AuditLog::getActorName, actor)
                        .or().like(AuditLog::getActorId, actor)
                        .or().like(AuditLog::getClientIp, actor))
                .eq(StrUtil.isNotBlank(outcome), AuditLog::getOutcome, outcome)
                .eq(StrUtil.isNotBlank(resourceType), AuditLog::getResourceType, resourceType)
                .eq(StrUtil.isNotBlank(resourceId), AuditLog::getResourceId, resourceId)
                .and(StrUtil.isNotBlank(keyword), w -> w.like(AuditLog::getSummary, keyword)
                        .or().like(AuditLog::getRequestPath, keyword)
                        .or().like(AuditLog::getRequestId, keyword)
                        .or().like(AuditLog::getResourceId, keyword))
                .ge(from != null, AuditLog::getOccurredAt, from)
                .le(to != null, AuditLog::getOccurredAt, to)
                .orderByDesc(AuditLog::getOccurredAt)
                .orderByDesc(AuditLog::getId);
        return auditLogMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int purgeOlderThan(LocalDateTime cutoff) {
        if (cutoff == null) {
            throw new IllegalArgumentException("cutoff is required");
        }
        return auditLogMapper.delete(new LambdaQueryWrapper<AuditLog>()
                .lt(AuditLog::getOccurredAt, cutoff));
    }

    @Override
    public int purgeExpired() {
        long days = Math.max(365L, retentionDays);
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        int count = purgeOlderThan(cutoff);
        if (count > 0) {
            log.info("审计日志保留期清理完成：保留至少 {} 天，清理 {} 条早于 {} 的记录", days, count, cutoff);
        }
        return count;
    }

    /** 每日低峰清理超过保留期的日志；没有对外删除 API。 */
    @Scheduled(cron = "${ledger.audit.cleanup-cron:0 40 3 * * ?}")
    public void scheduledPurgeExpired() {
        try {
            purgeExpired();
        } catch (Exception exception) {
            log.error("审计日志保留期清理失败，将在下一个周期重试", exception);
        }
    }
}
