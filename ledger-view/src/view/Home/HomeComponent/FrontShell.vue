<template>
  <div class="front-shell">
    <header class="front-topbar">
      <router-link class="front-brand" to="/">
        <span class="front-brand-mark">L</span>
        <span class="front-brand-text">
          <strong>LemonLedger</strong>
          <small>生产中心</small>
        </span>
      </router-link>

      <nav class="front-nav">
        <router-link
          v-for="item in navItems"
          :key="item.path"
          :to="item.path"
          class="front-nav-item"
          :class="{ 'is-current': isCurrent(item.path) }"
        >
          {{ item.label }}
        </router-link>
      </nav>

      <div class="front-topbar-user">
        <span class="front-topbar-meta">{{ today }}</span>
        <RouterLink v-if="isAdmin" to="/admin/dashboard" class="front-back-admin">
          <el-icon><Back /></el-icon>
          <span>进入后台</span>
        </RouterLink>
        <el-dropdown v-if="userInfo" trigger="click" @command="handleUserCommand">
          <span class="front-user">
            <el-icon class="front-user__icon"><UserFilled /></el-icon>
            <span class="front-user__name">{{ userInfo.nickname || userInfo.username }}</span>
            <span class="front-user__role">{{ roleLabel }}</span>
            <el-icon class="front-user__arrow"><ArrowDown /></el-icon>
          </span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="logout">
                <el-icon><SwitchButton /></el-icon>退出登录
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </header>

    <main class="front-content">
      <slot />
    </main>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowDown, Back, SwitchButton, UserFilled } from '@element-plus/icons-vue'
import { ElMessageBox } from 'element-plus'
import { request } from '../../../base/request.js'
import { clearLoginSession, getCurrentUser, isAdminRole } from '../../../base/auth.js'

const route = useRoute()
const router = useRouter()
const userInfo = ref(getCurrentUser())
const isAdmin = computed(() => isAdminRole(userInfo.value?.role))

const navItems = [
  { label: '工单总览', path: '/' },
  { label: '认领工单', path: '/workOrder' },
  { label: '压花图片', path: '/samples' }
]

const currentPath = computed(() => route.path)

const isCurrent = path => (path === '/' ? currentPath.value === '/' : currentPath.value.startsWith(path))

const today = new Date().toLocaleDateString('zh-CN', {
  year: 'numeric',
  month: 'long',
  day: 'numeric',
  weekday: 'long'
})

const roleLabel = computed(() => (userInfo.value?.role === 'admin' ? '管理员' : '员工'))

async function handleUserCommand(command) {
  if (command !== 'logout') {
    return
  }
  try {
    await ElMessageBox.confirm('确定退出当前账号吗？', '退出登录', {
      type: 'warning',
      confirmButtonText: '退出',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await request({ url: '/emp/auth/logout', method: 'post' })
  } catch {
    // 登录态可能已过期，本地仍然清理并回到登录页
  }
  clearLoginSession()
  router.replace('/login')
}
</script>
