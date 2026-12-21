<template>
  <div class="admin-page">
    <AdminPageHeader
      title="货款结算"
      desc="每次导出成衣厂账单都会自动留一份快照；在这里逐笔登记付款与反结算，就知道哪一批结清了、还欠多少。"
      :count="data.total"
      count-label="张结算单">
      <template #actions>
        <el-button @click="goExport">去导出账单</el-button>
        <el-button type="primary" :loading="data.loading" @click="fetchList">刷新</el-button>
      </template>
    </AdminPageHeader>

    <div class="filter-card">
      <div class="filter-bar">
        <el-select filterable v-model="data.factoryId" placeholder="全部成衣厂" clearable class="filter-wide">
          <el-option v-for="item in data.factoryOptions" :key="item.id" :label="item.factoryName" :value="item.id" />
        </el-select>
        <el-select v-model="data.status" placeholder="全部状态" clearable>
          <el-option label="未结清" :value="0" />
          <el-option label="部分结清" :value="1" />
          <el-option label="已结清" :value="2" />
        </el-select>
        <div class="filter-dates">
          <el-date-picker
            v-model="data.startDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="开始日期"
            class="filter-date" />
          <span class="filter-dates-sep">→</span>
          <el-date-picker
            v-model="data.endDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="结束日期"
            class="filter-date" />
        </div>
        <div class="filter-actions">
          <el-button @click="handleReset">重置</el-button>
        </div>
      </div>
    </div>

    <div class="table-card is-fill">
      <el-table v-loading="data.loading" :data="data.tableData" height="100%" border stripe>
        <el-table-column label="导出日期" width="104" align="center">
          <template #default="scope">
            <span class="date-cell">{{ formatDate(scope.row.createdDate) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="成衣厂" min-width="118" align="center">
          <template #default="scope">
            <div class="entity-cell">
              <span class="entity-avatar">{{ (scope.row.factoryName || '厂').slice(0, 1) }}</span>
              <span>{{ scope.row.factoryName || '–' }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="账单区间" min-width="140" align="center">
          <template #default="scope">
            <span class="date-cell">{{ rangeText(scope.row) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="笔数 / 件数" width="96" align="center">
          <template #default="scope">
            <div class="count-cell">
              <span>{{ formatNumber(scope.row.billCount) }} 笔</span>
              <span class="muted">{{ formatNumber(scope.row.totalQuantity) }} 件</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="账单金额" width="104" align="center">
          <template #default="scope">
            <span class="money">{{ formatMoney(scope.row.totalAmount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="已付" width="96" align="center">
          <template #default="scope">
            <span class="money">{{ formatMoney(scope.row.paidAmount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="还欠" width="104" align="center">
          <template #default="scope">
            <span class="money" :class="{ 'is-pending': unpaid(scope.row) > 0 }">{{ formatMoney(unpaid(scope.row)) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="118" align="center">
          <template #default="scope">
            <span class="status-pill" :class="statusClass(scope.row.status)">{{ statusText(scope.row.status) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="190" align="center" fixed="right">
          <template #default="scope">
            <div class="action-links">
            <el-button link type="primary" @click="openItems(scope.row)">明细</el-button>
            <el-button link type="primary" @click="openLedger(scope.row)">收付款</el-button>
            <el-button link type="primary" @click="downloadSnapshot(scope.row)">重导</el-button>
            <el-button link type="danger" @click="handleVoid(scope.row)">作废</el-button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <span class="muted">还没有结算单，去「成衣厂账单」导出一次就会自动生成</span>
        </template>
      </el-table>

      <div class="pager-row front-pager">
        <el-pagination
          background
          :current-page="data.currentPage"
          :page-size="data.pageSize"
          :page-sizes="[10, 20, 50]"
          :total="data.total"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="handlePageChange"
          @size-change="handleSizeChange" />
      </div>
    </div>

    <!-- 明细 -->
    <el-dialog v-model="data.itemsVisible" title="结算单明细" width="820px" class="app-dialog app-dialog--scroll">
      <div v-if="data.currentSettlement" class="items-summary">
        <span>{{ data.currentSettlement.factoryName }}</span>
        <span>{{ rangeText(data.currentSettlement) }}</span>
        <span>{{ formatNumber(data.currentSettlement.billCount) }} 笔 · {{ formatNumber(data.currentSettlement.totalQuantity) }} 件</span>
        <span class="money">{{ formatMoney(data.currentSettlement.totalAmount) }}</span>
      </div>
      <el-table :data="data.items" max-height="420" border size="small" class="items-desktop-table">
        <el-table-column label="日期" width="116" align="center">
          <template #default="scope">
            <span class="item-date">{{ scope.row.itemDate || '–' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="床号" prop="number" width="120" align="center" />
        <el-table-column label="款式编号" prop="styleNumber" width="130" align="center" />
        <el-table-column label="工作类型" prop="category" width="110" align="center" />
        <el-table-column label="数量" width="100" align="center">
          <template #default="scope">
            <span class="num">{{ formatNumber(scope.row.quantity) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="单价" width="110" align="center">
          <template #default="scope">
            <span class="num">{{ priceText(scope.row.price) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="金额" align="center">
          <template #default="scope">
            <span class="money">{{ formatMoney(scope.row.amount) }}</span>
          </template>
        </el-table-column>
        <template #empty>
          <span class="muted">这张结算单没有明细</span>
        </template>
      </el-table>
      <div v-if="data.items.length" class="items-mobile-list">
        <article
          v-for="(item, index) in data.items"
          :key="item.id || index"
          class="item-mobile-card"
          :class="{ 'is-mold': Number(item.feeType) === 1 }">
          <div class="item-mobile-head">
            <strong>{{ Number(item.feeType) === 1 ? (item.number || '模具费') : `床号 ${item.number || '–'}` }}</strong>
            <span class="money">{{ formatMoney(item.amount) }}</span>
          </div>
          <div class="item-mobile-meta">
            <span class="item-mobile-date">{{ item.itemDate || '–' }}</span>
            <span v-if="item.category">{{ item.category }}</span>
            <span v-if="item.styleNumber">款 {{ item.styleNumber }}</span>
          </div>
          <div v-if="Number(item.feeType) !== 1" class="item-mobile-calc">
            <span>数量 <b>{{ formatNumber(item.quantity) }}</b> 件</span>
            <span>单价 <b>{{ priceText(item.price) }}</b></span>
          </div>
        </article>
      </div>
      <span v-else class="muted items-mobile-empty">这张结算单没有明细</span>
    </el-dialog>

    <!-- 收付款：只追加流水，已付余额由后端从流水计算 -->
    <el-dialog
      v-model="data.ledgerVisible"
      title="收付款"
      width="820px"
      class="app-dialog app-dialog--scroll">
      <div class="ledger-summary">
        <div class="ledger-party">
          <span>成衣厂 / 账单区间</span>
          <strong>{{ data.ledger.factoryName || '–' }}</strong>
          <small>{{ rangeText(data.ledger) }}</small>
        </div>
        <div>
          <span>账单金额</span>
          <strong>{{ formatMoney(data.ledger.totalAmount) }}</strong>
        </div>
        <div>
          <span>累计已付</span>
          <strong class="is-paid">{{ formatMoney(data.ledger.paidAmount) }}</strong>
        </div>
        <div>
          <span>未付余额</span>
          <strong :class="{ 'is-due': ledgerRemaining() > 0 }">{{ formatMoney(ledgerRemaining()) }}</strong>
        </div>
      </div>

      <div class="ledger-section-title">
        <div>
          <strong>付款流水</strong>
          <span>只能追加，原记录不会被改写或删除</span>
        </div>
        <span class="status-pill" :class="statusClass(data.ledger.status)">{{ statusText(data.ledger.status) }}</span>
      </div>
      <div v-loading="data.ledgerLoading" class="ledger-table-wrap">
        <el-table class="ledger-desktop-table" :data="data.payments" max-height="250" border size="small" empty-text="还没有付款记录，登记第一笔后会显示在这里">
          <el-table-column label="付款日期" width="108" align="center">
            <template #default="scope">
              <span class="date-cell">{{ scope.row.paidDate || '–' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="类型" width="82" align="center">
            <template #default="scope">
              <span class="ledger-type" :class="{ 'is-reversal': isReversal(scope.row) }">{{ isReversal(scope.row) ? '反结算' : '付款' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="金额" width="116" align="right">
            <template #default="scope">
              <span class="ledger-amount" :class="{ 'is-reversal': isReversal(scope.row) }">{{ paymentAmountText(scope.row) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="备注 / 反结算原因" min-width="174" show-overflow-tooltip>
            <template #default="scope">
              <span :class="{ 'muted': !scope.row.remark }">{{ scope.row.remark || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="登记人" width="120" align="center" show-overflow-tooltip>
            <template #default="scope">
              <span>{{ scope.row.operatorName || '–' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="86" align="center">
            <template #default="scope">
              <span v-if="isReversal(scope.row)" class="muted">—</span>
              <span v-else-if="isOriginalReversed(scope.row)" class="muted">已反结算</span>
              <el-button v-else link type="danger" :disabled="data.saving" @click="handleReverse(scope.row)">反结算</el-button>
            </template>
          </el-table-column>
        </el-table>
        <!-- 手机端逐条卡片：金额与原因不挤进横向滚动的小表格 -->
        <div class="ledger-mobile-list">
          <div v-if="!data.payments.length" class="ledger-mobile-empty">还没有付款记录，登记第一笔后会显示在这里</div>
          <article
            v-for="payment in data.payments"
            :key="payment.id"
            class="ledger-mobile-row"
            :class="{ 'is-reversal': isReversal(payment) }">
            <div class="ledger-mobile-head">
              <div class="ledger-mobile-meta">
                <span class="ledger-type" :class="{ 'is-reversal': isReversal(payment) }">{{ isReversal(payment) ? '反结算' : '付款' }}</span>
                <span class="ledger-mobile-date">{{ payment.paidDate || '–' }}</span>
              </div>
              <strong class="ledger-amount" :class="{ 'is-reversal': isReversal(payment) }">{{ paymentAmountText(payment) }}</strong>
            </div>
            <div class="ledger-mobile-remark" :class="{ 'muted': !payment.remark }">{{ payment.remark || '未填写备注' }}</div>
            <div class="ledger-mobile-foot">
              <span class="muted">登记人：{{ payment.operatorName || '–' }}</span>
              <span v-if="isReversal(payment)" class="muted">原付款不可再次撤销</span>
              <span v-else-if="isOriginalReversed(payment)" class="muted">已反结算</span>
              <el-button v-else link type="danger" :disabled="data.saving" @click="handleReverse(payment)">反结算</el-button>
            </div>
          </article>
        </div>
      </div>

      <div v-if="ledgerRemaining() > 0" class="payment-entry">
        <div class="ledger-section-title is-compact">
          <div>
            <strong>登记本次付款</strong>
            <span>只填写这一次实际支付的金额，不会覆盖上面任何记录</span>
          </div>
        </div>
        <el-form label-position="top" @submit.prevent>
          <div class="payment-fields">
            <el-form-item label="本次付款金额">
              <div class="paid-row">
                <el-input v-model="data.paymentForm.amount" inputmode="decimal" placeholder="输入本次实际付款金额" :disabled="data.saving">
                  <template #prefix>¥</template>
                </el-input>
                <el-button class="full-btn" :disabled="data.saving" @click="fillRemaining">填入未付余额</el-button>
              </div>
            </el-form-item>
            <el-form-item label="付款日期">
              <el-date-picker
                v-model="data.paymentForm.paidDate"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择付款日期"
                :disabled="data.saving"
                style="width: 100%" />
            </el-form-item>
          </div>
          <el-form-item label="付款备注（选填）">
            <el-input v-model="data.paymentForm.remark" maxlength="255" clearable placeholder="例如：微信转账、尾款；方便以后对账" :disabled="data.saving" />
          </el-form-item>
          <div class="settle-hint muted">
            本次登记后还欠 {{ formatMoney(remainingAfterPayment()) }}；累计已付等于账单金额时自动标为已结清，超过未付余额会被拒绝。
          </div>
        </el-form>
      </div>
      <div v-else class="ledger-settled-tip">
        <strong>本单已结清，无需再登记付款。</strong>
        <span>如果金额或日期有误，请先对原付款办理整笔反结算并填写原因，再重新登记正确的款项。</span>
      </div>
      <template #footer>
        <div class="dialog-footer">
          <span class="muted">Esc 关闭</span>
          <div>
            <el-button @click="data.ledgerVisible = false">关闭</el-button>
            <el-button v-if="ledgerRemaining() > 0" type="primary" :loading="data.saving" :disabled="data.ledgerLoading" @click="submitPayment">登记付款</el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import AdminPageHeader from '../AdminPageHeader.vue'
import { useFilterAutoQuery } from '../../../base/autoQuery.js'
import { confirmDelete, formatMoney, formatNumber, formatDate } from '../adminShared.js'
import {
  addSettlementPayment,
  exportSettlementExcel,
  querySettlementPayments,
  querySettlementItems,
  querySettlementList,
  reverseSettlementPayment,
  voidSettlement
} from '../../../network/admin/settlement.js'
import { queryAdminFactoryList } from '../../../network/admin/factory.js'

const router = useRouter()

const data = reactive({
  loading: false,
  saving: false,
  factoryId: '',
  status: '',
  startDate: '',
  endDate: '',
  currentPage: 1,
  pageSize: 10,
  total: 0,
  tableData: [],
  factoryOptions: [],
  itemsVisible: false,
  items: [],
  currentSettlement: null,
  ledgerVisible: false,
  ledgerLoading: false,
  ledger: {
    id: null,
    factoryName: '',
    startDate: '',
    endDate: '',
    totalAmount: 0,
    paidAmount: '',
    status: 0,
    version: 0
  },
  payments: [],
  paymentForm: {
    amount: '',
    paidDate: '',
    remark: ''
  }
})

function unpaid(row) {
  const total = Number(row.totalAmount) || 0
  const paid = Number(row.paidAmount) || 0
  return Math.max(Math.round((total - paid) * 100) / 100, 0)
}

function shortDate(value) {
  if (!value) return ''
  const text = String(value)
  const year = String(new Date().getFullYear())
  return text.startsWith(year + '-') ? text.slice(5) : text
}

function rangeText(row) {
  if (!row) return '–'
  if (!row.startDate && !row.endDate) return '全部'
  const start = shortDate(row.startDate) || '起'
  const end = shortDate(row.endDate) || '至'
  return `${start} → ${end}`
}

function statusText(status) {
  if (Number(status) === 2) return '已结清'
  if (Number(status) === 1) return '部分结清'
  return '未结清'
}

function statusClass(status) {
  if (Number(status) === 2) return 'is-active'
  if (Number(status) === 1) return 'is-warning'
  return 'is-removed'
}

function priceText(price) {
  if (price == null) return '–'
  const number = Number(price)
  return number < 1 ? `¥${number.toFixed(3)}` : formatMoney(number)
}

function todayText() {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}

function ledgerRemaining() {
  return unpaid(data.ledger)
}

function remainingAfterPayment() {
  const raw = String(data.paymentForm.amount ?? '').trim()
  const amount = Number(raw)
  if (raw === '' || !Number.isFinite(amount) || amount <= 0) return ledgerRemaining()
  return Math.max(Math.round((ledgerRemaining() - amount) * 100) / 100, 0)
}

function isReversal(row) {
  return Number(row.entryType) === 2
}

function isOriginalReversed(row) {
  if (isReversal(row)) return false
  return data.payments.some(entry => isReversal(entry) && String(entry.reversedPaymentId) === String(row.id))
}

function paymentAmountText(row) {
  const value = Math.abs(Number(row.amount) || 0)
  return `${isReversal(row) ? '−' : '+'}${formatMoney(value)}`
}

function responseMessage(error, fallback) {
  return error?.response?.data?.message || fallback
}

async function loadFactoryOptions() {
  try {
    const { data: res } = await queryAdminFactoryList('', 1, 500, 0)
    if (res.status === 200) {
      data.factoryOptions = res.data.records || []
    }
  } catch (e) {
    data.factoryOptions = []
  }
}

async function fetchList() {
  data.loading = true
  try {
    const { data: res } = await querySettlementList({
      factoryId: data.factoryId,
      status: data.status,
      startDate: data.startDate,
      endDate: data.endDate,
      currentPage: data.currentPage,
      pageSize: data.pageSize
    })
    if (res.status === 200) {
      data.tableData = res.data.records || []
      data.total = res.data.total || 0
    } else {
      ElMessage.error(res.message || '查询结算单失败')
    }
  } catch (e) {
    ElMessage.error('查询结算单失败')
  } finally {
    data.loading = false
  }
}

function handleSearch() {
  data.currentPage = 1
  fetchList()
}

function handleReset() {
  data.factoryId = ''
  data.status = ''
  data.startDate = ''
  data.endDate = ''
  data.currentPage = 1
  fetchList()
}

function handlePageChange(page) {
  data.currentPage = page
  fetchList()
}

function handleSizeChange(size) {
  data.pageSize = size
  data.currentPage = 1
  fetchList()
}

function goExport() {
  router.push('/admin/factoryBillList')
}

async function openItems(row) {
  data.currentSettlement = row
  data.items = []
  data.itemsVisible = true
  try {
    const { data: res } = await querySettlementItems(row.id)
    if (res.status === 200) {
      data.items = res.data || []
    } else {
      ElMessage.error(res.message || '查询明细失败')
    }
  } catch (e) {
    ElMessage.error('查询明细失败')
  }
}

function applyLedgerUpdate(updated) {
  if (!updated || !data.ledger.id) return
  Object.assign(data.ledger, {
    factoryName: updated.factoryName || data.ledger.factoryName,
    startDate: updated.startDate || '',
    endDate: updated.endDate || '',
    totalAmount: Number(updated.totalAmount) || 0,
    paidAmount: Number(updated.paidAmount) || 0,
    status: Number(updated.status) || 0,
    version: Number(updated.version) || 0
  })
}

async function loadLedgerPayments(id, silent = false) {
  data.ledgerLoading = true
  try {
    const { data: res } = await querySettlementPayments(id)
    if (data.ledger.id !== id) return
    if (res.status === 200) {
      data.payments = res.data || []
    } else if (!silent) {
      ElMessage.error(res.message || '查询付款流水失败')
    }
  } catch (e) {
    if (!silent) ElMessage.error(responseMessage(e, '查询付款流水失败'))
  } finally {
    if (data.ledger.id === id) data.ledgerLoading = false
  }
}

async function refreshLedgerFromServer(id) {
  await fetchList()
  const fresh = data.tableData.find(row => Number(row.id) === Number(id))
  if (!fresh) {
    // 当前筛选条件下已经看不到这张单（例如状态变化），不要继续拿旧版本号重试。
    data.ledgerVisible = false
    return
  }
  applyLedgerUpdate(fresh)
  await loadLedgerPayments(id, true)
}

function openLedger(row) {
  Object.assign(data.ledger, {
    id: row.id,
    factoryName: row.factoryName || '',
    startDate: row.startDate || '',
    endDate: row.endDate || '',
    totalAmount: Number(row.totalAmount) || 0,
    paidAmount: Number(row.paidAmount) || 0,
    status: Number(row.status) || 0,
    version: Number(row.version) || 0
  })
  data.payments = []
  data.paymentForm = { amount: '', paidDate: todayText(), remark: '' }
  data.ledgerVisible = true
  loadLedgerPayments(row.id)
}

function fillRemaining() {
  const remaining = ledgerRemaining()
  if (remaining <= 0) return
  data.paymentForm.amount = remaining.toFixed(2)
}

async function submitPayment() {
  const raw = String(data.paymentForm.amount ?? '').trim()
  const amount = Number(raw)
  if (!/^\d+(\.\d{1,2})?$/.test(raw) || !Number.isFinite(amount) || amount <= 0) {
    ElMessage.warning('请输入大于 0 且最多两位小数的付款金额')
    return
  }
  const remainingCents = Math.round(ledgerRemaining() * 100)
  if (Math.round(amount * 100) > remainingCents) {
    ElMessage.warning(`本次付款不能超过未付余额 ${formatMoney(ledgerRemaining())}`)
    return
  }
  if (!data.paymentForm.paidDate) {
    ElMessage.warning('请选择付款日期')
    return
  }
  const id = data.ledger.id
  data.saving = true
  try {
    const { data: res } = await addSettlementPayment(id, {
      amount,
      paidDate: data.paymentForm.paidDate,
      remark: String(data.paymentForm.remark || '').trim(),
      expectedVersion: data.ledger.version
    })
    if (res.status === 200) {
      ElMessage.success(res.message || '付款登记成功')
      data.paymentForm.amount = ''
      data.paymentForm.remark = ''
      applyLedgerUpdate(res.data)
      await loadLedgerPayments(id, true)
      fetchList()
    } else {
      ElMessage.error(res.message || '登记付款失败')
      if (String(res.message || '').includes('刷新')) {
        await refreshLedgerFromServer(id)
      }
    }
  } catch (e) {
    ElMessage.error(responseMessage(e, '登记付款失败'))
  } finally {
    data.saving = false
  }
}

async function handleReverse(payment) {
  let reason = ''
  try {
    const result = await ElMessageBox.prompt(
      `将整笔反结算 ${payment.paidDate || '该日'} 登记的付款 ${formatMoney(payment.amount)}。原付款记录会保留，同时追加一笔等额负数记录，本单已付金额随之减少。`,
      '反结算确认',
      {
        confirmButtonText: '确认反结算',
        cancelButtonText: '取消',
        inputType: 'textarea',
        inputPlaceholder: '请填写反结算原因（必填），例如：金额登记错误、重复登记',
        inputValidator: value => {
          const text = String(value || '').trim()
          if (!text) return '请填写反结算原因'
          if (text.length > 255) return '反结算原因不能超过 255 个字'
          return true
        },
        customClass: 'reverse-confirm-box'
      }
    )
    reason = String(result.value || '').trim()
  } catch (e) {
    return
  }
  const id = data.ledger.id
  data.saving = true
  try {
    const { data: res } = await reverseSettlementPayment(id, payment.id, {
      reason,
      expectedVersion: data.ledger.version
    })
    if (res.status === 200) {
      ElMessage.success(res.message || '已反结算该笔付款')
      applyLedgerUpdate(res.data)
      await loadLedgerPayments(id, true)
      fetchList()
    } else {
      ElMessage.error(res.message || '反结算失败')
      if (String(res.message || '').includes('刷新')) {
        await refreshLedgerFromServer(id)
      }
    }
  } catch (e) {
    ElMessage.error(responseMessage(e, '反结算失败'))
  } finally {
    data.saving = false
  }
}

async function downloadSnapshot(row) {
  try {
    const res = await exportSettlementExcel(row.id)
    const blob = res.data
    const disposition = res.headers?.['content-disposition'] || ''
    let fileName = `${row.factoryName || '成衣厂'}成衣厂账单-${row.id}.xlsx`
    const utf8Match = /filename\*=UTF-8''([^;\n]*)/i.exec(disposition)
    if (utf8Match) {
      fileName = decodeURIComponent(utf8Match[1])
    }
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = fileName
    link.click()
    URL.revokeObjectURL(link.href)
  } catch (e) {
    ElMessage.error('重新导出失败')
  }
}

async function handleVoid(row) {
  const ok = await confirmDelete(`确定作废「${row.factoryName || '该成衣厂'} ${rangeText(row)}」这张结算单吗？`)
  if (!ok) return
  try {
    const { data: res } = await voidSettlement(row.id)
    if (res.status === 200) {
      ElMessage.success('已作废')
      fetchList()
    } else {
      ElMessage.error(res.message || '作废失败')
    }
  } catch (e) {
    ElMessage.error('作废失败')
  }
}


onMounted(() => {
  loadFactoryOptions()
  fetchList()
})
// 筛选条件一变就查一次，页面上不再放「查询」按钮
useFilterAutoQuery(() => [data.factoryId, data.status, data.startDate, data.endDate], handleSearch)

</script>

<style scoped>
.ledger-summary {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) repeat(3, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 18px;
  padding: 15px 18px;
  border: 1px solid #dfe9f8;
  border-radius: 14px;
  background: linear-gradient(135deg, #f5f8ff 0%, #f8fbff 55%, #fffaf0 100%);
}

.ledger-summary > div {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}

.ledger-summary span,
.ledger-summary small {
  color: var(--admin-text-secondary);
  font-size: 12px;
}

.ledger-summary strong {
  color: #14213d;
  font-size: 20px;
  font-weight: 700;
  line-height: 1.25;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.ledger-summary .ledger-party strong {
  overflow: hidden;
  font-size: 15px;
  line-height: 25px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ledger-summary .is-paid {
  color: #15803d;
}

.ledger-summary .is-due {
  color: #c26d0a;
}

.ledger-section-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.ledger-section-title > div {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 10px;
}

.ledger-section-title strong {
  color: var(--admin-text-primary);
  font-size: 14px;
}

.ledger-section-title span:not(.status-pill) {
  color: var(--admin-text-secondary);
  font-size: 12px;
}

.ledger-section-title.is-compact {
  margin-bottom: 12px;
}

.ledger-table-wrap {
  min-height: 86px;
  border-radius: 10px;
}

.ledger-mobile-list {
  display: none;
}

.ledger-mobile-empty {
  padding: 20px 12px;
  border: 1px solid #e6edf7;
  border-radius: 10px;
  color: #8b96a8;
  font-size: 13px;
  text-align: center;
}

.ledger-type {
  display: inline-block;
  padding: 1px 7px;
  border-radius: 6px;
  background: #eaf8ef;
  color: #15803d;
  font-size: 12px;
  line-height: 20px;
}

.ledger-type.is-reversal {
  background: #fff1f0;
  color: #cf1322;
}

.ledger-amount {
  color: #15803d;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.ledger-amount.is-reversal {
  color: #cf1322;
}

.payment-entry {
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px solid #edf1f7;
}

.payment-entry :deep(.el-form-item) {
  margin-bottom: 14px;
}

.payment-entry :deep(.el-form-item__label) {
  margin-bottom: 6px;
  font-weight: 600;
}

.payment-fields {
  display: grid;
  grid-template-columns: minmax(0, 1.25fr) minmax(0, 1fr);
  gap: 14px;
}

.ledger-settled-tip {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 16px;
  padding: 12px 14px;
  border: 1px solid #ccebd6;
  border-radius: 10px;
  background: #f0faf3;
  color: #276c42;
  font-size: 13px;
  line-height: 1.65;
}

.ledger-settled-tip strong {
  color: #19673a;
  font-size: 13.5px;
}

@media (max-width: 640px) {
  .ledger-desktop-table {
    display: none;
  }

  .ledger-mobile-list {
    display: flex;
    flex-direction: column;
    gap: 8px;
  }

  .ledger-mobile-row {
    padding: 10px 12px;
    border: 1px solid #e4ebf5;
    border-radius: 10px;
    background: #fbfcff;
  }

  .ledger-mobile-row.is-reversal {
    border-color: #f6d8d3;
    background: #fff9f8;
  }

  .ledger-mobile-head,
  .ledger-mobile-meta,
  .ledger-mobile-foot {
    display: flex;
    align-items: center;
  }

  .ledger-mobile-head,
  .ledger-mobile-foot {
    justify-content: space-between;
    gap: 10px;
  }

  .ledger-mobile-meta {
    gap: 8px;
  }

  .ledger-mobile-date {
    color: var(--admin-text-secondary);
    font-size: 13px;
    font-variant-numeric: tabular-nums;
  }

  .ledger-mobile-row .ledger-amount {
    font-size: 16px;
    font-weight: 700;
  }

  .ledger-mobile-remark {
    margin: 7px 0 4px;
    color: var(--admin-text-primary);
    font-size: 13.5px;
    line-height: 1.55;
    overflow-wrap: anywhere;
  }

  .ledger-mobile-foot {
    min-height: 30px;
    font-size: 12.5px;
  }

  .ledger-mobile-foot :deep(.el-button) {
    min-height: 32px;
    padding: 0 6px;
  }

  .ledger-summary {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 14px 12px;
    padding: 14px;
  }

  .ledger-summary .ledger-party {
    grid-column: 1 / -1;
  }

  .ledger-summary strong {
    font-size: 18px;
  }

  .payment-fields {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }
}

.paid-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.paid-row .el-input {
  flex: 1 1 auto;
  min-width: 0;
}

.full-btn {
  flex: 0 0 auto;
  min-height: 32px;
  padding: 0 14px;
}
.items-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  align-items: center;
  margin-bottom: 12px;
  padding: 10px 14px;
  border-radius: 10px;
  background: #f7f9fd;
  font-size: 13px;
  color: var(--admin-text-secondary);
}

.item-date {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.items-mobile-list {
  display: none;
  flex-direction: column;
  gap: 8px;
}

.items-mobile-empty {
  display: none;
}

.item-mobile-card {
  padding: 10px 12px;
  border: 1px solid #e4ebf5;
  border-radius: 10px;
  background: #fbfcff;
}

.item-mobile-card.is-mold {
  border-color: #f3e6c9;
  background: #fffcf6;
}

.item-mobile-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  color: var(--admin-text-primary);
  font-size: 14px;
}

.item-mobile-head strong {
  min-width: 0;
  overflow-wrap: anywhere;
}

.item-mobile-head .money {
  flex: 0 0 auto;
  font-size: 15px;
  font-variant-numeric: tabular-nums;
}

.item-mobile-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 10px;
  margin-top: 7px;
  color: var(--admin-text-secondary);
  font-size: 12.5px;
  line-height: 1.55;
}

.item-mobile-date {
  color: var(--admin-text-primary);
  font-variant-numeric: tabular-nums;
}

.item-mobile-calc {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 16px;
  margin-top: 6px;
  color: var(--admin-text-secondary);
  font-size: 12.5px;
}

.item-mobile-calc b {
  color: var(--admin-text-primary);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

@media (max-width: 640px) {
  .items-desktop-table {
    display: none;
  }

  .items-mobile-list {
    display: flex;
  }

  .items-mobile-empty {
    display: block;
    padding: 20px 0;
    text-align: center;
  }
}

.settle-amount {
  font-size: 18px;
  font-weight: 600;
}

.settle-hint {
  font-size: 12.5px;
}

.action-links {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
}

.action-links :deep(.el-button) {
  margin-left: 0;
  padding: 2px 2px;
  font-size: 12.5px;
}

.count-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
  font-size: 12.5px;
}

.date-cell,
.items-summary {
  white-space: nowrap;
}

.dialog-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
</style>
