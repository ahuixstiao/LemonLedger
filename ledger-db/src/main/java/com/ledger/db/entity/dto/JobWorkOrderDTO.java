package com.ledger.db.entity.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 工作工单聚合 DTO（含厂名、工作类型名称）
 */
@Data
public class JobWorkOrderDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = -2168581292106451656L;

    private Integer id;
    private Integer factoryId;
    private String factoryName;
    private String number;
    private String styleNumber;
    private Integer categoryId;
    private String category;
    private Integer quantity;
    /** 认领倍数：1 不翻倍；2 仅工单可认领数量 ×2（账单不翻倍） */
    private Integer claimMultiplier;
    private String createdDate;
    private Integer flag;

    /**
     * 已完成数量：取「压花/刮胶」两个工种里做得少的那个。
     *
     * <p>一床布压花、刮胶两道工序都要各做一遍，一件只有两道都领过才算做完；
     * 两个工种直接相加会得到 2 倍数量，剩余就成了负数，所以这里取较小值。</p>
     */
    private Integer claimedQuantity;

    /** 压花（工作方式 1）已认领数量 */
    private Integer claimedEmboss;

    /** 刮胶（工作方式 2）已认领数量 */
    private Integer claimedGlue;

    /** 剩余数量 = 预设数量 - 已完成数量（两道工序都做完才算完成），最小为 0 */
    private Integer remainQuantity;

    /** 所选工厂计件项ID；历史自由录入的工单为空 */
    private Integer pieceRateId;

    /** 共用账单的主工单ID；为空表示未关联（独立或未补账） */
    private Integer billingParentId;
    /** 本工单为主账单时，关联到它共用账单的其他有效工单数量 */
    private Integer billingLinkedCount;

    /** 本工单沿用的已登记手工账单ID；为空表示未沿用手工账单 */
    private Integer manualBillId;
    private String manualBillDate;
    private BigDecimal manualBillAmount;
    private Integer manualBillSettlementStatus;

    /** 本工单自己的自动账单，或关联主工单的共用账单（仅用于列表展示，不参与编辑回写） */
    private Integer autoBillId;
    private BigDecimal autoBillAmount;
    private Integer autoBillSettlementStatus;

    /** 乐观锁版本号：列表查出后随编辑表单回传，用于并发校验 */
    private Integer version;
}
