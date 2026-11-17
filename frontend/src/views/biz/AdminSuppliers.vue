<template>
  <BizPage title="供应商管理" subtitle="供应商档案、合作状态，并把供应商登录账号关联到对应的供应商；资质在「资质审核」里审核。" entity-name="供应商" endpoint="/sc/admin/supplier" crud
           keyword-hint="编码 / 名称 / 联系人" :columns="columns" :fields="fields" :defaults="{ coopStatus: 'ACTIVE' }" :filters="filters" :row-actions="actions" :ops-width="260" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { COOP_STATUS } from '../../utils/dict'
const coop = Object.entries(COOP_STATUS).map(([value, v]) => ({ value, label: v[0] }))
const filters = [{ prop: 'coopStatus', label: '合作状态', options: coop }]
const columns = [
  { prop: 'code', label: '编码', width: 110 }, { prop: 'name', label: '供应商名称', minWidth: 160 }, { prop: 'contact', label: '联系人', width: 90 },
  { prop: 'phone', label: '电话', width: 120 }, { prop: 'coopStatus', label: '合作状态', width: 100, map: COOP_STATUS },
  { prop: 'qualOk', label: '已通过资质', width: 100 }, { prop: 'qualPending', label: '待审资质', width: 90 },
  { prop: 'userIds', label: '关联账号', width: 90, fmt: (v) => (v && v.length ? v.length + ' 个' : '未关联') }
]
const fields = [
  { prop: 'code', label: '供应商编码', required: true, lockOnEdit: true }, { prop: 'name', label: '供应商名称', required: true },
  { prop: 'shortName', label: '简称' }, { prop: 'contact', label: '联系人' }, { prop: 'phone', label: '电话' }, { prop: 'email', label: '邮箱' },
  { prop: 'address', label: '地址', full: true }, { prop: 'taxNo', label: '税号' }, { prop: 'bankName', label: '开户行' }, { prop: 'bankAccount', label: '银行账号' },
  { prop: 'coopStatus', label: '合作状态', type: 'select', options: coop }, { prop: 'remark', label: '备注', type: 'textarea' }
]
const actions = [{
  label: '关联账号', url: (r) => `/sc/admin/supplier/${r.id}/bind-users`,
  form: { title: '关联供应商账号', tip: '选择「供应商」角色的登录账号。一个账号只能属于一家供应商，供应商登录后只能看到自己的数据。',
    fields: [{ prop: 'userIds', label: '登录账号', type: 'multiselect', optionsKind: 'supplierUser', full: true }], initial: (r) => ({ userIds: r.userIds || [] }) }
}]
</script>
