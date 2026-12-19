package com.ledger.db.entity;

import com.ledger.common.entity.ParentEntity;

import java.io.Serial;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * <p>
 * 员工表
 * </p>
 *
 * @author ahui
 * @since 2025-10-02
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class Employee extends ParentEntity {

    @Serial
    private static final long serialVersionUID = -3798320382232790041L;
    /**
     * 员工姓名，用于查询工作内容
     */
    private String name;

    /**
     * 员工默认的工作方式 1压花 2刮胶。
     *
     * <p>它是员工平时的工作方式，也是认领弹窗的默认选项；一个人可能压花、刮胶都会做，
     * 所以认领时仍可改选本次实际执行的方式（WorkOrderClaimDTO.modeId），不会回写这里。</p>
     */
    private Integer modeId;
}
