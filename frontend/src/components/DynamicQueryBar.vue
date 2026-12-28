<template>
  <div class="query-strip med-strip">
    <div class="query-top">
      <div class="query-left">
        <label class="q-item">
          <span>搜索</span>
          <el-input
            v-model="keyword"
            size="small"
            placeholder="姓名 / 编号"
            clearable
            style="width: 170px"
            @keyup.enter="emitSearch"
            @clear="emitSearch"
          />
        </label>

        <el-checkbox v-model="alertOnly" size="small" @change="emitSearch">仅预警</el-checkbox>

        <el-button size="small" class="btn-teal-outline" @click="addFilterRow">+ 筛选字段</el-button>
      </div>

      <div class="query-right">
        <el-button size="small" type="primary" @click="emitSearch">查询</el-button>
        <el-button size="small" class="btn-teal-outline" @click="resetAll">清空</el-button>
        <el-button size="small" class="btn-teal-outline" @click="emitExplain">查询计划</el-button>
      </div>
    </div>

    <div v-if="filters.length > 0" class="filter-rows">
      <div v-for="(row, idx) in filters" :key="idx" class="filter-row">
        <el-select
          v-model="row.fieldKey"
          size="small"
          placeholder="选择字段"
          filterable
          style="width: 200px"
          @change="onFieldChanged(row)"
        >
          <el-option
            v-for="f in allQueryableFields"
            :key="f.fieldKey"
            :label="f.label"
            :value="f.fieldKey"
          >
            <span>{{ f.label }}</span>
            <span v-if="(f.addedInVersion || 1) > 1" class="v-new-badge">v{{ f.addedInVersion }}</span>
          </el-option>
        </el-select>

        <el-select v-model="row.operator" size="small" style="width: 96px">
          <el-option
            v-for="op in operatorOptionsFor(row.fieldKey)"
            :key="op.value"
            :label="op.label"
            :value="op.value"
          />
        </el-select>

        <template v-if="fieldMeta(row.fieldKey)?.domain?.options?.length && row.operator !== 'CONTAINS'">
          <el-select
            v-model="row.value"
            size="small"
            :multiple="row.operator === 'IN'"
            placeholder="选择值"
            clearable
            style="width: 180px"
          >
            <el-option
              v-for="opt in fieldMeta(row.fieldKey).domain.options"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </el-select>
        </template>

        <template v-else-if="row.operator === 'BETWEEN'">
          <el-input
            v-model="row.value"
            size="small"
            :type="isNumericField(row.fieldKey) ? 'number' : 'text'"
            placeholder="最小值"
            style="width: 95px"
          />
          <span class="tilde">~</span>
          <el-input
            v-model="row.secondValue"
            size="small"
            :type="isNumericField(row.fieldKey) ? 'number' : 'text'"
            placeholder="最大值"
            style="width: 95px"
          />
        </template>

        <template v-else>
          <el-input
            v-model="row.value"
            size="small"
            :type="isNumericField(row.fieldKey) ? 'number' : 'text'"
            :placeholder="placeholderFor(row.fieldKey)"
            style="width: 180px"
            @keyup.enter="emitSearch"
          />
        </template>

        <el-button link type="danger" size="small" @click="removeFilterRow(idx)">移除</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch } from 'vue'

const props = defineProps({
  template: { type: Object, default: null }
})

const emit = defineEmits(['search', 'explain'])

const keyword = ref('')
const alertOnly = ref(false)
const filters = ref([])

const allQueryableFields = computed(() => {
  const list = (props.template?.fields || []).filter((f) => f.active !== false)
  return list.slice().sort((a, b) => {
    const va = a.addedInVersion || 1
    const vb = b.addedInVersion || 1
    if (va !== vb) return vb - va
    return (a.order || 0) - (b.order || 0)
  })
})

watch(
  () => props.template?.templateCode,
  () => {
    keyword.value = ''
    alertOnly.value = false
    filters.value = []
  }
)

function fieldMeta(fieldKey) {
  return (props.template?.fields || []).find((f) => f.fieldKey === fieldKey)
}

function isNumericField(fieldKey) {
  const t = fieldMeta(fieldKey)?.fieldType
  return t === 'NUMBER' || t === 'COMPUTED'
}

function operatorOptionsFor(fieldKey) {
  const meta = fieldMeta(fieldKey)
  if (!meta) return [{ label: '=', value: 'EQ' }]
  if (meta.fieldType === 'NUMBER' || meta.fieldType === 'COMPUTED' || meta.fieldType === 'DATE') {
    return [
      { label: '>=', value: 'GTE' },
      { label: '<=', value: 'LTE' },
      { label: '区间', value: 'BETWEEN' },
      { label: '=', value: 'EQ' }
    ]
  }
  if (meta.fieldType === 'RADIO' || meta.fieldType === 'SELECT' || meta.fieldType === 'CHECKBOX') {
    return [
      { label: '=', value: 'EQ' },
      { label: '多选', value: 'IN' }
    ]
  }
  return [
    { label: '包含', value: 'CONTAINS' },
    { label: '=', value: 'EQ' }
  ]
}

function placeholderFor(fieldKey) {
  const meta = fieldMeta(fieldKey)
  return meta?.domain?.unit ? `(${meta.domain.unit})` : '筛选值'
}

function addFilterRow() {
  const firstField = allQueryableFields.value[0]
  const key = firstField ? firstField.fieldKey : ''
  const row = { fieldKey: key, operator: 'EQ', value: '', secondValue: '' }
  onFieldChanged(row)
  filters.value.push(row)
}

function onFieldChanged(row) {
  const ops = operatorOptionsFor(row.fieldKey)
  row.operator = ops[0].value
  row.value = row.operator === 'IN' ? [] : ''
  row.secondValue = ''
}

function removeFilterRow(idx) {
  filters.value.splice(idx, 1)
  emitSearch()
}

function buildPayload() {
  return {
    templateCode: props.template?.templateCode,
    keyword: keyword.value.trim(),
    alertOnly: alertOnly.value,
    filters: filters.value
      .filter((f) => f.fieldKey && ((f.value !== '' && f.value !== null && (!Array.isArray(f.value) || f.value.length > 0)) || f.secondValue !== ''))
      .map((f) => ({
        fieldKey: f.fieldKey,
        operator: f.operator,
        value: f.value,
        secondValue: f.secondValue || null
      }))
  }
}

function emitSearch() { emit('search', buildPayload()) }
function emitExplain() { emit('explain', buildPayload()) }
function resetAll() {
  keyword.value = ''
  alertOnly.value = false
  filters.value = []
  emitSearch()
}

defineExpose({ buildPayload })
</script>

<style scoped>
.query-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.query-left,
.query-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.q-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: #3c5064;
}

.filter-rows {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--border);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.filter-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.tilde {
  color: var(--text-sub);
}
</style>
