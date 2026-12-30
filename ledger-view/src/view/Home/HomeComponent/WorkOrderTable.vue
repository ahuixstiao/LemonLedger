<template>
  <div class="front-table-wrap">
    <template v-if="mobile">
      <div class="m-list">
        <article class="m-item" v-for="row in tableData" :key="row.id">
          <div class="m-item__top">
            <span class="entity-name">{{ row.factoryName }}</span>
            <span v-if="Number(row.remainQuantity) <= 0" class="status-pill is-active">已认满</span>
            <span v-else class="status-pill is-remaining">剩 {{ formatNumber(row.remainQuantity) }}</span>
          </div>
          <p class="m-item__sub">
            <span>床号 {{ row.number }}</span>
            <span>款式 {{ row.styleNumber }}</span>
            <CategoryTag :name="row.category" :id="row.categoryId" />
          </p>
          <div class="m-item__foot">
            <span class="num">
              {{ formatNumber(row.quantity) }} 件
              <em v-if="Number(row.claimMultiplier) === 2" class="qty-boost" title="工单可认领数量已 ×2，工厂账单按基础数量计算">×2</em>
            </span>
            <span class="num">压花 {{ formatNumber(row.claimedEmboss) }}</span>
            <span class="num">刮胶 {{ formatNumber(row.claimedGlue) }}</span>
            <span class="date-cell">{{ formatDate(row.createdDate) }}</span>
          </div>
          <div v-if="canManage" class="m-item__actions">
            <RecordActions v-if="row.flag === 0" @edit="$emit('edit', row)" @delete="$emit('delete', row)" />
            <span v-else class="readonly-text">不可操作</span>
          </div>
          <el-button
            v-if="Number(row.remainQuantity) > 0 && row.flag === 0"
            type="primary"
            plain
            class="m-item__claim"
            @click="$emit('claim', row)"
          >
            认领
          </el-button>
        </article>

        <p v-if="!tableData.length" class="m-empty">{{ emptyText }}</p>
      </div>

      <div v-if="tableData.length" class="m-summary summary-grid">
        <span class="summary-grid__label">合计</span>
        <span v-for="item in summaryItems" :key="item.label" class="summary-grid__item">
          <em>{{ item.label }}</em>
          <strong>{{ formatNumber(item.value) }}{{ item.unit }}</strong>
        </span>
      </div>
    </template>

    <template v-else>
      <el-table
        :height="'100%'"
        :data="tableData"
        class="front-table"
        table-layout="fixed"
        stripe
        fit
        highlight-current-row
        :empty-text="emptyText"
        @sort-change="$emit('sort-change', $event)"
      >
      <el-table-column label="认领" align="center" width="76">
        <template #default="scope">
          <el-button
            v-if="Number(scope.row.remainQuantity) > 0 && scope.row.flag === 0"
            type="primary"
            plain
            size="small"
            @click="$emit('claim', scope.row)"
          >
            认领
          </el-button>
          <span v-else class="readonly-text">—</span>
        </template>
      </el-table-column>
      <el-table-column prop="factoryName" label="厂名" align="center" min-width="140" sortable show-overflow-tooltip />
      <el-table-column prop="number" label="床号" align="center" min-width="88" sortable show-overflow-tooltip />
      <el-table-column prop="styleNumber" label="款式编号" align="center" min-width="112" sortable show-overflow-tooltip />
      <el-table-column prop="category" label="工作类型" align="center" min-width="92" sortable show-overflow-tooltip>
        <template #default="scope">
          <CategoryTag :name="scope.row.category" :id="scope.row.categoryId" />
        </template>
      </el-table-column>
      <el-table-column prop="quantity" label="数量" align="center" min-width="76">
        <template #default="scope">
          <span class="num">
            {{ formatNumber(scope.row.quantity) }}
            <em v-if="Number(scope.row.claimMultiplier) === 2" class="qty-boost" title="工单可认领数量已 ×2，工厂账单按基础数量计算">×2</em>
          </span>
        </template>
      </el-table-column>
      <el-table-column prop="claimedEmboss" label="已认领·压花" align="center" min-width="100">
        <template #default="scope">
          <span class="num">{{ formatNumber(scope.row.claimedEmboss) }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="claimedGlue" label="已认领·刮胶" align="center" min-width="100">
        <template #default="scope">
          <span class="num">{{ formatNumber(scope.row.claimedGlue) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="剩余" align="center" min-width="88">
        <template #default="scope">
          <span v-if="Number(scope.row.remainQuantity) <= 0" class="status-pill is-active">已认满</span>
          <span v-else class="status-pill is-remaining">{{ formatNumber(scope.row.remainQuantity) }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="createdDate" label="日期" align="center" min-width="104" sortable="custom" show-overflow-tooltip>
        <template #default="scope">
          <span class="date-cell">{{ formatDate(scope.row.createdDate) }}</span>
        </template>
      </el-table-column>
      <el-table-column v-if="canManage" label="操作" align="center" width="168" fixed="right">
        <template #default="scope">
          <RecordActions v-if="scope.row.flag === 0" @edit="$emit('edit', scope.row)" @delete="$emit('delete', scope.row)" />
          <span v-else class="readonly-text">不可操作</span>
        </template>
      </el-table-column>
      </el-table>

      <div v-if="tableData.length" class="front-summary summary-grid">
        <span class="summary-grid__label">合计</span>
        <span v-for="item in summaryItems" :key="item.label" class="summary-grid__item">
          <em>{{ item.label }}</em>
          <strong>{{ formatNumber(item.value) }}{{ item.unit }}</strong>
        </span>
      </div>
    </template>

    <PaginationBar
      front
      :total="total"
      :current-page="currentPage"
      :page-size="pageSize"
      :page-sizes="[5, 10, 20, 50, 100]"
      :mobile="mobile"
      @update:current-page="$emit('update:currentPage', $event)"
      @update:page-size="$emit('update:pageSize', $event)"
      @current-change="$emit('query')"
      @size-change="$emit('query')"
    />
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { formatDate, formatMoney, formatNumber } from '../../Admin/adminShared.js'
import CategoryTag from './CategoryTag.vue'
import RecordActions from './RecordActions.vue'
import PaginationBar from '../../../components/PaginationBar.vue'

const props = defineProps({
  tableData: { type: Array, default: () => [] },
  total: { type: Number, default: 0 },
  currentPage: { type: Number, default: 1 },
  pageSize: { type: Number, default: 10 },
  mobile: { type: Boolean, default: false },
  // 后端按当前筛选条件算好的合计（不受分页影响）
  summary: { type: Object, default: null },
  // 只有管理员可以编辑/删除；员工仍可查看和认领
  canManage: { type: Boolean, default: false },
  emptyText: { type: String, default: "还没有记录" }
})

defineEmits(['claim', 'edit', 'delete', 'query', 'sort-change', 'update:currentPage', 'update:pageSize'])

const sumBy = prop =>
  props.tableData.reduce((sum, row) => sum + (Number(row[prop]) || 0), 0)

const pick = (key, fallback) => {
  const value = props.summary && props.summary[key]
  return typeof value === 'number' ? value : fallback
}

const totalQuantity = computed(() => pick('totalQuantity', sumBy('quantity')))
const totalEmboss = computed(() => pick('totalEmboss', sumBy('claimedEmboss')))
const totalGlue = computed(() => pick('totalGlue', sumBy('claimedGlue')))
const totalClaimed = computed(() => pick('totalClaimed', sumBy('claimedQuantity')))
const totalRemain = computed(() => pick('totalRemain', sumBy('remainQuantity')))

// 底部合计：工单总数、已领总数、压花领取、刮胶领取、剩余
const summaryItems = computed(() => [
  { label: '工单总数', value: totalQuantity.value, unit: ' 件' },
  { label: '已领总数', value: totalClaimed.value, unit: ' 件' },
  { label: '压花领取', value: totalEmboss.value, unit: ' 件' },
  { label: '刮胶领取', value: totalGlue.value, unit: ' 件' },
  { label: '剩余总数', value: totalRemain.value, unit: ' 件' }
])
</script>

<style scoped>
.front-table :deep(.cell) {
  white-space: nowrap;
}

.status-pill.is-remaining {
  background: #fff4e6;
  color: #d97706;
}

.qty-boost {
  display: inline-block;
  margin-left: 4px;
  padding: 0 5px;
  border-radius: 6px;
  background: #fff4e6;
  color: #b45309;
  font-style: normal;
  font-size: 11px;
  font-weight: 600;
  line-height: 18px;
  vertical-align: baseline;
}

.m-item__top .status-pill {
  flex-shrink: 0;
}

.m-empty {
  padding: 30px 0;
  text-align: center;
  font-size: 13px;
  color: var(--admin-text-muted);
}

/* 底部合计：工单总数 / 已领 / 压花 / 刮胶 / 剩余 */
.summary-grid {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 18px;
}

.summary-grid__label {
  color: var(--admin-text-muted);
}

.summary-grid__item {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
}

.summary-grid__item em {
  font-style: normal;
  font-size: 12px;
  color: var(--admin-text-muted);
}

.summary-grid__item strong {
  font-size: 14px;
  font-weight: 600;
  color: var(--admin-text);
  font-variant-numeric: tabular-nums;
}

@media (max-width: 768px) {
  .summary-grid {
    gap: 6px 14px;
  }
}
</style>
