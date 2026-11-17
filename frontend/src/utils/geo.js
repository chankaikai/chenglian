import countries from 'i18n-iso-countries'
import zh from 'i18n-iso-countries/langs/zh.json'
import en from 'i18n-iso-countries/langs/en.json'
import ja from 'i18n-iso-countries/langs/ja.json'
import ko from 'i18n-iso-countries/langs/ko.json'
import es from 'i18n-iso-countries/langs/es.json'
import fr from 'i18n-iso-countries/langs/fr.json'
import de from 'i18n-iso-countries/langs/de.json'
import ru from 'i18n-iso-countries/langs/ru.json'
import pt from 'i18n-iso-countries/langs/pt.json'
import it from 'i18n-iso-countries/langs/it.json'
import ar from 'i18n-iso-countries/langs/ar.json'
import tr from 'i18n-iso-countries/langs/tr.json'
import vi from 'i18n-iso-countries/langs/vi.json'
import th from 'i18n-iso-countries/langs/th.json'
import id from 'i18n-iso-countries/langs/id.json'
import hi from 'i18n-iso-countries/langs/hi.json'
import pl from 'i18n-iso-countries/langs/pl.json'
import { regionData } from 'element-china-area-data'

;[zh, en, ja, ko, es, fr, de, ru, pt, it, ar, tr, vi, th, id, hi, pl].forEach((l) => countries.registerLocale(l))

/** 界面语言 → iso-countries 语言码 */
const L = { 'zh-CN': 'zh', 'zh-TW': 'zh', 'zh-HK': 'zh', 'zh-MO': 'zh' }

/** 全世界国家/地区（ISO 3166-1），按当前界面语言排序。返回 [{code, name}] */
export function countryList(locale) {
  const lang = L[locale] || locale
  const names = countries.getNames(lang, { select: 'official' })
  const rows = Object.entries(names).map(([code, name]) => ({ code, name: Array.isArray(name) ? name[0] : name }))
  return rows.sort((a, b) => a.name.localeCompare(b.name, lang))
}
export function countryName(code, locale) {
  const lang = L[locale] || locale
  return countries.getName(code, lang) || code
}

/** 中国省市区（行政区划代码标准）：[{value,label,children:[{value,label,children:[…]}]}]，label 即名称 */
export const CN_REGIONS = regionData

/** 世界主要银行 + 中国大陆常用银行；下拉可搜索，也可以自己输入没有列出的银行。 */
export const BANKS = [
  '中国工商银行 ICBC', '中国农业银行 ABC', '中国银行 Bank of China', '中国建设银行 CCB', '交通银行 BoCom', '中国邮政储蓄银行 PSBC',
  '招商银行 CMB', '中信银行 CITIC', '中国光大银行', '华夏银行', '中国民生银行', '广发银行', '平安银行', '上海浦东发展银行', '兴业银行', '浙商银行', '渤海银行', '恒丰银行',
  '北京银行', '上海银行', '江苏银行', '宁波银行', '南京银行', '杭州银行', '成都银行', '微众银行', '网商银行', '农村商业银行', '农村信用社',
  '中银香港 BOC Hong Kong', '汇丰银行 HSBC', '恒生银行 Hang Seng Bank', '东亚银行 BEA', '渣打银行 Standard Chartered', '花旗银行 Citibank', '星展银行 DBS',
  'JPMorgan Chase', 'Bank of America', 'Wells Fargo', 'Goldman Sachs', 'Morgan Stanley', 'U.S. Bank', 'PNC Bank', 'Capital One', 'Charles Schwab Bank',
  'Barclays', 'Lloyds Bank', 'NatWest', 'Santander', 'Deutsche Bank', 'Commerzbank', 'BNP Paribas', 'Société Générale', 'Crédit Agricole', 'UBS', 'Credit Suisse',
  'ING', 'ABN AMRO', 'Rabobank', 'BBVA', 'CaixaBank', 'UniCredit', 'Intesa Sanpaolo', 'Nordea', 'Danske Bank', 'SEB', 'Swedbank', 'Raiffeisen Bank', 'Sberbank', 'VTB Bank',
  'Royal Bank of Canada', 'TD Bank', 'Scotiabank', 'BMO', 'CIBC',
  'Commonwealth Bank', 'Westpac', 'ANZ', 'NAB', 'ASB Bank',
  '三菱UFJ银行 MUFG', '三井住友银行 SMBC', '瑞穗银行 Mizuho', 'KB国民银行 Kookmin', '新韩银行 Shinhan', 'Hana Bank', 'Woori Bank',
  'OCBC', 'UOB', 'Maybank', 'CIMB', 'Public Bank', 'Bangkok Bank', 'Kasikornbank', 'Siam Commercial Bank', 'Bank Mandiri', 'Bank Central Asia (BCA)', 'BNI', 'Vietcombank', 'BDO Unibank',
  'State Bank of India', 'HDFC Bank', 'ICICI Bank', 'Axis Bank', 'Kotak Mahindra Bank',
  'Itaú Unibanco', 'Bradesco', 'Banco do Brasil', 'Banco de Chile', 'Bancolombia', 'Banamex', 'BBVA México',
  'Emirates NBD', 'First Abu Dhabi Bank', 'Qatar National Bank', 'Al Rajhi Bank', 'Saudi National Bank', 'Garanti BBVA', 'Akbank', 'Ziraat Bankası', 'Bank Hapoalim', 'Leumi',
  'Standard Bank', 'FirstRand (FNB)', 'Absa', 'Nedbank', 'Commercial International Bank (CIB)',
]
