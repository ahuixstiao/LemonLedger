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
 * <p>
 * 成衣厂模具费表：按「成衣厂 + 开模日期」记录开模垫付的费用，
 * 结算与导出账单时自动带上，可存模具图片方便回看做了哪些模具
 * </p>
 *
 * @author ahui
 * @since 2026-12-06
 */
@EqualsAndHashCode(callSuper = true)
@Data
@TableName("factory_mold_fee")
public class FactoryMoldFee extends ParentEntity {

    @Serial
    private static final long serialVersionUID = -8074113925621945503L;

    /** 未结算 */
    public static final int STATUS_UNPAID = 0;
    /** 已结算 */
    public static final int STATUS_PAID = 1;
    /** 导出 Excel 时模具费行在床号列的固定标签 */
    public static final String ROW_LABEL = "模具费";

    /**
     * 成衣厂ID
     */
    private Integer factoryId;

    /**
     * 模具名称，如「后袋压花模具」
     */
    private String moldName;

    /**
     * 款式编号（可选，有的模具不对应具体款）
     */
    private String styleNumber;

    /**
     * 模具费金额
     */
    private BigDecimal fee;

    /**
     * 开模日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private LocalDate moldDate;

    /**
     * 结算状态 0 未结算 1 已结算
     */
    private Integer status;

    /**
     * 模具图片访问路径
     */
    private String imagePath;
}
