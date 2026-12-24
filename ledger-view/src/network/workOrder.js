import { request } from '../base/request.js'
import { normalizeDateRangeParams } from './dateParam.js'

// 按条件统计工单合计（工单总数 / 已领 / 压花 / 刮胶 / 剩余）
export function queryWorkOrderSummary(
  factoryId,
  number,
  styleNumber,
  categoryId,
  startDate,
  endDate,
  flag = 0,
  claimStatus
) {
  return request({
    url: '/emp/workOrder/summary',
    method: 'get',
    params: {
      factoryId,
      number,
      styleNumber,
      categoryId,
      ...normalizeDateRangeParams(startDate, endDate),
      flag,
      claimStatus
    }
  })
}

// 按条件查询工单列表
export function queryWorkOrderList(
  factoryId,
  number,
  styleNumber,
  categoryId,
  startDate,
  endDate,
  currentPage,
  pageSize,
  flag = 0,
  claimStatus,
  sortField,
  sortOrder
) {
  return request({
    url: '/emp/workOrder',
    method: 'get',
    params: {
      factoryId,
      number,
      styleNumber,
      categoryId,
      ...normalizeDateRangeParams(startDate, endDate),
      currentPage,
      pageSize,
      flag,
      claimStatus,
      sortField,
      sortOrder
    }
  })
}

// 新增工单
export function saveWorkOrder(workOrder, idempotencyKey = '', billingOptions = {}) {
  return request({
    url: '/emp/workOrder',
    method: 'post',
    data: workOrder,
    params: {
      billingAction: billingOptions.billingAction,
      linkedWorkOrderId: billingOptions.linkedWorkOrderId,
      linkedManualBillId: billingOptions.linkedManualBillId
    },
    idempotencyKey
  })
}

// 修改工单
export function updateWorkOrder(workOrder, billingOptions = {}) {
  return request({
    url: '/emp/workOrder/' + workOrder.id,
    method: 'put',
    data: workOrder,
    params: {
      billingAction: billingOptions.billingAction,
      linkedWorkOrderId: billingOptions.linkedWorkOrderId,
      linkedManualBillId: billingOptions.linkedManualBillId
    }
  })
}

// 保存前查找相同工单已有的自动账单，供用户选择共用已有账单或独立计费
export function queryWorkOrderBillingCandidates(workOrder) {
  return request({
    url: '/emp/workOrder/billing-candidates',
    method: 'post',
    data: workOrder
  })
}

// 保存前同时查询可复用的自动账单与已登记手工账单；唯一手工账单由后台自动沿用
export function queryWorkOrderBillingOptions(workOrder) {
  return request({
    url: '/emp/workOrder/billing-options',
    method: 'post',
    data: workOrder
  })
}

// 删除工单
export function deleteWorkOrder(id) {
  return request({
    url: '/emp/workOrder/' + id,
    method: 'delete'
  })
}

// 查询某个工单在某种工作方式下已认领 / 还可认领的数量
// employeeId 和 modeId 传一个就够：传员工时后端用员工默认的工作方式
export function queryWorkOrderProgress(workOrderId, employeeId, modeId) {
  return request({
    url: `/emp/workOrder/${workOrderId}/progress`,
    method: 'get',
    params: { employeeId, modeId }
  })
}

// 新增/编辑工单用：查询某个成衣厂可选的计件项（款式编号、工作类型、单价）
export function queryWorkOrderPieceRateOptions(factoryId) {
  return request({
    url: '/emp/factoryPieceRate/options',
    method: 'get',
    params: { factoryId }
  })
}
