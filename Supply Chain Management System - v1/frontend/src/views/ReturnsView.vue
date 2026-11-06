<script setup lang="ts">
import { onMounted,ref,watch } from 'vue'
import { api } from '../api/client'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Refresh,Select } from '@element-plus/icons-vue'

/** 采购退货记录：仓储验货发现的不合格商品，由采购与仓储共同跟进，确认实际退回供应商后闭环。 */
const rows=ref<any[]>([]),loading=ref(false),status=ref('OPEN'),keyword=ref(''),page=ref(1),size=ref(20),total=ref(0);let timer:any=0
async function load(){loading.value=true;try{const d:any=await api('get','/purchase-returns',undefined,{status:status.value||undefined,keyword:keyword.value||undefined,page:page.value,size:size.value});rows.value=d.items;total.value=d.total}finally{loading.value=false}}
async function confirm(row:any){try{const r:any=await ElMessageBox.prompt(`确认「${row.product_name}」${Number(row.quantity)} ${row.unit||''} 已实际退回供应商？可填写备注（如退货单号、物流信息）。`,'确认退回 · '+row.return_no,{confirmButtonText:'确认已退回',cancelButtonText:'取消',inputPlaceholder:'备注（选填）'});await api('post',`/purchase-returns/${row.id}/confirm`,{remark:r.value||undefined});ElMessage.success('已确认退回');await load()}catch{}}
function reload(){page.value=1;void load()}
watch(status,reload);watch(keyword,()=>{clearTimeout(timer);timer=setTimeout(reload,300)});onMounted(load)
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>退货记录</h2><p>仓储验货发现的不合格商品，采购部与仓储部共同跟进，退回供应商后留痕闭环</p></div><div class="page-tools"><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button></div></div>
    <section class="data-card">
      <el-tabs v-model="status"><el-tab-pane label="待退回" name="OPEN"/><el-tab-pane label="已退回" name="RETURNED"/><el-tab-pane label="全部" name=""/></el-tabs>
      <div class="ret-filters"><el-input v-model="keyword" clearable placeholder="搜索退货单号、订单号或商品"/></div>
      <el-table v-loading="loading" :data="rows" class="glass-table" style="width:100%" empty-text="暂无退货记录">
        <el-table-column prop="return_no" label="退货单号" min-width="170"/>
        <el-table-column prop="order_no" label="采购订单" min-width="170"/>
        <el-table-column label="商品" min-width="150"><template #default="s"><b>{{s.row.product_name}}</b><div class="ret-sub">{{s.row.product_code}}</div></template></el-table-column>
        <el-table-column label="退回数量" width="110"><template #default="s"><b>{{Number(s.row.quantity)}}</b> {{s.row.unit}}</template></el-table-column>
        <el-table-column prop="partner_name" label="供应商" min-width="120"/>
        <el-table-column prop="reason" label="不合格原因" min-width="180"/>
        <el-table-column label="验货人 / 时间" min-width="150"><template #default="s">{{s.row.creator_name}}<div class="ret-sub">{{String(s.row.created_at||'').replace('T',' ').slice(0,16)}}</div></template></el-table-column>
        <el-table-column label="状态" width="150"><template #default="s"><el-tag v-if="s.row.status==='OPEN'" type="warning" effect="light" round>待退回</el-tag><template v-else><el-tag type="success" effect="light" round>已退回</el-tag><div class="ret-sub">{{s.row.returned_name}} · {{String(s.row.returned_at||'').replace('T',' ').slice(0,16)}}</div></template></template></el-table-column>
        <el-table-column label="操作" width="120" fixed="right"><template #default="s"><el-button v-if="s.row.status==='OPEN'" text type="primary" @click="confirm(s.row)"><el-icon><Select/></el-icon>确认退回</el-button><span v-else class="ret-sub">{{s.row.remark||''}}</span></template></el-table-column>
      </el-table>
      <el-pagination v-if="total>0" v-model:current-page="page" v-model:page-size="size" :total="total" :page-sizes="[20,50,100]" layout="total, sizes, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="load" @size-change="reload"/>
    </section>
  </div>
</template>
<style scoped>.ret-filters{margin:3px 0 14px;max-width:360px}.ret-sub{font-size:11px;color:#98a3bb;margin-top:2px}.page-tools{display:flex;gap:8px}</style>
