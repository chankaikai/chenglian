<script setup lang="ts">
import { computed,onBeforeUnmount,onMounted,ref,watch } from 'vue'
import { api } from '../api/client'
import { useSelection } from '../composables/useSelection'
import BatchResultDialog from '../components/BatchResultDialog.vue'
import { useAuth } from '../stores/auth'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Refresh,CircleCheck,CloseBold,View } from '@element-plus/icons-vue'
const auth=useAuth(),rows=ref<any[]>([]),loading=ref(false),viewMode=ref('queue'),keyword=ref(''),dateRange=ref<string[]>([]),detail=ref<any>(null),detailOpen=ref(false)
const timelineNames:any={CREATE:'创建订单',UPDATE:'修改草稿',SUBMIT:'提交审批',APPROVE:'审批通过',REJECT:'审批驳回',CANCEL:'取消订单',RECEIVE:'采购入库',SHIP:'销售出库',COMPLETE:'流程完成'}
const filteredRows=computed(()=>rows.value.filter(row=>{const q=keyword.value.trim().toLowerCase(),stamp=String(viewMode.value==='history'?row.approval_at||row.updated_at:row.created_at||'').replace('T',' ').slice(0,10);return(!q||[row.order_no,row.partner_name,row.creator_name,row.approver_name].some(x=>String(x||'').toLowerCase().includes(q)))&&(!dateRange.value.length||(stamp>=dateRange.value[0]&&stamp<=dateRange.value[1]))}))
const canApproveRow=(row:any)=>auth.hasPermission(row.order_type==='PURCHASE'?'purchase:approve':'sale:approve')
const eligible=computed(()=>viewMode.value==='queue'?filteredRows.value.filter(canApproveRow):[])
const sel=useSelection(eligible),batchResult=ref<any>(null),batchOpen=ref(false),batching=ref(false)
async function batchApprove(){const ids=sel.ids;if(!ids.length){ElMessage.warning('请先勾选要批准的订单');return}if(ids.length>20){ElMessage.warning('一次最多批量批准 20 条，请减少勾选');return}try{await ElMessageBox.confirm(`本次选中 ${ids.length} 条订单，确认批量批准？每条会单独检查权限和库存，失败的不影响其他条。`,'批量批准',{type:'warning',confirmButtonText:'确认批准',cancelButtonText:'取消'})}catch{return}batching.value=true;try{batchResult.value=await api('post','/approvals/batch-approve',{ids});batchOpen.value=true;sel.clear();await load();window.dispatchEvent(new Event('scm-approval-refresh'))}catch{}finally{batching.value=false}}
async function load(){loading.value=true;try{const params={keyword:keyword.value||undefined,from:dateRange.value[0],to:dateRange.value[1]};rows.value=await api<any[]>('get',viewMode.value==='history'?'/approvals/history':'/approvals',undefined,params)}finally{loading.value=false}}
async function inspect(row:any){detail.value=await api('get','/approvals/'+row.id);detailOpen.value=true}
async function action(row:any,approve:boolean){try{let comment='';if(!approve){const result=await ElMessageBox.prompt('请填写驳回原因','驳回订单',{inputType:'textarea',inputPlaceholder:'例如：交期或预算需调整',inputValidator:value=>!!String(value||'').trim()||'请填写驳回原因',confirmButtonText:'确认驳回',cancelButtonText:'取消',type:'warning'});comment=result.value}else{const result=await ElMessageBox.prompt('可填写审批意见。销售审批会同时检查可用库存。','批准订单',{inputType:'textarea',inputPlaceholder:'审批意见（选填）',confirmButtonText:'确认批准',cancelButtonText:'取消',type:'success'});comment=result.value||''}await api('post','/approvals/'+row.id+'/'+(approve?'approve':'reject'),{comment});ElMessage.success(approve?'订单已批准':'订单已驳回');window.dispatchEvent(new Event('scm-approval-refresh'));await load()}catch{}}
watch([viewMode,keyword,dateRange],load)
function onBadges(e:Event){const d=(e as CustomEvent).detail;if(d.prev&&d.approvals>d.prev.approvals)load()}
onMounted(()=>{load();window.addEventListener('scm-badges',onBadges)});onBeforeUnmount(()=>window.removeEventListener('scm-badges',onBadges))
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>审批中心</h2><p>按权限处理待审批任务，并查询可见范围内的审批结果</p></div><el-button @click="load"><el-icon><Refresh/></el-icon>刷新队列</el-button></div>
    <section class="data-card">
      <el-tabs v-model="viewMode"><el-tab-pane label="待审批" name="queue"/><el-tab-pane v-if="auth.hasPermission('approval:view')" label="审批历史" name="history"/></el-tabs>
      <div class="approval-filters"><el-input v-model="keyword" clearable placeholder="搜索单号、合作伙伴、发起人、审批人"/><el-date-picker v-model="dateRange" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期"/><el-button @click="keyword='';dateRange=[]"><el-icon><Refresh/></el-icon>清除筛选</el-button></div>
      <div v-if="viewMode==='queue'&&eligible.length" class="batch-bar"><el-button :disabled="!eligible.length" @click="sel.toggleAll()">{{sel.allSelected?'取消全选':'全选'}}</el-button><span class="form-tip">已选 {{sel.count}} 项（可批准 {{eligible.length}} 项，一次最多 20 条）</span><el-button type="success" :disabled="!sel.count" :loading="batching" @click="batchApprove">批量批准（{{sel.count}}）</el-button></div>
      <el-table v-loading="loading" :data="filteredRows" class="glass-table" style="width:100%" empty-text="当前没有待审批事项">
        <el-table-column v-if="viewMode==='queue'&&eligible.length" width="48"><template #header><el-checkbox :model-value="sel.allSelected" :indeterminate="sel.some" @change="sel.toggleAll()"/></template><template #default="s"><el-checkbox v-if="canApproveRow(s.row)" :model-value="sel.isSelected(s.row)" @change="(v:any)=>sel.toggle(s.row,!!v)"/></template></el-table-column>
        <el-table-column prop="order_no" label="订单编号" min-width="175"><template #default="s"><b>{{s.row.order_no}}</b></template></el-table-column>
        <el-table-column label="类型" width="100"><template #default="s"><el-tag :type="s.row.order_type==='SALE'?'success':'primary'" effect="light" round>{{s.row.order_type==='SALE'?'销售':'采购'}}</el-tag></template></el-table-column>
        <el-table-column prop="partner_name" label="合作伙伴" min-width="145"/><el-table-column prop="warehouse_name" label="仓库"/>
        <el-table-column :prop="viewMode==='history'?'approver_name':'creator_name'" :label="viewMode==='history'?'审批人':'发起人'"/>
        <el-table-column v-if="viewMode==='history'" prop="approval_action" label="审批结果"><template #default="s">{{s.row.approval_action==='APPROVE'?'批准':s.row.approval_action==='REJECT'?'驳回':s.row.status==='CANCELLED'?'取消':s.row.status}}</template></el-table-column>
        <el-table-column v-if="viewMode==='history'" prop="approval_comment" label="审批意见/驳回原因" min-width="160"/>
        <el-table-column label="订单金额"><template #default="s">¥ {{Number(s.row.total_amount||0).toFixed(2)}}</template></el-table-column><el-table-column prop="created_at" label="申请时间" width="155"><template #default="s">{{String(s.row.created_at||'').replace('T',' ').slice(0,16)}}</template></el-table-column>
        <el-table-column label="操作" width="130" fixed="right"><template #default="s"><div class="table-actions"><el-button v-if="auth.hasPermission('approval:view')" text type="primary" @click="inspect(s.row)"><el-icon><View/></el-icon>查看</el-button><template v-if="viewMode==='queue'"><el-button v-if="auth.hasPermission(s.row.order_type==='PURCHASE'?'purchase:approve':'sale:approve')" text type="success" @click="action(s.row,true)"><el-icon><CircleCheck/></el-icon>批准</el-button><el-button v-if="auth.hasPermission('approval:reject')" text type="danger" @click="action(s.row,false)"><el-icon><CloseBold/></el-icon>驳回</el-button></template></div></template></el-table-column>
      </el-table>
      <div v-if="!filteredRows.length&&!loading" class="empty-state"><b>{{viewMode==='history'?'暂无可见审批记录':'审批队列已清空'}}</b><span>{{viewMode==='history'?'此列表按角色范围显示已完成的审批结果':'新的业务申请会自动进入此队列'}}</span></div>
    </section>
    <BatchResultDialog v-model="batchOpen" :result="batchResult"/>
    <el-dialog v-model="detailOpen" title="订单详情" width="700px"><div v-if="detail">
      <div class="detail-grid"><span>订单编号</span><b>{{detail.order_no}}</b><span>订单状态</span><b>{{detail.status}}</b><span>发起人</span><b>{{detail.creator_name}}</b><span>审批人</span><b>{{detail.approver_name||'—'}}</b><span>合作伙伴</span><b>{{detail.partner_name}}</b><span>仓库</span><b>{{detail.warehouse_name}}</b><span>备注</span><b>{{detail.remark||'—'}}</b><span v-if="detail.reject_reason">驳回原因</span><b v-if="detail.reject_reason">{{detail.reject_reason}}</b></div>
      <el-table :data="detail.items" class="glass-table"><el-table-column prop="product_code" label="商品编码"/><el-table-column prop="product_name" label="商品"/><el-table-column prop="quantity" label="订单数量"/><el-table-column v-if="detail.order_type==='PURCHASE'" prop="received_qty" label="已入库"/><el-table-column v-if="detail.order_type==='PURCHASE'" prop="remaining_qty" label="待入库"/><el-table-column v-if="detail.order_type==='SALE'" prop="shipped_qty" label="已出库"/><el-table-column prop="unit_price" label="单价"/><el-table-column prop="amount" label="金额"/></el-table>
      <div class="approval-total">订单金额 <b>¥ {{Number(detail.total_amount||0).toFixed(2)}}</b></div><h3 class="timeline-title">订单流转时间线</h3>
      <el-timeline><el-timeline-item v-for="(event,index) in detail.timeline||[]" :key="index" :timestamp="String(event.created_at||'').replace('T',' ').slice(0,16)" :type="event.action==='REJECT'||event.action==='CANCEL'?'danger':'primary'"><b>{{timelineNames[event.action]||event.action}}</b><span class="timeline-actor">{{event.operator_name}}</span><p v-if="event.detail">{{event.detail}}</p></el-timeline-item></el-timeline>
      <h3 class="timeline-title">审批意见</h3><div v-for="(item,index) in detail.approval_records||[]" :key="index" class="approval-record">{{item.approver_name}} · {{item.action==='APPROVE'?'批准':'驳回'}} · {{String(item.created_at||'').replace('T',' ').slice(0,16)}}<p>{{item.comment||'未填写意见'}}</p></div>
    </div></el-dialog>
  </div>
</template>
<style scoped>
.detail-grid{display:grid;grid-template-columns:90px 1fr 70px 1fr;gap:13px 10px;padding:12px 3px 20px;font-size:12px}.detail-grid span{color:#98a3bb}.approval-total{text-align:right;padding:18px 6px 4px;color:#8792ab;font-size:12px}.approval-total b{color:#263454;font-size:18px;margin-left:9px}.approval-filters{display:grid;grid-template-columns:minmax(220px,1fr) minmax(220px,.8fr) auto;gap:8px;margin:3px 0 14px}.approval-record{padding:9px 12px;margin-bottom:8px;border-radius:12px;background:#f5f7fd;color:#7985a0;font-size:11px}.approval-record p{margin:5px 0 0;color:#4d5872}
@media(max-width:720px){.approval-filters{grid-template-columns:1fr}.detail-grid{grid-template-columns:85px 1fr}}
.batch-bar{display:flex;align-items:center;gap:10px;margin:2px 0 12px}</style>