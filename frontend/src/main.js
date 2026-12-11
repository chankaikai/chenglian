import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import * as Icons from '@element-plus/icons-vue'
import App from './App.vue'
import router from './router'
import './styles/glass.css'
import './styles/liquid.css'
import './styles/std.css'
import './styles/menuPopup.css'
import './styles/print.css'
import 'flag-icons/css/flag-icons.min.css'
import { loadLocal } from './utils/theme'
import { loadLg } from './utils/liquidGlass'
import { loadLite } from './utils/lite'
import { loadDensity } from './utils/density'
import { loadMobileTable } from './utils/mobileTable'
import { loadBrand } from './stores/brand'
import { startDomI18n } from './utils/domI18n'
import zhCn from 'element-plus/es/locale/lang/zh-cn'

loadLocal()
loadLite()
loadDensity()
loadMobileTable()
loadLg()
const app = createApp(App)
Object.entries(Icons).forEach(([k, c]) => app.component(k, c))
app.use(createPinia()).use(router).use(ElementPlus, { locale: zhCn }).mount('#app')
startDomI18n()
loadBrand()
