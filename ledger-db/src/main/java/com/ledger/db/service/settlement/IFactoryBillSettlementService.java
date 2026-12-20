package com.ledger.db.service.settlement;

import com.ledger.common.result.Result;
import com.ledger.db.entity.FactoryBillSettlement;
import com.ledger.db.entity.FactoryBillSettlementItem;
import com.ledger.db.entity.dto.FactoryBillExportSnapshot;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 成衣厂账单结算单：导出快照与结清记录。
 *
 * @author ahui
 * @since 2026-11-22
 */
public interface IFactoryBillSettlementService {

    /**
     * 导出时在同一事务内读取未结费用、校验占用并落结算单快照。
     *
     * <p>同一成衣厂、同一区间如果还有没结清且未被其他结算单占用的草稿，
     * 就把金额和明细刷新到那条上；已经被其他未作废结算单占用的账单或模具费
     * 会让整个事务回滚并抛出业务异常，避免同一笔费用重复出现在两张结算单中。</p>
     *
     * @param factoryId   成衣厂ID
     * @param startDate   导出起始日期，可为空
     * @param endDate     导出截止日期，可为空
     * @param sortFields  导出排序字段，可为空
     * @param sortOrders  导出排序方向，可为空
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
     * @param startDate  导出日期下界，可为空
     * @param endDate    导出日期上界，可为空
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
     * 登记结清：记已付金额与付款日期，状态按金额自动算。
     *
     * @param id        结算单ID
     * @param paidAmount 已付金额
     * @param paidDate   付款日期，可为空
     * @param remark     备注，可为空
     * @return result
     */
    Result<Object> settle(Integer id, BigDecimal paidAmount, LocalDate paidDate, String remark);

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
