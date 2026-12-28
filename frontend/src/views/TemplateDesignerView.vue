<template>
  <div class="page-shell">
    <div class="split-layout">
      <!-- 左侧模板列表 -->
      <aside class="med-panel">
        <div class="med-panel-head">
          <span>模板</span>
          <el-button size="small" type="primary" @click="openNewTemplateDialog">+ 新建</el-button>
        </div>

        <div class="tpl-list">
          <div
            v-for="t in templates"
            :key="t.templateCode"
            class="tpl-list-item"
            :class="{ active: selectedTemplate?.templateCode === t.templateCode }"
            @click="selectTemplate(t.templateCode)"
          >
            <span class="tpl-list-name">{{ t.name }}</span>
            <span class="ver-tag">v{{ t.currentVersion }}</span>
          </div>
        </div>
      </aside>

      <!-- 右侧模板配置面板 -->
      <section v-if="selectedTemplate" class="med-panel main-col">
        <div class="med-panel-head">
          <span>{{ selectedTemplate.name }} (v{{ selectedTemplate.currentVersion }})</span>
          <div class="head-actions">
            <el-button size="small" class="btn-teal-outline" @click="alertDialogVisible = true">+ 新增预警</el-button>
            <el-button size="small" type="primary" @click="appendDialogVisible = true">+ 新增字段</el-button>
          </div>
        </div>

        <div class="inner-tabs">
          <div class="inner-tab-btns">
            <button type="button" class="inner-tab" :class="{ active: activeTab === 'fields' }" @click="activeTab = 'fields'">
              字段 ({{ selectedTemplate.fields?.length || 0 }})
            </button>
            <button type="button" class="inner-tab" :class="{ active: activeTab === 'alerts' }" @click="activeTab = 'alerts'">
              预警 ({{ selectedTemplate.alertRules?.length || 0 }})
            </button>
            <button type="button" class="inner-tab" :class="{ active: activeTab === 'json' }" @click="activeTab = 'json'">
              JSON
            </button>
          </div>

          <div v-if="activeTab === 'fields' && (selectedTemplate.sections?.length || 0) > 1" class="stage-filter">
            <button type="button" class="stage-chip" :class="{ active: selectedSection === 'ALL' }" @click="selectedSection = 'ALL'">
              全部
            </button>
            <button
              v-for="sec in selectedTemplate.sections"
              :key="sec.sectionKey"
              type="button"
              class="stage-chip"
              :class="{ active: selectedSection === sec.sectionKey }"
              @click="selectedSection = sec.sectionKey"
            >
              {{ shortSectionTitle(sec.title) }}
            </button>
          </div>
        </div>

        <!-- 字段列表（6列紧凑对齐，零溢出） -->
        <div v-if="activeTab === 'fields'" class="table-wrap">
          <el-table :data="filteredFields" border stripe size="small" style="width: 100%">
            <el-table-column label="字段" min-width="170">
              <template #default="{ row }">
                <span class="field-name" :class="{ 'is-disabled': row.active === false }">{{ row.label }}</span>
                <span v-if="(row.addedInVersion || 1) > 1" class="v-new-badge">v{{ row.addedInVersion }}</span>
                <span v-if="row.active === false" class="off-badge">停用</span>
                <div class="field-code">{{ row.fieldKey }}</div>
              </template>
            </el-table-column>

            <el-table-column label="类型" width="76">
              <template #default="{ row }">{{ formatFieldType(row.fieldType) }}</template>
            </el-table-column>

            <el-table-column label="必填" width="54" align="center">
              <template #default="{ row }">
                <span :class="row.required ? 'req-yes' : 'req-no'">{{ row.required ? '是' : '否' }}</span>
              </template>
            </el-table-column>

            <el-table-column label="数据域" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">{{ describeDomain(row) }}</template>
            </el-table-column>

            <el-table-column label="联动规则" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">
                <span :class="hasRelation(row) ? 'rel-txt' : 'muted-txt'">{{ describeRelation(row) }}</span>
              </template>
            </el-table-column>

            <el-table-column label="操作" width="100" align="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openEditField(row)">编辑</el-button>
                <el-popconfirm
                  v-if="row.active !== false"
                  title="停用后保留历史数据，确认？"
                  @confirm="handleDisableField(row.fieldKey)"
                >
                  <template #reference>
                    <el-button link type="danger" size="small">停用</el-button>
                  </template>
                </el-popconfirm>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <!-- 预警规则 -->
        <div v-else-if="activeTab === 'alerts'" class="rule-list">
          <div v-for="rule in selectedTemplate.alertRules || []" :key="rule.ruleId" class="rule-row">
            <div class="rule-top">
              <span class="rule-title">{{ rule.title }}</span>
              <span class="med-tag" :class="rule.level === 'DANGER' ? 'is-danger' : 'is-warning'">
                {{ rule.level === 'DANGER' ? '高危' : '提示' }} · {{ rule.logic === 'OR' ? '任一' : '同时' }}
              </span>
            </div>
            <p class="rule-msg">{{ rule.message }}</p>
            <div class="rule-conds">
              <span v-for="(c, idx) in rule.conditions || []" :key="idx" class="cond-chip">
                {{ formatCondition(c) }}
              </span>
            </div>
          </div>
          <el-empty v-if="!selectedTemplate.alertRules?.length" description="暂无预警规则" />
        </div>

        <!-- JSON -->
        <div v-else style="padding: 12px">
          <pre class="code-viewer" style="max-height: 540px">{{ JSON.stringify(selectedTemplate, null, 2) }}</pre>
        </div>
      </section>
    </div>

    <AppendFieldDialog
      v-model="appendDialogVisible"
      :template="selectedTemplate"
      @appended="onTemplateUpdated"
    />

    <el-dialog v-model="newTplVisible" title="新建表单模板" width="600px">
      <el-form :model="newTplForm" label-width="76px" size="small">
        <el-row :gutter="10">
          <el-col :span="12">
            <el-form-item label="模板编码" required>
              <el-input v-model="newTplForm.templateCode" placeholder="CARDIO_FOLLOWUP" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="分类">
              <el-input v-model="newTplForm.category" placeholder="心内科研究" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="模板名称" required>
          <el-input v-model="newTplForm.name" placeholder="冠心病术后随访表" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="newTplForm.description" type="textarea" :rows="2" />
        </el-form-item>

        <div class="init-box">
          <div class="init-head">
            <span>初始字段</span>
            <el-button size="small" link type="primary" @click="addInitField">+ 添加</el-button>
          </div>
          <div v-for="(f, i) in newTplForm.fields" :key="i" class="init-row">
            <el-input v-model="f.fieldKey" size="small" placeholder="编码" style="width: 120px" />
            <el-input v-model="f.label" size="small" placeholder="名称" style="width: 130px" />
            <el-select v-model="f.fieldType" size="small" style="width: 96px">
              <el-option label="数值" value="NUMBER" />
              <el-option label="文本" value="TEXT" />
              <el-option label="单选" value="RADIO" />
              <el-option label="日期" value="DATE" />
            </el-select>
            <el-input v-model="f.extra" size="small" :placeholder="f.fieldType === 'RADIO' ? '选项用逗号分隔' : '单位'" style="flex: 1" />
            <el-button link type="danger" size="small" @click="newTplForm.fields.splice(i, 1)">删</el-button>
          </div>
        </div>
      </el-form>
      <template #footer>
        <el-button size="small" @click="newTplVisible = false">取消</el-button>
        <el-button size="small" type="primary" :loading="creatingTpl" @click="handleCreateTemplate">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editFieldVisible" title="编辑字段" width="420px">
      <el-form :model="editFieldForm" label-width="76px" size="small">
        <el-form-item label="显示名称">
          <el-input v-model="editFieldForm.label" />
        </el-form-item>
        <el-form-item label="必填">
          <el-switch v-model="editFieldForm.required" />
        </el-form-item>
        <template v-if="editFieldForm.fieldType === 'NUMBER'">
          <el-form-item label="最小值">
            <el-input-number v-model="editFieldForm.min" :controls="false" style="width: 100%" />
          </el-form-item>
          <el-form-item label="最大值">
            <el-input-number v-model="editFieldForm.max" :controls="false" style="width: 100%" />
          </el-form-item>
          <el-form-item label="单位">
            <el-input v-model="editFieldForm.unit" />
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button size="small" @click="editFieldVisible = false">取消</el-button>
        <el-button size="small" type="primary" @click="handleSaveFieldPatch">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="alertDialogVisible" title="新增预警规则" width="500px">
      <el-form :model="alertForm" label-width="76px" size="small">
        <el-form-item label="规则标题" required>
          <el-input v-model="alertForm.title" placeholder="例如 感染高危预警" />
        </el-form-item>
        <el-form-item label="级别">
          <el-radio-group v-model="alertForm.level">
            <el-radio-button value="DANGER">高危</el-radio-button>
            <el-radio-button value="WARNING">提示</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="触发条件" required>
          <div style="display: flex; gap: 6px; width: 100%">
            <el-select v-model="alertForm.dependsOn" placeholder="字段" filterable style="flex: 1">
              <el-option
                v-for="f in selectedTemplate?.fields || []"
                :key="f.fieldKey"
                :label="f.label"
                :value="f.fieldKey"
              />
            </el-select>
            <el-select v-model="alertForm.operator" style="width: 78px">
              <el-option label=">" value="GT" />
              <el-option label=">=" value="GTE" />
              <el-option label="=" value="EQ" />
              <el-option label="<" value="LT" />
            </el-select>
            <el-input v-model="alertForm.expectedValue" placeholder="阈值" style="width: 86px" />
          </div>
        </el-form-item>
        <el-form-item label="提示文案">
          <el-input v-model="alertForm.message" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button size="small" @click="alertDialogVisible = false">取消</el-button>
        <el-button size="small" type="primary" @click="handleAddAlertRule">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api/http'
import AppendFieldDialog from '../components/AppendFieldDialog.vue'

const templates = ref([])
const selectedTemplate = ref(null)
const activeTab = ref('fields')
const selectedSection = ref('ALL')
const appendDialogVisible = ref(false)

const newTplVisible = ref(false)
const creatingTpl = ref(false)
const newTplForm = ref({ templateCode: '', name: '', category: '临床研究', description: '', fields: [] })

const editFieldVisible = ref(false)
const editFieldForm = ref({})

const alertDialogVisible = ref(false)
const alertForm = ref({ title: '', level: 'DANGER', dependsOn: '', operator: 'GT', expectedValue: '', message: '' })

const fieldLabelMap = computed(() => {
  const m = {}
  for (const f of selectedTemplate.value?.fields || []) m[f.fieldKey] = f.label
  return m
})

const filteredFields = computed(() => {
  const all = selectedTemplate.value?.fields || []
  return selectedSection.value === 'ALL' ? all : all.filter((f) => f.sectionKey === selectedSection.value)
})

async function loadAll(targetCode = null) {
  const res = await api.listTemplates()
  templates.value = res.data || []
  if (templates.value.length) {
    const code = targetCode && templates.value.some((t) => t.templateCode === targetCode)
      ? targetCode
      : templates.value[0].templateCode
    await selectTemplate(code)
  }
}

async function selectTemplate(code) {
  const res = await api.getTemplate(code)
  selectedTemplate.value = res.data
  selectedSection.value = 'ALL'
}

function onTemplateUpdated(updated) {
  selectedTemplate.value = updated
  const idx = templates.value.findIndex((t) => t.templateCode === updated.templateCode)
  if (idx >= 0) templates.value[idx] = updated
}

function openNewTemplateDialog() {
  newTplForm.value = {
    templateCode: '',
    name: '',
    category: '专科研究',
    description: '',
    fields: [
      { fieldKey: 'gender', label: '性别', fieldType: 'RADIO', extra: '男,女' },
      { fieldKey: 'age', label: '年龄', fieldType: 'NUMBER', extra: '岁' }
    ]
  }
  newTplVisible.value = true
}

function addInitField() {
  newTplForm.value.fields.push({ fieldKey: '', label: '', fieldType: 'TEXT', extra: '' })
}

async function handleCreateTemplate() {
  if (!newTplForm.value.templateCode.trim() || !newTplForm.value.name.trim()) {
    ElMessage.warning('请填写模板编码和名称')
    return
  }
  creatingTpl.value = true
  try {
    const builtFields = newTplForm.value.fields
      .filter((f) => f.fieldKey.trim() && f.label.trim())
      .map((f, idx) => {
        const domain = {}
        if (f.fieldType === 'RADIO') {
          domain.options = (f.extra || '是,否').split(/[,，]/).map((s) => s.trim()).filter(Boolean).map((s) => ({ label: s, value: s }))
        } else if (f.fieldType === 'NUMBER' && f.extra.trim()) {
          domain.unit = f.extra.trim()
        }
        return {
          fieldKey: f.fieldKey.trim(),
          label: f.label.trim(),
          sectionKey: 'basic',
          fieldType: f.fieldType,
          required: idx < 2,
          domain: Object.keys(domain).length ? domain : null
        }
      })

    const res = await api.createTemplate({
      templateCode: newTplForm.value.templateCode.trim(),
      name: newTplForm.value.name.trim(),
      category: newTplForm.value.category.trim(),
      description: newTplForm.value.description.trim(),
      sections: [{ sectionKey: 'basic', title: '基础信息', order: 1 }],
      fields: builtFields
    })
    ElMessage.success('已创建')
    newTplVisible.value = false
    await loadAll(res.data.templateCode)
  } finally {
    creatingTpl.value = false
  }
}

function openEditField(row) {
  editFieldForm.value = {
    fieldKey: row.fieldKey,
    fieldType: row.fieldType,
    label: row.label,
    required: Boolean(row.required),
    min: row.domain?.min ?? null,
    max: row.domain?.max ?? null,
    unit: row.domain?.unit || '',
    originalDomain: row.domain ? JSON.parse(JSON.stringify(row.domain)) : {}
  }
  editFieldVisible.value = true
}

async function handleSaveFieldPatch() {
  const patch = { label: editFieldForm.value.label, required: editFieldForm.value.required }
  if (editFieldForm.value.fieldType === 'NUMBER') {
    patch.domain = {
      ...editFieldForm.value.originalDomain,
      min: editFieldForm.value.min,
      max: editFieldForm.value.max,
      unit: editFieldForm.value.unit
    }
  }
  const res = await api.updateField(selectedTemplate.value.templateCode, editFieldForm.value.fieldKey, patch)
  onTemplateUpdated(res.data)
  editFieldVisible.value = false
  ElMessage.success('已更新')
}

async function handleDisableField(fieldKey) {
  const res = await api.disableField(selectedTemplate.value.templateCode, fieldKey)
  onTemplateUpdated(res.data)
  ElMessage.success('已停用')
}

async function handleAddAlertRule() {
  if (!alertForm.value.title.trim() || !alertForm.value.dependsOn) {
    ElMessage.warning('请填写规则标题和字段')
    return
  }
  const numCandidate = Number(alertForm.value.expectedValue)
  const expected = !Number.isNaN(numCandidate) && alertForm.value.expectedValue !== ''
    ? numCandidate
    : alertForm.value.expectedValue

  const res = await api.addAlertRule(selectedTemplate.value.templateCode, {
    title: alertForm.value.title.trim(),
    level: alertForm.value.level,
    logic: 'AND',
    conditions: [{ dependsOn: alertForm.value.dependsOn, operator: alertForm.value.operator, expectedValue: expected }],
    message: alertForm.value.message.trim() || alertForm.value.title
  })
  onTemplateUpdated(res.data)
  alertDialogVisible.value = false
  alertForm.value = { title: '', level: 'DANGER', dependsOn: '', operator: 'GT', expectedValue: '', message: '' }
  ElMessage.success('已保存')
}

function shortSectionTitle(title = '') {
  return title.replace(/^[一二三四五六七八九十]+、/, '').slice(0, 4)
}

function formatFieldType(type) {
  const map = { TEXT: '文本', TEXTAREA: '长文本', NUMBER: '数值', DATE: '日期', RADIO: '单选', CHECKBOX: '多选', SELECT: '下拉', COMPUTED: '计算' }
  return map[type] || type
}

function formatOp(op) {
  const map = { EQ: '=', NEQ: '≠', GT: '>', GTE: '>=', LT: '<', LTE: '<=', IN: '属于', CONTAINS: '包含' }
  return map[op] || op
}

function formatCondition(c) {
  return `${fieldLabelMap.value[c.dependsOn] || c.dependsOn} ${formatOp(c.operator)} ${c.expectedValue}`
}

function hasRelation(row) {
  return Boolean(row.relation?.visibility?.conditions?.length || row.relation?.compute)
}

function describeDomain(row) {
  const d = row.domain
  if (!d) return '—'
  const parts = []
  if ((d.min !== null && d.min !== undefined) || (d.max !== null && d.max !== undefined)) {
    parts.push(`${d.min ?? '-∞'} ~ ${d.max ?? '+∞'}${d.unit ? ' ' + d.unit : ''}`)
  }
  if (d.options?.length) parts.push(d.options.map((o) => o.value).join(' / '))
  if (d.regexPattern) parts.push('正则校验')
  return parts.join(' · ') || (d.unit || '—')
}

function describeRelation(row) {
  const rel = row.relation
  if (!rel) return '—'
  const parts = []
  if (rel.visibility?.conditions?.length) {
    parts.push(rel.visibility.conditions.map(formatCondition).join(rel.visibility.logic === 'OR' ? ' 或 ' : ' 且 ') + ' 时显示')
  }
  if (rel.compute) {
    const src = (rel.compute.sourceFields || []).map((k) => fieldLabelMap.value[k] || k)
    if (rel.compute.formulaType === 'BMI') parts.push(`${src.join('、')}计算 BMI`)
    else if (rel.compute.formulaType === 'DAYS_DIFF') parts.push(`${src.join('至')}天数`)
    else parts.push(`${src.join('、')}计算`)
  }
  return parts.join('；') || '—'
}

onMounted(() => loadAll())
</script>

<style scoped>
.split-layout {
  display: grid;
  grid-template-columns: 226px minmax(0, 1fr);
  gap: 12px;
  align-items: start;
}

.tpl-list-item {
  padding: 10px 12px;
  border-bottom: 1px solid #e8eef4;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  cursor: pointer;
}

.tpl-list-item:hover { background: #f2f8f9; }
.tpl-list-item.active {
  background: #e5f3f4;
  border-left: 3px solid var(--teal-main);
}

.tpl-list-name {
  font-size: 13px;
  font-weight: 600;
  color: #1b3145;
  line-height: 1.35;
}

.main-col { min-width: 0; }
.head-actions { display: flex; gap: 6px; }

.inner-tabs {
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--border);
  background: #f5f8fb;
  padding: 6px 12px 0;
  gap: 8px;
  flex-wrap: wrap;
}

.inner-tab-btns { display: flex; gap: 4px; }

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

.stage-filter {
  display: flex;
  gap: 4px;
  padding-bottom: 6px;
  flex-wrap: wrap;
}

.stage-chip {
  padding: 2px 8px;
  font-size: 12px;
  font-family: var(--font);
  border: 1px solid #cad6e2;
  background: #ffffff;
  color: #465b6e;
  border-radius: 2px;
  cursor: pointer;
}

.stage-chip.active {
  background: var(--teal-main);
  border-color: var(--teal-dark);
  color: #ffffff;
}

.table-wrap { width: 100%; overflow-x: auto; }
.field-name { font-weight: 600; color: var(--text-main); }
.field-name.is-disabled { color: var(--text-muted); text-decoration: line-through; }
.off-badge { font-size: 11px; color: var(--text-muted); background: #eef2f6; padding: 0 4px; border-radius: 2px; margin-left: 4px; }
.field-code { font-family: var(--font-mono); font-size: 11px; color: var(--text-muted); line-height: 1.2; margin-top: 2px; }
.req-yes { color: var(--danger); font-weight: 600; }
.req-no { color: var(--text-muted); }
.rel-txt { color: var(--teal-dark); }
.muted-txt { color: var(--text-muted); }

.rule-list { padding: 12px; display: flex; flex-direction: column; gap: 10px; }
.rule-row { padding: 12px 14px; background: #f7fafc; border: 1px solid var(--border); border-radius: 2px; }
.rule-top { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
.rule-title { font-size: 13.5px; font-weight: 700; color: var(--panel-head-text); }
.rule-msg { margin: 6px 0 8px; font-size: 12.5px; color: var(--text-sub); }
.rule-conds { display: flex; gap: 6px; flex-wrap: wrap; }
.cond-chip { font-size: 12px; background: #ffffff; border: 1px solid var(--border); padding: 1px 8px; border-radius: 2px; }

.init-box { background: #f7fafc; border: 1px solid #dbe4ed; border-radius: 2px; padding: 10px; }
.init-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; font-size: 12.5px; font-weight: 600; }
.init-row { display: flex; gap: 6px; margin-bottom: 6px; align-items: center; }

@media (max-width: 920px) {
  .split-layout { grid-template-columns: 1fr; }
}
</style>
