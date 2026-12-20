import { request } from '../../base/request.js'

/**
 * 财务变更与后台登录审计，只读查询；后端不开放修改/删除接口。
 */
export function queryAuditLogs(params) {
  return request({
    url: '/admin/audit/page',
    method: 'get',
    params
  })
}
