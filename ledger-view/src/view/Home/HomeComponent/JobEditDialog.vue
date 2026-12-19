<template>
  <el-dialog
    :model-value="visible"
    :title="dialogMode === 0 ? '添加工作记录' : dialogMode === 1 ? '修改工作记录' : ''"
    width="460px"
    class="app-dialog"
    @update:model-value="val => $emit('update:visible', val)"
  >
    <div v-if="isEdit" class="edit-hint">已认领的记录只能修改「数量」和「工作方式」，其余字段按原记录锁定，不能改动。</div>
    <el-form ref="jobInfoFormRef" :model="jobInfo" :rules="jobRules" label-position="top">
      <el-form-item label="员工姓名" prop="employeeId">
        <el-select
          filterable
          v-model="jobInfo.employeeId"
          placeholder="请选择员工姓名"
          :disabled="isEdit"
          @change="val => $emit('employee-change', val)"
        >
          <el-option v-for="item in employeeList" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="成衣厂" prop="factoryId">
        <el-select filterable v-model="jobInfo.factoryId" placeholder="请选择成衣厂" :disabled="isEdit">
          <el-option v-for="item in factoryList" :key="item.id" :label="item.factoryName" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="床号" prop="number">
        <el-input v-model="jobInfo.number" autocomplete="off" placeholder="请输入床号" type="text" :disabled="isEdit" />
      </el-form-item>
      <el-form-item label="工作类型" prop="categoryId">
        <el-select v-model="jobInfo.categoryId" placeholder="请选择工作类型" :disabled="isEdit">
          <el-option v-for="item in categoryList" :key="item.id" :label="item.category" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="款式编号" prop="styleNumber">
        <el-input v-model="jobInfo.styleNumber" autocomplete="off" placeholder="请输入款式编号" type="text" :disabled="isEdit" />
      </el-form-item>
      <el-form-item v-if="isEdit" label="工作方式" prop="modeId">
        <el-select v-model="jobInfo.modeId" placeholder="请选择工作方式">
          <el-option v-for="item in modeList" :key="item.id" :label="item.mode" :value="item.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="数量" prop="quantity">
        <el-input v-model="jobInfo.quantity" autocomplete="off" placeholder="请输入数量" type="text" />
      </el-form-item>
      <el-form-item label="工作日期" prop="createdDate">
        <el-date-picker
          :editable="false"
          :disabled="isEdit"
          v-model="jobInfo.createdDate"
          type="date"
          format="YYYY/MM/DD"
          value-format="YYYY-MM-DD"
          placeholder="工作记录日期"
          style="width: 100%"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <div class="dialog-footer">
        <el-button @click="handleCancel">取消</el-button>
        <el-button type="primary" :loading="loading" @click="handleSubmit">
          {{ dialogMode === 0 ? '新增' : '修改' }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { reactive, ref, computed } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps({
  visible: { type: Boolean, default: false },
  dialogMode: { type: Number, default: 0 },
  loading: { type: Boolean, default: false },
  jobInfo: { type: Object, required: true },
  employeeList: { type: Array, default: () => [] },
  factoryList: { type: Array, default: () => [] },
  categoryList: { type: Array, default: () => [] },
  modeList: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:visible', 'submit', 'cancel', 'employee-change'])

const jobInfoFormRef = ref()

const isEdit = computed(() => props.dialogMode === 1)

const positiveIntegerRule = { pattern: /^[1-9]\d*$/, message: '请输入大于 0 的整数', trigger: 'blur' }

const jobRules = reactive({
  employeeId: [{ required: true, message: '请选择员工姓名', trigger: 'blur' }],
  factoryId: [{ required: true, message: '请选择厂名', trigger: 'blur' }],
  categoryId: [{ required: true, message: '请选择工作类型', trigger: 'blur' }],
  number: [{ required: true, message: '请输入床号', trigger: 'blur' }],
  styleNumber: [{ required: true, message: '请输入款式编号', trigger: 'blur' }],
  modeId: [{ required: true, message: '请选择工作方式', trigger: 'change' }],
  quantity: [{ required: true, message: '请输入数量', trigger: 'blur' }, positiveIntegerRule],
  createdDate: [{ required: true, message: '请选择工作日期', trigger: 'blur' }]
})

const handleSubmit = async () => {
  if (!jobInfoFormRef.value) return
  await jobInfoFormRef.value.validate(valid => {
    if (valid) {
      emit('submit')
    } else {
      ElMessage.error('请检查是否填写正确')
    }
  })
}

const handleCancel = () => {
  jobInfoFormRef.value?.clearValidate()
  emit('cancel')
  emit('update:visible', false)
}
</script>

<style scoped>
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
}

.dialog-footer :deep(.el-button + .el-button) {
  margin-left: 0;
}

.edit-hint {
  margin-bottom: 14px;
  padding: 8px 12px;
  border-radius: 8px;
  background: #fff7e6;
  color: #b45309;
  font-size: 13px;
  line-height: 1.5;
}

:deep(.el-date-editor.el-input) {
  width: 100%;
}

@media (max-width: 960px) {
  :deep(.el-dialog__body) {
    max-height: 66vh;
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
  }
}
</style>
