<template>
  <BizPage title="发货与物流" subtitle="审核供应商的发货申请 → 生成物流单发运 → 在途节点跟踪 → 到达与收货确认（实收数量自动入库、通知采购方验收）。" entity-name="发货单" endpoint="/sc/wms/shipments" doc-type="SHIPMENT"
           keyword-hint="发货单 / 订单 / 供应商 / 物流单号" :columns="columns" :filters="filters" :toolbar="toolbar" :row-actions="actions" :ops-width="240" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, qtyUnit } from '../../utils/bizFmt'
import { SHIP_STATUS, SHIP_METHOD, EXC_TYPE } from '../../utils/dict'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(SHIP_STATUS).filter(([k]) => k !== 'CANCELLED').map(([value, v]) => ({ value, label: v[0] })) }, { prop: 'warehouseId', label: '仓库', optionsKind: 'warehouse' }]
const columns = [
  { prop: 'no', label: '发货单号', width: 150, link: true }, { prop: 'orderNo', label: '订单号', width: 150 }, { prop: 'supplierName', label: '供应商', minWidth: 130 },
  { prop: 'spuName', label: '物料', minWidth: 130, fmt: matName }, { prop: 'shipQty', label: '发货数量', width: 100, fmt: qtyUnit },
  { prop: 'shipMethod', label: '物流方式', width: 90, fmt: (v) => SHIP_METHOD[v] || v }, { prop: 'trackingNo', label: '供应商单号', width: 130 }, { prop: 'warehouseName', label: '收货仓库', width: 100 },
  { prop: 'logisticsNo', label: '物流单', width: 140 }, { prop: 'status', label: '状态', width: 120, map: SHIP_STATUS }, { prop: 'delayReason', label: '延迟原因', minWidth: 120 }
]
const excTypes = ['LOGISTICS_DELAY', 'DAMAGE', 'INVENTORY_DIFF', 'QUALITY', 'OTHER'].map((value) => ({ value, label: EXC_TYPE[value] }))
const toolbar = [{
  label: '上报异常', url: '/sc/wms/exceptions', okMsg: '异常已登记，采购方和供应商会收到通知',
  form: { title: '上报异常', okText: '提交', initial: () => ({}), fields: [
    { prop: 'excType', label: '异常类型', type: 'select', options: excTypes, required: true }, { prop: 'shipmentId', label: '关联发货单', type: 'select', optionsUrl: '/sc/wms/open-shipments' },
    { prop: 'description', label: '异常说明', type: 'textarea', required: true, full: true }] }
}]
const actions = [
  { label: '通过审核', show: (r) => r.status === 'PENDING_REVIEW', confirm: (r) => `确认发货申请 ${r.no} 审核通过？`, url: (r) => `/sc/wms/shipments/${r.id}/review`, body: () => ({ pass: true }) },
  { label: '驳回申请', danger: true, show: (r) => r.status === 'PENDING_REVIEW', url: (r) => `/sc/wms/shipments/${r.id}/review`, body: (r, f) => ({ pass: false, comment: f.comment }),
    form: { title: '驳回发货申请', okText: '确认驳回', fields: [{ prop: 'comment', label: '驳回原因', type: 'textarea', required: true, full: true }] } },
  { label: '生成物流单', show: (r) => r.status === 'REVIEWED', url: (r) => `/sc/wms/shipments/${r.id}/dispatch`,
    form: { title: '物流调度', tip: '填写承运商和车辆，生成物流单并发运，采购方会收到发运通知。', okText: '生成并发运', initial: (r) => ({ carrier: r.carrierName }), fields: [
      { prop: 'carrier', label: '承运商', required: true }, { prop: 'vehicleNo', label: '车牌号' }, { prop: 'driver', label: '司机' }, { prop: 'driverPhone', label: '司机电话' },
      { prop: 'planArriveDate', label: '预计到达', type: 'date', future: true }, { prop: 'location', label: '发车地点' }] } },
  { label: '在途节点', show: (r) => r.status === 'IN_TRANSIT', url: (r) => `/sc/wms/shipments/${r.id}/track`,
    form: { title: '添加在途节点', okText: '保存', initial: () => ({ nodeType: 'TRANSIT' }), fields: [
      { prop: 'nodeType', label: '节点类型', type: 'select', options: [{ value: 'TRANSIT', label: '中转' }, { value: 'DELAY', label: '延迟' }], required: true }, { prop: 'location', label: '当前位置' },
      { prop: 'note', label: '说明', type: 'textarea', full: true, hint: '选择「延迟」时必须填写原因，采购方和供应商会收到预警' }] } },
  { label: '到达', show: (r) => r.status === 'IN_TRANSIT', confirm: (r) => `货物 ${r.no} 已到达收货仓库？`, url: (r) => `/sc/wms/shipments/${r.id}/arrive` },
  { label: '收货确认', show: (r) => ['IN_TRANSIT', 'ARRIVED'].includes(r.status), url: (r) => `/sc/wms/shipments/${r.id}/receive`,
    form: { title: '收货确认', tip: '核对实收数量后确认：系统会自动生成入库单、增加库存，并通知采购方验收。实收少于发货会生成异常单并释放差额。', okText: '确认收货入库',
      initial: (r) => ({ receivedQty: r.shipQty }), fields: [
        { prop: 'receivedQty', label: '实收数量', type: 'number', required: true, allowZero: true }, { prop: 'batchNo', maxlength: 40, label: '批次号', hint: '不填则按当天日期生成' },
        { prop: 'locationId', label: '入库库位', type: 'select', optionsKind: 'location' }, { prop: 'remark', label: '备注', type: 'textarea' }] } }
]
</script>
