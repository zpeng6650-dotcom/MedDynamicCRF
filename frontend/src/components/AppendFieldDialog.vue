<template>
  <el-dialog
    :model-value="modelValue"
    :title="`追加字段 (v${template?.currentVersion || 1})`"
    width="580px"
    destroy-on-close
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div class="preset-row">
      <span class="preset-label">快捷预设</span>
      <el-button size="small" class="btn-teal-outline" @click="fillPctPreset">降钙素原 (PCT)</el-button>
      <el-button size="small" class="btn-teal-outline" @click="fillCrpPreset">C反应蛋白 (CRP)</el-button>
    </div>

    <el-form :model="form" label-width="78px" size="small">
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="字段编码" required>
            <el-input v-model="form.fieldKey" placeholder="pct_level" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="显示名称" required>
            <el-input v-model="form.label" placeholder="降钙素原(PCT)" />
          </el-form-item>
        </el-col>
      </el-row>

      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="所属阶段">
            <el-select v-model="form.sectionKey" style="width: 100%">
              <el-option
                v-for="s in template?.sections || []"
                :key="s.sectionKey"
                :label="s.title"
                :value="s.sectionKey"
              />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="字段类型" required>
            <el-select v-model="form.fieldType" style="width: 100%">
              <el-option label="数值 (NUMBER)" value="NUMBER" />
              <el-option label="单选 (RADIO)" value="RADIO" />
              <el-option label="多选 (CHECKBOX)" value="CHECKBOX" />
              <el-option label="下拉 (SELECT)" value="SELECT" />
              <el-option label="单行文本 (TEXT)" value="TEXT" />
              <el-option label="长文本 (TEXTAREA)" value="TEXTAREA" />
              <el-option label="日期 (DATE)" value="DATE" />
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>

      <el-row :gutter="12">
        <el-col :span="16">
          <el-form-item label="输入提示">
            <el-input v-model="form.placeholder" placeholder="0 ~ 100 ng/mL" />
          </el-form-item>
        </el-col>
        <el-col :span="8">
          <el-form-item label="必填">
            <el-switch v-model="form.required" />
          </el-form-item>
        </el-col>
      </el-row>

      <div v-if="form.fieldType === 'NUMBER'" class="group-box">
        <div class="group-title">数值范围</div>
        <el-row :gutter="8">
          <el-col :span="6">
            <el-input-number v-model="form.min" :controls="false" size="small" style="width: 100%" placeholder="最小值" />
          </el-col>
          <el-col :span="6">
            <el-input-number v-model="form.max" :controls="false" size="small" style="width: 100%" placeholder="最大值" />
          </el-col>
          <el-col :span="6">
            <el-input-number v-model="form.precision" :min="0" :max="4" size="small" style="width: 100%" placeholder="小数" />
          </el-col>
          <el-col :span="6">
            <el-input v-model="form.unit" size="small" placeholder="单位" />
          </el-col>
        </el-row>
      </div>

      <div v-if="['RADIO', 'CHECKBOX', 'SELECT'].includes(form.fieldType)" class="group-box">
        <div class="group-title">可选值（逗号分隔）</div>
        <el-input v-model="form.optionsText" size="small" placeholder="轻度, 中度, 重度" />
      </div>

      <div v-if="form.fieldType === 'TEXT'" class="group-box">
        <div class="group-head">
          <span class="group-title">格式正则</span>
          <div>
            <el-button link type="primary" size="small" @click="applyRegex('phone')">手机号</el-button>
            <el-button link type="primary" size="small" @click="applyRegex('idcard')">身份证</el-button>
          </div>
        </div>
        <el-row :gutter="8">
          <el-col :span="12">
            <el-input v-model="form.regexPattern" size="small" placeholder="正则表达式" />
          </el-col>
          <el-col :span="12">
            <el-input v-model="form.regexMessage" size="small" placeholder="错误提示" />
          </el-col>
        </el-row>
      </div>

      <div class="group-box">
        <div class="group-head">
          <span class="group-title">条件显示</span>
          <el-switch v-model="form.enableVisibility" size="small" />
        </div>
        <el-row v-if="form.enableVisibility" :gutter="8">
          <el-col :span="10">
            <el-select v-model="form.dependsOn" size="small" placeholder="依赖字段" style="width: 100%" filterable>
              <el-option
                v-for="f in activeFields"
                :key="f.fieldKey"
                :label="f.label"
                :value="f.fieldKey"
              />
            </el-select>
          </el-col>
          <el-col :span="6">
            <el-select v-model="form.visOperator" size="small" style="width: 100%">
              <el-option label="=" value="EQ" />
              <el-option label="≠" value="NEQ" />
              <el-option label=">" value="GT" />
              <el-option label=">=" value="GTE" />
              <el-option label="包含" value="CONTAINS" />
            </el-select>
          </el-col>
          <el-col :span="8">
            <el-input v-model="form.expectedValue" size="small" placeholder="触发值" />
          </el-col>
        </el-row>
      </div>
    </el-form>

    <template #footer>
      <el-button size="small" @click="$emit('update:modelValue', false)">取消</el-button>
      <el-button size="small" type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, computed, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api/http'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  template: { type: Object, default: null }
})

const emit = defineEmits(['update:modelValue', 'appended'])

const submitting = ref(false)
const form = ref(createInitialForm())

const activeFields = computed(() => (props.template?.fields || []).filter((f) => f.active !== false))

function createInitialForm() {
  return {
    fieldKey: '',
    label: '',
    sectionKey: props.template?.sections?.[0]?.sectionKey || 'basic',
    fieldType: 'NUMBER',
    required: false,
    placeholder: '',
    min: null,
    max: null,
    precision: 2,
    unit: '',
    optionsText: '',
    regexPattern: '',
    regexMessage: '',
    enableVisibility: false,
    dependsOn: '',
    visOperator: 'EQ',
    expectedValue: ''
  }
}

watch(() => props.modelValue, (open) => { if (open) form.value = createInitialForm() })

function fillPctPreset() {
  const hasFever = activeFields.value.some((f) => f.fieldKey === 'fever_high')
  const preopSec = props.template?.sections?.find((s) => s.sectionKey === 'preop')?.sectionKey
  form.value = {
    ...createInitialForm(),
    fieldKey: 'pct_level',
    label: '降钙素原(PCT)',
    sectionKey: preopSec || props.template?.sections?.[0]?.sectionKey || 'basic',
    fieldType: 'NUMBER',
    required: false,
    placeholder: '0 ~ 100 ng/mL',
    min: 0,
    max: 100,
    precision: 2,
    unit: 'ng/mL',
    enableVisibility: hasFever,
    dependsOn: hasFever ? 'fever_high' : '',
    visOperator: 'EQ',
    expectedValue: hasFever ? '是' : ''
  }
}

function fillCrpPreset() {
  const labSec = props.template?.sections?.find((s) => s.sectionKey === 'lab' || s.sectionKey === 'preop')?.sectionKey
  form.value = {
    ...createInitialForm(),
    fieldKey: 'crp_level',
    label: 'C反应蛋白(CRP)',
    sectionKey: labSec || props.template?.sections?.[0]?.sectionKey || 'basic',
    fieldType: 'NUMBER',
    required: false,
    placeholder: '0 ~ 300 mg/L',
    min: 0,
    max: 300,
    precision: 1,
    unit: 'mg/L',
    enableVisibility: false
  }
}

function applyRegex(kind) {
  if (kind === 'phone') {
    form.value.regexPattern = '^1[3-9]\\d{9}$'
    form.value.regexMessage = '11位手机号'
  } else {
    form.value.regexPattern = '^[1-9]\\d{5}(19|20)\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])\\d{3}[\\dXx]$'
    form.value.regexMessage = '18位身份证号'
  }
}

async function handleSubmit() {
  if (!form.value.fieldKey.trim() || !form.value.label.trim()) {
    ElMessage.warning('请填写字段编码和名称')
    return
  }

  const domain = {}
  if (form.value.fieldType === 'NUMBER') {
    if (form.value.min !== null && form.value.min !== undefined) domain.min = Number(form.value.min)
    if (form.value.max !== null && form.value.max !== undefined) domain.max = Number(form.value.max)
    if (form.value.precision !== null && form.value.precision !== undefined) domain.precision = Number(form.value.precision)
    if (form.value.unit.trim()) domain.unit = form.value.unit.trim()
  } else if (['RADIO', 'CHECKBOX', 'SELECT'].includes(form.value.fieldType)) {
    const opts = form.value.optionsText
      .split(/[,，、;；]/)
      .map((s) => s.trim())
      .filter(Boolean)
      .map((s) => ({ label: s, value: s }))
    if (opts.length === 0) {
      ElMessage.warning('请填写可选值')
      return
    }
    domain.options = opts
  } else if (form.value.fieldType === 'TEXT' && form.value.regexPattern.trim()) {
    domain.regexPattern = form.value.regexPattern.trim()
    domain.regexMessage = form.value.regexMessage.trim()
  }

  let relation = null
  if (form.value.enableVisibility && form.value.dependsOn) {
    relation = {
      visibility: {
        logic: 'AND',
        conditions: [{
          dependsOn: form.value.dependsOn,
          operator: form.value.visOperator || 'EQ',
          expectedValue: form.value.expectedValue
        }]
      }
    }
  }

  const payload = {
    fieldKey: form.value.fieldKey.trim(),
    label: form.value.label.trim(),
    sectionKey: form.value.sectionKey,
    fieldType: form.value.fieldType,
    required: form.value.required,
    placeholder: form.value.placeholder.trim(),
    domain: Object.keys(domain).length ? domain : null,
    relation
  }

  submitting.value = true
  try {
    const res = await api.appendField(props.template.templateCode, payload)
    ElMessage.success(`已追加「${payload.label}」(v${res.data.currentVersion})`)
    emit('appended', res.data)
    emit('update:modelValue', false)
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.preset-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  background: #f4f8fb;
  border: 1px solid #d5e0ea;
  border-radius: 2px;
  margin-bottom: 12px;
}

.preset-label {
  font-size: 12px;
  color: var(--text-sub);
}

.group-box {
  background: #f7fafc;
  border: 1px solid #dbe4ed;
  border-radius: 2px;
  padding: 10px 12px;
  margin-bottom: 10px;
}

.group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.group-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--panel-head-text);
  margin-bottom: 8px;
}

.group-head .group-title {
  margin-bottom: 0;
}
</style>
