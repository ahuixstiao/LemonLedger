package com.ledger.db.entity.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;

/**
 * 手工保存成衣厂账单的入参。
 *
 * <p>成衣厂和床号只用于定位床（batch）；账单本身只保存 batchId，
 * 不再接收或保存金额、来源工单、结算状态等服务端字段。</p>
 */
@Data
public class FactoryBillSaveDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Integer id;

    /**
     * 成衣厂ID，用于选择计件单价和定位床。
     */
    private Integer factoryId;

    /**
     * 床号，用于定位床。
     */
    private String number;

    private Integer pieceRateId;

    private Integer quantity;

    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    private LocalDate createdDate;

    /**
     * 客户端编辑时回传的乐观锁版本号。
     */
    private Integer version;
}
