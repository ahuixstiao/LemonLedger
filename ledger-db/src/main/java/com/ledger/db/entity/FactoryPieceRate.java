package com.ledger.db.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.ledger.common.entity.ParentEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * <p>
 * 成衣厂计件单价表
 * </p>
 *
 * @author ahui
 * @since 2025-10-16
 */
@EqualsAndHashCode(callSuper = true)
@Data
@TableName("factory_piece_rate")
public class FactoryPieceRate extends ParentEntity {

    @Serial
    private static final long serialVersionUID = 2749880619504267593L;

    /**
     * 成衣厂ID
     */
    private Integer factoryId;

    /**
     * 成衣厂款式ID（款式编号与样板图片由 factory_style 维护）
     */
    private Integer styleId;

    /**
     * 工作类型 1小花、2大花、3裤页
     */
    private Integer categoryId;

    /**
     * 计件单价
     */
    private BigDecimal price;

    /**
     * 款式编号文本（非表字段）：添加/修改时若没有选中已有款式，
     * 前端把输入的款式编号放在这里，后端按「成衣厂 + 编号」找到款式，
     * 找不到就自动创建一条，省得先去「成衣厂款式」页面添加。
     */
    @TableField(exist = false)
    private String styleNumber;

}
