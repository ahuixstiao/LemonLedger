import { request } from '../../base/request.js'
import { normalizeDateRangeParams } from '../dateParam.js'

/**
 * 结算单分页列表。
 *
 * @param {{factoryId?:number|string,status?:number|string,startDate?:string,endDate?:string,currentPage?:number,pageSize?:number}} params
 * @returns {Promise}
 */
export function querySettlementList(params = {}) {
  return request({
    url: '/admin/settlement',
    method: 'get',
    params: {
      factoryId: params.factoryId ?? '',
      status: params.status ?? '',
      ...normalizeDateRangeParams(params.startDate ?? '', params.endDate ?? ''),
      currentPage: params.currentPage ?? 1,
      pageSize: params.pageSize ?? 10
    }
  })
}

/**
 * 结算单明细。
 *
 * @param {number} id 结算单ID
 * @returns {Promise}
 */
export function querySettlementItems(id) {
  return request({
    url: `/admin/settlement/${id}/items`,
    method: 'get'
  })
}

/** 查询某张结算单的付款/反结算流水。 */
export function querySettlementPayments(id) {
  return request({
    url: `/admin/settlement/${id}/payments`,
    method: 'get'
  })
}

/**
 * 追加一笔付款。只提交本次金额，已付余额由服务端从流水计算。
 *
 * @param {number} id 结算单ID
 * @param {{amount:number,paidDate:string,remark?:string,expectedVersion:number}} payload
 */
export function addSettlementPayment(id, payload) {
  return request({
    url: `/admin/settlement/${id}/payments`,
    method: 'post',
    data: payload
  })
}

/**
 * 对一笔原付款办理整笔反结算，原因必填，原流水保留。
 *
 * @param {number} id 结算单ID
 * @param {number} paymentId 原付款流水ID
 * @param {{reason:string,expectedVersion:number}} payload
 */
export function reverseSettlementPayment(id, paymentId, payload) {
  return request({
    url: `/admin/settlement/${id}/payments/${paymentId}/reverse`,
    method: 'post',
    data: payload
  })
}

/**
 * 作废结算单。
 *
 * @param {number} id 结算单ID
 * @returns {Promise}
 */
export function voidSettlement(id) {
  return request({
    url: `/admin/settlement/${id}`,
    method: 'delete'
  })
}

/**
 * 按结算单快照导出 Excel。
 *
 * @param {number} id 结算单ID
 * @returns {Promise}
 */
export function exportSettlementExcel(id) {
  return request({
    url: `/admin/settlement/${id}/excel`,
    method: 'get',
    responseType: 'blob'
  })
}
