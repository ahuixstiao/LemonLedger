<script setup>
import { computed } from 'vue'

const props = defineProps({
  total: { type: Number, default: 0 },
  currentPage: { type: Number, default: 1 },
  pageSize: { type: Number, default: 10 },
  pageSizes: { type: Array, default: () => [10, 20, 50, 100] },
  layout: { type: String, default: '' },
  mobile: { type: Boolean, default: false },
  front: { type: Boolean, default: false },
})

defineEmits(['update:currentPage', 'update:pageSize', 'current-change', 'size-change'])

const resolvedLayout = computed(
  () => props.layout || (props.mobile ? 'prev, pager, next' : 'total, sizes, prev, pager, next'),
)
</script>

<template>
  <div class="pager-row" :class="{ 'front-pager': front }">
    <el-pagination
      background
      :total="total"
      :current-page="currentPage"
      :page-size="pageSize"
      :page-sizes="pageSizes"
      :layout="resolvedLayout"
      @update:current-page="$emit('update:currentPage', $event)"
      @update:page-size="$emit('update:pageSize', $event)"
      @current-change="$emit('current-change', $event)"
      @size-change="$emit('size-change', $event)"
    />
  </div>
</template>
