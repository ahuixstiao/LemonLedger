<template>
  <FrontShell>
    <div class="admin-page">
      <div class="admin-page-head">
        <div>
          <h2 class="admin-page-head__title">认领工单</h2>
          <p class="admin-page-head__desc">
            按成衣厂、床号、款式和日期筛选待认领工序；认领后可随时回到工单总览里{{ isAdmin ? '修改' : '查看' }}。
          </p>
        </div>
        <div class="admin-page-head__aside">
          <span class="admin-count-chip"><strong>{{ data.total }}</strong> 条工单</span>
          <el-button v-if="isAdmin" type="primary" title="Alt + A" @click="openCreateWorkOrderDialog">添加工单</el-button>
        </div>
      </div>

      <div class="filter-card">
        <CommonFilterBar
          v-model="workOrderFilters"
          :fields="workOrderFilterFields"
          :initial-value="workOrderFilterInitialValue"
          @query="fetchWorkOrderList"
          @reset="onWorkOrderFilterReset"
        />
      </div>

      <div class="table-card">
        <WorkOrderTable
          :table-data="data.tableData"
          :total="data.total"
          :current-page="data.currentPage"
          :page-size="data.pageSize"
          :mobile="data.isNarrow"
          :can-manage="isAdmin"
          :empty-text="tableEmptyText"
          :summary="data.summary"
          @update:currentPage="val => (data.currentPage = val)"
          @update:pageSize="val => (data.pageSize = val)"
          @query="fetchWorkOrderList"
          @sort-change="handleWorkOrderSortChange"
          @claim="openClaimDialog"
          @edit="openEditWorkOrderDialog"
          @delete="removeWorkOrder"
        />
      </div>
    <!--  添加/编辑工单弹窗  -->
    <el-dialog
      v-if="isAdmin"
      v-model="data.editWorkOrderDialogVisible"
      :title="data.workOrderDialogMode === 0 ? '添加工单' : '编辑工单'"
      :width="data.isMobile ? '94%' : '520px'"
      class="app-dialog app-dialog--scroll"
    >
      <el-form
        ref="workOrderFormRef"
        :model="workOrderFormModel"
        :rules="workOrderFormRules"
        label-position="top"
      >
        <el-form-item label="成衣厂" prop="factoryId">
          <el-select
            filterable
            v-model="workOrderFormModel.factoryId"
            placeholder="选择成衣厂"
            :disabled="billingIdentityLocked"
            @change="onWorkOrderFactoryChange"
          >
            <el-option v-for="item in data.factoryList" :key="item.id" :label="item.factoryName" :value="item.id" />
          </el-select>
        </el-form-item>

        <el-form-item label="款式编号与构建账单" prop="pieceRateId" :required="!isLegacyWorkOrder">
          <el-select
            filterable
            v-model="workOrderFormModel.pieceRateId"
            :clearable="isLegacyWorkOrder"
            :loading="data.pieceRateLoading"
            :disabled="billingIdentityLocked || !workOrderFormModel.factoryId || data.pieceRateLoading || !data.pieceRateOptions.length"
            :placeholder="isLegacyWorkOrder ? '可选：选择款式编号后保存即可补账' : '请选择款式编号'"
            @change="onPieceRateChange"
          >
            <el-option
              v-for="item in data.pieceRateOptions"
              :key="item.id"
              :label="`${item.styleNumber} · ${item.category} · ${formatMoney(item.price)}`"
              :value="item.id"
            />
          </el-select>
          <div v-if="data.pieceRateLoadError" class="rate-hint is-error">
            <span>{{ data.pieceRateLoadError }}</span>
            <el-button link type="primary" @click="retryPieceRateOptions">重试</el-button>
          </div>
          <div v-else-if="data.pieceRateLoadedFactoryId === workOrderFormModel.factoryId && data.pieceRateLoadedFactoryId !== '' && !data.pieceRateLoading && !data.pieceRateOptions.length" class="rate-hint is-warning">
            该成衣厂还没有可选的款式编号与构建账单，请先到后台「成衣厂计件单价」配置。
          </div>
          <div v-else-if="data.pieceRateMissing" class="rate-hint is-error">
            原工单选择的款式编号与构建账单已不可用，请重新选择。
          </div>
        </el-form-item>

        <el-alert
          v-if="isLinkedWorkOrder"
          class="legacy-workorder-tip shared-bill-tip"
          type="info"
          :closable="false"
          show-icon
          :title="linkedWorkOrderTip"
        />
        <el-alert
          v-else-if="isManualBillWorkOrder"
          class="legacy-workorder-tip shared-bill-tip manual-bill-tip"
          type="info"
          :closable="false"
          show-icon
          :title="manualBillWorkOrderTip"
        />
        <el-alert
          v-else-if="hasSharedFollowers"
          class="legacy-workorder-tip shared-bill-tip"
          type="info"
          :closable="false"
          show-icon
          :title="sharedPrimaryTip"
        />
        <el-alert
          v-if="isLegacyWorkOrder && !selectedPieceRate"
          class="legacy-workorder-tip"
          type="info"
          :closable="false"
          show-icon
          title="这是尚未补账的历史工单。不选款式编号与构建账单时，仍可修改原有信息，本次保存不会补账；选择后可为这一张工单补生成工厂账单。"
        />
        <el-alert
          v-else-if="isLegacyWorkOrder && selectedPieceRate"
          class="legacy-workorder-tip"
          type="warning"
          :closable="false"
          show-icon
          title="本次保存将为这张历史工单补生成一张工厂账单。补账金额按所选计件项的当前单价 × 基础数量计算，请确认后再保存。"
        />

        <div v-if="!isLegacyWorkOrder || selectedPieceRate" class="rate-preview" :class="{ 'is-pending': !selectedPieceRate }">
          <div class="rate-preview__meta">
            <div>
              <span>款式编号</span>
              <strong>{{ selectedPieceRate ? selectedPieceRate.styleNumber : '选择后自动带出' }}</strong>
            </div>
            <div>
              <span>工作类型</span>
              <strong>{{ selectedPieceRate ? selectedPieceRate.category : '—' }}</strong>
            </div>
          </div>
          <div class="rate-preview__metrics">
            <div>
              <span>{{ isManualBillWorkOrder ? '当前计件单价' : '计件单价' }}</span>
              <strong>{{ selectedPieceRate ? `${formatMoney(selectedPieceRate.price)} / 件` : '—' }}</strong>
            </div>
            <div>
              <span>账单金额</span>
              <strong :class="{ 'is-reference-text': isManualBillWorkOrder }">{{ billAmountText }}</strong>
            </div>
          </div>
          <div class="rate-preview__counts">
            <div>
              <span>工单可认领</span>
              <strong>
                {{ claimQuantityText }}
                <em v-if="baseQuantity !== null && selectedPieceRate && doubleQuantity" class="count-badge is-boost">仅工单 ×2</em>
              </strong>
            </div>
            <div>
              <span>账单数量</span>
              <strong>
                {{ billQuantityText }}
                <em v-if="baseQuantity !== null && selectedPieceRate && doubleQuantity && !isLinkedWorkOrder && !isManualBillWorkOrder" class="count-badge">不翻倍</em>
              </strong>
            </div>
          </div>
          <p class="rate-preview__tip">
            {{ previewTip }}
          </p>
        </div>

        <el-form-item label="床号" prop="number">
          <el-input v-model="workOrderFormModel.number" placeholder="输入床号" :disabled="billingIdentityLocked" />
        </el-form-item>

        <el-form-item v-if="isLegacyWorkOrder && !selectedPieceRate" label="款式编号" prop="styleNumber">
          <el-input v-model="workOrderFormModel.styleNumber" placeholder="输入款式编号" />
        </el-form-item>

        <el-form-item label="工作类型" prop="categoryId">
          <el-select v-model="workOrderFormModel.categoryId" placeholder="选择工作类型">
            <el-option v-for="item in data.categoryList" :key="item.id" :label="item.category" :value="item.id" />
          </el-select>
        </el-form-item>

        <el-form-item label="基础数量" prop="quantity">
          <div class="qty-row">
            <el-input v-model="workOrderFormModel.quantity" placeholder="输入基础数量" />
            <el-checkbox v-model="doubleQuantity" class="qty-double" title="仅工单可认领数量 ×2，账单数量不翻倍">
              工单数量 ×2
            </el-checkbox>
          </div>
        </el-form-item>

        <el-form-item label="工单日期" prop="createdDate">
          <el-date-picker
            :editable="false"
            v-model="workOrderFormModel.createdDate"
            type="date"
            format="YYYY/MM/DD"
            value-format="YYYY-MM-DD"
            placeholder="工单日期"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <span class="dialog-hotkey-hint">Ctrl + Enter 提交 · Esc 关闭</span>
          <el-button @click="closeWorkOrderDialog">取消</el-button>
          <el-button type="primary" @click="validateWorkOrderForm(workOrderFormRef)">
            {{ data.workOrderDialogMode === 0 ? '添加' : '更新' }}
          </el-button>
        </div>
      </template>
    </el-dialog>
    <!-- 相同工单已有自动账单：让用户明确选择共用还是独立计费 -->
    <el-dialog
      v-if="isAdmin"
      v-model="data.billingChoiceVisible"
      title="选择账单归属"
      :width="data.isMobile ? '94%' : '600px'"
      class="app-dialog app-dialog--scroll billing-choice-dialog"
      :close-on-click-modal="false"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        :title="billingChoiceTitle"
        description="请确认这些工单是同一笔生产任务，还是两笔需要分别收费的业务。"
      />
      <div v-if="data.billingCandidates.length" class="billing-choice-list">
        <div class="billing-choice-label">可共用的已有自动账单（只按主工单一张计费）</div>
        <el-radio-group v-model="data.selectedBillingChoiceKey" class="billing-candidates">
          <el-radio v-for="item in data.billingCandidates" :key="`AUTO:${item.workOrderId}`" :value="`AUTO:${item.workOrderId}`" border class="billing-candidate">
            <span class="billing-candidate__title">主工单 #{{ item.workOrderId }} · 自动账单 #{{ item.billId }}</span>
            <span class="billing-candidate__meta">
              工单日期 {{ formatDate(item.workOrderDate) }} · {{ formatNumber(item.billQuantity) }} 件 · {{ formatMoney(item.billAmount) }} · {{ settlementText(item.settlementStatus) }}
            </span>
          </el-radio>
        </el-radio-group>
      </div>
      <div v-if="data.billingManualCandidates.length" class="billing-choice-list">
        <div class="billing-choice-label">可沿用的已登记手工账单（原账单数量、金额和收付款记录保持不变）</div>
        <el-radio-group v-model="data.selectedBillingChoiceKey" class="billing-candidates">
          <el-radio v-for="item in data.billingManualCandidates" :key="`MANUAL:${item.billId}`" :value="`MANUAL:${item.billId}`" border class="billing-candidate">
            <span class="billing-candidate__title">手工账单 #{{ item.billId }} · {{ formatDate(item.billDate) }}</span>
            <span class="billing-candidate__meta">
              {{ formatNumber(item.quantity) }} 件 · {{ formatMoney(item.unitPrice) }} / 件 · 金额 {{ formatMoney(item.billAmount) }} · {{ settlementText(item.settlementStatus) }}
              <template v-if="Number(item.linkedWorkOrderCount) > 0"> · 已有 {{ formatNumber(item.linkedWorkOrderCount) }} 张工单沿用</template>
            </span>
          </el-radio>
        </el-radio-group>
      </div>
      <div class="billing-choice-notes">
        <p v-if="data.billingCandidates.length">
          <strong>{{ data.billingManualCandidates.length ? '共用自动账单：' : '共用自动账单（推荐）：' }}</strong>本工单只记录生产、认领和款式，不新建账单，也不增加主账单的数量或金额；仍只按所选主工单的一张基础数量计费。
        </p>
        <p v-if="data.billingManualCandidates.length">
          <strong>{{ data.billingCandidates.length ? '沿用手工账单：' : '沿用手工账单（推荐）：' }}</strong>本工单只记录生产、认领和款式，不新增、不重算、不改写原手工账单；原账单的数量、成交单价、金额和收付款记录全部保持原样，本工单不重复计费。之后再修改或删除工单，也只会解除本工单的关联。
        </p>
        <p v-if="data.billingDemotesOwner" class="is-warning">
          本工单目前有一张独立自动账单，选择共用后会撤销这张独立账单；若它已结清或已计入结算单，将不能合并。
        </p>
        <p v-if="data.billingLinkBlocked" class="is-warning">
          本工单是主账单工单，已有关联工单；不能再合并到其他账单，请保持独立计费或先处理已有结算。
        </p>
        <p v-if="!data.billingManualCandidates.length">
          <strong>独立计费：</strong>只有确实是另一笔生产时才选择，将为当前工单单独生成账单。
        </p>
        <p v-else class="is-warning">
          本次匹配到的已登记手工账单已覆盖这笔费用，不能重复独立计费；请选择沿用哪一张原账单。
        </p>
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button :disabled="data.billingSubmitting" @click="data.billingChoiceVisible = false">取消</el-button>
          <el-button v-if="!data.billingManualCandidates.length" :disabled="data.billingSubmitting" @click="confirmBillingChoice('SEPARATE')">独立计费</el-button>
          <el-button type="primary" :loading="data.billingSubmitting" :disabled="data.billingLinkBlocked" @click="confirmBillingChoice('SELECT')">{{ billingChoiceButtonText }}</el-button>
        </div>
      </template>
    </el-dialog>
    <!--  认领工单弹窗  -->
    <el-dialog
      v-model="data.claimDialogVisible"
      title="认领工单"
      :width="data.isMobile ? '94%' : '460px'"
      class="app-dialog"
    >
      <el-form
        ref="claimFormRef"
        :model="claimFormModel"
        :rules="claimFormRules"
        label-position="top"
      >
        <el-form-item label="员工" prop="employeeId">
          <el-select v-model="claimFormModel.employeeId" placeholder="请选择员工姓名">
            <el-option v-for="item in data.employeeList" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </el-form-item>

        <el-form-item label="厂名">
          <el-input :model-value="claimFormModel.factoryName" disabled />
        </el-form-item>

        <el-form-item label="床号">
          <el-input :model-value="claimFormModel.number" disabled />
        </el-form-item>

        <el-form-item label="数量" prop="quantity">
          <el-input v-model="claimFormModel.quantity" placeholder="请输入数量" />
        </el-form-item>

        <!-- 默认带出员工档案上的工作方式；同一个人压花、刮胶都会做，本次认领可以改选 -->
        <el-form-item label="工作方式" prop="modeId">
          <el-select v-model="claimFormModel.modeId" placeholder="请选择工作方式">
            <el-option v-for="item in data.modeList" :key="item.id" :label="item.mode" :value="item.id" />
          </el-select>
        </el-form-item>

        <!-- 认领前先看这道工序还剩多少，不然只能提交了才知道超额 -->
        <el-form-item v-if="data.claimProgress" label="认领情况">
          <span class="claim-progress">
            工单数量 {{ data.claimProgress.quantity }}，已认领 {{ data.claimProgress.claimedQuantity }}，
            <strong>还可认领 {{ data.claimProgress.remainQuantity }}</strong>
          </span>
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="dialog-footer">
          <span class="dialog-hotkey-hint">Ctrl + Enter 提交 · Esc 关闭</span>
          <el-button @click="closeClaimDialog">取消</el-button>
          <el-button type="primary" @click="submitClaimWorkOrder(claimFormRef)">提交</el-button>
        </div>
      </template>
    </el-dialog>
    </div>
  </FrontShell>
</template>

<script setup>
import { onMounted, onBeforeUnmount, reactive, ref, computed, watch, nextTick } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { ElMessage } from 'element-plus'
import FrontShell from './HomeComponent/FrontShell.vue'
import CommonFilterBar from './HomeComponent/CommonFilterBar.vue'
import WorkOrderTable from './HomeComponent/WorkOrderTable.vue'
import {
  queryEmployees,
  queryModeList,
  queryFactoryList,
  claimWorkOrder,
  deleteWorkOrder,
  queryWorkOrderList,
  queryWorkOrderSummary,
  queryWorkOrderProgress,
  queryWorkOrderPieceRateOptions,
  queryWorkOrderBillingOptions,
  saveWorkOrder,
  updateWorkOrder,
  queryCategoryList
} from '../../network/index.js'
import {
  loadFactoryOptions,
  openCreateDialog,
  resetReactiveForm,
  validateDialogForm
} from '../Admin/AdminComponent/factoryCrudShared.js'
import { confirmDelete, formatDate, formatMoney, formatNumber } from '../Admin/adminShared.js'
import { useDialogShortcuts } from '../../base/dialogShortcuts.js'
import { newSubmitKey } from '../../base/submitKey.js'
import { recentDateRange } from '../../base/dateRange.js'
import { getCurrentRole, isAdminRole } from '../../base/auth.js'

// 员工只能查看工单和认领，新增、编辑、删除都只对管理员开放
const isAdmin = computed(() => isAdminRole(getCurrentRole()))

// 认领状态筛选：全部 / 未认领（两道都没领）/ 认领中 / 已认满（两道都够数）
const claimStatusOptions = [
  { label: '全部状态', value: '' },
  { label: '未认领', value: 1 },
  { label: '认领中', value: 2 },
  { label: '已认满', value: 3 }
]

// 默认看最近 30 天，避免当天没有待认领工单时整页空白
const defaultDateRange = recentDateRange(30)

const updateMobileState = () => {
  data.isMobile = window.matchMedia('(max-width: 960px)').matches
  data.isNarrow = window.matchMedia('(max-width: 960px)').matches
}

onMounted(() => {
  updateMobileState()
  window.addEventListener('resize', updateMobileState)
  loadFactoryList()
  loadCategoryList()
  loadEmployeeList()
  loadModeList()
  fetchWorkOrderList()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', updateMobileState)
})

const data = reactive({
  tableData: [],
  // 底部合计（后端按筛选条件统计，不受分页影响）
  summary: null,
  factoryList: [],
  categoryList: [],
  pieceRateOptions: [],
  pieceRateLoadedFactoryId: '',
  pieceRateLoading: false,
  pieceRateLoadError: '',
  pieceRateMissing: false,
  editingLegacyWorkOrder: false,
  editingLinkedWorkOrder: false,
  editingLinkedParentId: null,
  editingLinkedCount: 0,
  editingManualBill: false,
  editingManualBillId: null,
  editingManualBillDate: '',
  editingManualBillAmount: 0,
  editingManualBillSettlementStatus: null,
  editingSharedBillId: null,
  editingSharedBillAmount: 0,
  billingChoiceVisible: false,
  billingChoiceMode: '',
  billingPendingPayload: null,
  billingCandidates: [],
  billingManualCandidates: [],
  selectedBillingChoiceKey: '',
  billingDemotesOwner: false,
  billingLinkBlocked: false,
  billingSubmitting: false,
  employeeList: [],
  modeList: [],
  claimProgress: null,
  factoryId: '',
  number: '',
  startDate: defaultDateRange.startDate,
  endDate: defaultDateRange.endDate,
  styleNumber: '',
  categoryId: '',
  // 认领状态：'' 全部 / 1 未认领 / 2 认领中 / 3 已认满
  claimStatus: '',
  // 日期列走后端对全部筛选结果排序，其他列仍保留当前页本地排序。
  sortField: '',
  sortOrder: '',
  currentPage: 1,
  pageSize: 10,
  total: 0,
  editWorkOrderDialogVisible: false,
  workOrderDialogMode: 0,
  claimDialogVisible: false,
  isMobile: false,
  isNarrow: false,
})

const workOrderFilterInitialValue = {
  factoryId: '',
  number: '',
  styleNumber: '',
  categoryId: '',
  claimStatus: '',
  startDate: defaultDateRange.startDate,
  endDate: defaultDateRange.endDate
}

const workOrderFilters = computed({
  get: () => ({
    factoryId: data.factoryId,
    number: data.number,
    styleNumber: data.styleNumber,
    categoryId: data.categoryId,
    claimStatus: data.claimStatus,
    startDate: data.startDate,
    endDate: data.endDate
  }),
  set: value => {
    data.factoryId = value.factoryId ?? ''
    data.number = value.number ?? ''
    data.styleNumber = value.styleNumber ?? ''
    data.categoryId = value.categoryId ?? ''
    data.claimStatus = value.claimStatus ?? ''
    data.startDate = value.startDate ?? ''
    data.endDate = value.endDate ?? ''
  }
})

// 空列表时区分“没有待认领”和“条件太窄”
const tableEmptyText = computed(() =>
  data.factoryId || data.number || data.styleNumber || data.categoryId
    ? '没有符合筛选条件的工单，换个条件试试'
    : '这段时间没有待认领的工单，换个日期范围试试'
)

const workOrderFilterFields = computed(() => [
  {
    key: 'factoryId',
    type: 'select',
    placeholder: '选择成衣厂',
    filterable: true,
    clearable: true,
    wide: true,
    options: data.factoryList,
    optionLabel: 'factoryName',
    optionValue: 'id'
  },
  {
    key: 'number',
    type: 'input',
    placeholder: '床号',
    clearable: true,
    narrow: true
  },
  {
    key: 'styleNumber',
    type: 'input',
    placeholder: '款式编号',
    clearable: true,
    narrow: true
  },
  {
    key: 'categoryId',
    type: 'select',
    placeholder: '工作类型',
    clearable: true,
    options: data.categoryList,
    optionLabel: 'category',
    optionValue: 'id'
  },
  {
    key: 'claimStatus',
    type: 'select',
    placeholder: '认领状态',
    clearable: true,
    narrow: true,
    options: claimStatusOptions,
    optionLabel: 'label',
    optionValue: 'value'
  },
  {
    type: 'date-range',
    keys: ['startDate', 'endDate'],
    placeholders: ['开始日期', '结束日期'],
    popperClass: 'month-only-picker'
  }
])

const loadFactoryList = async () => {
  await loadFactoryOptions(data, queryFactoryList)
}

const loadCategoryList = async () => {
  const {data: res} = await queryCategoryList()
  data.categoryList = res?.data || []
}

// 打开时未关联计件项的历史工单：不选则可继续手工维护，选择有效计件项并保存则逐张补账。
// 工作类型仍由用户选择，计件项只负责款式和工厂账单口径。
const isLegacyWorkOrder = computed(
  () => data.workOrderDialogMode === 1 && data.editingLegacyWorkOrder
)

const isLinkedWorkOrder = computed(
  () => data.workOrderDialogMode === 1 && data.editingLinkedWorkOrder
)

// 补单/变更计费项时沿用后台已登记的手工账单：只关联，不参与该账单的修改、重算或删除。
const isManualBillWorkOrder = computed(
  () => data.workOrderDialogMode === 1 && data.editingManualBill
)

const hasSharedFollowers = computed(
  () => data.workOrderDialogMode === 1 && !data.editingLinkedWorkOrder && Number(data.editingLinkedCount) > 0
)

const billingIdentityLocked = computed(() => isLinkedWorkOrder.value || isManualBillWorkOrder.value || hasSharedFollowers.value)

const linkedWorkOrderTip = computed(() => {
  const amount = formatMoney(data.editingSharedBillAmount)
  const bill = data.editingSharedBillId ? `（账单 #${data.editingSharedBillId}，${amount}）` : ''
  return `本工单与主工单 #${data.editingLinkedParentId} 共用工厂账单${bill}。只按主工单一张基础数量计费，不叠加本工单数量，也不会再新建账单。成衣厂、床号、款式编号与账单归属已锁定；可修改工作类型、基础数量、工单日期和认领倍数。`
})

const manualBillWorkOrderTip = computed(() => {
  const amount = formatMoney(data.editingManualBillAmount)
  const bill = data.editingManualBillId ? `（账单 #${data.editingManualBillId}，${amount}）` : ''
  return `本工单沿用已登记的手工账单${bill}。原账单的数量、成交单价、金额及收付款记录全部保持原样，本工单只记录生产、认领和款式，不再新建或重算账单。成衣厂、床号、款式编号与账单归属已锁定；可修改工作类型、基础数量、工单日期和认领倍数。`
})

const sharedPrimaryTip = computed(() => {
  const amount = data.editingSharedBillId ? `（账单 #${data.editingSharedBillId}，${formatMoney(data.editingSharedBillAmount)}）` : ''
  return `本工单是共用账单的主工单${amount}，另有 ${Number(data.editingLinkedCount)} 张关联工单沿用本账单。账单只按本工单一张基础数量计费，不叠加关联工单的数量；成衣厂、床号、款式编号与账单归属已锁定，可修改工作类型、基础数量、工单日期和认领倍数。`
})

const selectedPieceRate = computed(() => {
  if (!workOrderFormModel.pieceRateId) return null
  return (
    data.pieceRateOptions.find(item => String(item.id) === String(workOrderFormModel.pieceRateId)) ||
    null
  )
})

// 表单输入始终是基础数量 Q：账单按 Q 计费；勾选 ×2 只把工单可认领/计薪数量放大为 2Q。
const baseQuantity = computed(() => {
  const input = workOrderFormModel.quantity
  if (input === '' || input === null || input === undefined) return null
  const quantity = Number(input)
  if (!Number.isFinite(quantity) || quantity < 0) return null
  return quantity
})

const claimQuantityText = computed(() => {
  if (!selectedPieceRate.value || baseQuantity.value === null) return '—'
  return `${formatNumber(baseQuantity.value * (doubleQuantity.value ? 2 : 1))} 件`
})

const billQuantityText = computed(() => {
  if (isLinkedWorkOrder.value || isManualBillWorkOrder.value) return '不单独计费'
  if (!selectedPieceRate.value || baseQuantity.value === null) return '—'
  return `${formatNumber(baseQuantity.value)} 件`
})

const billAmountText = computed(() => {
  if (isLinkedWorkOrder.value) return '沿用主账单'
  if (isManualBillWorkOrder.value) return '沿用原手工账单'
  if (!selectedPieceRate.value || baseQuantity.value === null) return '—'
  return formatMoney(Number(selectedPieceRate.value.price) * baseQuantity.value)
})

const previewTip = computed(() => {
  if (isLinkedWorkOrder.value) {
    return `本工单已关联主工单 #${data.editingLinkedParentId}，生产数量只影响认领和计薪，不参与主账单金额计算；保存不会产生新账单。`
  }
  if (isManualBillWorkOrder.value) {
    return `本工单已沿用已登记的手工账单 #${data.editingManualBillId}，原账单数量、金额和收付款记录保持不变；生产数量只影响认领和计薪，保存不会重算或新增账单。`
  }
  if (hasSharedFollowers.value) {
    return `本工单是共用账单的主工单，账单只按本工单一张基础数量计算；关联的 ${Number(data.editingLinkedCount)} 张工单不会叠加数量或金额。`
  }
  if (isLegacyWorkOrder.value && selectedPieceRate.value) {
    if (baseQuantity.value === null) return '将按所选计件项的当前单价和基础数量补生成工厂账单，请填写基础数量。'
    return `本次保存将为这张历史工单补生成一张工厂账单：按当前单价 × 基础数量 ${formatNumber(baseQuantity.value)} 件计算${doubleQuantity.value ? '；工单可认领数量仍为双倍，账单数量不翻倍' : ''}。`
  }
  if (!selectedPieceRate.value) return '款式编号、工作类型、计件单价和金额会自动带出，不能手动填写。'
  if (baseQuantity.value === null) return '输入基础数量后，会同时显示工单可认领数量和账单数量。'
  if (doubleQuantity.value) {
    return `已勾选「工单数量 ×2」：只增加工单可认领数量，工厂账单仍按基础数量 ${formatNumber(baseQuantity.value)} 计算，保存后自动记入该厂账单。`
  }
  return '工单可认领数量和账单数量都按基础数量计算，保存后自动记入该厂账单。'
})

// 每次选厂有一个递增序号，晚回来的旧请求不能覆盖当前工厂的选项。
let pieceRateRequestSeq = 0

const clearPieceRateOptions = () => {
  pieceRateRequestSeq++
  data.pieceRateOptions = []
  data.pieceRateLoadedFactoryId = ''
  data.pieceRateLoading = false
  data.pieceRateLoadError = ''
  data.pieceRateMissing = false
}

/**
 * 拉取所选成衣厂仍在使用的计件项。
 * 编辑已关联计件项的工单时传入原计件项 ID，用于核对它是否仍属于当前工厂。
 */
const loadPieceRateOptions = async (factoryId, selectedId = '') => {
  clearPieceRateOptions()
  if (!factoryId) return
  const requestSeq = pieceRateRequestSeq
  data.pieceRateLoading = true
  try {
    const { data: res } = await queryWorkOrderPieceRateOptions(factoryId)
    if (requestSeq !== pieceRateRequestSeq) return
    if (res?.status !== 200) {
      data.pieceRateLoadError = res?.message || '款式编号与构建账单加载失败，请重试'
      return
    }
    data.pieceRateOptions = Array.isArray(res.data) ? res.data : []
    data.pieceRateLoadedFactoryId = factoryId
    if (selectedId) {
      const matched = data.pieceRateOptions.some(item => String(item.id) === String(selectedId))
      data.pieceRateMissing = !matched
      if (matched) {
        const selected = data.pieceRateOptions.find(item => String(item.id) === String(selectedId))
        workOrderFormModel.pieceRateId = selected.id
        workOrderFormModel.styleNumber = selected.styleNumber || ''
      } else {
        workOrderFormModel.pieceRateId = ''
      }
    }
  } catch (error) {
    if (requestSeq !== pieceRateRequestSeq) return
    data.pieceRateLoadError = error?.message || '款式编号与构建账单加载失败，请检查网络后重试'
  } finally {
    if (requestSeq === pieceRateRequestSeq) data.pieceRateLoading = false
  }
}

const retryPieceRateOptions = () => {
  if (!workOrderFormModel.factoryId) return
  loadPieceRateOptions(workOrderFormModel.factoryId, workOrderFormModel.pieceRateId)
}

/**
 * 工厂变了，原计件项不再适用，必须重新选择；工作类型保持不变，同时作废旧工厂尚未返回的请求。
 */
const onWorkOrderFactoryChange = factoryId => {
  workOrderFormModel.pieceRateId = ''
  workOrderFormModel.styleNumber = ''
  clearPieceRateOptions()
  if (factoryId) loadPieceRateOptions(factoryId)
}

const onPieceRateChange = pieceRateId => {
  const rate = data.pieceRateOptions.find(item => String(item.id) === String(pieceRateId))
  // 历史工单保留原手填款式；只有真正带计件项保存时，后端才按所选计件项回填款式。
  if (!isLegacyWorkOrder.value) workOrderFormModel.styleNumber = rate?.styleNumber || ''
  data.pieceRateMissing = false
}

const loadEmployeeList = async () => {
  const { data: res } = await queryEmployees()
  data.employeeList = res?.data || []
}

const loadModeList = async () => {
  const { data: res } = await queryModeList()
  data.modeList = res?.data || []
}

/**
 * 认领弹窗里的「还可认领多少」。
 * 始终按弹窗当前选中的工作方式查询；只采用最后一次请求的结果，避免切换员工/方式时旧响应覆盖新选择。
 */
let claimProgressRequestSeq = 0
const loadClaimProgress = async () => {
  const requestSeq = ++claimProgressRequestSeq
  const { workOrderId, employeeId, modeId } = claimFormModel
  if (!workOrderId || !employeeId) {
    data.claimProgress = null
    return
  }
  try {
    const { data: res } = await queryWorkOrderProgress(workOrderId, employeeId, modeId || undefined)
    if (requestSeq !== claimProgressRequestSeq) return
    data.claimProgress = res?.status === 200 ? res.data : null
  } catch (error) {
    if (requestSeq !== claimProgressRequestSeq) return
    // 只是提示性信息，拿不到就不显示，不要拦住认领
    data.claimProgress = null
  }
}

/**
 * 切换员工时把工作方式重置为该员工档案里设置的默认值，之后仍可由用户改选本次实际方式。
 */
const syncClaimModeWithEmployee = () => {
  const employee = data.employeeList.find(item => String(item.id) === String(claimFormModel.employeeId))
  claimFormModel.modeId = employee?.modeId ?? ''
}

/**
 * 日期排序影响整个筛选结果，交由后端在分页前处理；升降序与清除排序都会回第一页。
 * 切到其他本地排序列时先清掉服务端日期排序，让表格按所选列排当前页。
 */
const handleWorkOrderSortChange = ({ prop, order }) => {
  const nextOrder = prop === 'createdDate'
    ? (order === 'ascending' ? 'asc' : order === 'descending' ? 'desc' : '')
    : ''
  const nextField = nextOrder ? 'createdDate' : ''
  if (data.sortField === nextField && data.sortOrder === nextOrder) return
  data.sortField = nextField
  data.sortOrder = nextOrder
  data.currentPage = 1
  fetchWorkOrderList()
}

const fetchWorkOrderList = async () => {
  const { data: res } = await queryWorkOrderList(
    data.factoryId,
    data.number,
    data.styleNumber,
    data.categoryId,
    data.startDate,
    data.endDate,
    data.currentPage,
    data.pageSize,
    0,
    data.claimStatus || undefined,
    data.sortField || undefined,
    data.sortOrder || undefined
  )

  if (res.status !== 200) {
    data.tableData = []
    data.total = 0
    data.summary = null
    ElMessage.error(res.message)
    return
  }

  data.tableData = res?.data?.records || []
  data.total = res?.data?.total || 0
  fetchWorkOrderSummary()
}

/**
 * 拉底部合计：工单总数、已领总数、压花领取、刮胶领取、剩余总数。
 */
const fetchWorkOrderSummary = async () => {
  const { data: res } = await queryWorkOrderSummary(
    data.factoryId,
    data.number,
    data.styleNumber,
    data.categoryId,
    data.startDate,
    data.endDate,
    0,
    data.claimStatus || undefined
  )

  data.summary = res?.status === 200 ? res.data : null
}

const clearBillingChoice = () => {
  data.billingChoiceVisible = false
  data.billingChoiceMode = ''
  data.billingPendingPayload = null
  data.billingCandidates = []
  data.billingManualCandidates = []
  data.selectedBillingChoiceKey = ''
  data.billingDemotesOwner = false
  data.billingLinkBlocked = false
  data.billingSubmitting = false
}

const openBillingChoice = (mode, payload, autoCandidates, manualCandidates, demotesOwner = false, linkBlocked = false) => {
  data.billingChoiceMode = mode
  data.billingPendingPayload = payload
  data.billingCandidates = autoCandidates
  data.billingManualCandidates = manualCandidates
  data.selectedBillingChoiceKey = autoCandidates.length
    ? `AUTO:${autoCandidates[0].workOrderId}`
    : (manualCandidates.length ? `MANUAL:${manualCandidates[0].billId}` : '')
  data.billingDemotesOwner = demotesOwner
  data.billingLinkBlocked = linkBlocked
  data.billingChoiceVisible = true
}

const settlementText = status => {
  if (Number(status) === 1) return '已结清'
  if (Number(status) === 2) return '部分结清'
  return '未结清'
}

const billingChoiceTitle = computed(() => {
  if (data.billingCandidates.length && data.billingManualCandidates.length) return '发现可沿用的已有账单'
  if (data.billingManualCandidates.length) return '发现可沿用的已登记手工账单'
  return '发现已有相同工单生成了自动账单'
})

const billingChoiceButtonText = computed(() => {
  if (String(data.selectedBillingChoiceKey).startsWith('MANUAL:')) return '沿用手工账单'
  if (String(data.selectedBillingChoiceKey).startsWith('AUTO:')) return '共用已有账单'
  return '确认沿用'
})

const checkBillingOptions = async payload => {
  const { data: res } = await queryWorkOrderBillingOptions(payload)
  if (res?.status !== 200) {
    ElMessage.error(res?.message || '检查重复账单失败，请重试')
    return null
  }
  return {
    autoCandidates: Array.isArray(res.data?.autoCandidates) ? res.data.autoCandidates : [],
    manualCandidates: Array.isArray(res.data?.manualCandidates) ? res.data.manualCandidates : []
  }
}

/**
 * 新增工单。相同工单已有自动账单时，必须先由用户明确选择共用或独立计费。
 */
const createWorkOrder = async (billingOptions = {}) => {
  if (!isAdmin.value) return
  const inputQuantity = Number(workOrderFormModel.quantity)
  const claimMultiplier = doubleQuantity.value ? 2 : 1
  const quantity = inputQuantity * claimMultiplier
  const payload = {
    factoryId: workOrderFormModel.factoryId,
    categoryId: workOrderFormModel.categoryId,
    pieceRateId: workOrderFormModel.pieceRateId,
    number: workOrderFormModel.number,
    quantity,
    claimMultiplier,
    createdDate: workOrderFormModel.createdDate
  }
  let options = billingOptions
  if (!options.billingAction) {
    try {
      const choices = await checkBillingOptions(payload)
      if (choices === null) return
      const { autoCandidates, manualCandidates } = choices
      if (autoCandidates.length || manualCandidates.length > 1) {
        openBillingChoice('create', payload, autoCandidates, manualCandidates)
        return
      }
      // 唯一匹配的已登记手工账单由后端直接沿用（AUTO），不弹选择框，也不重算原账单。
      options = { billingAction: 'AUTO' }
    } catch (error) {
      ElMessage.error(error?.message || '检查重复账单失败，请重试')
      return
    }
  }
  const { data: res } = await saveWorkOrder(payload, workOrderSubmitKey.value, options)
  if (res.status === 200) {
    workOrderSubmitKey.value = newSubmitKey()
    ElMessage.success(doubleQuantity.value && options.billingAction !== 'LINK' && options.billingAction !== 'USE_MANUAL'
      ? `${res.message}（工单可认领 ${quantity} 件，账单按基础数量 ${inputQuantity} 件）`
      : res.message)
    //closeWorkOrderDialog()
    await fetchWorkOrderList()
  } else {
    // 提交被拒：换 key，改完可以直接重试
    workOrderSubmitKey.value = newSubmitKey()
    ElMessage.error(res.message)
  }
}

/**
 * 更新工单。只有会影响账单归属的编辑才检查已有自动账单；共用账单的关联工单直接沿用主账单。
 */
const modifyWorkOrder = async (billingOptions = {}) => {
  if (!isAdmin.value) return
  const baseInputQuantity = Number(workOrderFormModel.quantity)
  const claimMultiplier = doubleQuantity.value ? 2 : 1
  const payload = {
    id: workOrderFormModel.id,
    version: workOrderFormModel.version,
    factoryId: workOrderFormModel.factoryId,
    categoryId: workOrderFormModel.categoryId,
    number: workOrderFormModel.number,
    quantity: baseInputQuantity * claimMultiplier,
    claimMultiplier,
    createdDate: workOrderFormModel.createdDate
  }
  if (workOrderFormModel.pieceRateId) {
    payload.pieceRateId = workOrderFormModel.pieceRateId
  } else if (isLegacyWorkOrder.value) {
    payload.styleNumber = workOrderFormModel.styleNumber
  }
  let options = billingOptions
  if (!options.billingAction && payload.pieceRateId && !isLinkedWorkOrder.value && !isManualBillWorkOrder.value) {
    try {
      const choices = await checkBillingOptions(payload)
      if (choices === null) return
      // 已有计费归属的工单只检查其他自动账单；历史未补账工单才同时匹配手工账单。
      const { autoCandidates } = choices
      const manualCandidates = isLegacyWorkOrder.value ? choices.manualCandidates : []
      if (autoCandidates.length || manualCandidates.length > 1) {
        const demotesOwner = !isLegacyWorkOrder.value
        const linkBlocked = demotesOwner && Number(data.editingLinkedCount) > 0
        openBillingChoice('update', payload, autoCandidates, manualCandidates, demotesOwner, linkBlocked)
        return
      }
      // 唯一匹配手工账单时由后端直接沿用；没有候选时按原逻辑创建或同步自己的自动账单。
      options = { billingAction: 'AUTO' }
    } catch (error) {
      ElMessage.error(error?.message || '检查重复账单失败，请重试')
      return
    }
  }
  const { data: res } = await updateWorkOrder(payload, options)
  if (res.status === 200) {
    ElMessage.success(doubleQuantity.value && options.billingAction !== 'LINK' && options.billingAction !== 'USE_MANUAL' && !isLinkedWorkOrder.value && !isManualBillWorkOrder.value
      ? `${res.message}：工单可认领 ${payload.quantity} 件，账单按基础数量 ${baseInputQuantity} 件`
      : res.message)
    closeWorkOrderDialog()
    await fetchWorkOrderList()
  } else {
    ElMessage.error(res.message)
  }
}

const confirmBillingChoice = async action => {
  if (!isAdmin.value) return
  if (data.billingSubmitting) return
  if (action === 'SELECT' && !data.selectedBillingChoiceKey) {
    ElMessage.warning('请先选择要沿用的已有账单')
    return
  }
  const mode = data.billingChoiceMode
  let options
  if (action === 'SEPARATE') {
    options = { billingAction: 'SEPARATE' }
  } else {
    const [kind, rawId] = String(data.selectedBillingChoiceKey).split(':')
    const selectedId = Number(rawId)
    options = kind === 'MANUAL'
      ? { billingAction: 'USE_MANUAL', linkedManualBillId: selectedId }
      : { billingAction: 'LINK', linkedWorkOrderId: selectedId }
  }
  data.billingSubmitting = true
  try {
    if (mode === 'create') await createWorkOrder(options)
    else await modifyWorkOrder(options)
    data.billingChoiceVisible = false
    data.billingPendingPayload = null
  } catch (error) {
    ElMessage.error(error?.message || '保存工单失败，请重试')
  } finally {
    data.billingSubmitting = false
  }
}

const removeWorkOrder = async row => {
  if (!isAdmin.value) return
  let linkedBillTip = ''
  if (row.billingParentId) {
    linkedBillTip = `该工单与主工单 #${row.billingParentId} 共用账单，只记录生产与认领；删除它不会删除或改变主账单。`
  } else if (row.manualBillId) {
    linkedBillTip = `该工单沿用已登记的手工账单 #${row.manualBillId}，只记录生产与认领；删除它不会删除、重算或改变原手工账单及其收付款记录。`
  } else if (Number(row.billingLinkedCount) > 0) {
    linkedBillTip = `该工单是共用账单的主工单，还有 ${Number(row.billingLinkedCount)} 张关联工单；需先删除关联工单后才能删除本工单，主账单不会被提前删除。`
  } else if (row.autoBillId) {
    linkedBillTip = Number(row.autoBillSettlementStatus) === 1
      ? `该工单的自动账单（${formatMoney(row.autoBillAmount)}）已结清，需先撤销结清后才能删除。`
      : `删除后，其自动生成的账单（${formatMoney(row.autoBillAmount)}）也会一并删除。`
  }
  const confirmed = await confirmDelete(`确定删除「${row.factoryName || '该厂'} · ${row.styleNumber || '该款式'}」这条工单吗？${linkedBillTip}`)
  if (!confirmed) return
  const { data: res } = await deleteWorkOrder(row.id)
  if (res.status === 200) {
    ElMessage.success(res.message)
    await fetchWorkOrderList()
  } else {
    ElMessage.error(res.message)
  }
}

const resetQueryCondition = () => {
  data.factoryId = ''
  data.number = ''
  data.styleNumber = ''
  data.categoryId = ''
  data.startDate = defaultDateRange.startDate
  data.endDate = defaultDateRange.endDate
  data.currentPage = 1
  fetchWorkOrderList()
}

const onWorkOrderFilterReset = () => {
  resetQueryCondition()
}

const workOrderFormRef = ref()
// 勾选时仅工单可认领/计薪数量 ×2（quantity=基础数量×2），工厂账单仍按基础数量。
const doubleQuantity = ref(false)
/** 提交幂等 key：打开弹窗时生成，成功后换新 */
const workOrderSubmitKey = ref('')
const claimSubmitKey = ref('')
const workOrderFormInit = {
  id: '',
  version: null,
  factoryId: '',
  pieceRateId: '',
  number: '',
  styleNumber: '',
  categoryId: '',
  quantity: '',
  createdDate: ''
}
const workOrderFormModel = reactive({ ...workOrderFormInit })

/**
 * 打开新增工单弹窗。
 */
const openCreateWorkOrderDialog = () => {
  if (!isAdmin.value) return
  doubleQuantity.value = false
  workOrderSubmitKey.value = newSubmitKey()
  data.editingLegacyWorkOrder = false
  data.editingLinkedWorkOrder = false
  data.editingLinkedParentId = null
  data.editingLinkedCount = 0
  data.editingManualBill = false
  data.editingManualBillId = null
  data.editingManualBillDate = ''
  data.editingManualBillAmount = 0
  data.editingManualBillSettlementStatus = null
  data.editingSharedBillId = null
  data.editingSharedBillAmount = 0
  clearBillingChoice()
  clearPieceRateOptions()
  openCreateDialog(
    workOrderFormModel,
    workOrderFormInit,
    data,
    'workOrderDialogMode',
    'editWorkOrderDialogVisible'
  )
  nextTick(() => workOrderFormRef.value?.clearValidate?.())
}

/**
 * 打开编辑工单弹窗。
 */
const openEditWorkOrderDialog = workOrder => {
  if (!isAdmin.value) return
  clearPieceRateOptions()
  clearBillingChoice()
  const hasPieceRate = workOrder.pieceRateId !== null && workOrder.pieceRateId !== undefined && workOrder.pieceRateId !== ''
  data.editingLegacyWorkOrder = !hasPieceRate
  data.editingLinkedWorkOrder = workOrder.billingParentId !== null && workOrder.billingParentId !== undefined && workOrder.billingParentId !== ''
  data.editingLinkedParentId = data.editingLinkedWorkOrder ? workOrder.billingParentId : null
  data.editingLinkedCount = Number(workOrder.billingLinkedCount) || 0
  data.editingManualBill = workOrder.manualBillId !== null && workOrder.manualBillId !== undefined && workOrder.manualBillId !== ''
  data.editingManualBillId = data.editingManualBill ? workOrder.manualBillId : null
  data.editingManualBillDate = data.editingManualBill ? workOrder.manualBillDate : ''
  data.editingManualBillAmount = data.editingManualBill ? Number(workOrder.manualBillAmount) || 0 : 0
  data.editingManualBillSettlementStatus = data.editingManualBill ? workOrder.manualBillSettlementStatus : null
  data.editingSharedBillId = workOrder.autoBillId || null
  data.editingSharedBillAmount = Number(workOrder.autoBillAmount) || 0
  // 落库 quantity 是工单可认领总量；回填表单时还原为基础数量，账单不随倍数变化。
  const savedMultiplier = Number(workOrder.claimMultiplier) === 2 ? 2 : 1
  const savedQuantity = Number(workOrder.quantity)
  const baseInputQuantity = Number.isFinite(savedQuantity) && savedQuantity % savedMultiplier === 0
    ? savedQuantity / savedMultiplier
    : workOrder.quantity
  doubleQuantity.value = savedMultiplier === 2
  Object.assign(workOrderFormModel, {
    id: workOrder.id,
    version: workOrder.version,
    factoryId: workOrder.factoryId,
    pieceRateId: hasPieceRate ? workOrder.pieceRateId : '',
    number: workOrder.number,
    styleNumber: workOrder.styleNumber,
    categoryId: workOrder.categoryId,
    quantity: baseInputQuantity,
    createdDate: workOrder.createdDate
  })
  data.workOrderDialogMode = 1
  data.editWorkOrderDialogVisible = true
  nextTick(() => workOrderFormRef.value?.clearValidate?.())
  if (hasPieceRate) loadPieceRateOptions(workOrder.factoryId, workOrder.pieceRateId)
  else if (workOrder.factoryId) loadPieceRateOptions(workOrder.factoryId)
}

/**
 * 关闭工单弹窗并重置表单。
 */
const closeWorkOrderDialog = () => {
  doubleQuantity.value = false
  clearPieceRateOptions()
  data.editingLegacyWorkOrder = false
  data.editingLinkedWorkOrder = false
  data.editingLinkedParentId = null
  data.editingLinkedCount = 0
  data.editingManualBill = false
  data.editingManualBillId = null
  data.editingManualBillDate = ''
  data.editingManualBillAmount = 0
  data.editingManualBillSettlementStatus = null
  data.editingSharedBillId = null
  data.editingSharedBillAmount = 0
  clearBillingChoice()
  resetReactiveForm(workOrderFormModel, workOrderFormInit, workOrderFormRef)
  data.workOrderDialogMode = 0
  data.editWorkOrderDialogVisible = false
}

const CLAIM_EMPLOYEE_CACHE_KEY = 'jobWorkOrder_selectedEmployeeId'

const claimFormRef = ref()
const claimFormInit = {
  employeeId: '',
  modeId: '',
  factoryId: '',
  factoryName: '',
  number: '',
  quantity: '',
  workOrderId: ''
}
const claimFormModel = reactive({ ...claimFormInit })

const resolveFactoryName = workOrder => {
  if (workOrder.factoryName) return workOrder.factoryName
  const factory = data.factoryList.find(item => item.id === workOrder.factoryId)
  return factory?.factoryName || ''
}

/**
 * 读取认领员工缓存，并按当前员工选项类型进行归一化。
 */
const getCachedClaimEmployeeId = () => {
  const cachedEmployeeId = sessionStorage.getItem(CLAIM_EMPLOYEE_CACHE_KEY)
  if (!cachedEmployeeId) return ''

  const matchedEmployee = data.employeeList.find(item => String(item.id) === String(cachedEmployeeId))
  return matchedEmployee ? matchedEmployee.id : ''
}

/**
 * 写入认领员工缓存。
 */
const setCachedClaimEmployeeId = employeeId => {
  if (employeeId) {
    sessionStorage.setItem(CLAIM_EMPLOYEE_CACHE_KEY, String(employeeId))
  } else {
    sessionStorage.removeItem(CLAIM_EMPLOYEE_CACHE_KEY)
  }
}

/**
 * 清除认领员工缓存（切页/返回首页时调用）。
 */
const clearClaimEmployeeCache = () => {
  sessionStorage.removeItem(CLAIM_EMPLOYEE_CACHE_KEY)
}

/**
 * 打开认领弹窗，并回填上次选择员工。
 */
const openClaimDialog = workOrder => {
  Object.assign(claimFormModel, {
    ...claimFormInit,
    employeeId: getCachedClaimEmployeeId(),
    workOrderId: workOrder.id,
    factoryId: workOrder.factoryId,
    factoryName: resolveFactoryName(workOrder),
    number: workOrder.number,
    quantity: workOrder.quantity
  })
  data.claimProgress = null
  syncClaimModeWithEmployee()
  data.claimDialogVisible = true
  claimSubmitKey.value = newSubmitKey()
  loadClaimProgress()
}

/**
 * 关闭认领弹窗，仅重置工单字段，保留员工选择。
 */
const closeClaimDialog = () => {
  const selectedEmployeeId = claimFormModel.employeeId
  resetReactiveForm(claimFormModel, claimFormInit, claimFormRef)
  claimFormModel.employeeId = selectedEmployeeId
  claimProgressRequestSeq += 1
  data.claimProgress = null
  data.claimDialogVisible = false
}

const submitClaimWorkOrder = async formEl => {
  await validateDialogForm(
    formEl,
    0,
    async () => {
      const { data: res } = await claimWorkOrder(
        claimFormModel.workOrderId,
        claimFormModel.employeeId,
        Number(claimFormModel.quantity),
        claimFormModel.modeId,
        claimSubmitKey.value
      )

      if (res.status === 200) {
        claimSubmitKey.value = newSubmitKey()
        ElMessage.success('认领成功')
        closeClaimDialog()
        await fetchWorkOrderList()
      } else {
        ElMessage.error(res.message)
      }
    },
    null,
    () => ElMessage.error('请检查是否填写正确')
  )
}

const validateWorkOrderForm = async formEl => {
  if (!isAdmin.value) return
  await validateDialogForm(
    formEl,
    data.workOrderDialogMode,
    createWorkOrder,
    modifyWorkOrder,
    () => ElMessage.error('请检查是否填写正确')
  )
}

const onlyNumberRule = {
  pattern: /^[0-9]+$/,
  message: '只能输入数字',
  trigger: 'blur'
}

const workOrderFormRules = computed(() => ({
  factoryId: [{ required: true, message: '请选择工厂', trigger: 'change' }],
  pieceRateId: isLegacyWorkOrder.value ? [] : [{ required: true, message: '请选择款式编号', trigger: 'change' }],
  number: [{ required: true, message: '请输入床号', trigger: 'blur' }],
  styleNumber: isLegacyWorkOrder.value && !selectedPieceRate.value
    ? [{ required: true, message: '请输入款式编号', trigger: 'blur' }]
    : [],
  categoryId: [{ required: true, message: '请选择工作类型', trigger: 'change' }],
  quantity: [
    { required: true, message: '请输入基础数量', trigger: 'blur' },
    onlyNumberRule
  ],
  createdDate: [{ required: true, message: '请选择工单日期', trigger: 'change' }]
}))

const claimFormRules = reactive({
  employeeId: [{ required: true, message: '请选择员工', trigger: 'change' }],
  modeId: [{ required: true, message: '请选择工作方式', trigger: 'change' }],
  quantity: [
    { required: true, message: '请输入数量', trigger: 'blur' },
    onlyNumberRule
  ]
})

/**
 * 监听员工选择并缓存，用于同页面多次打开弹窗时自动回填；
 * 同时带出该员工的默认工作方式，并按该方式刷新「还可认领多少」。
 */
watch(
  () => claimFormModel.employeeId,
  value => {
    setCachedClaimEmployeeId(value)
    syncClaimModeWithEmployee()
    loadClaimProgress()
  }
)

/**
 * 换了工作方式，剩余量也要跟着重算（不同工序分别计）。
 */
watch(
  () => claimFormModel.modeId,
  () => loadClaimProgress()
)

/**
 * 切换路由离开当前页面时清理缓存。
 */
onBeforeRouteLeave(() => {
  clearClaimEmployeeCache()
})
// 添加工单 / 认领工单两个弹窗共用：Ctrl+Enter 提交，Esc 关闭
// 列表页 Alt+A 直接开「添加工单」
const onWorkOrderListHotkey = event => {
  if (!isAdmin.value) return
  if (!event.altKey || event.ctrlKey || event.metaKey) return
  const el = event.target
  if (el && el.closest && el.closest('input, textarea, [contenteditable="true"]')) return
  if (event.key === 'a' || event.key === 'A') {
    event.preventDefault()
    openCreateWorkOrderDialog()
  }
}

onMounted(() => document.addEventListener('keydown', onWorkOrderListHotkey))
onBeforeUnmount(() => document.removeEventListener('keydown', onWorkOrderListHotkey))

useDialogShortcuts({
  isOpen: () => isAdmin.value && data.editWorkOrderDialogVisible,
  onConfirm: () => validateWorkOrderForm(workOrderFormRef.value),
  onCancel: closeWorkOrderDialog
})

useDialogShortcuts({
  isOpen: () => data.claimDialogVisible,
  onConfirm: () => submitClaimWorkOrder(claimFormRef.value),
  onCancel: closeClaimDialog
})
</script>

<style scoped>
.rate-hint {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--admin-text-secondary, #64748b);
}

.rate-hint.is-warning {
  color: #b45309;
}

.rate-hint.is-error {
  color: #dc2626;
}

.rate-hint .el-button {
  flex: none;
  height: auto;
  padding: 0;
  font-size: 12px;
}

.rate-preview {
  margin: -2px 0 18px;
  padding: 14px 16px;
  border: 1px solid #bfdbfe;
  border-radius: 12px;
  background: linear-gradient(135deg, #f8fbff 0%, #eff6ff 100%);
}

.rate-preview.is-pending {
  border-color: var(--admin-border, #e2e8f0);
  background: var(--admin-bg-soft, #f8fafc);
}

.rate-preview__meta,
.rate-preview__metrics {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 12px;
}

.rate-preview__meta > div,
.rate-preview__metrics > div {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.rate-preview span {
  font-size: 12px;
  line-height: 1.5;
  color: var(--admin-text-secondary, #64748b);
}

.rate-preview strong {
  font-size: 14px;
  font-weight: 600;
  line-height: 1.5;
  color: var(--admin-text-primary, #1e293b);
  overflow-wrap: anywhere;
}

.rate-preview.is-pending .rate-preview__meta strong {
  font-size: 13px;
  font-weight: 400;
  color: #94a3b8;
}

.rate-preview__metrics {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed #bfdbfe;
}

.rate-preview__metrics strong {
  font-size: 20px;
  font-variant-numeric: tabular-nums;
  color: #1d4ed8;
}

.rate-preview__metrics > div:last-child strong {
  color: #b45309;
}

.rate-preview__counts {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 12px;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed #bfdbfe;
}

.rate-preview__counts > div {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.rate-preview__counts strong {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 2px 6px;
  font-variant-numeric: tabular-nums;
}

.count-badge {
  display: inline-flex;
  align-items: center;
  padding: 0 6px;
  border-radius: 999px;
  background: #e2e8f0;
  color: #475569;
  font-style: normal;
  font-size: 11px;
  font-weight: 500;
  line-height: 19px;
  white-space: nowrap;
}

.count-badge.is-boost {
  background: #ffedd5;
  color: #b45309;
}

.rate-preview__tip {
  margin: 9px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--admin-text-secondary, #64748b);
}

.legacy-workorder-tip {
  margin-bottom: 18px;
  height: auto;
}

.legacy-workorder-tip :deep(.el-alert__title) {
  line-height: 1.6;
  white-space: normal;
}

.billing-choice-dialog :deep(.el-alert__description) {
  line-height: 1.6;
}

.billing-choice-list {
  margin-top: 16px;
}

.billing-choice-label {
  margin-bottom: 8px;
  color: var(--admin-text-secondary);
  font-size: 13px;
}

.billing-candidates {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
  width: 100%;
}

.billing-candidate.el-radio {
  width: 100%;
  height: auto;
  margin-right: 0;
  padding: 10px 12px;
  border-radius: 9px;
  align-items: flex-start;
}

.billing-candidate :deep(.el-radio__input) {
  margin-top: 2px;
}

.billing-candidate :deep(.el-radio__label) {
  min-width: 0;
  white-space: normal;
}

.billing-candidate__title,
.billing-candidate__meta {
  display: block;
}

.billing-candidate__title {
  color: var(--admin-text-primary);
  font-size: 14px;
  font-weight: 600;
}

.billing-candidate__meta {
  margin-top: 3px;
  color: var(--admin-text-secondary);
  font-size: 12.5px;
  line-height: 1.6;
}

.billing-choice-notes {
  margin-top: 14px;
  padding: 10px 12px;
  border-radius: 9px;
  background: #f7f9fd;
  color: var(--admin-text-secondary);
  font-size: 13px;
  line-height: 1.7;
}

.billing-choice-notes p {
  margin: 0;
}

.billing-choice-notes p + p {
  margin-top: 6px;
}

.billing-choice-notes strong {
  color: var(--admin-text-primary);
}

.billing-choice-notes .is-warning {
  color: #b45309;
}

.claim-progress {
  display: block;
  font-size: 13px;
  line-height: 1.7;
  color: var(--admin-text-secondary);
}

.claim-progress strong {
  color: #d97706;
  font-weight: 600;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
}

.dialog-footer :deep(.el-button + .el-button) {
  margin-left: 0;
}

/* 数量输入框 + 「数量 ×2」勾选 */
.qty-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.qty-row .el-input {
  flex: 1 1 auto;
  min-width: 0;
}

.qty-double {
  flex: 0 0 auto;
  white-space: nowrap;
  margin-right: 0;
}

.qty-double :deep(.el-checkbox__label) {
  padding-left: 6px;
  font-size: 13px;
}

@media (max-width: 960px) {
  .rate-preview__metrics strong.is-reference-text {
    font-size: clamp(15px, 4.2vw, 20px);
    white-space: nowrap;
  }

  .qty-row {
    align-items: center;
  }

  .qty-double :deep(.el-checkbox__label) {
    font-size: 12.5px;
  }
}
</style>
