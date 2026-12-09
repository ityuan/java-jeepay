import { createRouter, createWebHistory } from 'vue-router'
import NProgress from 'nprogress'

// 认证与业务路由由各平台注入，共享模块负责导航生命周期。
export function createConsoleRouter(options: {
  loginComponent: any
  loadNotFound: () => Promise<any>
  useUserStore: () => any
  storage: { getToken: () => any; cleanToken: () => void }
  generateRoutes: () => Promise<any>
}) {
  const useUserStore = options.useUserStore
  const jeepayStorageWrapper = options.storage
  const generatorDynamicRouter = options.generateRoutes
  NProgress.configure({ showSpinner: false })

  const rootRoute: any = [
    { name: 'login', path: '/login', component: options.loginComponent },
    {
      name: 'not-found',
      path: '/:pathMatch(.*)*',
      component: options.loadNotFound,
    },
  ]

  const router = createRouter({
    history: createWebHistory(),
    routes: rootRoute,
  })

  // 路由守卫
  const allowList = ['login', 'register', 'registerResult'] // no redirect allowList
  const loginRoutePath = '/login'
  let dynamicRoutesReady = false

  // 路由守卫 // eslint-disable-next-line @typescript-eslint/no-explicit-any
  router.beforeEach(async (to) => {
    NProgress.start()
    // 如果在免登录页面则直接放行
    if (allowList.includes(to.name)) {
      // 在免登录名单，直接进入
      NProgress.done()
      return true
    }

    // 不包含Token 则直接跳转到登录页面
    if (!jeepayStorageWrapper.getToken()) {
      NProgress.done()
      return { path: loginRoutePath, query: { redirect: to.fullPath } }
    }

    // 以下为包含Token的情况
    // 如果用户信息不存在， 则重新获取 [用户登录成功 & 强制刷新浏览器时 会执行该函数]
    if (!dynamicRoutesReady) {
      try {
        if (!useUserStore().userInfo.sysUserId) {
          await useUserStore().refUserInfo()
        }
        const resRouter = await generatorDynamicRouter()
        router.addRoute(resRouter[0])
        dynamicRoutesReady = true
        // 注册完成后重新匹配目标地址，保留查询参数与锚点。
        return { path: to.path, query: to.query, hash: to.hash, replace: true }
      } catch (error) {
        jeepayStorageWrapper.cleanToken()
        NProgress.done()
        return { path: loginRoutePath, query: { redirect: to.fullPath } }
      }
    }
    return true
  })

  // 之后处理
  router.afterEach(() => {
    NProgress.done()
  })

  router.onError(() => {
    NProgress.done()
  })

  return router
}
