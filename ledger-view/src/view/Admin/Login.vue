<template>
  <div class="login-page">
    <div class="login-panel">
      <div class="login-brand">
        <span class="login-brand__mark">L</span>
        <div class="login-brand__text">
          <strong>LemonLedger</strong>
          <small>后台管理 · 登录</small>
        </div>
      </div>
      <p class="login-tip">给成衣厂的账，一本就够。</p>

      <el-form ref="formRef" :model="form" :rules="rules" @submit.prevent>
        <el-form-item prop="username">
          <el-input
            v-model="form.username"
            placeholder="账号"
            size="large"
            :prefix-icon="User"
            clearable
            @keyup.enter="handleLogin"
          />
        </el-form-item>
        <el-form-item prop="password">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="密码"
            size="large"
            :prefix-icon="Lock"
            show-password
            @keyup.enter="handleLogin"
          />
        </el-form-item>
        <el-button type="primary" size="large" class="login-submit" :loading="loading" @click="handleLogin">
          登 录
        </el-button>
      </el-form>

      <RouterLink to="/" class="login-back">← 返回生产中心</RouterLink>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Lock, User } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { request } from '../../base/request.js'

const router = useRouter()
const route = useRoute()
const formRef = ref()
const loading = ref(false)

const form = reactive({
  username: '',
  password: ''
})

const rules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

/**
 * 登录：成功后存 token 和用户信息，跳回原来的页面（redirect），
 * 没有 redirect 就去看板。
 */
async function handleLogin() {
  if (loading.value) {
    return
  }
  try {
    await formRef.value.validate()
  } catch {
    return
  }

  loading.value = true
  try {
    const res = await request({ url: '/admin/auth/login', method: 'post', data: form })
    const body = res.data
    if (body.status !== 200) {
      ElMessage.error(body.message || '登录失败，请重试')
      return
    }
    localStorage.setItem('lemon-token', body.data.tokenValue)
    localStorage.setItem('lemon-user', JSON.stringify(body.data.user))
    ElMessage.success('登录成功')

    const redirect = route.query.redirect
    const target = typeof redirect === 'string' && redirect.startsWith('/admin') ? redirect : '/admin/dashboard'
    router.replace(target)
  } catch (error) {
    // 网络错误 / 超时才会走到这里；登录失败本身是 HTTP 200 + 业务码
    ElMessage.error(error?.message || '登录失败，请检查网络后重试')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  height: 100%;
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, var(--brand-1), var(--brand-2));
}

.login-panel {
  width: min(400px, calc(100vw - 32px));
  background: #ffffff;
  border-radius: 14px;
  padding: 36px 32px 24px;
  box-shadow: 0 20px 50px rgba(20, 45, 100, 0.25);
}

.login-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 6px;
}

.login-brand__mark {
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 11px;
  background: linear-gradient(135deg, var(--brand-1), var(--brand-2));
  color: #fff;
  font-size: 20px;
  font-weight: 700;
  box-shadow: 0 6px 14px rgba(63, 124, 255, 0.28);
}

.login-brand__text {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
}

.login-brand__text strong {
  font-size: 18px;
  color: var(--text-primary);
}

.login-brand__text small {
  font-size: 12.5px;
  color: #8a97ad;
}

.login-tip {
  margin: 0 0 20px;
  font-size: 13px;
  color: #8a97ad;
}

.login-submit {
  width: 100%;
}

.login-back {
  display: block;
  margin-top: 16px;
  text-align: center;
  font-size: 13px;
  color: #8a97ad;
  text-decoration: none;
}

.login-back:hover {
  color: var(--brand-1);
}
</style>
