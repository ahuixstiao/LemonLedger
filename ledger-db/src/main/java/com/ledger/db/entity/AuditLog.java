package com.ledger.db.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 财务变更与后台登录的只追加审计记录。
 *
 * <p>业务代码只有插入权限；不提供修改或单条删除接口。保留期由系统任务统一清理。</p>
 */
@Data
@TableName("sys_audit_log")
public class AuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 同一 HTTP 请求的成功/失败明细与异常日志可据此关联。 */
    private String requestId;

    private LocalDateTime occurredAt;

    /** ADMIN / ANONYMOUS */
    private String actorType;

    private String actorId;

    private String actorName;

    private String clientIp;

    private String httpMethod;

    private String requestPath;

    /** 稳定的动作标识，如 PUT /emp/workOrder/{id}。 */
    private String action;

    private String resourceType;

    private String resourceId;

    /** SUCCESS / FAILURE */
    private String outcome;

    private Integer resultStatus;

    private String summary;

    /** 脱敏后的提交参数；文件只记录名称、大小与类型。 */
    private String payloadJson;

    /** 成功变更前按白名单从数据库读取的原始行；没有可靠关联 ID 时为空。 */
    private String beforeJson;

    /** 成功变更后按白名单从数据库读取的原始行；仅新建且无法确定 ID 时为空，不伪造。 */
    private String afterJson;

    private String errorDetail;

    private Integer durationMs;
}
