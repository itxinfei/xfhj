import { createApp } from 'vue'
import { createPinia } from 'pinia'
import Antd from 'ant-design-vue'
import 'ant-design-vue/dist/reset.css'

import App from './App.vue'
import router from './router'
import { permission } from './directives/permission'
import { setupDemo } from './demo/install-demo'
import './styles/main.less'

// 装配演示模式：接管请求层、清旧令牌、铺水印；生产构建 isDemo=false 时整段 no-op
setupDemo()

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(Antd)
app.directive('permission', permission)

app.mount('#app')
