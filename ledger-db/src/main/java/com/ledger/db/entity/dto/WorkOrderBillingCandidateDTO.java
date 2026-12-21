package com.ledger.db.entity.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 可与当前工单共用同一张自动账单的已有主工单；用于历史补账前的明确选择。
 */
@Data
public class WorkOrderBillingCandidateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 已生成自动账单的主工单ID */
    private Integer workOrderId;
    /** 主工单当前有效自动账单ID */
    private Integer billId;
    /** 主工单工单日期 yyyy-MM-dd */
    private String workOrderDate;
    /** 主账单日期 yyyy-MM-dd */
    private String billDate;
    /** 主工单基础计费数量（已经扣除认领 ×2 的影响） */
    private Integer billQuantity;
    /** 主账单成交单价快照 */
    private BigDecimal unitPrice;
    /** 主账单金额，关联共用时不增加、不重算 */
    private BigDecimal billAmount;
    /** 主账单结算状态：0未结清 1已结清 */
    private Integer settlementStatus;
}
