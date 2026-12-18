package com.ledger.db.entity.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 员工计件单价列表展示DTO。
 */
@Data
public class JobPieceRateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = -2457729323001478851L;

    private Integer id;

    /**
     * 工作方式ID
     */
    private Integer modeId;

    /**
     * 工作方式名称
     */
    private String mode;

    /**
     * 工作类型ID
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
     * 创建日期
     */
    private String createdDate;

    /**
     * 数据状态 0正常 1删除
     */
    private Integer flag;

    /** 乐观锁版本号：列表查出后随编辑表单回传，用于并发校验 */
    private Integer version;
}
