package com.ledger.db.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ledger.db.entity.FactoryBillSettlementPayment;
import org.apache.ibatis.annotations.Mapper;

/**
 * 结算单付款流水 Mapper。流水只允许 INSERT 和 SELECT，不提供业务修改/删除入口。
 */
@Mapper
public interface FactoryBillSettlementPaymentMapper extends BaseMapper<FactoryBillSettlementPayment> {
}
