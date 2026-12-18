package com.ledger.db.entity.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * @Author: ahui
 * @Description: TODO
 * @DateTime: 2025/10/16 - 14:55
 **/
@Data
public class FactoryPieceRateDto implements Serializable {

    @Serial
    private static final long serialVersionUID = -6940791438457492925L;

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
     * 款式ID（指向 factory_style）
     */
    private Integer styleId;

    /**
     * 款式编号
     */
    private String styleNumber;

    /**
     * 工作类型 1小花、2大花、3裤页
     */
    private Integer categoryId;

    /**
     * 工作类型名称
     */
    private String category;

    /**
     * 计件单价
     */
    private BigDecimal price;

    /**
     * 创建时间
     */
    private String createdDate;

    /**
     * 删除状态 0否 1是
     */
    private Integer flag;

    /**
     * 计件单价图片访问路径
     */
    private String imagePath;


    /** 乐观锁版本号：列表查出后随编辑表单回传，用于并发校验 */
    private Integer version;
}
