package com.ledger.db.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ledger.db.entity.AuditLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 只追加审计日志的数据访问接口。
 */
@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLog> {
}
