<template>
  <div class="page-shell">
    <!-- 模板页签 -->
    <div class="med-subtabs">
      <button
        v-for="t in templates"
        :key="t.templateCode"
        type="button"
        class="med-subtab"
        :class="{ active: selectedCode === t.templateCode }"
        @click="switchTemplate(t.templateCode)"
      >
        <span>{{ t.name }}</span>
        <span class="ver-tag">v{{ t.currentVersion }}</span>
      </button>
    </div>

    <!-- 操作条 -->
    <div class="action-strip med-strip">
      <div class="btn-group">
        <el-button size="small" type="primary" :loading="aiLoading" @click="runCohortAiAnalysis">
          AI 报告
        </el-button>
        <el-button size="small" class="btn-teal-outline" @click="downloadCsv">
          导出 CSV
        </el-button>
      </div>
    </div>

    <!-- 核心指标卡 -->
    <div v-if="overview" class="kpi-row">
      <div class="kpi-card">
        <div class="kpi-k">病例总数</div>
        <div class="kpi-v">{{ overview.totalRecords }}</div>
      </div>
      <div class="kpi-card is-red">
        <div class="kpi-k">临床预警</div>
        <div class="kpi-v is-red">
          {{ overview.alertRecordCount }}
          <span class="kpi-unit">{{ overview.alertRate }}%</span>
        </div>
      </div>
      <div class="kpi-card">
        <div class="kpi-k">模板版本</div>
        <div class="kpi-v">
          v{{ overview.currentVersion }}
          <span class="kpi-unit">{{ overview.activeFieldCount }} 项</span>
        </div>
      </div>
      <div class="kpi-card">
        <div class="kpi-k">版本分布</div>
        <div class="ver-row">
          <span
            v-for="v in overview.versionDistribution || []"
            :key="v.version"
            :class="v.version > 1 ? 'v-new-badge' : 'ver-tag'"
            style="margin: 0; padding: 2px 7px"
          >
            v{{ v.version }}: {{ v.count }}
          </span>
          <span v-if="!overview.versionDistribution?.length" class="kpi-unit">—</span>
        </div>
      </div>
    </div>

    <!-- 图表与 Aggregation Pipeline -->
    <div class="charts-grid">
      <div class="med-panel">
        <div class="med-panel-head">
          <span>字段统计</span>
          <el-select v-model="selectedFieldKey" size="small" filterable style="width: 210px" @change="loadFieldStats">
            <el-option
              v-for="f in analyzableFields"
              :key="f.fieldKey"
              :label="f.label"
              :value="f.fieldKey"
            >
              <span>{{ f.label }}</span>
              <span v-if="(f.addedInVersion || 1) > 1" class="v-new-badge">v{{ f.addedInVersion }}</span>
            </el-option>
          </el-select>
        </div>

        <div class="panel-body">
          <div v-if="fieldStats" class="stats-inline">
            <span>覆盖 {{ fieldStats.count }}/{{ fieldStats.totalRecords }} ({{ fieldStats.coverageRate }}%)</span>
            <template v-if="fieldStats.avg !== null && fieldStats.avg !== undefined">
              <span>均值 {{ fieldStats.avg }}{{ fieldStats.unit ? ' ' + fieldStats.unit : '' }}</span>
              <span>范围 {{ fieldStats.min }} ~ {{ fieldStats.max }}</span>
            </template>
          </div>
          <div ref="fieldChartRef" class="chart-box" />
        </div>
      </div>

      <div class="med-panel">
        <div class="med-panel-head">
          <span>Aggregation Pipeline</span>
          <div class="pipe-switch">
            <button
              type="button"
              class="pipe-btn"
              :class="{ active: pipelineViewMode === 'field' }"
              @click="pipelineViewMode = 'field'"
            >
              字段
            </button>
            <button
              type="button"
              class="pipe-btn"
              :class="{ active: pipelineViewMode === 'overview' }"
              @click="pipelineViewMode = 'overview'"
            >
              $facet
            </button>
          </div>
        </div>

        <div class="panel-body">
          <pre class="code-viewer pipeline-pre">{{
            pipelineViewMode === 'field' ? (fieldStats?.pipelineJson || '[]') : (overview?.pipelineJson || '[]')
          }}</pre>

          <div class="alert-dist">
            <div class="sub-label">预警分布</div>
            <div ref="alertChartRef" class="mini-chart" />
          </div>
        </div>
      </div>
    </div>

    <!-- AI 队列分析报告 -->
    <div v-if="aiReport" class="med-panel" style="margin-top: 12px">
      <div class="med-panel-head">
        <span>AI 分析报告</span>
        <div class="report-meta">
          <span class="med-tag" :class="aiReport.riskLevel === 'HIGH' ? 'is-danger' : 'is-ok'">
            风险：{{ aiReport.riskLevel }}
          </span>
          <span class="ver-tag">{{ aiReport.engineMode === 'ONLINE_LLM' ? '在线模型' : '离线引擎' }}</span>
        </div>
      </div>
      <div class="panel-body md-report" v-html="renderSimpleMarkdown(aiReport.markdownReport)" />
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount, nextTick } from 'vue'
import * as echarts from 'echarts'
import { api } from '../api/http'
import { renderSimpleMarkdown } from '../utils/ruleEvaluator'

const templates = ref([])
const selectedCode = ref('')
const currentTemplate = ref(null)
const overview = ref(null)
const selectedFieldKey = ref('')
const fieldStats = ref(null)
const pipelineViewMode = ref('field')

const aiLoading = ref(false)
const aiReport = ref(null)

const fieldChartRef = ref(null)
const alertChartRef = ref(null)
let fieldChart = null
let alertChart = null

const analyzableFields = computed(() =>
  (currentTemplate.value?.fields || [])
    .filter((f) => f.active !== false && f.fieldType !== 'TEXTAREA')
    .slice()
    .sort((a, b) => {
      const va = a.addedInVersion || 1
      const vb = b.addedInVersion || 1
      if (va !== vb) return vb - va
      return (a.order || 0) - (b.order || 0)
    })
)

async function init() {
  const res = await api.listTemplates()
  templates.value = res.data || []
  if (templates.value.length) {
    selectedCode.value = templates.value[0].templateCode
    await loadDashboard()
  }
}

async function switchTemplate(code) {
  if (selectedCode.value === code) return
  selectedCode.value = code
  await loadDashboard()
}

async function loadDashboard() {
  if (!selectedCode.value) return
  const [tplRes, ovRes] = await Promise.all([
    api.getTemplate(selectedCode.value),
    api.getOverview(selectedCode.value)
  ])
  currentTemplate.value = tplRes.data
  overview.value = ovRes.data
  aiReport.value = null

  const fields = analyzableFields.value
  const v2Field = fields.find((f) => (f.addedInVersion || 1) > 1)
  const preferred = fields.find((f) => ['postop_amylase', 'fasting_glucose', 'bmi'].includes(f.fieldKey))
  selectedFieldKey.value = (v2Field || preferred || fields[0])?.fieldKey || ''

  await nextTick()
  renderAlertChart()
  if (selectedFieldKey.value) await loadFieldStats()
}

async function loadFieldStats() {
  if (!selectedCode.value || !selectedFieldKey.value) return
  const res = await api.getFieldStats(selectedCode.value, selectedFieldKey.value)
  fieldStats.value = res.data
  await nextTick()
  renderFieldChart()
}

function renderFieldChart() {
  if (!fieldChartRef.value || !fieldStats.value) return
  if (!fieldChart) fieldChart = echarts.init(fieldChartRef.value)
  const s = fieldStats.value
  const isNumeric = s.fieldType === 'NUMBER' || s.fieldType === 'COMPUTED'

  if (isNumeric) {
    const xLabels = (s.buckets || []).map((b) => b.range)
    const yValues = (s.buckets || []).map((b) => b.count)
    fieldChart.setOption({
      tooltip: { trigger: 'axis' },
      grid: { left: 42, right: 16, top: 26, bottom: 42 },
      xAxis: {
        type: 'category',
        data: xLabels.length ? xLabels : ['暂无数据'],
        axisLine: { lineStyle: { color: '#ccd7e2' } },
        axisLabel: { color: '#5c6f82', rotate: xLabels.length > 3 ? 15 : 0 }
      },
      yAxis: {
        type: 'value',
        minInterval: 1,
        splitLine: { lineStyle: { color: '#eef2f6' } },
        axisLabel: { color: '#5c6f82' }
      },
      series: [
        {
          name: s.label,
          type: 'bar',
          barMaxWidth: 38,
          data: yValues.length ? yValues : [0],
          itemStyle: { color: '#0b7278', borderRadius: [2, 2, 0, 0] },
          label: { show: true, position: 'top', color: '#1f2d3d' }
        }
      ]
    }, true)
  } else {
    const items = (s.optionCounts || []).map((o) => ({ name: o.option, value: o.count }))
    fieldChart.setOption({
      color: ['#0b7278', '#159198', '#2aa8a1', '#b86600', '#cf2e2e', '#64748b'],
      tooltip: { trigger: 'item', formatter: '{b}: {c} 例 ({d}%)' },
      legend: { bottom: 4, type: 'scroll', textStyle: { color: '#5c6f82' } },
      series: [
        {
          name: s.label,
          type: 'pie',
          radius: ['44%', '68%'],
          center: ['50%', '44%'],
          itemStyle: { borderColor: '#ffffff', borderWidth: 2 },
          label: { formatter: '{b} {c}例', color: '#1f2d3d' },
          data: items.length ? items : [{ name: '暂无数据', value: 0 }]
        }
      ]
    }, true)
  }
}

function renderAlertChart() {
  if (!alertChartRef.value || !overview.value) return
  if (!alertChart) alertChart = echarts.init(alertChartRef.value)
  const dist = overview.value.alertDistribution || []
  alertChart.setOption({
    tooltip: { trigger: 'axis' },
    grid: { left: 10, right: 24, top: 8, bottom: 16, containLabel: true },
    xAxis: { type: 'value', minInterval: 1, splitLine: { lineStyle: { color: '#eef2f6' } } },
    yAxis: {
      type: 'category',
      data: dist.length ? dist.map((d) => d.alertTitle) : ['无预警'],
      axisLine: { lineStyle: { color: '#ccd7e2' } },
      axisLabel: { width: 165, overflow: 'truncate', color: '#2c3e50' }
    },
    series: [
      {
        type: 'bar',
        barMaxWidth: 16,
        data: dist.length ? dist.map((d) => d.count) : [0],
        itemStyle: { color: '#cf2e2e', borderRadius: [0, 2, 2, 0] },
        label: { show: true, position: 'right', color: '#1f2d3d' }
      }
    ]
  }, true)
}

async function runCohortAiAnalysis() {
  aiLoading.value = true
  try {
    const res = await api.aiAnalyzeData({ templateCode: selectedCode.value })
    aiReport.value = res.data
  } finally {
    aiLoading.value = false
  }
}

function downloadCsv() {
  window.open(api.exportCsvUrl(selectedCode.value), '_blank')
}

function handleResize() {
  fieldChart?.resize()
  alertChart?.resize()
}

onMounted(() => {
  init()
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  fieldChart?.dispose()
  alertChart?.dispose()
})
</script>

<style scoped>
.action-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.btn-group { display: flex; gap: 8px; }

.kpi-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 12px;
}

.kpi-card {
  background: #ffffff;
  border: 1px solid var(--border);
  border-top: 3px solid var(--teal-main);
  border-radius: 3px;
  padding: 12px 14px;
}

.kpi-card.is-red { border-top-color: var(--danger); }
.kpi-k { font-size: 12px; color: var(--text-sub); }
.kpi-v { font-size: 24px; font-weight: 700; color: #193044; margin-top: 4px; display: flex; align-items: baseline; gap: 6px; }
.kpi-v.is-red { color: var(--danger); }
.kpi-unit { font-size: 12.5px; font-weight: 400; color: var(--text-sub); }
.ver-row { display: flex; gap: 6px; flex-wrap: wrap; margin-top: 8px; }

.charts-grid {
  display: grid;
  grid-template-columns: 1.15fr 0.85fr;
  gap: 12px;
}

.panel-body { padding: 12px 14px; }
.stats-inline { display: flex; gap: 16px; flex-wrap: wrap; font-size: 12px; color: var(--text-sub); margin-bottom: 8px; }
.chart-box { width: 100%; height: 330px; }
.pipeline-pre { max-height: 215px; }

.pipe-switch { display: flex; gap: 4px; }
.pipe-btn {
  padding: 2px 9px;
  font-size: 11.5px;
  font-family: var(--font);
  border: 1px solid #b5c6d6;
  background: #ffffff;
  color: #3a5065;
  border-radius: 2px;
  cursor: pointer;
}
.pipe-btn.active { background: var(--teal-main); border-color: var(--teal-dark); color: #ffffff; }

.alert-dist { margin-top: 12px; padding-top: 10px; border-top: 1px solid var(--border-light); }
.sub-label { font-size: 12px; font-weight: 600; color: var(--panel-head-text); margin-bottom: 4px; }
.mini-chart { width: 100%; height: 128px; }
.report-meta { display: flex; align-items: center; gap: 6px; }

@media (max-width: 1024px) {
  .kpi-row { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .charts-grid { grid-template-columns: 1fr; }
}
</style>
