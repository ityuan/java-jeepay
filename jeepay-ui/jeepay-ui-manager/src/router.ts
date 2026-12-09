import Login from './views/user/Login.vue'
import '@shared/styles/nprogress.less'
import { createConsoleRouter } from '@shared/router/createConsoleRouter'
import { useUserStore } from '@/store/modules/user'
import jeepayStorageWrapper from '@/utils/jeepayStorageWrapper'
import { generatorDynamicRouter } from '@/router/generator-routers'

export default createConsoleRouter({
  loginComponent: Login,
  loadNotFound: () => import('@/views/exception/404.vue'),
  useUserStore,
  storage: jeepayStorageWrapper,
  generateRoutes: generatorDynamicRouter,
})
