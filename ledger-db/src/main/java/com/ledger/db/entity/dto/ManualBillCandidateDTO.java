package com.ledger.db.entity.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 补单时可沿用的已有手工账单。工单只引用账单，不接管它的数量、金额或结算状态。
 */
@Data
public class ManualBillCandidateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 手工登记的工厂账单ID（factory_bill.work_order_id 为空） */
    private Integer billId;
    /** 原账单日期 yyyy-MM-dd */
    private String billDate;
    /** 原手工账单数量，不随工单变化 */
    private Integer quantity;
    /** 原手工账单成交单价快照 */
    private BigDecimal unitPrice;
    /** 原手工账单金额，不重算 */
    private BigDecimal billAmount;
    /** 原手工账单结算状态：0未结清 1已结清 */
    private Integer settlementStatus;
    /** 已沿用这张手工账单的有效工单数 */
    private Integer linkedWorkOrderCount;
}
