package com.ledger.db.service.settlement;

import com.ledger.common.result.Result;
import com.ledger.db.entity.FactoryBillSettlement;
import com.ledger.db.entity.FactoryBillSettlementItem;
import com.ledger.db.entity.FactoryBillSettlementPayment;
import com.ledger.db.entity.dto.FactoryBillExportSnapshot;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 成衣厂账单结算单：生成结算快照、按快照导出与收付款记录。
 *
 * @author ahui
 * @since 2026-11-22
 */
public interface IFactoryBillSettlementService {

    /**
     * 计算并生成结算单时，在同一事务内读取未结费用、校验占用并落结算单快照。
     *
     * <p>同一成衣厂、同一区间如果还有没结清且未被其他结算单占用的草稿，
     * 就把金额和明细刷新到那条上；已经被其他未作废结算单占用的账单或模具费
     * 会让整个事务回滚并抛出业务异常，避免同一笔费用重复出现在两张结算单中。</p>
     *
     * @param factoryId   成衣厂ID
     * @param startDate   统计起始日期，可为空
     * @param endDate     统计截止日期，可为空
     * @param sortFields  明细排序字段，可为空
     * @param sortOrders  明细排序方向，可为空
     * @return 事务内实际读取并已落快照的账单、模具费与结算单
     */
    FactoryBillExportSnapshot generateSettlementOnExport(Integer factoryId,
                                                          LocalDate startDate,
                                                          LocalDate endDate,
                                                          List<String> sortFields,
                                                          List<String> sortOrders);

    /**
     * 结算单分页列表。
     *
     * @param factoryId  成衣厂ID，可为空
     * @param status     状态 0/1/2，可为空
     * @param startDate  生成日期下界，可为空
     * @param endDate    生成日期上界，可为空
     * @param currentPage 页码
     * @param pageSize    每页条数
     * @return result
     */
    Result<Object> querySettlementList(Integer factoryId, Integer status, String startDate, String endDate,
                                       Integer currentPage, Integer pageSize);

    /**
     * 结算单明细。
     *
     * @param id 结算单ID
     * @return result
     */
    Result<Object> querySettlementItems(Integer id);

    /**
     * 查询某张未作废结算单的付款/反结算流水（按追加顺序）。
     *
     * @param id 结算单ID
     * @return 流水列表
     */
    Result<Object> queryPayments(Integer id);

    /**
     * 登记一笔新的付款并追加到流水，只能增加本次付款，不能改写历史累计值。
     *
     * @param id              结算单ID
     * @param amount          本次付款金额，必须大于 0
     * @param paidDate        付款日期，必填
     * @param remark          付款备注，可为空
     * @param expectedVersion 页面读取时的结算单版本号，用于拒绝过期页面的写入
     * @param operatorId      登记人账号ID
     * @param operatorName    登记人姓名快照
     * @return 更新后的结算单
     */
    Result<Object> addPayment(Integer id, BigDecimal amount, LocalDate paidDate, String remark,
                              Integer expectedVersion, String operatorId, String operatorName);

    /**
     * 对一笔原付款做显式整笔反结算：追加一笔等额负数流水，不修改或删除原记录。
     *
     * @param settlementId    结算单ID
     * @param paymentId       被反结算的原付款流水ID
     * @param reason          反结算原因，必填
     * @param expectedVersion 页面读取时的结算单版本号
     * @param operatorId      登记人账号ID
     * @param operatorName    登记人姓名快照
     * @return 更新后的结算单
     */
    Result<Object> reversePayment(Integer settlementId, Long paymentId, String reason, Integer expectedVersion,
                                  String operatorId, String operatorName);

    /**
     * 作废结算单（逻辑删除）。
     *
     * @param id 结算单ID
     * @return result
     */
    Result<Object> voidSettlement(Integer id);

    /**
     * 取结算单（用于按快照重新导出）。
     *
     * @param id 结算单ID
     * @return 结算单，不存在时返回 null
     */
    FactoryBillSettlement getSettlement(Integer id);

    /**
     * 取结算单明细（用于按快照重新导出）。
     *
     * @param id 结算单ID
     * @return 明细列表
     */
    List<FactoryBillSettlementItem> getSettlementItems(Integer id);
}
