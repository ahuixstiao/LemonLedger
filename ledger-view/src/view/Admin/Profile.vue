<template>
  <div class="admin-page">
    <AdminPageHeader
      title="个人中心"
      desc="查看当前账号信息，修改登录密码。改完密码需要重新登录。"
    />

    <div class="filter-card">
      <div class="profile-block">
        <p class="profile-block__title">账号信息</p>
        <div class="profile-info" v-if="userInfo">
          <div class="profile-info__row">
            <span class="profile-info__label">昵称</span>
            <span class="profile-info__value">{{ userInfo.nickname || '—' }}</span>
          </div>
          <div class="profile-info__row">
            <span class="profile-info__label">登录账号</span>
            <span class="profile-info__value">{{ userInfo.username }}</span>
          </div>
          <div class="profile-info__row">
            <span class="profile-info__label">角色</span>
            <span class="profile-info__value">{{ userInfo.role === 'admin' ? '管理员' : userInfo.role }}</span>
          </div>
        </div>
      </div>
    </div>

    <div class="filter-card">
      <div class="profile-block">
        <p class="profile-block__title">修改密码</p>
        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-width="96px"
          class="profile-form"
          @submit.prevent="submit"
        >
          <el-form-item label="旧密码" prop="oldPassword">
            <el-input
              v-model="form.oldPassword"
              type="password"
              show-password
              placeholder="请输入当前登录密码"
            />
          </el-form-item>
          <el-form-item label="新密码" prop="newPassword">
            <el-input
              v-model="form.newPassword"
              type="password"
              show-password
              placeholder="6~32 位，建议字母加数字"
            />
          </el-form-item>
          <el-form-item label="确认新密码" prop="confirmPassword">
            <el-input
              v-model="form.confirmPassword"
              type="password"
              show-password
              placeholder="再输一遍新密码"
            />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="submitting" @click="submit">保存修改</el-button>
          </el-form-item>
        </el-form>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AdminPageHeader from './AdminPageHeader.vue'
import { request } from '../../base/request.js'

const router = useRouter()

/** 当前登录人：本地缓存由顶栏恢复并写入，这里直接读。 */
const userInfo = computed(() => {
  try {
    const cached = localStorage.getItem('lemon-user')
    return cached ? JSON.parse(cached) : null
  } catch {
    return null
  }
})

const formRef = ref(null)
const submitting = ref(false)
const form = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

const rules = {
  oldPassword: [{ required: true, message: '请输入旧密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 32, message: '新密码长度需在 6~32 位之间', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再输一遍新密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== form.newPassword) {
          callback(new Error('两次输入的新密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ]
}

/** 提交修改：后端校验旧密码并登出当前会话，成功后清理本地并回登录页。 */
async function submit() {
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    const res = await request({
      url: '/admin/auth/changePassword',
      method: 'post',
      data: {
        oldPassword: form.oldPassword,
        newPassword: form.newPassword
      }
    })
    ElMessage.success(res.message || '密码修改成功，请重新登录')
    localStorage.removeItem('lemon-token')
    localStorage.removeItem('lemon-user')
    setTimeout(() => {
      router.replace('/admin/login')
    }, 1200)
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.profile-block {
  padding: 6px 2px;
}

.profile-block__title {
  margin: 0 0 16px;
  font-size: 16px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.profile-info {
  max-width: 640px;
}

.profile-info__row {
  display: flex;
  align-items: center;
  padding: 10px 0;
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.profile-info__row:last-child {
  border-bottom: none;
}

.profile-info__label {
  width: 96px;
  flex-shrink: 0;
  font-size: 14px;
  color: var(--el-text-color-secondary);
}

.profile-info__value {
  font-size: 14px;
  color: var(--el-text-color-primary);
}

.profile-form {
  max-width: 440px;
  margin-top: 8px;
}
</style>
