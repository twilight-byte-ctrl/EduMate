import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import 'element-plus/dist/index.css'
import '@/styles/index.css'

import App from './App.vue'
import router from './router'

const app = createApp(App)

for (const [name, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(name, component)
}

app.use(ElementPlus, { locale: zhCn })
app.use(router)

// 401 统一登出：由 axios 拦截器派发
window.addEventListener('edumate:unauthorized', () => {
  if (router.currentRoute.value.path === '/login') return
  router.replace({
    path: '/login',
    query: { redirect: router.currentRoute.value.fullPath }
  })
})

app.mount('#app')