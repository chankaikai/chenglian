<script setup lang="ts">
import { nextTick,onBeforeUnmount,ref } from 'vue'
import * as L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { ElMessage } from 'element-plus'

/** 位置：mode=pick 选择并发送；mode=view 查看并可缩放。底图用 OpenStreetMap，搜索与反查地址用 Nominatim（都需要浏览器能访问 openstreetmap.org）。 */
const props=defineProps<{modelValue:boolean,mode:'pick'|'view',lat?:number,lng?:number,name?:string,address?:string}>()
const emit=defineEmits<{(e:'update:modelValue',v:boolean):void,(e:'confirm',v:{name:string,address:string,lat:number,lng:number}):void}>()
const el=ref<HTMLElement>(),pickName=ref(''),pickAddr=ref(''),picked=ref<{lat:number,lng:number}|null>(null),keyword=ref(''),results=ref<any[]>([]),searching=ref(false)
let map:L.Map|null=null,marker:L.Marker|null=null
const pin=L.divIcon({className:'map-pin',html:'<div class="map-pin-dot"></div>',iconSize:[26,34],iconAnchor:[13,34]})

function setMarker(lat:number,lng:number,fly=false){
  if(!map)return
  if(marker)marker.setLatLng([lat,lng]);else marker=L.marker([lat,lng],{icon:pin}).addTo(map)
  if(fly)map.setView([lat,lng],Math.max(map.getZoom(),16))
}
async function reverse(lat:number,lng:number){
  try{
    const r=await fetch(`https://nominatim.openstreetmap.org/reverse?format=jsonv2&accept-language=zh-CN&lat=${lat}&lon=${lng}`)
    const d=await r.json()
    pickAddr.value=String(d.display_name||'').slice(0,140)
    if(!pickName.value)pickName.value=String(d.name||(d.display_name||'').split(',')[0]||'').slice(0,60)
  }catch{}
}
function choose(lat:number,lng:number,name?:string){
  picked.value={lat,lng};setMarker(lat,lng)
  if(name!==undefined)pickName.value=name.slice(0,60)
  reverse(lat,lng)
}
async function search(){
  const k=keyword.value.trim();if(!k)return
  searching.value=true
  try{const r=await fetch(`https://nominatim.openstreetmap.org/search?format=jsonv2&accept-language=zh-CN&limit=6&q=${encodeURIComponent(k)}`);results.value=await r.json();if(!results.value.length)ElMessage.info('没有找到相关地点')}
  catch{ElMessage.error('地点搜索失败，请检查网络是否能访问 OpenStreetMap')}finally{searching.value=false}
}
function pickResult(r:any){results.value=[];const lat=Number(r.lat),lng=Number(r.lon);map?.setView([lat,lng],16);pickAddr.value=String(r.display_name||'').slice(0,140);picked.value={lat,lng};setMarker(lat,lng);pickName.value=String(r.name||String(r.display_name||'').split(',')[0]||'').slice(0,60)}
function locate(){
  if(!navigator.geolocation){ElMessage.warning('当前浏览器不支持定位');return}
  navigator.geolocation.getCurrentPosition(p=>{map?.setView([p.coords.latitude,p.coords.longitude],16);choose(p.coords.latitude,p.coords.longitude,'我的位置')},()=>ElMessage.warning('无法获取当前位置，请在地图上点击选择'),{timeout:8000})
}
async function opened(){
  await nextTick();if(!el.value)return
  const hasPoint=props.lat!=null&&props.lng!=null
  map=L.map(el.value,{zoomControl:true}).setView(hasPoint?[props.lat!,props.lng!]:[31.2304,121.4737],hasPoint?16:11)
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'© OpenStreetMap'}).addTo(map)
  if(props.mode==='view'&&hasPoint)setMarker(props.lat!,props.lng!)
  if(props.mode==='pick')map.on('click',(e:L.LeafletMouseEvent)=>choose(e.latlng.lat,e.latlng.lng))
  setTimeout(()=>map?.invalidateSize(),200)
}
function closed(){if(map){map.remove();map=null;marker=null}picked.value=null;pickName.value='';pickAddr.value='';keyword.value='';results.value=[]}
function confirm(){
  if(!picked.value){ElMessage.warning('请先在地图上点击选择位置');return}
  if(!pickName.value.trim()){ElMessage.warning('请填写位置名称');return}
  emit('confirm',{name:pickName.value.trim(),address:pickAddr.value.trim(),lat:picked.value.lat,lng:picked.value.lng})
}
onBeforeUnmount(closed)
</script>
<template>
  <el-dialog :close-on-click-modal="false" :model-value="modelValue" :title="mode==='pick'?'发送位置':(name||'位置')" width="min(94vw,760px)" top="6vh" append-to-body destroy-on-close @update:model-value="(v:boolean)=>emit('update:modelValue',v)" @opened="opened" @closed="closed">
    <div v-if="mode==='pick'" class="map-bar">
      <el-input v-model="keyword" clearable placeholder="搜索地点或地址" style="flex:1" @keyup.enter="search"/><el-button :loading="searching" @click="search">搜索</el-button><el-button @click="locate">我的位置</el-button>
    </div>
    <div v-if="results.length" class="map-results"><div v-for="r in results" :key="r.place_id" @click="pickResult(r)">{{r.display_name}}</div></div>
    <div ref="el" class="map-box"></div>
    <div v-if="mode==='pick'" class="map-form"><el-input v-model="pickName" maxlength="60" placeholder="位置名称（必填）"/><el-input v-model="pickAddr" maxlength="150" placeholder="详细地址（可选）"/></div>
    <div v-else class="form-tip" style="margin-top:8px">{{address}}　<a :href="`https://www.openstreetmap.org/?mlat=${lat}&mlon=${lng}#map=17/${lat}/${lng}`" target="_blank" rel="noopener noreferrer">在 OpenStreetMap 中打开</a></div>
    <template #footer><el-button @click="emit('update:modelValue',false)">{{mode==='pick'?'取消':'关闭'}}</el-button><el-button v-if="mode==='pick'" type="primary" @click="confirm">发送位置</el-button></template>
  </el-dialog>
</template>
<style>
.map-box{height:400px;border-radius:12px;overflow:hidden;z-index:0}.map-bar{display:flex;gap:8px;margin-bottom:10px}.map-form{display:grid;grid-template-columns:1fr 1.6fr;gap:8px;margin-top:10px}
.map-results{max-height:150px;overflow:auto;border:1px solid #e2e7f3;border-radius:10px;margin-bottom:8px;font-size:12px}.map-results div{padding:7px 10px;cursor:pointer}.map-results div:hover{background:#f0f3ff}
.map-pin-dot{width:22px;height:22px;border-radius:50% 50% 50% 0;background:#e5484d;transform:rotate(-45deg);margin:2px;box-shadow:0 3px 8px rgba(0,0,0,.35);position:relative}.map-pin-dot::after{content:'';position:absolute;inset:6px;border-radius:50%;background:#fff}
</style>
