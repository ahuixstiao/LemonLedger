<template>
  <div class="admin-shell">
    <aside class="admin-sidebar">
      <RouterLink to="/admin/factoryBillList" class="admin-brand">
        <span class="admin-brand__mark">L</span>
        <span class="admin-brand__text">
          <strong>LemonLedger</strong>
          <small>后台管理</small>
        </span>
      </RouterLink>

      <nav class="admin-nav" aria-label="后台菜单">
        <div v-for="group in menuGroups" :key="group.title" class="admin-nav__group">
          <p class="admin-nav__label">{{ group.title }}</p>
          <RouterLink
            v-for="item in group.items"
            :key="item.path"
            :to="item.path"
            class="admin-nav__item"
            :class="{ 'is-active': activeMenu === item.path }"
          >
            <el-icon class="admin-nav__icon">
              <component :is="item.icon" />
            </el-icon>
            <span>{{ item.label }}</span>
          </RouterLink>
        </div>
      </nav>

      <RouterLink to="/" class="admin-back">
        <el-icon><Back /></el-icon>
        <span>返回生产中心</span>
      </RouterLink>
    </aside>

    <div class="admin-main">
      <header class="admin-topbar">
        <div class="admin-breadcrumb">
          <span class="admin-breadcrumb__root">后台管理</span>
          <el-icon class="admin-breadcrumb__sep"><ArrowRight /></el-icon>
          <span class="admin-breadcrumb__current">{{ currentTitle }}</span>
        </div>
        <div class="admin-topbar__meta">
          <span class="admin-date">{{ todayText }}</span>
          <el-dropdown v-if="userInfo" trigger="click" @command="handleUserCommand">
            <span class="admin-user">
              <el-icon class="admin-user__icon"><UserFilled /></el-icon>
              <span class="admin-user__name">{{ userInfo.nickname || userInfo.username }}</span>
              <el-icon class="admin-user__arrow"><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon>个人中心
                </el-dropdown-item>
                <el-dropdown-item command="logout">
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="admin-content">
        <RouterView />
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { request } from '../../base/request.js'
import {
  ArrowDown,
  ArrowRight,
  Back,
  Collection,
  CollectionTag,
  Coin,
  DataAnalysis,
  DataBoard,
  Document,
  Money,
  OfficeBuilding,
  Operation,
  PriceTag,
  Suitcase,
  SwitchButton,
  Tickets,
  TrendCharts,
  Trophy,
  User,
  UserFilled
} from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()

/** 当前登录人：先读本地缓存，没有就向后端 /admin/auth/me 要。 */
const userInfo = ref(null)

/**
 * 菜单按业务分组：看数据的、记账单的、定工价的、填档案的，最后是系统。
 * 名字要和页面大标题一致：工作类型 → 工种（小花/裤页等花型部位），
 * 工作方式 → 加工方式（压花/刮胶），结算的是货款而不是件数。
 */
const menuGroups = [
  {
    title: '统计看板',
    items: [
      { label: '数据看板', path: '/admin/dashboard', icon: DataBoard },
      { label: '毛利统计', path: '/admin/grossProfit', icon: TrendCharts },
      { label: '员工产量排行', path: '/admin/employeeRank', icon: Trophy }
    ]
  },
  {
    title: '账单往来',
    items: [
      { label: '成衣厂账单', path: '/admin/factoryBillList', icon: Tickets },
      { label: '数量对账', path: '/admin/reconcile', icon: DataAnalysis },
      { label: '货款结算', path: '/admin/settlement', icon: Money },
      { label: '模具费用', path: '/admin/moldFeeList', icon: Suitcase }
    ]
  },
  {
    title: '款式与工价',
    items: [
      { label: '成衣厂款式', path: '/admin/factoryStyleList', icon: Collection },
      { label: '成衣厂计件单价', path: '/admin/factoryPieceRateList', icon: PriceTag },
      { label: '员工计件单价', path: '/admin/jobPieceRateList', icon: Money }
    ]
  },
  {
    title: '基础档案',
    items: [
      { label: '员工档案', path: '/admin/jobList', icon: User },
      { label: '成衣厂档案', path: '/admin/factoryList', icon: OfficeBuilding },
      { label: '工种', path: '/admin/jobCategoryList', icon: CollectionTag },
      { label: '加工方式', path: '/admin/jobModeList', icon: Operation }
    ]
  },
  {
    title: '系统',
    items: [
      { label: '数据库备份', path: '/admin/backup', icon: Coin },
      { label: '操作审计', path: '/admin/audit', icon: Document }
    ]
  }
]

/** 根据当前路由高亮后台菜单，避免默认高亮与实际页面不一致。 */
const activeMenu = computed(() => {
  if (route.path === '/admin') return '/admin/factoryBillList'
  return route.path
})

const currentTitle = computed(() => route.meta?.title || '后台管理')

const todayText = computed(() =>
  new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    weekday: 'long'
  }).format(new Date())
)

/**
 * 恢复登录人信息：localStorage 有缓存就用，没有（换浏览器/清了缓存但 token 还在）就向后端要。
 */
onMounted(async () => {
  const cached = localStorage.getItem('lemon-user')
  if (cached) {
    try {
      userInfo.value = JSON.parse(cached)
    } catch {
      userInfo.value = null
    }
  }
  if (!userInfo.value) {
    try {
      const res = await request({ url: '/admin/auth/me' })
      if (res.data.status === 200) {
        userInfo.value = res.data.data
        localStorage.setItem('lemon-user', JSON.stringify(res.data.data))
      }
    } catch {
      // 401 由请求拦截器统一跳登录页，这里不重复处理
    }
  }
})

/**
 * 退出登录：确认后调后端注销，再清本地登录态回登录页。
 */
async function handleUserCommand(command) {
  if (command === 'profile') {
    router.push('/admin/profile')
    return
  }
  if (command !== 'logout') {
    return
  }
  try {
    await ElMessageBox.confirm('确定退出登录吗？', '提示', {
      type: 'warning',
      confirmButtonText: '退出',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await request({ url: '/admin/auth/logout', method: 'post' })
  } catch {
    // 登录态已经失效也要继续本地清理
  }
  localStorage.removeItem('lemon-token')
  localStorage.removeItem('lemon-user')
  router.replace('/admin/login')
}
</script>

<style scoped>
.admin-shell {
  height: 100%;
  display: flex;
  background: #f5f7fb;
  color: var(--text-primary);
}

/* ---------- 侧边栏 ---------- */
.admin-sidebar {
  width: 236px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 18px 14px;
  background: #ffffff;
  border-right: 1px solid #e9eef7;
  overflow-y: auto;
}

.admin-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 2px 6px 6px;
  text-decoration: none;
  color: inherit;
}

.admin-brand__mark {
  width: 34px;
  height: 34px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: 10px;
  background: linear-gradient(135deg, var(--brand-1), var(--brand-2));
  color: #fff;
  font-size: 17px;
  font-weight: 700;
  box-shadow: 0 6px 14px rgba(63, 124, 255, 0.28);
}

.admin-brand__text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.admin-brand__text strong {
  font-size: 15px;
  letter-spacing: -0.01em;
}

.admin-brand__text small {
  font-size: 11px;
  color: #8a97ad;
}

.admin-nav {
  display: flex;
  flex-direction: column;
  gap: 14px; /* 五组菜单：组间距略收紧，900 高的屏幕刚好不用滚动 */
}

.admin-nav__group {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.admin-nav__label {
  margin: 0 0 4px;
  padding: 0 12px;
  font-size: 11px;
  letter-spacing: 0.08em;
  color: #9aa7bd;
}

.admin-nav__item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  border-radius: 9px;
  font-size: 13.5px;
  color: #4b5b7a;
  text-decoration: none;
  transition: background-color 0.18s ease, color 0.18s ease;
}

.admin-nav__item:hover {
  background: #f5f8ff;
  color: #2f67df;
}

.admin-nav__item.is-active {
  background: #eef4ff;
  color: #2f67df;
  font-weight: 600;
}

.admin-nav__icon {
  font-size: 16px;
}

.admin-back {
  margin-top: auto;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 12px 2px;
  border-top: 1px solid #eef2f8;
  font-size: 13px;
  color: #8a97ad;
  text-decoration: none;
}

.admin-back:hover {
  color: var(--brand-1);
}

/* ---------- 主区域 ---------- */
.admin-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.admin-topbar {
  height: 56px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 0 24px;
  background: rgba(255, 255, 255, 0.86);
  backdrop-filter: blur(8px);
  border-bottom: 1px solid #e9eef7;
}

.admin-breadcrumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #8a97ad;
}

.admin-breadcrumb__sep {
  font-size: 12px;
  color: #c2cbdb;
}

.admin-breadcrumb__current {
  color: var(--text-primary);
  font-weight: 600;
}

.admin-date {
  font-size: 12.5px;
  color: #8a97ad;
}

.admin-user {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-left: 14px;
  padding: 5px 10px;
  border-radius: 6px;
  font-size: 13px;
  color: var(--text-primary);
  cursor: pointer;
  outline: none;
}

.admin-user:hover {
  background: #eef4ff;
}

.admin-user__icon {
  font-size: 15px;
  color: var(--brand-1);
}

.admin-user__name {
  font-weight: 600;
}

.admin-user__arrow {
  font-size: 12px;
  color: #8a97ad;
}

.admin-content {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 20px 24px 28px;
}

/* ---------- 窄屏：侧边栏变顶部横向菜单 ---------- */
@media (max-width: 960px) {
  .admin-shell {
    flex-direction: column;
  }

  .admin-sidebar {
    width: auto;
    flex-direction: column;
    align-items: stretch;
    gap: 8px;
    padding: 10px 14px;
    border-right: none;
    border-bottom: 1px solid #e9eef7;
    overflow: visible;
  }

  .admin-brand {
    padding: 0 2px;
    margin-right: 0;
  }

  .admin-brand__text small,
  .admin-back,
  .admin-nav__label {
    display: none;
  }

  .admin-nav {
    flex-direction: row;
    flex-wrap: wrap;
    flex: none;
    gap: 6px;
    overflow: visible;
  }

  .admin-nav__group {
    flex-direction: row;
    flex-wrap: wrap;
    gap: 6px;
  }

  .admin-nav__item {
    padding: 8px 10px;
    white-space: nowrap;
  }

  .admin-topbar {
    display: none;
  }

  .admin-content {
    padding: 14px;
  }
}
</style>
