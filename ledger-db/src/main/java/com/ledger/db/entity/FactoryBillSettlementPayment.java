package com.ledger.db.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 结算单付款流水，只追加不修改。
 *
 * <p>entryType=1 是付款（amount 为正）；entryType=2 是对某笔原付款的整笔反结算
 * （amount 为负数，reversedPaymentId 指向原付款）。已付金额等于全部流水之和。</p>
 */
@Data
@TableName("factory_bill_settlement_payment")
public class FactoryBillSettlementPayment implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final int TYPE_PAYMENT = 1;
    public static final int TYPE_REVERSAL = 2;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long settlementId;

    /** 1 付款，2 反结算 */
    private Integer entryType;

    /** 付款为正、反结算为负；始终保留两位小数 */
    private BigDecimal amount;

    /** 付款日期；反结算记录为反结算当天 */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private LocalDate paidDate;

    /** 付款备注或反结算原因 */
    private String remark;

    /** 被反结算的原付款流水ID，仅反结算行非空 */
    private Long reversedPaymentId;

    /** 登记人账号ID */
    private String operatorId;

    /** 登记人姓名快照 */
    private String operatorName;

    /** 追加时间（不可修改） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createdAt;
}
