<template>
  <div class="record-actions" role="group" aria-label="记录操作">
    <button type="button" class="record-action record-action--edit" @click="$emit('edit')">
      <el-icon class="record-action__icon" aria-hidden="true"><EditPen /></el-icon>
      <span>编辑</span>
    </button>
    <button type="button" class="record-action record-action--delete" @click="$emit('delete')">
      <el-icon class="record-action__icon" aria-hidden="true"><Delete /></el-icon>
      <span>删除</span>
    </button>
  </div>
</template>

<script setup>
import { Delete, EditPen } from '@element-plus/icons-vue'

defineEmits(['edit', 'delete'])
</script>

<style scoped>
.record-actions {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  vertical-align: middle;
}

.record-action {
  appearance: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-width: 68px;
  height: 34px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: 10px;
  font-family: inherit;
  font-size: 13px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  cursor: pointer;
  user-select: none;
  transition: background-color 0.18s ease, border-color 0.18s ease, color 0.18s ease,
    box-shadow 0.18s ease, transform 0.18s ease;
}

.record-action__icon {
  flex: none;
  width: 14px;
  height: 14px;
  font-size: 14px;
}

.record-action--edit {
  color: #245bd4;
  background: #eef4ff;
  border-color: #cfdefc;
  box-shadow: 0 1px 2px rgba(47, 103, 223, 0.08);
}

.record-action--edit:hover {
  color: #1849ba;
  background: #e1edff;
  border-color: #a9c8ff;
  box-shadow: 0 4px 10px rgba(47, 103, 223, 0.16);
  transform: translateY(-1px);
}

.record-action--edit:active {
  color: #153fa3;
  background: #d5e5ff;
  box-shadow: none;
  transform: translateY(0);
}

.record-action--delete {
  color: #c93636;
  background: #fff3f1;
  border-color: #ffd7d2;
  box-shadow: 0 1px 2px rgba(201, 54, 54, 0.07);
}

.record-action--delete:hover {
  color: #b42318;
  background: #ffe7e3;
  border-color: #ffbeb5;
  box-shadow: 0 4px 10px rgba(201, 54, 54, 0.14);
  transform: translateY(-1px);
}

.record-action--delete:active {
  color: #991b12;
  background: #ffdad4;
  box-shadow: none;
  transform: translateY(0);
}

.record-action--edit:focus-visible {
  outline: none;
  border-color: #76a6ff;
  box-shadow: 0 0 0 3px rgba(63, 124, 255, 0.24);
}

.record-action--delete:focus-visible {
  outline: none;
  border-color: #f58a80;
  box-shadow: 0 0 0 3px rgba(240, 68, 56, 0.2);
}

@media (max-width: 768px) {
  .record-actions {
    gap: 8px;
  }

  .record-action {
    min-width: 74px;
    height: 38px;
    padding: 0 13px;
    gap: 6px;
    font-size: 13.5px;
  }

  .record-action__icon {
    width: 15px;
    height: 15px;
    font-size: 15px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .record-action {
    transition: none;
  }

  .record-action:hover {
    transform: none;
  }
}
</style>
