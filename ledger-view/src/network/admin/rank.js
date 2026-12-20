import { request } from '../../base/request.js'
import { normalizeDateRangeParams } from '../dateParam.js'

// 员工产能排行：区间内按员工汇总各道工序的工序件数与工资（压花、刮胶分别计数，不折算成品）
// 日期都不传时后端按「最近 30 天」
export function queryEmployeeRank(employeeId, startDate, endDate) {
  return request({
    url: '/admin/rank/employees',
    method: 'get',
    params: { employeeId, ...normalizeDateRangeParams(startDate, endDate) }
  })
}
