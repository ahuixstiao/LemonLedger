package com.ledger.db.entity.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * <p>
 * 成衣厂模具费列表用的传输对象（带成衣厂名称）
 * </p>
 *
 * @author ahui
 * @since 2026-12-06
 */
@Data
public class FactoryMoldFeeDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 4175468820197263418L;

    /**
     * 模具费ID
     */
    private Integer id;

    /**
     * 成衣厂ID
     */
    private Integer factoryId;

    /**
     * 成衣厂名称
     */
    private String factoryName;

    /**
     * 模具名称
     */
    private String moldName;

    /**
     * 款式编号（可选）
     */
    private String styleNumber;

    /**
     * 模具费金额
     */
    private BigDecimal fee;

    /**
     * 开模日期
     */
    private String moldDate;

    /**
     * 结算状态 0 未结算 1 已结算
     */
    private Integer status;

    /**
     * 模具图片访问路径
     */
    private String imagePath;

    /**
     * 创建日期
     */
    private String createdDate;

    /**
     * 更新时间
     */
    private String updatedDate;

    /**
     * 删除状态 0正常 1删除
     */
    private Integer flag;

    /**
     * 备注
     */
    private String remark;

    /** 乐观锁版本号：列表查出后随编辑表单回传，用于并发校验 */
    private Integer version;
}
