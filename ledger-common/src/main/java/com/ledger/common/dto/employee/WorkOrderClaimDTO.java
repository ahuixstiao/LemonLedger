package com.ledger.common.dto.employee;

import lombok.Data;

/**
 * 员工认领工单参数。
 */
@Data
public class WorkOrderClaimDTO {

    /**
     * 工单ID。
     */
    private Integer workOrderId;

    /**
     * 员工ID。
     */
    private Integer employeeId;

    /**
     * 认领数量。
     */
    private Integer quantity;

    /**
     * 工作方式ID。
     * 认领弹窗默认带出员工档案上的工作方式，也允许本次改选，提交时明确传这里；
     * 为兼容旧的调用方，不传时后端仍退回员工档案里配置的默认方式。
     */
    private Integer modeId;
}
