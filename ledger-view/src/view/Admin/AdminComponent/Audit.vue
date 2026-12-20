<template>
  <section class="admin-page">
    <AdminPageHeader
      title="操作审计"
      desc="财务写入与后台登录的只追加记录：谁、何时、从哪台设备改了什么，成功与失败都留痕；口令和 token 不写入日志。"
      :count="data.total"
      count-label="条记录"
    >
      <template #actions>
        <el-button :loading="data.loading" @click="fetchList">刷新</el-button>
      </template>
    </AdminPageHeader>

    <div class="filter-card">
      <el-form inline class="audit-filter" @submit.prevent="applyFilters">
        <el-form-item label="关键字">
          <el-input v-model.trim="data.filters.keyword" clearable placeholder="摘要 / 路径 / 请求ID" @keyup.enter="applyFilters" />
        </el-form-item>
        <el-form-item label="动作">
          <el-input v-model.trim="data.filters.action" clearable placeholder="如 POST /admin/factoryBill" @keyup.enter="applyFilters" />
        </el-form-item>
        <el-form-item label="操作人">
          <el-input v-model.trim="data.filters.actor" clearable placeholder="姓名 / 管理员ID / IP / 终端" @keyup.enter="applyFilters" />
        </el-form-item>
        <el-form-item label="结果">
          <el-select v-model="data.filters.outcome" clearable placeholder="全部" style="width: 112px">
            <el-option label="成功" value="SUCCESS" />
            <el-option label="失败" value="FAILURE" />
          </el-select>
        </el-form-item>
        <el-form-item label="日期">
          <el-date-picker
            v-model="data.filters.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            range-separator="→"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 250px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="data.loading">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <div class="table-card is-audit-table">
      <el-table :data="data.rows" v-loading="data.loading" empty-text="暂无符合条件的审计记录" height="100%">
        <el-table-column label="时间" width="172">
          <template #default="scope">{{ formatTime(scope.row.occurredAt) }}</template>
        </el-table-column>
        <el-table-column label="操作人 / 终端" min-width="190" show-overflow-tooltip>
          <template #default="scope">
            <strong>{{ scope.row.actorName || '未识别操作人' }}</strong>
            <div class="audit-sub">{{ actorTypeLabel(scope.row.actorType) }} · {{ scope.row.clientIp || '—' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="动作" min-width="235" show-overflow-tooltip>
          <template #default="scope"><code class="audit-action">{{ scope.row.action }}</code></template>
        </el-table-column>
        <el-table-column label="结果" width="94" align="center">
          <template #default="scope">
            <el-tag :type="scope.row.outcome === 'SUCCESS' ? 'success' : 'danger'" effect="light">
              {{ scope.row.outcome === 'SUCCESS' ? '成功' : '失败' }}
            </el-tag>
            <div class="audit-sub">{{ scope.row.resultStatus ?? '—' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="对象" min-width="155" show-overflow-tooltip>
          <template #default="scope">{{ resourceText(scope.row) }}</template>
        </el-table-column>
        <el-table-column prop="summary" label="结果摘要" min-width="220" show-overflow-tooltip />
        <el-table-column label="耗时" width="78" align="right">
          <template #default="scope">{{ scope.row.durationMs == null ? '—' : `${scope.row.durationMs} ms` }}</template>
        </el-table-column>
        <el-table-column label="详情" width="78" align="center" fixed="right">
          <template #default="scope">
            <el-button link type="primary" @click="openDetail(scope.row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="pager-row">
      <el-pagination
        v-model:current-page="data.currentPage"
        v-model:page-size="data.pageSize"
        :total="data.total"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        background
        @current-change="fetchList"
        @size-change="onSizeChange"
      />
    </div>

    <el-dialog v-model="data.detailVisible" title="审计记录详情" width="860px" append-to-body>
      <template v-if="data.detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="请求ID" :span="2"><code>{{ data.detail.requestId }}</code></el-descriptions-item>
          <el-descriptions-item label="发生时间">{{ formatTime(data.detail.occurredAt) }}</el-descriptions-item>
          <el-descriptions-item label="操作人">{{ data.detail.actorName || '未识别操作人' }}（{{ actorTypeLabel(data.detail.actorType) }}）</el-descriptions-item>
          <el-descriptions-item label="动作" :span="2"><code>{{ data.detail.action }}</code></el-descriptions-item>
          <el-descriptions-item label="对象">{{ resourceText(data.detail) }}</el-descriptions-item>
          <el-descriptions-item label="来源IP / 耗时">{{ data.detail.clientIp || '—' }} / {{ data.detail.durationMs ?? '—' }} ms</el-descriptions-item>
          <el-descriptions-item label="结果" :span="2">{{ data.detail.outcome === 'SUCCESS' ? '成功' : '失败' }}（{{ data.detail.resultStatus ?? '—' }}）：{{ data.detail.summary || '—' }}</el-descriptions-item>
          <el-descriptions-item v-if="data.detail.errorDetail" label="失败原因" :span="2">{{ data.detail.errorDetail }}</el-descriptions-item>
        </el-descriptions>
        <div class="audit-json-grid">
          <div><h4>脱敏后的请求参数</h4><pre>{{ pretty(data.detail.payloadJson) }}</pre></div>
          <div><h4>变更前（数据库行）</h4><pre>{{ pretty(data.detail.beforeJson) }}</pre></div>
          <div><h4>变更后（数据库行）</h4><pre>{{ pretty(data.detail.afterJson) }}</pre></div>
        </div>
        <p class="audit-note">仅记录可可靠关联的单条资源 ID；新建或批量操作无法可靠定位单行时不猜测前后值，但请求参数、操作人与实际成败仍会记录。历史日志不会因业务记录被删除而改写。</p>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { onMounted, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import AdminPageHeader from '../AdminPageHeader.vue'
import { queryAuditLogs } from '../../../network/admin/audit.js'

const data = reactive({
  rows: [],
  total: 0,
  currentPage: 1,
  pageSize: 20,
  loading: false,
  filters: { keyword: '', action: '', actor: '', outcome: '', dateRange: [] },
  detailVisible: false,
  detail: null
})

function formatTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 19)
}

function actorTypeLabel(value) {
  return { ADMIN: '后台管理员', ANONYMOUS: '匿名生产终端', LOGIN_ATTEMPT: '登录尝试' }[value] || value || '未知'
}

function resourceText(row) {
  if (!row.resourceType) return '—'
  return row.resourceId ? `${row.resourceType} #${row.resourceId}` : row.resourceType
}

function pretty(value) {
  if (!value) return '（无）'
  try {
    return JSON.stringify(JSON.parse(value), null, 2)
  } catch {
    return value
  }
}

function openDetail(row) {
  data.detail = row
  data.detailVisible = true
}

async function fetchList() {
  data.loading = true
  try {
    const range = data.filters.dateRange || []
    const { data: res } = await queryAuditLogs({
      currentPage: data.currentPage,
      pageSize: data.pageSize,
      keyword: data.filters.keyword,
      action: data.filters.action,
      actor: data.filters.actor,
      outcome: data.filters.outcome,
      from: range[0] || '',
      to: range[1] || ''
    })
    if (res.status !== 200) throw new Error(res.message || '查询失败')
    data.rows = res.data?.records || []
    data.total = Number(res.data?.total || 0)
  } catch (error) {
    ElMessage.error(error.message || '审计记录加载失败')
  } finally {
    data.loading = false
  }
}

function applyFilters() {
  data.currentPage = 1
  fetchList()
}

function resetFilters() {
  data.filters = { keyword: '', action: '', actor: '', outcome: '', dateRange: [] }
  applyFilters()
}

function onSizeChange() {
  data.currentPage = 1
  fetchList()
}

onMounted(fetchList)
</script>

<style scoped>
.audit-filter {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 4px;
  padding: 4px 6px;
}
.audit-filter :deep(.el-form-item) {
  margin-right: 12px;
  margin-bottom: 10px;
}
.is-audit-table {
  min-height: 280px;
}
.audit-sub {
  margin-top: 3px;
  color: #86909c;
  font-size: 12px;
  font-weight: 400;
}
.audit-action {
  color: #1d4f91;
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
}
.audit-json-grid {
  display: grid;
  gap: 14px;
  margin-top: 16px;
}
.audit-json-grid h4 {
  margin: 0 0 6px;
  font-size: 13px;
  color: #42526e;
}
.audit-json-grid pre {
  max-height: 190px;
  margin: 0;
  padding: 12px;
  overflow: auto;
  border: 1px solid #e5eaf2;
  border-radius: 8px;
  background: #f7f9fc;
  font-size: 12px;
  line-height: 1.55;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.audit-note {
  margin: 14px 0 0;
  color: #86909c;
  font-size: 12px;
  line-height: 1.65;
}
</style>
