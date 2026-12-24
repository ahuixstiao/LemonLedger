package com.ledger.db.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ledger.db.entity.FactoryBill;
import com.ledger.db.entity.dto.FactoryBillDto;
import com.ledger.db.entity.dto.FactoryGrossProfitDTO;
import com.ledger.db.entity.dto.GrossTrendPointDTO;
import com.ledger.db.entity.dto.ManualBillCandidateDTO;
import com.ledger.db.entity.dto.ReconcileRowDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * <p>
 * 成衣厂账单表 Mapper 接口
 * </p>
 *
 * @author ahui
 * @since 2025-10-15
 */
@Mapper
public interface FactoryBillMapper extends BaseMapper<FactoryBill> {

    /**
     * 按计件单价与日期区间重算账单金额（数量 × 新单价）。
     *
     * @param pieceRateId 计件单价ID
     * @param price       新单价
     * @param startDate   账单开始日期
     * @param endDate     账单结束日期
     * @return 受影响账单条数
     */
    @Update("UPDATE factory_bill SET bill = ROUND(quantity * #{price}, 2), unit_price = #{price} "
            + "WHERE piece_rate_id = #{pieceRateId} AND flag = 0 "
            + "AND created_date BETWEEN #{startDate} AND #{endDate} "
            + "AND settlement_status = 0 "
            + "AND NOT EXISTS (SELECT 1 FROM factory_bill_settlement_item i "
            + "JOIN factory_bill_settlement s ON s.id = i.settlement_id AND s.flag = 0 "
            + "WHERE i.flag = 0 AND i.fee_type = 0 AND i.bill_id = factory_bill.id)")
    int updateBillAmountByPieceRate(@Param("pieceRateId") Integer pieceRateId,
                                    @Param("price") BigDecimal price,
                                    @Param("startDate") String startDate,
                                    @Param("endDate") String endDate);

    /**
     * 统计账单被未作废结算单引用的次数（只算账单类型的明细，模具费不算）。
     *
     * @param billId 账单ID
     * @return 引用次数
     */
    @Select("SELECT COUNT(1) FROM factory_bill_settlement_item i "
            + "JOIN factory_bill_settlement s ON s.id = i.settlement_id AND s.flag = 0 "
            + "WHERE i.flag = 0 AND i.fee_type = 0 AND i.bill_id = #{billId}")
    int countActiveSettlementRefs(@Param("billId") Integer billId);

    /**
     * 锁住成衣厂这一行，用于串行化同一工厂的结算单快照导出/刷新。
     *
     * @param factoryId 成衣厂ID
     * @return 成衣厂ID，不存在时返回 null
     */
    @Select("SELECT id FROM factory WHERE id = #{factoryId} FOR UPDATE")
    Integer lockFactoryForUpdate(@Param("factoryId") Integer factoryId);

    /**
     * 统计仍挂在指定成衣厂正常床上的未删除账单数。
     * 账单本身不再保存 factory_id，归属由 batch 决定。
     *
     * @param factoryId 成衣厂ID
     * @return 未删除账单数
     */
    @Select("SELECT COUNT(1) FROM factory_bill fb "
            + "JOIN batch b ON b.id = fb.batch_id AND b.flag = 0 "
            + "WHERE fb.flag = 0 AND b.factory_id = #{factoryId}")
    int countActiveBillsByFactoryId(@Param("factoryId") Integer factoryId);

    /**
     * 查询判重窗口内同厂、同床、同款式、同计件项的未删除账单日期。
     * 厂、床号、款式从 batch 读取，账单不再保存这些冗余字段。
     *
     * @param factoryId     成衣厂ID
     * @param number        床号（已规整）
     * @param styleNumber   款式编号（已规整）
     * @param pieceRateId   计件单价ID
     * @param startDate     窗口开始日期（含）
     * @param endDate       窗口结束日期（含）
     * @param excludeBillId 编辑时排除当前账单，新增传 null
     * @return 重复账单日期（去重、升序）
     */
    List<LocalDate> selectDuplicateBillDates(
            @Param("factoryId") Integer factoryId,
            @Param("number") String number,
            @Param("styleNumber") String styleNumber,
            @Param("pieceRateId") Integer pieceRateId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("excludeBillId") Integer excludeBillId);

    /**
     * 查询工单补单时可沿用的已登记手工账单（work_order_id 为空）。
     * 匹配口径与同日重复账单校验完全一致：厂、床号、款式、计费项、日期。
     */
    List<ManualBillCandidateDTO> selectMatchingManualBills(
            @Param("factoryId") Integer factoryId,
            @Param("number") String number,
            @Param("styleNumber") String styleNumber,
            @Param("pieceRateId") Integer pieceRateId,
            @Param("billDate") LocalDate billDate);

    /**
     * 按条件查询成衣厂账单列表（款式来源于计件单价表）
     *
     * @param factoryId   工厂ID
     * @param number      床号
     * @param styleNumber 款式编号（计件单价表）
     * @param flag        删除状态 0否 1是
     * @param startDate   开始日期
     * @param endDate     结束日期
     * @return page
     */
    Page<FactoryBillDto> selectFactoryBillList(
            Page<FactoryBillDto> page,
            @Param("factoryId") Integer factoryId, @Param("number") String number,
            @Param("styleNumber") String styleNumber,
            @Param("category") String category,
            @Param("flag") Integer flag,
            @Param("settlementStatus") Integer settlementStatus,
            @Param("startDate") String startDate, @Param("endDate") String endDate);


    /**
     * 获取指定工厂的账单可指定日期范围
     *
     * @param factoryId 工厂ID
     * @param startDate 起止日期
     * @param endDate   起止日期
     * @param flag      状态
     * @return factoryBillDto
     */
    FactoryBillDto calculateBillByFactoryIdAndDate(
            @Param("factoryId") Integer factoryId,
            @Param("startDate") String startDate, @Param("endDate") String endDate,
            @Param("flag") Integer flag
    );

    /**
     * 按条件获取要导出的成衣厂账单信息
     *
     * @param factoryId 工厂ID
     * @param startDate 起始日期
     * @param endDate   结束日期
     * @return list
     */
    List<FactoryBillDto> selectExportFactoryBillExcelByCondition(
            @Param("factoryId") Integer factoryId,
            @Param("startDate") String startDate,
            @Param("endDate") String endDate,
            @Param("sortColumns") List<String> sortColumns,
            @Param("sortDirections") List<String> sortDirections
    );

    /**
     * 统计每家成衣厂在指定日期范围内的毛利（账单收入 - 工资支出）
     *
     * <p>收入来自 factory_bill.bill（经 batch_id 归属到成衣厂），工资来自 job.salary，按工厂分别汇总后相减。
     * 只列还在用的成衣厂（factory.flag = 0），两边都没有数据的厂显示 0。</p>
     *
     * @param startDate 起始日期 yyyy-MM-dd
     * @param endDate   结束日期 yyyy-MM-dd
     * @return list
     */
    List<FactoryGrossProfitDTO> selectGrossProfitByDate(
            @Param("startDate") String startDate,
            @Param("endDate") String endDate
    );


    /**
     * 账单与认领对账：按床汇总区间内的账单数量/金额与认领数量/工资
     *
     * <p>两边都按 created_date 落在区间内统计，所以是「这段时间里」的口径。
     * 完成量取压花、刮胶的较小值（两道工序都做过才算这床做完）。</p>
     *
     * @param factoryId 成衣厂ID，可为空
     * @param startDate 起始日期 yyyy-MM-dd
     * @param endDate   结束日期 yyyy-MM-dd
     * @return list
     */
    List<ReconcileRowDTO> selectReconcileByBatch(
            @Param("factoryId") Integer factoryId,
            @Param("startDate") String startDate,
            @Param("endDate") String endDate
    );

    /**
     * 毛利趋势：按天汇总区间内的账单收入与工资支出。
     *
     * <p>日期取自账单和工资两边的并集，只有一边有数据的日期也会出现，
     * 前端画折线时不会因为缺一天而把两点直接连起来。</p>
     *
     * @param factoryId 成衣厂ID，可为空（为空表示全部厂）
     * @param startDate 起始日期 yyyy-MM-dd
     * @param endDate   结束日期 yyyy-MM-dd
     * @return list
     */
    List<GrossTrendPointDTO> selectGrossTrendByDate(
            @Param("factoryId") Integer factoryId,
            @Param("startDate") String startDate,
            @Param("endDate") String endDate
    );

    /**
     * 查询给定账单集合中处于「已结清」结算单（未作废）的账单 ID
     */
    List<Long> selectPaidBillIds(@Param("billIds") List<Long> billIds);

    /**
     * 批量更新账单结算状态
     */
    int updateSettlementStatusByBillIds(
            @Param("billIds") List<Long> billIds,
            @Param("settlementStatus") Integer settlementStatus);
}
