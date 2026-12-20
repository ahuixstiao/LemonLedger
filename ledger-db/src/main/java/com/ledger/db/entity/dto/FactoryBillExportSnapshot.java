package com.ledger.db.entity.dto;

import com.ledger.db.entity.FactoryBillSettlement;
import com.ledger.db.entity.FactoryMoldFee;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 成衣厂账单导出时，在同一事务里读取并落快照的数据。
 *
 * <p>Excel 必须用这里返回的账单和模具费，不能再使用事务外重新查询或事先拿到的旧列表。</p>
 */
@Data
public class FactoryBillExportSnapshot {

    /** 本次需要导出的未结账单。 */
    private List<FactoryBillDto> bills = new ArrayList<>();

    /** 本次需要导出的未结模具费。 */
    private List<FactoryMoldFee> moldFees = new ArrayList<>();

    /** 新建或刷新的未结清结算单；没有可导出费用时为空。 */
    private FactoryBillSettlement settlement;
}
