import { createWebHistory, createRouter } from 'vue-router'
import { getCurrentRole, getToken } from '../base/auth.js'

const routes = [
  {
    path: '/login',
    component: () => import('../view/Home/Login.vue'),
    meta: {
      title: '登录'
    }
  },
  {
    path: '/',
    component: () => import('../view/Home/Home.vue'),
    meta: {
      requiresAuth: true
    }
  },
  {
    path: '/workOrder',
    component: () => import('../view/Home/JobWorkOrder.vue'),
    meta: {
      requiresAuth: true
    }
  },
  {
    path: '/samples',
    component: () => import('../view/Home/StyleSamples.vue'),
    meta: {
      requiresAuth: true
    }
  },
  {
    path: '/admin/login',
    component: () => import('../view/Admin/Login.vue'),
    meta: {
      title: '登录'
    }
  },
  {
    path: '/admin',
    component: () => import('../view/Admin/Admin.vue'),
    redirect: '/admin/dashboard',
    meta: {
      requiresAuth: true
    },
    children: [
      {
        path: 'dashboard',
        component: () => import('../view/Admin/AdminComponent/Dashboard.vue'),
        meta: {
          title: '数据看板',
          desc: '账单、工资、毛利和对账差额一屏看完，先看这里再决定去处理什么。'
        }
      },
      {
        path: 'jobList',
        component: () => import('../view/Admin/AdminComponent/Employee.vue'),
        meta: {
          title: '员工档案',
          desc: '维护员工姓名与工作方式；误删的记录会进入「删除」状态，可随时切回来查看。'
        }
      },
      {
        path: 'factoryList',
        component: () => import('../view/Admin/AdminComponent/FactoryList.vue'),
        meta: {
          title: '成衣厂档案',
          desc: '维护合作成衣厂的基础信息，账单和毛利都按厂名归集。'
        }
      },
      {
        path: 'factoryBillList',
        component: () => import('../view/Admin/AdminComponent/FactoryBill.vue'),
        meta: {
          title: '成衣厂账单',
          desc: '按厂、床号、款式和日期查账；这里的数量与金额会直接进入毛利统计。'
        }
      },
      {
        path: 'grossProfit',
        component: () => import('../view/Admin/AdminComponent/GrossProfit.vue'),
        meta: {
          title: '毛利统计',
          desc: '账单收入减去工资支出，按成衣厂汇总；不选日期时默认看本月 1 号到今天。'
        }
      },
      {
        path: 'reconcile',
        component: () => import('../view/Admin/AdminComponent/Reconcile.vue'),
        meta: {
          title: '数量对账',
          desc: '把成衣厂报的账单数量和员工认领数量放在一起对比；不选日期时默认看本月 1 号到今天。'
        }
      },
      {
        path: 'settlement',
        component: () => import('../view/Admin/AdminComponent/Settlement.vue'),
        meta: {
          title: '货款结算',
          desc: '生成结算时自动留快照，在这里按快照导出 Excel、登记已付金额与结清状态。'
        }
      },
      {
        path: 'moldFeeList',
        component: () => import('../view/Admin/AdminComponent/MoldFee.vue'),
        meta: {
          title: '模具费用',
          desc: '按成衣厂记录开模费用，生成结算时自动带上；模具图片也在这里留档。'
        }
      },
      {
        path: 'employeeRank',
        component: () => import('../view/Admin/AdminComponent/EmployeeRank.vue'),
        meta: {
          title: '员工产量排行',
          desc: '谁做得多、谁做得值钱，按员工看这段时间的产出。'
        }
      },
      {
        path: 'audit',
        component: () => import('../view/Admin/AdminComponent/Audit.vue'),
        meta: {
          title: '操作审计',
          desc: '查看财务变更与后台登录的只追加审计轨迹。'
        }
      },
      {
        path: 'backup',
        component: () => import('../view/Admin/AdminComponent/Backup.vue'),
        meta: {
          title: '数据库备份',
          desc: '每天凌晨自动备份，这里能看到备份文件和最近一次的时间。'
        }
      },
      {
        path: 'factoryStyleList',
        component: () => import('../view/Admin/AdminComponent/FactoryStyle.vue'),
        meta: {
          title: '成衣厂款式',
          desc: '款式编号和样板图片统一在这里维护，计件单价只引用款式。'
        }
      },
      {
        path: 'factoryPieceRateList',
        component: () => import('../view/Admin/AdminComponent/FactoryPieceRate.vue'),
        meta: {
          title: '成衣厂计件单价',
          desc: '一个款式 + 工作类型对应一个厂价，账单金额就按这里的单价计算。'
        }
      },
      {
        path: 'jobPieceRateList',
        component: () => import('../view/Admin/AdminComponent/JobPieceRate.vue'),
        meta: {
          title: '员工计件单价',
          desc: '按工作方式 + 工作类型维护员工工价，工资核算直接取这份数据。'
        }
      },
      {
        path: 'jobCategoryList',
        component: () => import('../view/Admin/AdminComponent/JobCategory.vue'),
        meta: {
          title: '工种',
          desc: '工作类型是账单、单价和工单共用的字典，新增后立即出现在下拉框里。'
        }
      },
      {
        path: 'jobModeList',
        component: () => import('../view/Admin/AdminComponent/JobMode.vue'),
        meta: {
          title: '加工方式',
          desc: '工作方式用于区分压花、刮胶等计件口径，和员工计件单价绑定。'
        }
      },
      {
        path: 'profile',
        component: () => import('../view/Admin/Profile.vue'),
        meta: {
          title: '个人中心',
          desc: '查看账号信息，修改登录密码。'
        }
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

/**
 * 登录守卫：
 * - 前台（工单总览 / 认领 / 压花图片）未登录跳 /login，员工和管理员都可进入；
 * - 后台未登录跳 /admin/login，仅管理员角色可进入；
 * - 已登录访问登录页时回到对应入口。
 */
router.beforeEach((to, from, next) => {
  const token = getToken()
  const role = getCurrentRole()
  const authed = Boolean(token && role)
  const adminArea = to.path === '/admin' || to.path.startsWith('/admin/')

  if (to.path === '/admin/login') {
    if (authed && role === 'admin') {
      next('/admin/dashboard')
    } else {
      next()
    }
    return
  }

  if (to.path === '/login') {
    if (authed) {
      next('/')
    } else {
      next()
    }
    return
  }

  if (to.matched.some(record => record.meta.requiresAuth)) {
    if (!authed) {
      next({ path: adminArea ? '/admin/login' : '/login', query: { redirect: to.fullPath } })
      return
    }
    if (adminArea && role !== 'admin') {
      next('/')
      return
    }
  }
  next()
})

export default router
