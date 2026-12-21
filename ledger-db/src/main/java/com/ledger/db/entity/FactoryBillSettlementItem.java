package com.ledger.db.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.ledger.common.entity.ParentEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 结算单明细：导出那一刻这一床的床号、款式、数量与金额；
 * 模具费（feeType=1）也快照在这里。
 *
 * @author ahui
 * @since 2026-11-22
 */
@EqualsAndHashCode(callSuper = true)
@Data
@TableName("factory_bill_settlement_item")
public class FactoryBillSettlementItem extends ParentEntity {

    @Serial
    private static final long serialVersionUID = -2345844203731541287L;

    private Long settlementId;

    private Long billId;

    private String number;

    private String styleNumber;

    private String category;

    private Integer quantity;

    private BigDecimal price;

    private BigDecimal amount;

    /** 费用类型 0 计件账单 1 模具费 */
    private Integer feeType;

    /** 模具费ID（feeType=1 时） */
    private Long moldFeeId;

    /** 开模日期快照（feeType=1 时） */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private LocalDate moldDate;

    /** 费用日期快照：计件账单取账单日期，模具费取开模日期；用于明细按日期、床号展示 */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private LocalDate itemDate;
}
