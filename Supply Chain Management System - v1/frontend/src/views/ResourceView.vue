<script setup lang="ts">
import { computed,onMounted,ref,watch } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '../api/client'
import { useSelection } from '../composables/useSelection'
import SelectBar from '../components/SelectBar.vue'
import { useAuth } from '../stores/auth'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Plus,Refresh,Edit,Delete,View,Remove,CircleCheck } from '@element-plus/icons-vue'

const route=useRoute(),auth=useAuth(),rows=ref<any[]>([]),loading=ref(false),dialog=ref(false),editing=ref<any>(null),detailRow=ref<any>(null),detailOpen=ref(false),type=ref('SUPPLIER'),viewMode=ref(auth.hasPermission('product:view')?'current':'history'),historyKeyword=ref(''),historyOperator=ref(''),historyRange=ref<string[]>([]),search=ref(''),statusFilter=ref(''),form=ref<any>({})
const resource=computed(()=>String(route.meta.resource)),isPartner=computed(()=>resource.value==='partners'),isProduct=computed(()=>resource.value==='products'),tableName=computed(()=>isProduct.value?'product':isPartner.value?'partner':'warehouse'),canView=computed(()=>auth.hasPermission(`${tableName.value}:view`)),canCreate=computed(()=>auth.hasPermission(`${tableName.value}:create`)),canEdit=computed(()=>auth.hasPermission(`${tableName.value}:edit`)),canDelete=computed(()=>auth.hasPermission(`${tableName.value}:delete`)),canEnable=computed(()=>auth.hasPermission(`${tableName.value}:enable`)),canHistory=computed(()=>auth.hasPermission('product:history'))
const config:any={products:{title:'商品档案',desc:'维护商品编码、价格与库存预警参数',fields:[['code','商品编码'],['name','商品名称'],['category','商品分类'],['unit','计量单位'],['purchase_price','采购价','number'],['sale_price','销售价','number'],['safety_stock','安全库存','number']]},partners:{title:'合作伙伴',desc:'统一维护供应商与客户联系资料',fields:[['code','伙伴编码'],['name','伙伴名称'],['contact','联系人'],['phone','联系电话'],['address','联系地址']]},warehouses:{title:'仓库档案',desc:'维护仓库位置与运营状态',fields:[['code','仓库编码'],['name','仓库名称'],['address','仓库地址']]}}
const conf=computed(()=>config[resource.value]||config.products)
const shownRows=computed(()=>isProduct.value?rows.value.filter(row=>viewMode.value==='history'?Number(row.status)===0:Number(row.status)!==0):rows.value)
const visibleRows=computed(()=>shownRows.value.filter(row=>{const text=(isProduct.value&&viewMode.value==='history'?historyKeyword.value:search.value).trim().toLowerCase(),actor=historyOperator.value.trim().toLowerCase(),stamp=String(row.cancelled_at||row.updated_at||row.created_at||'').replace('T',' ').slice(0,10);return(!text||[row.code,row.name,row.contact,row.phone,row.address].some(x=>String(x||'').toLowerCase().includes(text)))&&(!statusFilter.value||String(row.status)===statusFilter.value)&&(viewMode.value!=='history'||(!actor||String(row.operator_name||'').toLowerCase().includes(actor))&&(!historyRange.value?.length||(stamp>=historyRange.value[0]&&stamp<=historyRange.value[1])))}))
const sel=useSelection(visibleRows)
const detailTitle=computed(()=>isProduct.value?'查看商品档案':isPartner.value?`查看${type.value==='SUPPLIER'?'供应商':'客户'}`:'查看仓库档案')
const detailFields=computed(()=>{const row=detailRow.value||{};const definitions=isProduct.value?[['code','商品编码'],['name','商品名称'],['category','商品分类'],['unit','计量单位'],['purchase_price','采购价'],['sale_price','销售价'],['safety_stock','安全库存'],['status','状态']]:isPartner.value?[['code','伙伴编码'],['name',type.value==='SUPPLIER'?'供应商名称':'客户名称'],['type','伙伴类型'],['contact','联系人'],['phone','联系电话'],['address','联系地址'],['status','状态']]:[['code','仓库编码'],['name','仓库名称'],['address','仓库地址'],['status','状态']];return definitions.map(([key,label])=>({key,label,value:key==='status'?(Number(row[key])?'启用':'停用'):row[key]}))})
function notice(res:any,done:string){if(res&&res.pendingApproval){ElMessage.info(`已提交审批，等待${res.reviewerRole==='ADMIN'?'管理员':'经理'}复核（申请号 ${res.requestNo}），通过后才会生效`);return true}ElMessage.success(done);return false}
async function load(){loading.value=true;try{if(isProduct.value&&viewMode.value==='history'&&canHistory.value)rows.value=await api<any[]>('get','/products/history');else if(canView.value)rows.value=await api<any[]>('get',`/${resource.value}`,undefined,isPartner.value?{type:type.value}:undefined);else rows.value=[]}finally{loading.value=false}}
function open(row?:any){editing.value=row||null;form.value=row?{...row}:{status:1,unit:'件',purchase_price:0,sale_price:0,safety_stock:0};if(isPartner.value)form.value.type=type.value;dialog.value=true}
function inspect(row:any){detailRow.value=row;detailOpen.value=true}
async function save(){const payload={...form.value};try{const res=await api(editing.value?'put':'post',`/${resource.value}${editing.value?'/'+editing.value.id:''}`,payload);notice(res,'保存成功');dialog.value=false;load()}catch{}}
async function remove(row:any){try{await ElMessageBox.confirm(`确定删除“${row.name}”？此操作不可撤回。`,'删除确认',{type:'warning',confirmButtonText:'删除',cancelButtonText:'取消'});const res=await api('delete',`/${resource.value}/${row.id}`);notice(res,'已删除');load()}catch{}}
async function toggleStatus(row:any){const status=Number(row.status)?0:1;const label=isProduct.value?'商品':isPartner.value?'合作伙伴':'仓库';try{await ElMessageBox.confirm(`确认${status?'启用':'停用'}${label}“${row.name}”？`,`${status?'启用':'停用'}确认`,{type:'warning'});const res=await api('post',`/${resource.value}/${row.id}/status`,{status});if(!notice(res,`${label}已${status?'启用':'停用'}`))row.status=status;await load()}catch{}}
async function restoreProduct(row:any){try{const res=await api('post',`/products/${row.id}/status`,{status:1});if(notice(res,'商品已恢复到当前档案')){await load();return}viewMode.value='current';await load()}catch{}}
watch(resource,()=>{viewMode.value=auth.hasPermission('product:view')?'current':'history';load()});watch([type,viewMode],load);onMounted(load)
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>{{conf.title}}</h2><p>{{conf.desc}}</p></div><div style="display:flex;gap:9px"><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button><el-button v-if="canCreate&&!(isProduct&&viewMode==='history')" type="primary" @click="open()"><el-icon><Plus/></el-icon>新增{{isPartner?'合作伙伴':'资料'}}</el-button></div></div>
    <section class="data-card">
      <el-tabs v-if="isProduct&&(canView||canHistory)" v-model="viewMode" class="resource-view-tabs"><el-tab-pane v-if="canView" label="当前档案" name="current"/><el-tab-pane v-if="canHistory" label="历史记录" name="history"/></el-tabs>
      <div v-if="canView&&!(isProduct&&viewMode==='history')" class="resource-filters"><el-input v-model="search" clearable placeholder="搜索编码、名称、联系人、电话或地址"/><el-select v-model="statusFilter" clearable placeholder="全部状态"><el-option label="启用" value="1"/><el-option label="停用" value="0"/></el-select><el-button @click="load"><el-icon><Refresh/></el-icon>筛选</el-button></div>
      <div v-if="isProduct&&viewMode==='history'" class="history-filters"><el-input v-model="historyKeyword" clearable placeholder="按商品编码或名称筛选"/><el-input v-model="historyOperator" clearable placeholder="按停用人筛选"/><el-date-picker v-model="historyRange" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="停用开始日期" end-placeholder="停用结束日期"/><el-button @click="historyKeyword='';historyOperator='';historyRange=[]"><el-icon><Refresh/></el-icon>清除</el-button></div>
      <div v-if="isPartner" class="resource-tabs"><el-radio-group v-model="type"><el-radio-button value="SUPPLIER">供应商</el-radio-button><el-radio-button value="CUSTOMER">客户</el-radio-button></el-radio-group></div>
      <SelectBar v-if="canView" :sel="sel" :rows="visibleRows" :module="resource" :title="conf.title"/>
      <el-table v-loading="loading" :data="visibleRows" class="glass-table" style="width:100%" empty-text="暂无资料">
        <el-table-column v-if="canView" width="48"><template #header><el-checkbox :model-value="sel.allSelected" :indeterminate="sel.some" @change="sel.toggleAll()"/></template><template #default="s"><el-checkbox :model-value="sel.isSelected(s.row)" @change="(v:any)=>sel.toggle(s.row,!!v)"/></template></el-table-column>
        <el-table-column v-if="isProduct||isPartner" prop="code" :label="isPartner?'伙伴编码':'商品编码'" width="135"/>
        <el-table-column prop="name" :label="isProduct?'商品名称':resource==='warehouses'?'仓库名称':type==='SUPPLIER'?'供应商名称':'客户名称'" min-width="150"/>
        <el-table-column v-if="isProduct" prop="category" label="分类"/><el-table-column v-if="isProduct" prop="unit" label="单位" width="75"/><el-table-column v-if="isProduct" prop="purchase_price" label="采购价"/><el-table-column v-if="isProduct" prop="sale_price" label="销售价"/><el-table-column v-if="isProduct" label="安全库存"><template #default="s">{{s.row.safety_stock}} {{s.row.unit}}</template></el-table-column>
        <el-table-column v-if="isPartner" prop="contact" label="联系人"/><el-table-column v-if="isPartner" prop="phone" label="联系电话"/><el-table-column v-if="resource==='warehouses'" prop="address" label="地址"/>
        <el-table-column v-if="isProduct&&viewMode==='history'" prop="cancelled_at" label="停用时间" min-width="150"/><el-table-column v-if="isProduct&&viewMode==='history'" prop="operator_name" label="停用人" width="100"/>
        <el-table-column label="状态" width="100"><template #default="s"><el-tag effect="light" round class="record-status" :class="Number(s.row.status)?'record-status-active':'record-status-inactive'">{{Number(s.row.status)?'启用':'停用'}}</el-tag></template></el-table-column>
        <el-table-column label="操作" width="132" fixed="right"><template #default="s"><div class="table-actions">
          <el-button v-if="canView||(isProduct&&viewMode==='history'&&canHistory)" text type="primary" @click="inspect(s.row)"><el-icon><View/></el-icon>查看</el-button>
          <el-button v-if="canEdit&&!(isProduct&&viewMode==='history')" text type="primary" @click="open(s.row)"><el-icon><Edit/></el-icon>编辑</el-button>
          <el-button v-if="canDelete&&!(isProduct&&viewMode==='history')" text type="danger" @click="remove(s.row)"><el-icon><Delete/></el-icon>删除</el-button>
          <el-button v-if="canEnable&&!(isProduct&&viewMode==='history')" text :type="Number(s.row.status)?'warning':'success'" @click="toggleStatus(s.row)">{{Number(s.row.status)?'停用':'启用'}}</el-button>
          <el-button v-if="isProduct&&canEnable&&viewMode==='history'" text type="success" @click="restoreProduct(s.row)"><el-icon><CircleCheck/></el-icon>恢复</el-button>
        </div></template></el-table-column>
      </el-table>
      <div v-if="!visibleRows.length&&!loading" class="empty-state"><b>{{!canView?'当前没有资料列表查看权限':isProduct&&viewMode==='history'?'暂无商品历史记录':'没有匹配的资料'}}</b><span>{{!canView?'你仍可使用已授权的新增等操作；联系管理员申请查看权限以浏览记录':isProduct&&viewMode==='history'?'停用的商品档案会保留在这里，可随时查看或恢复':'调整筛选条件，或新增一条档案完善基础资料'}}</span></div>
    </section>
    <el-dialog v-model="detailOpen" :title="detailTitle" width="560px"><el-descriptions v-if="detailRow" :column="2" border><el-descriptions-item v-for="item in detailFields" :key="item.key" :label="item.label">{{item.value??'—'}}</el-descriptions-item></el-descriptions></el-dialog>
    <el-dialog v-model="dialog" :title="editing?'编辑':'新增'+(isPartner?'合作伙伴':'资料')" width="500px"><el-form label-position="top"><el-form-item v-for="f in conf.fields" :key="f[0]" :label="f[1]" required><el-input v-model="form[f[0]]" :type="f[2]==='number'?'number':'text'" :placeholder="'请输入'+f[1]"/></el-form-item><el-form-item v-if="canEnable" label="状态"><el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用"/></el-form-item><el-form-item v-if="isPartner" label="伙伴类型" required><el-select v-model="form.type" style="width:100%"><el-option label="供应商" value="SUPPLIER"/><el-option label="客户" value="CUSTOMER"/></el-select></el-form-item></el-form><template #footer><el-button @click="dialog=false">取消</el-button><el-button type="primary" @click="save">保存资料</el-button></template></el-dialog>
  </div>
</template>
<style scoped>.resource-view-tabs{margin-bottom:12px}.resource-filters{display:grid;grid-template-columns:minmax(220px,1fr) 160px auto;gap:8px;margin:4px 0 14px}@media(max-width:650px){.resource-filters{grid-template-columns:1fr 1fr}.resource-filters .el-input{grid-column:span 2}}</style>
