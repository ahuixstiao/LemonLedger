package com.ledger.db.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ledger.db.entity.FactoryBillSettlementItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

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

    /**
     * 查询已占用这些账单的未作废结算单（可排除正在刷新的目标草稿）。
     *
     * @param billIds             本次待导出的账单ID，不能为空集合
     * @param excludeSettlementId 允许保留的当前结算单ID，可为空
     * @return 其他占用该账单的结算单ID
     */
    @Select("<script>"
            + "SELECT DISTINCT i.settlement_id FROM factory_bill_settlement_item i "
            + "JOIN factory_bill_settlement s ON s.id = i.settlement_id "
            + "WHERE i.flag = 0 AND s.flag = 0 AND i.fee_type = 0 AND i.bill_id IN "
            + "<foreach collection='billIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "<if test='excludeSettlementId != null'> AND i.settlement_id != #{excludeSettlementId}</if>"
            + "</script>")
    List<Long> selectOtherActiveSettlementIdsByBillIds(@Param("billIds") Collection<Long> billIds,
                                                       @Param("excludeSettlementId") Long excludeSettlementId);

    /**
     * 查询已占用这些模具费的未作废结算单（可排除正在刷新的目标草稿）。
     *
     * @param moldFeeIds          本次待导出的模具费ID，不能为空集合
     * @param excludeSettlementId 允许保留的当前结算单ID，可为空
     * @return 其他占用该模具费的结算单ID
     */
    @Select("<script>"
            + "SELECT DISTINCT i.settlement_id FROM factory_bill_settlement_item i "
            + "JOIN factory_bill_settlement s ON s.id = i.settlement_id "
            + "WHERE i.flag = 0 AND s.flag = 0 AND i.fee_type = 1 AND i.mold_fee_id IN "
            + "<foreach collection='moldFeeIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "<if test='excludeSettlementId != null'> AND i.settlement_id != #{excludeSettlementId}</if>"
            + "</script>")
    List<Long> selectOtherActiveSettlementIdsByMoldFeeIds(@Param("moldFeeIds") Collection<Long> moldFeeIds,
                                                          @Param("excludeSettlementId") Long excludeSettlementId);
}
