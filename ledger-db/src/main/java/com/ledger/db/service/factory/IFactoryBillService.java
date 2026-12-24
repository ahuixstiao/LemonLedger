package com.ledger.db.service.factory;

import com.ledger.common.result.Result;
import com.ledger.db.entity.FactoryBill;
import com.ledger.db.entity.JobWorkOrder;
import com.baomidou.mybatisplus.extension.service.IService;
import com.ledger.db.entity.dto.FactoryBillDto;
import com.ledger.db.entity.dto.FactoryBillSaveDto;
import com.ledger.db.entity.dto.ManualBillCandidateDTO;

import java.util.List;

/**
 * <p>
 * 成衣厂账单表 服务类
 * </p>
 *
 * @author ahui
 * @since 2025-10-15
 */
public interface IFactoryBillService extends IService<FactoryBill> {

    /**
     * 按条件查询成衣厂账单列表（款式来源于计件单价表）
     *
     * @param factoryId   工厂ID
     * @param number      床号
     * @param styleNumber 款式编号（计件单价表）
     * @param flag        删除状态 0否 1是
     * @param settlementStatus 结算状态 0未结清 1已结清，可为空（不过滤）
     * @param startDate   开始日期
     * @param endDate     结束日期
     * @param currentPage 当前页
     * @param pageSize    页面条数
     * @return result
     */
    Result<Object> queryFactoryBillListByCondition(
            Integer factoryId, String number,
            String styleNumber, String category, Integer flag,
            Integer settlementStatus,
            String startDate, String endDate,
            Integer currentPage, Integer pageSize);

    /**
     * 统计成衣厂账单
     *
     * @param factoryId 成衣厂ID
     * @param startDate 起止日期
     * @param endDate   起止日期
     * @param flag      状态
     * @return result
     */
    Result<Object> statisticalBill(Integer factoryId, String startDate, String endDate, Integer flag);

    /**
     * 保存账单信息
     *
     * @param bill             手工账单入参（厂名、床号只用于定位计件项和床）
     * @param confirmDuplicate 已确认"确实要重复记账"（返工、补做），跳过前后窗口内的重复校验
     * @return result
     */
    Result<Object> saveFactoryBillInfo(FactoryBillSaveDto bill, boolean confirmDuplicate);

    /**
     * 修改账单信息
     *
     * @param bill             手工账单入参（厂名、床号只用于定位计件项和床）
     * @param confirmDuplicate 已确认"确实要重复记账"，跳过重复校验
     * @return result
     */
    Result<Object> updateFactoryBillInfo(FactoryBillSaveDto bill, boolean confirmDuplicate);

    /**
     * 删除账单信息
     *
     * @param id 账单ID
     * @return result
     */
    Result<Object> deleteFactoryBillInfo(Integer id);

    /**
     * 为刚保存的工单自动生成对应的工厂账单（与工单保存处于同一事务）。
     */
    FactoryBill createAutoBillForWorkOrder(JobWorkOrder workOrder);

    /**
     * 工单信息变更后同步其自动账单；只更新这一张来源账单，不触碰手工账单。
     */
    void syncAutoBillForWorkOrder(JobWorkOrder workOrder);

    /**
     * 删除工单前删除其自动账单；已结清的账单不允许删除。
     */
    void deleteAutoBillForWorkOrder(JobWorkOrder workOrder);

    /**
     * 查询与待补单工单匹配的已登记手工账单；只读，不修改原账单。
     * 返回空列表表示没有可沿用的手工账单，存在多张时必须由用户明确选择。
     */
    List<ManualBillCandidateDTO> findMatchingManualBills(JobWorkOrder workOrder);

    /**
     * 锁住工单对应的自动账单，已结清时不允许修改影响账单内容的工单字段。
     */
    void lockEditableAutoBill(JobWorkOrder original, JobWorkOrder updated);

    /**
     * 按条件导出成衣厂账单 Excel
     *
     * @param factoryId 成衣厂ID
     * @param startDate 起始日期
     * @param endDate   截止日期
     */
    List<FactoryBillDto> exportFactoryBillExcelByCondition(
            Integer factoryId,
            String startDate,
            String endDate,
            java.util.List<String> sortFields,
            java.util.List<String> sortOrders
    );

    /**
     * 按成衣厂统计毛利（账单收入 - 工资支出）
     *
     * <p>日期都不传时按「本月 1 号到今天」，和报表页其它统计保持一致。</p>
     *
     * @param startDate 起始日期 yyyy-MM-dd，可为空
     * @param endDate   结束日期 yyyy-MM-dd，可为空
     * @return result，data 里是 {@code List<FactoryGrossProfitDTO>}
     */
    Result<Object> queryGrossProfit(String startDate, String endDate);

    /**
     * 账单与认领对账（按床）
     *
     * @param factoryId 成衣厂ID，可为空
     * @param startDate 起始日期 yyyy-MM-dd，可为空
     * @param endDate   结束日期 yyyy-MM-dd，可为空
     * @return result，data 里是 {@code List<ReconcileRowDTO>}
     */
    Result<Object> queryReconcile(Integer factoryId, String startDate, String endDate);

    /**
     * 毛利趋势：按天返回区间内的账单收入、工资支出与毛利。
     *
     * <p>两个日期都不传时按「最近 30 天」；数量多时由前端按月聚合。
     * 指定成衣厂时只算这一家。</p>
     *
     * @param factoryId 成衣厂ID，可为空
     * @param startDate 起始日期 yyyy-MM-dd，可为空
     * @param endDate   结束日期 yyyy-MM-dd，可为空
     * @return result，data 里是 {@code Map}：startDate/endDate/totalBill/totalSalary/totalGross/points
     */
    Result<Object> queryGrossTrend(Integer factoryId, String startDate, String endDate);
}
