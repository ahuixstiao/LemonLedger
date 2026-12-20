package com.ledger.db.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.ledger.db.entity.AuditLog;

import java.time.LocalDateTime;

/**
 * 审计日志写入、只读分页查询和内部保留期清理。
 */
public interface IAuditLogService {

    void record(AuditLog log);

    IPage<AuditLog> queryPage(long pageNum, long pageSize, String action, String actor,
                              String outcome, String resourceType, String resourceId,
                              String keyword, LocalDateTime from, LocalDateTime to);

    int purgeOlderThan(LocalDateTime cutoff);

    int purgeExpired();
}
