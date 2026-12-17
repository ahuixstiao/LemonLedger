package com.ledger.db.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ledger.common.entity.ParentEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * <p>
 * 成衣厂账单表
 * </p>
 *
 * @author ahui
 * @since 2025-10-15
 */
@EqualsAndHashCode(callSuper = true)
@Data
@TableName("factory_bill")
public class FactoryBill extends ParentEntity {

    @Serial
    private static final long serialVersionUID = 3106510113334294936L;

    /**
     * 成衣厂ID
     */
    private Integer factoryId;

    /**
     * 床号
     */
    private String number;

    /**
     * 计件单价ID（关联成衣厂计件单价表主键）
     */
    private Integer pieceRateId;

    /**
     * 数量
     */
    private Integer quantity;

    /**
     * 本床账单
     */
    private BigDecimal bill;

    /**
     * 床ID，关联 batch.id（床号 / 成衣厂 / 款式的唯一事实来源）
     */
    private Integer batchId;

    /**
     * 来源工单ID。非空表示这张账单由工单自动生成，只能随对应工单修改或删除。
     */
    private Integer workOrderId;

    /**
     * 结算状态 0未结清 1已结清
     */
    private Integer settlementStatus;
}
