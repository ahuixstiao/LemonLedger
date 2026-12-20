import { request } from '../../base/request.js'
import { UPLOAD_TIMEOUT_MS } from '../../base/upload.js'

// 分页查询成衣厂模具费
export function queryMoldFeeList(factoryId, startDate, endDate, status, currentPage, pageSize) {
  return request({
    url: '/admin/moldFee',
    method: 'get',
    params: {
      factoryId,
      startDate,
      endDate,
      status,
      currentPage,
      pageSize
    }
  })
}

// 保存成衣厂模具费
export function saveMoldFeeInfo(moldFee) {
  return request({
    url: '/admin/moldFee',
    method: 'post',
    data: moldFee
  })
}

// 修改成衣厂模具费
export function updateMoldFeeInfo(moldFee) {
  return request({
    url: '/admin/moldFee/' + moldFee.id,
    method: 'put',
    data: moldFee
  })
}

// 删除成衣厂模具费
export function deleteMoldFeeInfo(id) {
  return request({
    url: '/admin/moldFee/' + id,
    method: 'delete'
  })
}

// 上传模具图片
export function uploadMoldFeeImage(id, formData) {
  return request({
    url: `/admin/moldFee/${id}/image`,
    method: 'post',
    data: formData,
    timeout: UPLOAD_TIMEOUT_MS,
    headers: {
      'Content-Type': 'multipart/form-data'
    }
  })
}

// 删除模具图片
export function deleteMoldFeeImage(id) {
  return request({
    url: `/admin/moldFee/${id}/image`,
    method: 'delete'
  })
}
