import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'

// 样式引入顺序:tokens(变量) → reset → common(全局类)
import './styles/tokens.scss'
import './styles/reset.scss'
import './styles/common.scss'

const app = createApp(App)
app.use(createPinia())
app.use(router)
app.mount('#app')
