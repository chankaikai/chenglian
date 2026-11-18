<template>
  <BizPage title="流程配置" subtitle="五条预置规则只能修改。当前真正生效：订单（是否审批、金额阈值、审批角色）、发货（是否需要仓储物流管理员审核）；退换货在 v1.4 接入审批；验收、对账目前仅作流程说明，不产生审批。" entity-name="规则" endpoint="/sc/admin/flow-rule"
           crud :can-create="false" :can-delete="false" :columns="columns" :fields="fields" :ops-width="90" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
const NAME = { ORDER: '采购订单', SHIP: '发货申请', ACCEPT: '收货验收', RETURN: '退换货', STATEMENT: '对账结算' }
const ROLE = { ADMIN: '系统管理员', BUYER: '采购方', SUPPLIER: '供应商', WH_ADMIN: '仓储物流管理员' }
const columns = [{ prop: 'bizType', label: '业务', width: 110, fmt: (v) => NAME[v] || v }, { prop: 'needApproval', label: '需要审批', width: 90, fmt: (v) => (v ? '是' : '否') },
  { prop: 'amountThreshold', label: '金额阈值', width: 110, fmt: (v) => (Number(v) > 0 ? '≥ ' + v : '一律') }, { prop: 'approverRole', label: '审批角色', width: 130, fmt: (v) => ROLE[v] || v },
  { prop: 'nodeDesc', label: '节点说明', minWidth: 260 }, { prop: 'enabled', label: '启用', width: 70, fmt: (v) => (v ? '是' : '否') }]
const fields = [{ prop: 'needApproval', label: '需要审批', type: 'switch' }, { prop: 'enabled', label: '启用', type: 'switch' },
  { prop: 'amountThreshold', label: '金额阈值', type: 'number', hint: '0 表示一律审批；大于 0 表示金额达到该值才审批' },
  { prop: 'approverRole', label: '审批角色', type: 'select', options: Object.entries(ROLE).map(([value, label]) => ({ value, label })) },
  { prop: 'nodeDesc', label: '节点说明', type: 'textarea' }]
</script>
