package com.ledger.db.entity.dto;

import cn.idev.excel.annotation.ExcelIgnore;
import cn.idev.excel.annotation.ExcelProperty;
import cn.idev.excel.annotation.write.style.*;
import cn.idev.excel.enums.poi.HorizontalAlignmentEnum;
import cn.idev.excel.enums.poi.VerticalAlignmentEnum;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * @Author: ahui
 * @Description: TODO 工厂账单DTO
 * @DateTime: 2025/10/15 - 23:04
 **/
@HeadRowHeight(50)      // 标题高度
@ColumnWidth(35)        // 列宽
@ContentRowHeight(30)   // 文本行高
// 标题样式 水平和垂直 居中
@HeadStyle(
        horizontalAlignment = HorizontalAlignmentEnum.CENTER,
        verticalAlignment = VerticalAlignmentEnum.CENTER)
// 文本样式 水平和垂直 居中
@ContentStyle(horizontalAlignment = HorizontalAlignmentEnum.CENTER,
        verticalAlignment = VerticalAlignmentEnum.CENTER)
@Data
public class FactoryBillDto implements Serializable {

    @Serial
    private static final long serialVersionUID = -8681847460603512795L;

    @ExcelIgnore
    private Integer id;

    /**
     * 成衣厂ID
     */
    @ExcelIgnore
    private Integer factoryId;

    /**
     * 计件单价ID
     */
    @ExcelIgnore
    private Integer pieceRateId;

    /**
     * 成衣厂名称
     */
    @ExcelProperty("成衣厂名称")
    private String factoryName;

    /**
     * 床号
     */
    @ExcelProperty("床号")
    private String number;

    /**
     * 款式编号
     */
    @ExcelProperty("款式编号")
    private String styleNumber;

    /**
     * 类型 小花、大花、裤页
     */
    @ExcelIgnore
    private Integer categoryId;

    /**
     * 工作类型名称
     */
    @ExcelProperty("类型")
    private String category;

    /**
     * 单个计件单价
     */
    @ExcelProperty("单价")
    private BigDecimal price;

    /**
     * 数量
     */
    @ExcelProperty("数量")
    private Integer quantity;

    /**
     * 本床账单
     */
    @ExcelProperty("账单")
    private BigDecimal bill;

    /**
     * 创建日期
     */
    @ExcelProperty("日期")
    private LocalDate createdDate;

    /**
     * 结算状态 0未结清 1已结清
     */
    @ExcelIgnore
    private Integer settlementStatus;

    /**
     * 来源工单ID。非空表示由工单管理自动生成，在账单页只读。
     */
    @ExcelIgnore
    private Integer workOrderId;

    @ExcelIgnore
    private Integer flag;



    /** 乐观锁版本号：列表查出后随编辑表单回传，用于并发校验；不写入账单 Excel */
    @ExcelIgnore
    private Integer version;
}
