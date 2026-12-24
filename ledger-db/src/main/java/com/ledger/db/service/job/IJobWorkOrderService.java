package com.ledger.db.service.job;

import com.baomidou.mybatisplus.extension.service.IService;
import com.ledger.common.result.Result;
import com.ledger.db.entity.JobWorkOrder;

/**
 * <p>
 * 工作工单表 服务类
 * </p>
 *
 * @author ahui
 * @since 2026-02-26
 */
public interface IJobWorkOrderService extends IService<JobWorkOrder> {

    /**
     * 按条件分页查询工单列表
     *
     * <p>sortField / sortOrder 仅用于按工单日期全局排序；为空或非法时沿用默认顺序。</p>
     */
    Result<Object> queryWorkOrderListByCondition(
            Integer factoryId,
            String number,
            String styleNumber,
            Integer categoryId,
            String startDate,
            String endDate,
            Integer currentPage,
            Integer pageSize,
            Integer flag,
            Integer claimStatus,
            String sortField,
            String sortOrder
    );

    /**
     * 按条件统计工单合计（不受分页影响）
     */
    Result<Object> queryWorkOrderSummary(
            Integer factoryId,
            String number,
            String styleNumber,
            Integer categoryId,
            String startDate,
            String endDate,
            Integer flag,
            Integer claimStatus
    );

    /**
     * 保存工单
     */
    Result<Object> saveWorkOrder(JobWorkOrder workOrder, String billingAction, Integer linkedWorkOrderId,
                                 Integer linkedManualBillId);

    /**
     * 修改工单
     */
    Result<Object> updateWorkOrder(JobWorkOrder workOrder, String billingAction, Integer linkedWorkOrderId,
                                   Integer linkedManualBillId);

    /**
     * 查询同一成衣厂、床号、款式、工作类型、数量、倍数与计费项，且已经拥有有效自动账单的其他工单。
     * 不按日期过滤，用于在补账或编辑前让用户明确选择共用账单还是独立计费。
     */
    Result<Object> queryBillingLinkCandidates(JobWorkOrder workOrder);

    /**
     * 查询补单/编辑前可复用的已有账单：自动账单候选与手工账单候选分别返回。
     * 不修改任何账单；唯一匹配由保存流程自动沿用，多张候选必须由用户明确选择。
     */
    Result<Object> queryBillingOptions(JobWorkOrder workOrder);

    /**
     * 删除工单
     */
    Result<Object> deleteWorkOrder(Integer id);

    /**
     * 查询一个工单在指定工作方式下还能认领多少。
     *
     * @param workOrderId 工单ID
     * @param employeeId  员工ID，可为空；不为空时用员工档案上的默认工作方式
     * @param modeId      工作方式ID，优先于员工默认方式
     * @return 预设数量、已认领数量、剩余数量
     */
    Result<Object> queryWorkOrderProgress(Integer workOrderId, Integer employeeId, Integer modeId);
}
