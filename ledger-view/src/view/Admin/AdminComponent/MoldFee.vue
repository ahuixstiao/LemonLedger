<template>
  <div class="admin-page">
    <AdminPageHeader
      title="模具费用"
      desc="按成衣厂记录每次开模的花费，结算和导出账单时自动带上；开了模没做货也要向厂方收。"
      :count="data.total"
      count-label="笔模具费"
    >
      <template #actions>
        <el-button type="primary" @click="openCreateMoldFeeDialog">添加模具费</el-button>
      </template>
    </AdminPageHeader>

    <div class="filter-card">
      <div class="filter-bar">
        <el-select
          v-model="data.factoryId"
          filterable
          clearable
          placeholder="全部成衣厂"
          class="filter-wide"
        >
          <el-option v-for="item in data.factoryList" :key="item.id" :label="item.factoryName" :value="item.id" />
        </el-select>
        <el-date-picker
          v-model="data.startDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="开模日期起"
        />
        <span class="date-sep">→</span>
        <el-date-picker
          v-model="data.endDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="开模日期止"
        />
        <el-select v-model="data.status" clearable placeholder="结算状态">
          <el-option label="未结算" :value="0" />
          <el-option label="已结算" :value="1" />
        </el-select>
        <div class="filter-actions">
          <el-button @click="resetMoldFeeFilter">重置</el-button>
        </div>
      </div>
    </div>

    <div class="table-card">
      <el-table height="100%" :data="data.tableData" stripe highlight-current-row empty-text="没有找到模具费记录">
        <el-table-column prop="factoryName" sortable label="厂名" min-width="135" align="center">
          <template #default="scope">
            <div class="entity-cell">
              <span class="entity-avatar">{{ (scope.row.factoryName || '?').slice(0, 1) }}</span>
              <span class="entity-name">{{ scope.row.factoryName }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="moldName" label="模具名称" min-width="125" align="center" show-overflow-tooltip />
        <el-table-column prop="styleNumber" label="款式编号" min-width="85" align="center">
          <template #default="scope">
            <span v-if="scope.row.styleNumber">{{ scope.row.styleNumber }}</span>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="fee" sortable label="费用" min-width="100" align="center">
          <template #default="scope">
            <span class="money" style="white-space: nowrap">{{ formatMoney(scope.row.fee) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="moldDate" sortable label="开模日期" min-width="100" align="center">
          <template #default="scope">
            <span class="date-cell">{{ formatDate(scope.row.moldDate) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="模具图片" min-width="110" align="center">
          <template #default="scope">
            <div v-if="isReadOnlyRow(scope.row)" class="muted">已结算或删除</div>
            <div v-else-if="scope.row.imagePath" class="mold-image-cell">
              <el-image
                :src="resolveImageUrl(scope.row.imagePath)"
                :preview-src-list="[resolveImageUrl(scope.row.imagePath)]"
                fit="cover"
                class="sample-image"
                preview-teleported
              />
              <span class="mold-image-actions">
                <el-button link type="primary" size="small" @click="triggerMoldFeeImageUpload(scope.row)">换图</el-button>
                <el-button link type="danger" size="small" @click="removeMoldFeeImage(scope.row)">删图</el-button>
              </span>
            </div>
            <el-button v-else link type="primary" size="small" @click="triggerMoldFeeImageUpload(scope.row)">传图</el-button>
          </template>
        </el-table-column>
        <el-table-column label="结算状态" min-width="80" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.status === 1 ? 'success' : 'warning'" effect="light">
              {{ scope.row.status === 1 ? '已结算' : '未结算' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdDate" sortable label="创建日期" min-width="100" align="center">
          <template #default="scope">
            <span class="date-cell">{{ formatDate(scope.row.createdDate) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="flag" sortable label="状态" min-width="90" align="center">
          <template #default="scope">
            <span
              class="status-pill"
              :class="scope.row.flag === 0 ? 'is-active' : 'is-removed'"
            >{{ scope.row.flag === 0 ? '正常' : '删除' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" min-width="150" align="center">
          <template #default="scope">
            <span v-if="isReadOnlyRow(scope.row)" class="readonly-text">
              {{ scope.row.flag === 1 ? '已删除，不可操作' : '已结算，先作废结算单' }}
            </span>
            <template v-else>
              <el-button text type="primary" @click="openEditMoldFeeDialog(scope.row)">编辑</el-button>
              <el-button text type="danger" @click="removeMoldFee(scope.row)">删除</el-button>
            </template>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="pager-row">
      <el-pagination
        background
        :total="data.total"
        v-model:current-page="data.currentPage"
        v-model:page-size="data.pageSize"
        :page-sizes="[10, 20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        @current-change="fetchMoldFeeList"
        @size-change="onSizeChange"
      />
    </div>

    <input
      ref="moldFeeImageUploadInputRef"
      type="file"
              accept=".jpg,.jpeg,.png,.gif,.bmp"
      class="hidden-upload-input"
      @change="handleMoldFeeImageUpload"
    >

    <el-dialog
      v-model="data.editMoldFeeDialogVisible"
      :title="data.editMoldFeeDialogMode === 0 ? '添加模具费' : '修改模具费'"
      width="520px"
    >
      <el-form
        ref="moldFeeInfoFormRef"
        :model="moldFeeInfoRef"
        :rules="moldFeeInfoRules"
        label-position="top"
      >
        <el-form-item label="成衣厂" prop="factoryId">
          <el-select filterable v-model="moldFeeInfoRef.factoryId" placeholder="选择成衣厂">
            <el-option v-for="item in data.factoryList" :key="item.id" :label="item.factoryName" :value="item.id" />
          </el-select>
        </el-form-item>

        <el-form-item label="模具名称" prop="moldName">
          <el-input v-model="moldFeeInfoRef.moldName" placeholder="例如：后袋印花版" maxlength="64" show-word-limit />
        </el-form-item>

        <el-form-item label="款式编号">
          <el-input v-model="moldFeeInfoRef.styleNumber" placeholder="选填，对应哪个款式" maxlength="32" />
        </el-form-item>

        <el-form-item label="费用（元）" prop="fee">
          <el-input v-model="moldFeeInfoRef.fee" placeholder="输入开模费用">
            <template #prefix>¥</template>
          </el-input>
        </el-form-item>

        <el-form-item label="开模日期" prop="moldDate">
          <el-date-picker
            v-model="moldFeeInfoRef.moldDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选择开模日期"
            :disabled-date="disableFutureDate"
          />
        </el-form-item>

        <el-form-item label="备注">
          <el-input v-model="moldFeeInfoRef.remark" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <span class="dialog-hotkey-hint">Ctrl + Enter 提交 · Esc 关闭</span>
        <el-button @click="closeMoldFeeDialog">取消</el-button>
        <el-button type="primary" @click="validateMoldFeeForm(moldFeeInfoFormRef)">
          {{ data.editMoldFeeDialogMode === 0 ? '新增' : '保存' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useFilterAutoQuery } from '../../../base/autoQuery.js'
import { getUploadErrorMessage, UPLOAD_MAX_SIZE_BYTES, UPLOAD_TOO_LARGE_MESSAGE } from '../../../base/upload.js'
import AdminPageHeader from '../AdminPageHeader.vue'
import { confirmDelete, formatDate, formatMoney } from '../adminShared.js'
import { useDialogShortcuts } from '../../../base/dialogShortcuts.js'
import { queryFactoryList } from '../../../network/index.js'
import {
  deleteMoldFeeImage,
  deleteMoldFeeInfo,
  queryMoldFeeList,
  saveMoldFeeInfo,
  updateMoldFeeInfo,
  uploadMoldFeeImage
} from '../../../network/admin/index.js'
import {
  loadFactoryOptions,
  openCreateDialog,
  openEditDialog,
  resetReactiveForm,
  validateDialogForm
} from './factoryCrudShared.js'

const data = reactive({
  tableData: [],
  factoryList: [],
  factoryId: '',
  startDate: '',
  endDate: '',
  status: '',
  currentPage: 1,
  pageSize: 10,
  total: 0,
  editMoldFeeDialogVisible: false,
  editMoldFeeDialogMode: 0,
  uploadingMoldFeeId: '',
  imageVersion: 0
})

const moldFeeInfoRef = reactive({
  id: null,
  factoryId: '',
  moldName: '',
  styleNumber: '',
  fee: '',
  moldDate: '',
  remark: ''
})

const moldFeeInfoInit = {
  id: null,
  factoryId: '',
  moldName: '',
  styleNumber: '',
  fee: '',
  moldDate: '',
  remark: ''
}

const moldFeeInfoFormRef = ref()
const moldFeeImageUploadInputRef = ref()

onMounted(() => {
  loadFactoryList()
  fetchMoldFeeList()
})

const loadFactoryList = async () => {
  await loadFactoryOptions(data, queryFactoryList)
}

const fetchMoldFeeList = async () => {
  const { data: res } = await queryMoldFeeList(
    data.factoryId,
    data.startDate,
    data.endDate,
    data.status,
    data.currentPage,
    data.pageSize
  )
  if (res.status === 200) {
    data.tableData = res.data.records
    data.total = res.data.total
  } else {
    data.tableData = []
    data.total = 0
  }
}

const onSearch = () => {
  data.currentPage = 1
  fetchMoldFeeList()
}

const onSizeChange = () => {
  data.currentPage = 1
  fetchMoldFeeList()
}

const resetMoldFeeFilter = () => {
  data.factoryId = ''
  data.startDate = ''
  data.endDate = ''
  data.status = ''
  data.currentPage = 1
  fetchMoldFeeList()
}

/**
 * 已结算（status=1）与已删除（flag=1）的数据都只读：
 * 已结算的模具费要先作废对应结算单才能改，这里直接不给入口。
 */
const isReadOnlyRow = row => {
  return Number(row?.flag) === 1 || Number(row?.status) === 1
}

const disableFutureDate = date => {
  return date.getTime() > Date.now()
}

const openCreateMoldFeeDialog = () => {
  openCreateDialog(moldFeeInfoRef, moldFeeInfoInit, data, 'editMoldFeeDialogMode', 'editMoldFeeDialogVisible')
  const today = new Date()
  moldFeeInfoRef.moldDate = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
}

const openEditMoldFeeDialog = row => {
  openEditDialog(moldFeeInfoRef, row, data, 'editMoldFeeDialogMode', 'editMoldFeeDialogVisible')
  moldFeeInfoRef.fee = row.fee
}

const closeMoldFeeDialog = () => {
  resetReactiveForm(moldFeeInfoRef, moldFeeInfoInit, moldFeeInfoFormRef)
  data.editMoldFeeDialogVisible = false
}

const createMoldFee = async () => {
  const { data: res } = await saveMoldFeeInfo({ ...moldFeeInfoRef })
  if (res.status === 200) {
    ElMessage.success(res.message || '添加模具费成功')
    data.editMoldFeeDialogVisible = false
    await fetchMoldFeeList()
  } else {
    ElMessage.error(res.message)
  }
}

const updateMoldFee = async () => {
  const { data: res } = await updateMoldFeeInfo({ ...moldFeeInfoRef })
  if (res.status === 200) {
    ElMessage.success(res.message || '修改模具费成功')
    data.editMoldFeeDialogVisible = false
    await fetchMoldFeeList()
  } else {
    ElMessage.error(res.message)
  }
}

const validateMoldFeeForm = async formEl => {
  await validateDialogForm(
    formEl,
    data.editMoldFeeDialogMode,
    createMoldFee,
    updateMoldFee,
    () => ElMessage.error('请检查是否填写正确')
  )
}

const removeMoldFee = async row => {
  const confirmed = await confirmDelete(`确定删除「${row.factoryName || ''} · ${row.moldName}」这笔模具费吗？`)
  if (!confirmed) return

  const { data: res } = await deleteMoldFeeInfo(row.id)
  if (res.status === 200) {
    ElMessage.success(res.message)
    await fetchMoldFeeList()
  } else {
    ElMessage.error(res.message)
  }
}

const triggerMoldFeeImageUpload = moldFee => {
  data.uploadingMoldFeeId = moldFee.id
  if (moldFeeImageUploadInputRef.value) {
    moldFeeImageUploadInputRef.value.value = ''
    moldFeeImageUploadInputRef.value.click()
  }
}

const handleMoldFeeImageUpload = async event => {
  const target = event?.target
  const file = target?.files?.[0]

  if (!file) return

  if (!data.uploadingMoldFeeId) {
    ElMessage.error('未识别到对应模具费，请重试')
    target.value = ''
    return
  }

  const imageExtension = (file.name || '').toLowerCase().match(/\.([a-z0-9]+)$/)?.[1] || ''
  const allowedImageExtensions = ['jpg', 'jpeg', 'png', 'gif', 'bmp']
  const allowedImageMimeTypes = ['image/jpeg', 'image/png', 'image/gif', 'image/bmp', 'image/x-ms-bmp']
  if (!allowedImageExtensions.includes(imageExtension) || (file.type && !allowedImageMimeTypes.includes(file.type))) {
    ElMessage.error('仅支持 JPG、PNG、GIF、BMP 格式的图片')
    target.value = ''
    return
  }

  if (file.size > UPLOAD_MAX_SIZE_BYTES) {
    ElMessage.error(UPLOAD_TOO_LARGE_MESSAGE)
    target.value = ''
    return
  }

  try {
    const formData = new FormData()
    formData.append('file', file)
    const { data: res } = await uploadMoldFeeImage(data.uploadingMoldFeeId, formData)
    if (res.status === 200) {
      ElMessage.success(res.message || '上传成功')
      data.imageVersion += 1
      await fetchMoldFeeList()
    } else {
      ElMessage.error(res.message || '上传失败')
    }
  } catch (error) {
    ElMessage.error(getUploadErrorMessage(error))
  } finally {
    data.uploadingMoldFeeId = ''
    target.value = ''
  }
}

const removeMoldFeeImage = async row => {
  const confirmed = await ElMessageBox.confirm(`确定删除「${row.moldName}」的模具图片吗？`, '确认删除', {
    confirmButtonText: '删除',
    cancelButtonText: '取消',
    type: 'warning'
  })
  if (!confirmed) return

  const { data: res } = await deleteMoldFeeImage(row.id)
  if (res.status === 200) {
    ElMessage.success(res.message || '删除成功')
    data.imageVersion += 1
    await fetchMoldFeeList()
  } else {
    ElMessage.error(res.message || '删除失败')
  }
}

const resolveImageUrl = imagePath => {
  if (!imagePath) return ''

  const normalizedPath = String(imagePath)
  if (normalizedPath.startsWith('http')) return normalizedPath

  const baseUrl = (import.meta.env.VITE_BASE_URL || '').replace(/\/$/, '')
  const imagePrefix = '/lemonLedgerImages/'

  if (normalizedPath.startsWith(imagePrefix)) {
    const relativePath = normalizedPath.slice(imagePrefix.length)
    return `${baseUrl}/admin/moldFee/imageView/${relativePath}?v=${data.imageVersion}`
  }

  return `${baseUrl}${normalizedPath}?v=${data.imageVersion}`
}

const moldFeeInfoRules = reactive({
  factoryId: [{ required: true, message: '请选择成衣厂', trigger: 'change' }],
  moldName: [{ required: true, message: '请输入模具名称', trigger: 'blur' }],
  fee: [{ required: true, message: '请输入开模费用', trigger: 'blur' }],
  moldDate: [{ required: true, message: '请选择开模日期', trigger: 'change' }]
})

useDialogShortcuts({
  isOpen: () => data.editMoldFeeDialogVisible,
  onConfirm: () => validateMoldFeeForm(moldFeeInfoFormRef.value),
  onCancel: closeMoldFeeDialog
})

// 筛选条件一变就查一次（300ms 防抖），页面上不放「查询」按钮
useFilterAutoQuery(() => [data.factoryId, data.startDate, data.endDate, data.status], onSearch)
</script>

<style scoped>
.hidden-upload-input {
  display: none;
}

.sample-image {
  width: 40px;
  height: 40px;
  border-radius: 6px;
  border: 1px solid #e9eef7;
  cursor: zoom-in;
}

.mold-image-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.mold-image-actions {
  display: flex;
  gap: 2px;
}

.date-sep {
  color: var(--admin-text-muted, #98a4bb);
}
</style>
