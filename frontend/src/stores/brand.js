import { reactive } from 'vue'
import http from '../api/http'

/** 公司品牌（Logo 与名称）。没设置时用系统自带标志。 */
export const brand = reactive({ logo: null, name: null, loaded: false })
export async function loadBrand() {
  try {
    const d = await http.get('/auth/brand', { silent: true })
    brand.logo = d?.logo || null; brand.name = d?.name || null
  } catch { /* 取不到就用默认标志 */ }
  brand.loaded = true
}
