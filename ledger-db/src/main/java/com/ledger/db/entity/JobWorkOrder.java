package com.ledger.db.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.ledger.common.entity.ParentEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * <p>
 * 工作工单表
 * </p>
 *
 * @author ahui
 * @since 2026-02-26
 */
@EqualsAndHashCode(callSuper = true)
@Data
@TableName("job_work_order")
public class JobWorkOrder extends ParentEntity {

    @Serial
    private static final long serialVersionUID = -8762816869091164595L;

    /**
     * 成衣厂ID
     */
    private Integer factoryId;

    /**
     * 床号
     */
    private String number;

    /**
     * 款式编号
     */
    private String styleNumber;

    /**
     * 工作类型，例如 小花、大花、裤页
     */
    private Integer categoryId;

    /**
     * 工单可认领、可计薪的总数量。
     * 勾选数量 ×2 时它是基础数量的 2 倍；成衣厂账单不跟着翻倍。
     */
    private Integer quantity;

    /**
     * 认领倍数：1 = 不翻倍；2 = 仅工单可认领数量 ×2。
     * 历史数据默认 1；基础数量（也是自动账单数量）= quantity / claimMultiplier。
     */
    private Integer claimMultiplier;

    /**
     * 已认领数量（压花，mode_id=1）。
     * 与 job 明细在同一个事务里增减，认领时用「剩余够不够」作为 UPDATE 条件，
     * 让判断和扣减在同一条 SQL 里完成，避免并发双领。
     */
    private Integer claimedEmboss;

    /**
     * 已认领数量（刮胶，mode_id=2）
     */
    private Integer claimedGlue;

    /**
     * 床ID，关联 batch.id（床号 / 成衣厂 / 款式的唯一事实来源）
     */
    private Integer batchId;

    /**
     * 工厂计件项ID。新工单保存时必选，自动据此带出款式、单价并生成工厂账单；
     * 历史工单允许为空，仍按原来的自由录入工单处理。
     */
    private Integer pieceRateId;

    /**
     * 共用账单的主工单ID。为空表示本工单未映射，或自己就是自动账单的主工单；
     * 非空表示本工单只做生产认领和款式展示，与主工单共用同一张工厂账单，不单独计费。
     */
    private Integer billingParentId;

    /**
     * 沿用的已登记手工账单ID（factory_bill.work_order_id 为空的手工账）。
     * 非空表示本工单只记录生产、认领和款式，补单时复用原手工账单；
     * 不拥有该账单，后续改删工单不会修改、重算或删除它，也不重复计费。
     */
    private Integer manualBillId;
}
