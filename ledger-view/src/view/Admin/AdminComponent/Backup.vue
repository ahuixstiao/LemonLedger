<template>
  <section class="admin-page">
    <AdminPageHeader
      title="数据库备份"
      desc="每天凌晨自动把整个数据库导出一份压缩文件，出问题时能倒回某一天。备份文件在宿主机上，删容器也不会丢。"
      :count="data.total"
      count-label="份备份"
    >
      <template #actions>
        <el-button @click="fetchList" :loading="data.loading">刷新</el-button>
      </template>
    </AdminPageHeader>

    <el-alert
      v-if="data.stale"
      class="backup-alert"
      type="warning"
      show-icon
      :closable="false"
      title="最近一次备份已经超过 36 小时"
      description="计划任务可能停了。在项目目录下运行 deploy/backup-mysql.sh 可以立刻补一份；如果一直不跑，建议检查 Windows 计划任务里的 LemonLedger 数据库备份。"
    />
    <el-alert
      v-else-if="data.latest && data.latestVerified"
      class="backup-alert"
      type="success"
      show-icon
      :closable="false"
      title="最近备份已验证可恢复"
      :description="`${data.latest.fileName} 已于 ${data.latest.verifiedAt} 在隔离临时库完整回放，并通过表数、核心表行数和金额汇总校验。`"
    />
    <el-alert
      v-else-if="data.latest"
      class="backup-alert"
      type="info"
      show-icon
      :closable="false"
      title="备份文件新鲜，但尚未验证可恢复"
      :description="`${data.recoveryStateText}。请执行 bash deploy/backup-mysql.sh --verify-latest 做隔离恢复演练。`"
    />
    <el-alert
      v-if="data.lastRestore && data.lastRestore.ok === 'false'"
      class="backup-alert"
      type="error"
      show-icon
      :closable="false"
      title="最近一次恢复未成功"
      :description="`${data.lastRestore.message || data.lastRestore.stage || '请检查恢复日志'}${data.lastRestore.preRestoreFile ? '；恢复前保护快照：' + data.lastRestore.preRestoreFile : ''}`"
    />

    <div class="stat-grid">
      <div class="stat-card">
        <span class="stat-label">最近一次备份</span>
        <strong class="stat-value">{{ data.latest ? data.latest.createdAt : '还没有' }}</strong>
        <span class="stat-sub">{{ data.latest ? `距今 ${ageText(data.latest.ageHours)}` : '先跑一次 deploy/backup-mysql.sh' }}</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">备份文件</span>
        <strong class="stat-value">{{ formatNumber(data.total) }} 份</strong>
        <span class="stat-sub">日常备份保留 14 份；恢复前保护快照不计入、不自动清理</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">占用空间</span>
        <strong class="stat-value">{{ data.totalSizeText || '0 B' }}</strong>
        <span class="stat-sub">压缩后的 .sql.gz</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">最近备份可恢复性</span>
        <strong class="stat-value">{{ data.latestVerified ? '已验证可恢复' : '尚未验证' }}</strong>
        <span class="stat-sub">{{ data.lastVerified?.ok === 'true' ? `${data.lastVerified.fileName} · ${data.lastVerified.verifiedAt}` : '仅确认备份新鲜，不等于恢复演练通过' }}</span>
      </div>
    </div>

    <div class="table-card is-compact">
      <el-table :data="data.files" v-loading="data.loading" empty-text="还没有备份文件，先在项目目录运行 deploy/backup-mysql.sh">
        <el-table-column prop="fileName" label="文件名" min-width="280" show-overflow-tooltip />
        <el-table-column label="大小" min-width="110" align="center">
          <template #default="scope">
            <span class="num">{{ scope.row.sizeText }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="备份时间" min-width="180" align="center">
          <template #default="scope">
            <span class="date-cell">{{ scope.row.createdAt }}</span>
          </template>
        </el-table-column>
        <el-table-column label="多久以前" min-width="120" align="center">
          <template #default="scope">
            <span :class="['backup-age', Number(scope.row.ageHours) > 36 ? 'is-stale' : '']">
              {{ ageText(scope.row.ageHours) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="可恢复性" min-width="220" align="center">
          <template #default="scope">
            <el-tag v-if="scope.row.verified" type="success" effect="light">已验证可恢复</el-tag>
            <el-tag v-else-if="scope.row.verificationStatus === '恢复演练失败'" type="danger" effect="light">演练失败</el-tag>
            <el-tag v-else type="info" effect="light">仅确认新鲜，未演练</el-tag>
            <div v-if="scope.row.verifiedAt" class="verify-time">{{ scope.row.verifiedAt }}</div>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="backup-help">
      <div class="backup-help__block">
        <h3>自动备份是怎么跑的</h3>
        <p>
          Windows 计划任务「LemonLedger 数据库备份」每天 <strong>02:30</strong> 调用
          <code>deploy/backup-mysql.sh</code>，导出成功后自动删掉超过 14 天的旧文件；
          每天的结果写在 <code>backups/backup.log</code>。
        </p>
      </div>
      <div class="backup-help__block">
        <h3>先确认备份真的能恢复</h3>
        <p>只读演练会把归档恢复到隔离临时库，校验表数、关键表行数和有效账单金额后立即销毁临时库，<strong>不会改动正式账本</strong>。</p>
        <div class="backup-cmd">
          <code>bash deploy/backup-mysql.sh --verify-latest</code>
        </div>
      </div>
      <div class="backup-help__block">
        <h3>要恢复某一天</h3>
        <p>在项目目录执行下面这行（把文件名换成表格里的）。恢复必须带 <code>--confirm-restore</code> 显式确认：</p>
        <div class="backup-cmd">
          <code>bash deploy/backup-mysql.sh --restore backups/{{ data.files[0]?.fileName || 'ledger-20260101-023000.sql.gz' }} --confirm-restore</code>
          <el-button size="small" @click="copyRestoreCommand">复制</el-button>
        </div>
        <p class="muted">脚本先在隔离临时库验证候选归档，再自动保存并校验当前库的恢复前快照，最后才覆盖正式库；恢复失败会尝试自动回滚并记录结果。请选择业务低峰期执行。</p>
      </div>
    </div>
  </section>
</template>

<script setup>
import { onMounted, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import AdminPageHeader from '../AdminPageHeader.vue'
import { formatNumber } from '../adminShared.js'
import { queryBackupList } from '../../../network/admin/backup.js'

const data = reactive({
  files: [],
  total: 0,
  totalSizeText: '',
  latest: null,
  stale: false,
  latestVerified: false,
  recoveryStateText: '',
  lastVerified: null,
  lastRestore: null,
  loading: false
})

function ageText(hours) {
  const value = Number(hours)
  if (!Number.isFinite(value)) return '未知'
  if (value < 1) return '不到 1 小时'
  if (value < 24) return `${value} 小时前`
  return `${Math.floor(value / 24)} 天前`
}

async function fetchList() {
  data.loading = true
  try {
    const { data: res } = await queryBackupList()
    data.files = res.data?.files || []
    data.total = res.data?.fileCount || 0
    data.totalSizeText = res.data?.totalSizeText || ''
    data.latest = res.data?.latest || null
    data.stale = Boolean(res.data?.stale)
    data.latestVerified = Boolean(res.data?.latestVerified)
    data.recoveryStateText = res.data?.recoveryStateText || ''
    data.lastVerified = res.data?.lastVerified || null
    data.lastRestore = res.data?.lastRestore || null
  } catch (error) {
    ElMessage.error('备份列表加载失败')
    console.error(error)
  } finally {
    data.loading = false
  }
}

async function copyRestoreCommand() {
  const name = data.files[0]?.fileName || 'ledger-20260101-023000.sql.gz'
  const command = `bash deploy/backup-mysql.sh --restore backups/${name} --confirm-restore`
  try {
    await navigator.clipboard.writeText(command)
    ElMessage.success('恢复命令已复制')
  } catch {
    ElMessage.warning('浏览器不让复制，手动选中这行吧：' + command)
  }
}

onMounted(fetchList)
</script>

<style scoped>
.backup-alert {
  margin-bottom: 14px;
  border-radius: 12px;
  /* 页面是定高纵向 flex，警告条默认可收缩且 overflow:hidden，会被压扁裁掉文案；禁止它参与收缩，超出部分交给外层滚动 */
  flex-shrink: 0;
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 14px;
  margin-bottom: 14px;
}

.stat-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px 16px;
  background: #fff;
  border: 1px solid #e6edf9;
  border-radius: 12px;
}

.stat-label {
  font-size: 12.5px;
  color: var(--admin-text-secondary);
}

.stat-value {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.stat-sub {
  font-size: 12px;
  color: var(--admin-text-muted);
}

.backup-age {
  font-variant-numeric: tabular-nums;
  color: var(--admin-text-secondary);
}

.backup-age.is-stale {
  color: #e0382a;
  font-weight: 600;
}

.verify-time {
  margin-top: 4px;
  font-size: 11.5px;
  color: var(--admin-text-muted);
  font-variant-numeric: tabular-nums;
}

.backup-help {
  margin-top: 14px;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 14px;
}

.backup-help__block {
  padding: 14px 16px;
  background: #fff;
  border: 1px solid #e6edf9;
  border-radius: 12px;
}

.backup-help__block h3 {
  margin: 0 0 8px;
  font-size: 14px;
  color: var(--text-primary);
}

.backup-help__block p {
  margin: 0 0 8px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--admin-text-secondary);
}

.backup-help__block code {
  padding: 1px 5px;
  border-radius: 4px;
  background: #f2f6fd;
  color: var(--text-primary);
  font-size: 12px;
}

.backup-cmd {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  background: #f7f9fd;
  border-radius: 8px;
}

.backup-cmd code {
  flex: 1;
  background: transparent;
  word-break: break-all;
}
.table-card.is-compact {
  flex: 0 0 auto;
  min-height: 0;
}
</style>
