<template>
  <div class="page-shell">
    <!-- 模板页签切换条 -->
    <div class="med-subtabs">
      <button
        v-for="tpl in templates"
        :key="tpl.templateCode"
        type="button"
        class="med-subtab"
        :class="{ active: currentTemplate?.templateCode === tpl.templateCode }"
        @click="selectTemplate(tpl.templateCode)"
      >
        <span>{{ tpl.name }}</span>
        <span class="ver-tag">v{{ tpl.currentVersion }}</span>
      </button>
    </div>

    <!-- 紧凑操作工具条 -->
    <div class="action-strip med-strip">
      <div class="btn-group">
        <el-button size="small" type="primary" @click="openCreateDialog" :disabled="!currentTemplate">
          + 新建病例
        </el-button>
        <el-button size="small" class="btn-teal-outline" @click="appendDialogVisible = true" :disabled="!currentTemplate">
          + 追加字段
        </el-button>
        <el-button size="small" class="btn-teal-outline" @click="openAiQuickCreate" :disabled="!currentTemplate">
          AI 填表
        </el-button>
        <el-popconfirm
          title="确认恢复初始演示数据？"
          confirm-button-text="重置"
          cancel-button-text="取消"
          @confirm="handleResetDemo"
        >
          <template #reference>
            <el-button size="small">重置</el-button>
          </template>
        </el-popconfirm>
      </div>
    </div>

    <!-- 动态组合查询栏 -->
    <DynamicQueryBar
      ref="queryBarRef"
      :template="currentTemplate"
      @search="handleSearch"
      @explain="handleExplain"
    />

    <!-- 病例列表（浅灰蓝栏头 + 紧凑医疗表格） -->
    <div class="med-panel">
      <div class="med-panel-head">
        <span>病例列表</span>
        <div class="head-right">
          <span class="total-txt">共 {{ total }} 条</span>
          <el-popover placement="bottom-end" :width="260" trigger="click">
            <template #reference>
              <el-button size="small">显示列 ({{ visibleDynamicColumns.length }})</el-button>
            </template>
            <div class="col-picker">
              <div class="col-picker-title">显示列配置</div>
              <el-checkbox-group v-model="selectedColumnKeys" class="col-picker-list">
                <el-checkbox
                  v-for="f in activeFields"
                  :key="f.fieldKey"
                  :value="f.fieldKey"
                  style="display: block; margin: 3px 0"
                >
                  {{ f.label }}
                  <span v-if="(f.addedInVersion || 1) > 1" class="v-new-badge">v{{ f.addedInVersion }}</span>
                </el-checkbox>
              </el-checkbox-group>
            </div>
          </el-popover>
        </div>
      </div>

      <el-table :data="records" v-loading="tableLoading" border stripe style="width: 100%">
        <el-table-column prop="subjectNo" label="编号" width="128" fixed="left">
          <template #default="{ row }">
            <span class="mono-id">{{ row.subjectNo }}</span>
          </template>
        </el-table-column>

        <el-table-column prop="subjectName" label="姓名" width="90" fixed="left">
          <template #default="{ row }">
            <strong>{{ row.subjectName }}</strong>
          </template>
        </el-table-column>

        <el-table-column label="版本" width="64" align="center">
          <template #default="{ row }">
            <span :class="(row.templateVersionAtSubmit || 1) > 1 ? 'v-new-badge' : 'ver-tag'" style="margin: 0">
              v{{ row.templateVersionAtSubmit || 1 }}
            </span>
          </template>
        </el-table-column>

        <el-table-column label="预警" min-width="190">
          <template #default="{ row }">
            <template v-if="row.triggeredAlerts && row.triggeredAlerts.length">
              <span
                v-for="alert in row.triggeredAlerts"
                :key="alert"
                class="med-tag"
                :class="alert.includes('PEP') || alert.includes('代谢') ? 'is-danger' : 'is-warning'"
              >
                {{ alert }}
              </span>
            </template>
            <span v-else class="med-tag is-ok">正常</span>
          </template>
        </el-table-column>

        <el-table-column
          v-for="col in visibleDynamicColumns"
          :key="col.fieldKey"
          :min-width="(col.addedInVersion || 1) > 1 ? 136 : 108"
        >
          <template #header>
            <span>{{ col.label }}</span>
            <span v-if="(col.addedInVersion || 1) > 1" class="v-new-badge">v{{ col.addedInVersion }}</span>
          </template>
          <template #default="{ row }">
            <template v-if="hasFieldValue(row, col.fieldKey)">
              <span>{{ formatCellValue(row.values[col.fieldKey], col) }}</span>
            </template>
            <template v-else-if="(row.templateVersionAtSubmit || 1) < (col.addedInVersion || 1)">
              <span class="v1-uncollected-tag">未采集(v{{ row.templateVersionAtSubmit || 1 }})</span>
            </template>
            <template v-else>
              <span class="empty-cell">—</span>
            </template>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="196" fixed="right" align="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEditDialog(row)">编辑</el-button>
            <el-button link type="primary" size="small" @click="openBsonDetail(row)">BSON</el-button>
            <el-button link type="primary" size="small" @click="openSingleAiAnalysis(row)">分析</el-button>
            <el-popconfirm title="确认删除此病例？" @confirm="handleDelete(row.id)">
              <template #reference>
                <el-button link type="danger" size="small">删除</el-button>
              </template>
            </el-popconfirm>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager-row">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          size="small"
          layout="total, sizes, prev, pager, next"
          @current-change="fetchRecords"
          @size-change="fetchRecords"
        />
      </div>
    </div>

    <!-- 新建 / 编辑病例弹窗 -->
    <el-dialog
      v-model="recordDialogVisible"
      :title="editingId ? '编辑病例' : `新建病例 (v${currentTemplate?.currentVersion || 1})`"
      width="880px"
      top="5vh"
      destroy-on-close
    >
      <DynamicFormRenderer
        v-if="currentTemplate"
        :template="currentTemplate"
        v-model="formValues"
        v-model:subject-no="formSubjectNo"
        v-model:subject-name="formSubjectName"
        @open-ai-extract="aiDrawerVisible = true"
      />
      <template #footer>
        <el-button size="small" @click="recordDialogVisible = false">取消</el-button>
        <el-button size="small" type="primary" :loading="savingRecord" @click="handleSaveRecord">
          保存
        </el-button>
      </template>
    </el-dialog>

    <AppendFieldDialog
      v-model="appendDialogVisible"
      :template="currentTemplate"
      @appended="onFieldAppended"
    />

    <MongoInspectorDrawer
      v-model="inspectorVisible"
      :loading="inspectorLoading"
      :data="inspectorData"
    />

    <AiAssistantDrawer
      v-model="aiDrawerVisible"
      :template="currentTemplate"
      @apply="onAiExtractedApply"
    />

    <el-dialog v-model="bsonModalVisible" title="BSON 文档" width="640px">
      <pre class="code-viewer" style="max-height: 520px">{{ rawBsonDetail }}</pre>
    </el-dialog>

    <el-drawer v-model="aiReportVisible" title="临床风险分析" size="480px">
      <div v-loading="aiReportLoading">
        <template v-if="aiReportData">
          <div class="report-badges">
            <span class="med-tag" :class="riskTagClass(aiReportData.riskLevel)">
              风险：{{ aiReportData.riskLevel }}
            </span>
            <span class="ver-tag">
              {{ aiReportData.engineMode === 'ONLINE_LLM' ? '在线模型' : '离线引擎' }}
            </span>
          </div>
          <div class="md-report" v-html="renderSimpleMarkdown(aiReportData.markdownReport)" />
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage, ElNotification } from 'element-plus'
import { api } from '../api/http'
import { renderSimpleMarkdown } from '../utils/ruleEvaluator'
import DynamicFormRenderer from '../components/DynamicFormRenderer.vue'
import AppendFieldDialog from '../components/AppendFieldDialog.vue'
import DynamicQueryBar from '../components/DynamicQueryBar.vue'
import MongoInspectorDrawer from '../components/MongoInspectorDrawer.vue'
import AiAssistantDrawer from '../components/AiAssistantDrawer.vue'

const templates = ref([])
const currentTemplate = ref(null)
const records = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const tableLoading = ref(false)
const lastQueryPayload = ref(null)
const queryBarRef = ref(null)

const selectedColumnKeys = ref([])

const recordDialogVisible = ref(false)
const editingId = ref(null)
const formSubjectNo = ref('')
const formSubjectName = ref('')
const formValues = ref({})
const savingRecord = ref(false)

const appendDialogVisible = ref(false)
const inspectorVisible = ref(false)
const inspectorLoading = ref(false)
const inspectorData = ref(null)
const aiDrawerVisible = ref(false)

const bsonModalVisible = ref(false)
const rawBsonDetail = ref('')
const aiReportVisible = ref(false)
const aiReportLoading = ref(false)
const aiReportData = ref(null)

const activeFields = computed(() =>
  (currentTemplate.value?.fields || [])
    .filter((f) => f.active !== false)
    .slice()
    .sort((a, b) => {
      const va = a.addedInVersion || 1
      const vb = b.addedInVersion || 1
      if (va !== vb) return vb - va
      return (a.order || 0) - (b.order || 0)
    })
)

const visibleDynamicColumns = computed(() =>
  activeFields.value.filter((f) => selectedColumnKeys.value.includes(f.fieldKey))
)

function initDefaultColumns(tpl) {
  const fields = (tpl?.fields || []).filter((f) => f.active !== false)
  const newOnes = fields.filter((f) => (f.addedInVersion || 1) > 1).map((f) => f.fieldKey)
  const preferredByTpl =
    tpl.templateCode === 'ERCP_CRF_V2'
      ? ['gender', 'age', 'bmi', 'fever_high', 'body_temp', 'stone_diameter_mm', 'procedure_type', 'postop_amylase']
      : ['gender', 'age', 'bmi', 'systolic_bp', 'diastolic_bp', 'fasting_glucose', 'smoking_status']
  const availablePreferred = preferredByTpl.filter((k) => fields.some((f) => f.fieldKey === k))
  const fallback = fields.slice(0, 6).map((f) => f.fieldKey)
  selectedColumnKeys.value = [...new Set([...newOnes, ...(availablePreferred.length ? availablePreferred : fallback)])]
}

async function loadTemplates(keepCode = null) {
  const res = await api.listTemplates()
  templates.value = res.data || []
  if (templates.value.length > 0) {
    const targetCode = keepCode && templates.value.some((t) => t.templateCode === keepCode)
      ? keepCode
      : templates.value[0].templateCode
    await selectTemplate(targetCode)
  }
}

async function selectTemplate(code) {
  const res = await api.getTemplate(code)
  currentTemplate.value = res.data
  initDefaultColumns(res.data)
  page.value = 1
  lastQueryPayload.value = { templateCode: code, keyword: '', alertOnly: false, filters: [] }
  await fetchRecords()
}

async function fetchRecords() {
  if (!currentTemplate.value) return
  tableLoading.value = true
  try {
    const payload = {
      ...(lastQueryPayload.value || {}),
      templateCode: currentTemplate.value.templateCode,
      page: page.value,
      size: size.value
    }
    const res = await api.queryRecords(payload)
    records.value = res.data.items || []
    total.value = res.data.total || 0
  } finally {
    tableLoading.value = false
  }
}

function handleSearch(payload) {
  lastQueryPayload.value = payload
  page.value = 1
  fetchRecords()
}

async function handleExplain(payload) {
  inspectorVisible.value = true
  inspectorLoading.value = true
  try {
    const res = await api.explainQuery({
      ...payload,
      templateCode: currentTemplate.value.templateCode
    })
    inspectorData.value = res.data
  } finally {
    inspectorLoading.value = false
  }
}

function openCreateDialog() {
  editingId.value = null
  const prefix = currentTemplate.value?.templateCode === 'ERCP_CRF_V2' ? 'ERCP2026' : 'CHK2026'
  formSubjectNo.value = `${prefix}${String(Math.floor(100 + Math.random() * 899))}`
  formSubjectName.value = ''
  formValues.value = {}
  recordDialogVisible.value = true
}

function openAiQuickCreate() {
  openCreateDialog()
  aiDrawerVisible.value = true
}

function openEditDialog(row) {
  editingId.value = row.id
  formSubjectNo.value = row.subjectNo
  formSubjectName.value = row.subjectName
  formValues.value = JSON.parse(JSON.stringify(row.values || {}))
  recordDialogVisible.value = true
}

async function handleSaveRecord() {
  if (!formSubjectNo.value.trim() || !formSubjectName.value.trim()) {
    ElMessage.warning('请填写编号和姓名')
    return
  }
  savingRecord.value = true
  try {
    const payload = {
      templateCode: currentTemplate.value.templateCode,
      subjectNo: formSubjectNo.value.trim(),
      subjectName: formSubjectName.value.trim(),
      values: formValues.value
    }
    const res = editingId.value
      ? await api.updateRecord(editingId.value, payload)
      : await api.createRecord(payload)

    const alerts = res.data?.triggeredAlerts || []
    if (alerts.length > 0) {
      ElNotification({
        title: '已保存（触发临床预警）',
        message: alerts.map((a) => a.title).join('；'),
        type: 'warning',
        duration: 5000
      })
    } else {
      ElMessage.success('已保存')
    }
    recordDialogVisible.value = false
    await fetchRecords()
  } finally {
    savingRecord.value = false
  }
}

async function handleDelete(id) {
  await api.deleteRecord(id)
  ElMessage.success('已删除')
  await fetchRecords()
}

async function onFieldAppended(updatedTemplate) {
  currentTemplate.value = updatedTemplate
  const idx = templates.value.findIndex((t) => t.templateCode === updatedTemplate.templateCode)
  if (idx >= 0) templates.value[idx] = updatedTemplate
  const newKeys = (updatedTemplate.fields || [])
    .filter((f) => (f.addedInVersion || 1) > 1 && f.active !== false)
    .map((f) => f.fieldKey)
  selectedColumnKeys.value = [...new Set([...newKeys, ...selectedColumnKeys.value])]
  await fetchRecords()
}

function onAiExtractedApply(extractData) {
  if (extractData.subjectNo) formSubjectNo.value = extractData.subjectNo
  if (extractData.subjectName) formSubjectName.value = extractData.subjectName
  formValues.value = {
    ...formValues.value,
    ...(extractData.extractedValues || {})
  }
}

async function openBsonDetail(row) {
  const res = await api.getRecordDetail(row.id)
  rawBsonDetail.value = res.data.rawBsonJson || '{}'
  bsonModalVisible.value = true
}

async function openSingleAiAnalysis(row) {
  aiReportVisible.value = true
  aiReportLoading.value = true
  aiReportData.value = null
  try {
    const res = await api.aiAnalyzeData({
      templateCode: currentTemplate.value.templateCode,
      recordId: row.id
    })
    aiReportData.value = res.data
  } finally {
    aiReportLoading.value = false
  }
}

async function handleResetDemo() {
  await api.resetDemoData()
  ElMessage.success('演示数据已重置')
  await loadTemplates(currentTemplate.value?.templateCode)
}

function hasFieldValue(row, key) {
  const v = row?.values?.[key]
  if (v === null || v === undefined || v === '') return false
  if (Array.isArray(v) && v.length === 0) return false
  return true
}

function formatCellValue(val, col) {
  if (Array.isArray(val)) return val.join('、')
  const unit = col?.domain?.unit ? ` ${col.domain.unit}` : ''
  return `${val}${unit}`
}

function riskTagClass(level) {
  if (level === 'HIGH') return 'is-danger'
  if (level === 'MEDIUM') return 'is-warning'
  return 'is-ok'
}

onMounted(() => {
  loadTemplates()
})
</script>

<style scoped>
.action-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.btn-group {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.head-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.total-txt {
  font-size: 12px;
  font-weight: 400;
  color: #4c6278;
}

.mono-id {
  font-family: var(--font-mono);
  color: var(--teal-dark);
}

.empty-cell {
  color: var(--text-muted);
}

.pager-row {
  padding: 8px 12px;
  background: #fafcfd;
  display: flex;
  justify-content: flex-end;
  border-top: 1px solid var(--border-light);
}

.col-picker-title {
  font-size: 12px;
  font-weight: 600;
  margin-bottom: 6px;
}

.col-picker-list {
  max-height: 260px;
  overflow-y: auto;
}

.report-badges {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
</style>
