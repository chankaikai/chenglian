<script setup lang="ts">
import { computed,nextTick,onBeforeUnmount,ref,watch } from 'vue'
import { http } from '../../api/client'
import { extOf,MIME_BY_EXT,previewKind } from '../../utils/fileKind'

/** 浏览器端在线预览：图片、视频、音频、PDF、txt、md 直接显示；docx 用 docx-preview，xlsx 用 SheetJS；其余格式只能下载。 */
const props=defineProps<{modelValue:boolean,messageId:number,name:string,canDownload:boolean,url?:string}>()
const emit=defineEmits<{(e:'update:modelValue',v:boolean):void,(e:'download'):void}>()
const kind=computed(()=>previewKind(extOf(props.name)))
let epubBook:any=null
const url=ref(''),text=ref(''),loading=ref(false),error=ref(''),docEl=ref<HTMLElement>(),epubEl=ref<HTMLElement>(),sheets=ref<{name:string,html:string}[]>([]),sheetIdx=ref(0)

function esc(s:string){return s.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;')}
/** 极简 Markdown：先整体转义再替换，所以不会执行文件里的 HTML；不渲染链接和图片。 */
const mdHtml=computed(()=>{
  if(kind.value!=='md')return ''
  const out:string[]=[];let inCode=false
  for(const raw of text.value.split('\n')){
    if(raw.trim().startsWith('```')){out.push(inCode?'</pre>':'<pre class="md-code">');inCode=!inCode;continue}
    if(inCode){out.push(esc(raw));continue}
    let l=esc(raw)
    const h=/^(#{1,6})\s+(.*)$/.exec(l)
    if(h){out.push(`<h${h[1].length}>${h[2]}</h${h[1].length}>`);continue}
    l=l.replace(/\*\*(.+?)\*\*/g,'<b>$1</b>').replace(/`([^`]+)`/g,'<code>$1</code>')
    if(/^\s*[-*]\s+/.test(l))out.push('<div class="md-li">• '+l.replace(/^\s*[-*]\s+/,'')+'</div>')
    else out.push(l.trim()?`<p>${l}</p>`:'')
  }
  if(inCode)out.push('</pre>')
  return out.join('')
})

function cleanup(){if(epubBook){try{epubBook.destroy()}catch{/* ignore */}epubBook=null}if(epubEl.value)epubEl.value.innerHTML='';if(url.value){URL.revokeObjectURL(url.value);url.value=''}text.value='';error.value='';sheets.value=[];sheetIdx.value=0;if(docEl.value)docEl.value.innerHTML=''}
async function load(){
  cleanup()
  if(!props.modelValue||kind.value==='none')return
  loading.value=true
  try{
    const r=await http.get(props.url||`/chat/messages/${props.messageId}/file`,{responseType:'blob'})
    const ext=extOf(props.name),blob=r.data as Blob
    if(kind.value==='text'||kind.value==='md'){text.value=await blob.text();if(text.value.length>200000)text.value=text.value.slice(0,200000)+'\n…（内容过长，仅显示前 20 万字）'}
    else if(kind.value==='docx'){
      loading.value=false;await nextTick()
      const mod:any=await import('docx-preview')
      if(docEl.value)await mod.renderAsync(await blob.arrayBuffer(),docEl.value,undefined,{inWrapper:false,ignoreWidth:true})
    }else if(kind.value==='tiff'){
      const UTIF:any=(await import('utif2')).default||(await import('utif2'))
      const buf=await blob.arrayBuffer(),ifds=UTIF.decode(buf)
      if(!ifds.length)throw new Error('TIFF 文件里没有图像')
      UTIF.decodeImage(buf,ifds[0])
      const rgba=UTIF.toRGBA8(ifds[0]),cv=document.createElement('canvas');cv.width=ifds[0].width;cv.height=ifds[0].height
      cv.getContext('2d')!.putImageData(new ImageData(new Uint8ClampedArray(rgba),cv.width,cv.height),0,0)
      url.value=cv.toDataURL('image/png')
    }else if(kind.value==='epub'){
      loading.value=false;await nextTick()
      const ePub:any=(await import('epubjs')).default
      epubBook=ePub(await blob.arrayBuffer())
      const rend=epubBook.renderTo(epubEl.value,{width:'100%',height:'68vh',flow:'scrolled-doc'})
      await rend.display()
    }else if(kind.value==='xlsx'){
      const XLSX:any=await import('xlsx')
      const wb=XLSX.read(await blob.arrayBuffer(),{type:'array'})
      sheets.value=wb.SheetNames.slice(0,20).map((n:string)=>({name:n,html:XLSX.utils.sheet_to_html(wb.Sheets[n])}))
    }else url.value=URL.createObjectURL(new Blob([blob],{type:MIME_BY_EXT[ext]||blob.type}))
  }catch(e:any){console.error('文件预览失败',e);error.value='预览失败：'+(e?.response?.data?.message||e?.message||'未知错误')+'。可以尝试下载后用本地软件打开'}
  finally{loading.value=false}
}
watch(()=>[props.modelValue,props.messageId,props.url],load)
onBeforeUnmount(cleanup)
</script>
<template>
  <el-dialog :close-on-click-modal="false" :model-value="modelValue" :title="name" width="min(94vw,980px)" top="5vh" append-to-body destroy-on-close @update:model-value="(v:boolean)=>emit('update:modelValue',v)" @closed="cleanup">
    <div v-if="kind==='none'" class="pv-none"><b>该格式暂不支持在线预览</b><span>PowerPoint、OFD、旧版 Word（.doc）和旧版 Excel（.xls）需要下载后用本地软件打开。</span></div>
    <div v-else-if="error" class="pv-none"><b>{{error}}</b></div>
    <div v-else v-loading="loading" class="pv-body">
      <img v-if="(kind==='image'||kind==='tiff')&&url" :src="url" class="pv-img" alt="图片预览"/>
      <video v-else-if="kind==='video'&&url" :src="url" controls class="pv-media"></video>
      <audio v-else-if="kind==='audio'&&url" :src="url" controls style="width:100%"></audio>
      <iframe v-else-if="kind==='pdf'&&url" :src="url" class="pv-frame" title="PDF 预览"></iframe>
      <pre v-else-if="kind==='text'" class="pv-text">{{text}}</pre>
      <div v-else-if="kind==='md'" class="pv-md" v-html="mdHtml"></div>
      <div v-else-if="kind==='docx'" ref="docEl" class="pv-docx"></div>
      <div v-else-if="kind==='epub'" ref="epubEl" class="pv-epub"></div>
      <div v-else-if="kind==='xlsx'&&sheets.length">
        <el-radio-group v-if="sheets.length>1" v-model="sheetIdx" size="small" style="margin-bottom:10px"><el-radio-button v-for="(s,i) in sheets" :key="i" :value="i">{{s.name}}</el-radio-button></el-radio-group>
        <div class="pv-sheet" v-html="sheets[sheetIdx]?.html"></div>
      </div>
    </div>
    <template #footer><el-button v-if="canDownload" @click="emit('download')">下载</el-button><el-button type="primary" @click="emit('update:modelValue',false)">关闭</el-button></template>
  </el-dialog>
</template>
<style>
.pv-body{min-height:160px}.pv-img{max-width:100%;max-height:72vh;display:block;margin:0 auto}.pv-media{max-width:100%;max-height:72vh;display:block;margin:0 auto;background:#000}
.pv-frame{width:100%;height:72vh;border:none}.pv-text{white-space:pre-wrap;word-break:break-word;max-height:72vh;overflow:auto;margin:0;font-size:13px;line-height:1.7}
.pv-md{max-height:72vh;overflow:auto;line-height:1.8;font-size:14px}.pv-md h1,.pv-md h2,.pv-md h3{margin:14px 0 6px}.pv-md p{margin:4px 0}.pv-md code{background:#eef1fa;padding:1px 5px;border-radius:4px}.pv-md .md-code{background:#f3f5fb;padding:10px 12px;border-radius:8px;overflow:auto}.pv-md .md-li{padding-left:6px}
.pv-epub{max-height:72vh;overflow:auto;background:#fff}.pv-docx{max-height:72vh;overflow:auto;background:#f4f6fb;padding:8px}.pv-sheet{max-height:68vh;overflow:auto}.pv-sheet table{border-collapse:collapse;font-size:12px}.pv-sheet td{border:1px solid #dfe5f2;padding:4px 8px;white-space:nowrap}
.pv-none{display:grid;gap:8px;text-align:center;padding:40px 10px;color:#77829e}.pv-none b{color:#18233f}
</style>
