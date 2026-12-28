<template>
  <div class="dynamic-form-wrap">
    <!-- 顶部受试者基础信息条 -->
    <div class="form-summary-row">
      <div class="summary-item">
        <label class="inline-lbl"><span class="req">*</span>编号</label>
        <el-input v-model="localSubjectNo" size="small" placeholder="ERCP2026008" style="width: 160px" clearable />
      </div>
      <div class="summary-item">
        <label class="inline-lbl"><span class="req">*</span>姓名</label>
        <el-input v-model="localSubjectName" size="small" placeholder="患者姓名" style="width: 140px" clearable />
      </div>
      <el-button size="small" class="btn-teal-outline" style="margin-left: auto" @click="$emit('open-ai-extract')">
        AI 填表
      </el-button>
    </div>

    <!-- 实时临床预警条 -->
    <div v-if="evalState.triggeredAlerts.length" class="alert-stack">
      <div
        v-for="alert in evalState.triggeredAlerts"
        :key="alert.ruleId || alert.title"
        class="alert-banner"
        :class="alert.level === 'DANGER' ? 'is-danger' : 'is-warning'"
      >
        <strong>{{ alert.title }}：</strong>{{ alert.message }}
      </div>
    </div>

    <!-- 医疗页签式阶段切换 -->
    <div class="inner-tabs">
      <button
        v-for="sec in sortedSections"
        :key="sec.sectionKey"
        type="button"
        class="inner-tab"
        :class="{ active: activeSection === sec.sectionKey }"
        @click="activeSection = sec.sectionKey"
      >
        <span>{{ shortTitle(sec.title) }}</span>
        <span v-if="sectionNewFieldCount(sec.sectionKey) > 0" class="v-new-badge">新</span>
      </button>
    </div>

    <!-- 行内标签高密度表单网格 -->
    <div class="inline-form-grid">
      <template v-for="field in fieldsInSection(activeSection)" :key="field.fieldKey">
        <div
          v-if="evalState.visibleSet.has(field.fieldKey)"
          class="f-row"
          :class="{ 'is-wide': field.fieldType === 'TEXTAREA' || field.fieldType === 'CHECKBOX' }"
        >
          <div class="f-label">
            <span v-if="field.required && field.fieldType !== 'COMPUTED'" class="req">*</span>
            <span>{{ field.label }}</span>
            <span v-if="(field.addedInVersion || 1) > 1" class="v-new-badge">v{{ field.addedInVersion }}</span>
          </div>

          <div class="f-ctrl">
            <template v-if="field.fieldType === 'NUMBER'">
              <div class="ctrl-with-unit">
                <el-input
                  v-model="localValues[field.fieldKey]"
                  size="small"
                  type="number"
                  step="any"
                  :placeholder="field.placeholder || formatDomainHint(field) || '数值'"
                  clearable
                >
                  <template v-if="field.domain?.unit" #append>{{ field.domain.unit }}</template>
                </el-input>
              </div>
              <div v-if="rangeWarning(field)" class="inline-err">{{ rangeWarning(field) }}</div>
            </template>

            <template v-else-if="field.fieldType === 'COMPUTED'">
              <div class="computed-input">
                <span class="computed-val">
                  {{
                    evalState.computedValues[field.fieldKey] !== undefined
                      ? evalState.computedValues[field.fieldKey]
                      : '自动计算'
                  }}
                </span>
                <span v-if="field.domain?.unit && evalState.computedValues[field.fieldKey] !== undefined" class="unit-txt">
                  {{ field.domain.unit }}
                </span>
                <span
                  v-if="field.fieldKey === 'bmi' && evalState.computedValues.bmi !== undefined"
                  class="bmi-tag"
                >
                  ({{ bmiLabel(evalState.computedValues.bmi) }})
                </span>
              </div>
            </template>

            <template v-else-if="field.fieldType === 'RADIO'">
              <el-radio-group v-model="localValues[field.fieldKey]" size="small">
                <el-radio-button
                  v-for="opt in field.domain?.options || []"
                  :key="opt.value"
                  :value="opt.value"
                >
                  {{ opt.label }}
                </el-radio-button>
              </el-radio-group>
            </template>

            <template v-else-if="field.fieldType === 'CHECKBOX'">
              <el-checkbox-group v-model="localValues[field.fieldKey]" size="small">
                <el-checkbox
                  v-for="opt in field.domain?.options || []"
                  :key="opt.value"
                  :value="opt.value"
                >
                  {{ opt.label }}
                </el-checkbox>
              </el-checkbox-group>
            </template>

            <template v-else-if="field.fieldType === 'SELECT'">
              <el-select
                v-model="localValues[field.fieldKey]"
                size="small"
                placeholder="请选择"
                clearable
                style="width: 100%"
              >
                <el-option
                  v-for="opt in field.domain?.options || []"
                  :key="opt.value"
                  :label="opt.label"
                  :value="opt.value"
                />
              </el-select>
            </template>

            <template v-else-if="field.fieldType === 'DATE'">
              <el-date-picker
                v-model="localValues[field.fieldKey]"
                size="small"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择日期"
                style="width: 100%"
              />
            </template>

            <template v-else-if="field.fieldType === 'TEXTAREA'">
              <el-input
                v-model="localValues[field.fieldKey]"
                size="small"
                type="textarea"
                :rows="2"
                :placeholder="field.placeholder || ''"
              />
            </template>

            <template v-else>
              <el-input
                v-model="localValues[field.fieldKey]"
                size="small"
                :placeholder="field.placeholder || ''"
                clearable
              />
              <div v-if="regexWarning(field)" class="inline-err">{{ regexWarning(field) }}</div>
            </template>
          </div>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch } from 'vue'
import { evaluateFormState, formatDomainHint } from '../utils/ruleEvaluator'

const props = defineProps({
  template: { type: Object, required: true },
  modelValue: { type: Object, default: () => ({}) },
  subjectNo: { type: String, default: '' },
  subjectName: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue', 'update:subjectNo', 'update:subjectName', 'open-ai-extract'])

const localValues = ref({})
const localSubjectNo = ref(props.subjectNo || '')
const localSubjectName = ref(props.subjectName || '')
const activeSection = ref('')

const sortedSections = computed(() => {
  const secs = (props.template?.sections || []).slice().sort((a, b) => (a.order || 0) - (b.order || 0))
  return secs.length ? secs : [{ sectionKey: 'basic', title: '基础信息', order: 1 }]
})

watch(
  () => props.template,
  (tpl) => {
    if (tpl?.sections?.length && !sortedSections.value.some((s) => s.sectionKey === activeSection.value)) {
      activeSection.value = sortedSections.value[0].sectionKey
    }
    ensureCheckboxArrays()
  },
  { immediate: true, deep: true }
)

watch(
  () => props.modelValue,
  (val) => {
    localValues.value = val ? { ...val } : {}
    ensureCheckboxArrays()
  },
  { immediate: true, deep: true }
)

watch(() => props.subjectNo, (v) => { localSubjectNo.value = v || '' })
watch(() => props.subjectName, (v) => { localSubjectName.value = v || '' })
watch(localSubjectNo, (v) => emit('update:subjectNo', v))
watch(localSubjectName, (v) => emit('update:subjectName', v))

function ensureCheckboxArrays() {
  for (const f of props.template?.fields || []) {
    if (f.fieldType === 'CHECKBOX' && !Array.isArray(localValues.value[f.fieldKey])) {
      localValues.value[f.fieldKey] = []
    }
  }
}

const evalState = computed(() => evaluateFormState(props.template, localValues.value))

watch(
  localValues,
  (val) => {
    emit('update:modelValue', { ...val, ...evalState.value.computedValues })
  },
  { deep: true }
)

function fieldsInSection(sectionKey) {
  return (props.template?.fields || [])
    .filter((f) => f.active !== false && f.sectionKey === sectionKey)
    .slice()
    .sort((a, b) => (a.order || 0) - (b.order || 0))
}

function sectionNewFieldCount(sectionKey) {
  return fieldsInSection(sectionKey).filter(
    (f) => (f.addedInVersion || 1) > 1 && evalState.value.visibleSet.has(f.fieldKey)
  ).length
}

function shortTitle(t = '') {
  return t.replace(/^[一二三四五六七八九十]+、/, '')
}

function rangeWarning(field) {
  const raw = localValues.value[field.fieldKey]
  if (raw === '' || raw === null || raw === undefined) return ''
  const num = Number(raw)
  if (Number.isNaN(num)) return '请输入有效数字'
  const d = field.domain
  if (d?.min !== null && d?.min !== undefined && num < d.min) {
    return `范围 ${d.min} ~ ${d.max}${d.unit ? ' ' + d.unit : ''}`
  }
  if (d?.max !== null && d?.max !== undefined && num > d.max) {
    return `范围 ${d.min} ~ ${d.max}${d.unit ? ' ' + d.unit : ''}`
  }
  return ''
}

function regexWarning(field) {
  const raw = localValues.value[field.fieldKey]
  if (!raw || !field.domain?.regexPattern) return ''
  try {
    const reg = new RegExp(field.domain.regexPattern)
    if (!reg.test(String(raw).trim())) {
      return field.domain.regexMessage || '格式有误'
    }
  } catch {
    return ''
  }
  return ''
}

function bmiLabel(bmi) {
  if (bmi < 18.5) return '偏瘦'
  if (bmi < 24) return '正常'
  if (bmi < 28) return '超重'
  return '肥胖'
}
</script>

<style scoped>
.form-summary-row {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 8px 12px;
  background: #f4f8fb;
  border: 1px solid #d5e0ea;
  border-radius: 2px;
  margin-bottom: 10px;
  flex-wrap: wrap;
}

.summary-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.inline-lbl {
  font-size: 12.5px;
  color: #364b5f;
  font-weight: 500;
}

.req {
  color: var(--danger);
  margin-right: 2px;
}

.alert-stack {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 10px;
}

.alert-banner {
  padding: 7px 12px;
  font-size: 12.5px;
  border-radius: 2px;
}

.alert-banner.is-danger {
  background: var(--danger-bg);
  border: 1px solid var(--danger-border);
  border-left: 4px solid var(--danger);
  color: #8f1d1d;
}

.alert-banner.is-warning {
  background: var(--warning-bg);
  border: 1px solid var(--warning-border);
  border-left: 4px solid var(--warning);
  color: #8a4b00;
}

.inner-tabs {
  display: flex;
  align-items: flex-end;
  gap: 4px;
  background: #f2f6fa;
  border: 1px solid var(--border);
  border-bottom: none;
  padding: 6px 10px 0;
  overflow-x: auto;
}

.inner-tab {
  padding: 5px 13px;
  font-size: 12.5px;
  font-family: var(--font);
  border: 1px solid transparent;
  border-bottom: none;
  background: transparent;
  color: var(--text-sub);
  cursor: pointer;
  border-radius: 3px 3px 0 0;
  white-space: nowrap;
}

.inner-tab.active {
  background: #ffffff;
  border-color: var(--border);
  border-top: 2px solid var(--teal-main);
  color: var(--teal-dark);
  font-weight: 600;
  position: relative;
  top: 1px;
}

.inline-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px 20px;
  padding: 14px 14px;
  border: 1px solid var(--border);
  background: #ffffff;
  max-height: 52vh;
  overflow-y: auto;
}

.f-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.f-row.is-wide {
  grid-column: span 2;
}

.f-label {
  width: 122px;
  text-align: right;
  padding-top: 4px;
  font-size: 12.5px;
  color: #364b5f;
  flex-shrink: 0;
  line-height: 1.3;
}

.f-ctrl {
  flex: 1;
  min-width: 0;
}

.computed-input {
  height: 24px;
  display: flex;
  align-items: center;
  padding: 0 8px;
  background: #f3f7fa;
  border: 1px solid #d5e0ea;
  border-radius: 2px;
  font-size: 12.5px;
}

.computed-val {
  color: var(--teal-dark);
  font-weight: 600;
}

.unit-txt {
  margin-left: 4px;
  color: var(--text-sub);
  font-size: 11.5px;
}

.bmi-tag {
  margin-left: 6px;
  color: var(--text-sub);
  font-size: 11.5px;
}

.inline-err {
  margin-top: 3px;
  font-size: 11.5px;
  color: var(--danger);
}

@media (max-width: 720px) {
  .inline-form-grid {
    grid-template-columns: 1fr;
  }
  .f-row.is-wide {
    grid-column: span 1;
  }
}
</style>
