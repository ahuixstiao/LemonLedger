package com.ledger.db.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ledger.db.entity.FactoryBillSettlementItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 结算单明细 Mapper。
 *
 * @author ahui
 * @since 2026-11-22
 */
@Mapper
public interface FactoryBillSettlementItemMapper extends BaseMapper<FactoryBillSettlementItem> {

    /**
     * 统计某个模具费被多少张「未作废」的结算单快照计入。
     * 作废结算单会逻辑删除结算单和明细，所以这里只查 flag = 0 的明细与结算单。
     *
     * @param moldFeeId 模具费ID
     * @return 未作废结算单快照中的引用条数
     */
    @Select("SELECT COUNT(*) FROM factory_bill_settlement_item i "
            + "JOIN factory_bill_settlement s ON s.id = i.settlement_id "
            + "WHERE i.flag = 0 AND s.flag = 0 AND i.fee_type = 1 AND i.mold_fee_id = #{moldFeeId}")
    long countActiveReferencesByMoldFeeId(@Param("moldFeeId") Integer moldFeeId);
}
