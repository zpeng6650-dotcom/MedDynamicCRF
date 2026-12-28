<template>
  <el-drawer
    :model-value="modelValue"
    title="AI 病历填表"
    size="480px"
    destroy-on-close
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div class="ai-body">
      <div class="toolbar-row">
        <el-button :type="recording ? 'danger' : 'default'" class="btn-teal-outline" size="small" @click="toggleSpeech">
          {{ recording ? '停止听写' : '语音输入' }}
        </el-button>
        <el-button size="small" @click="useSample('ercp_pct')">ERCP 高热</el-button>
        <el-button size="small" @click="useSample('ercp_female')">ERCP 常规</el-button>
        <el-button size="small" @click="useSample('checkup')">门诊体检</el-button>
      </div>

      <el-input
        v-model="rawText"
        type="textarea"
        :rows="7"
        placeholder="输入或口述查房病历..."
      />

      <el-button
        type="primary"
        size="small"
        :loading="loading"
        style="width: 100%; margin-top: 10px"
        @click="runExtract"
      >
        解析病历
      </el-button>

      <div v-if="extractResult" class="result-panel">
        <div class="result-head">
          <span>提取结果 ({{ extractResult.matchedFields?.length || 0 }} 项)</span>
          <span class="ver-tag">{{ extractResult.engineMode === 'ONLINE_LLM' ? '在线模型' : '离线引擎' }}</span>
        </div>

        <div v-if="extractResult.subjectName || extractResult.subjectNo" class="subject-meta">
          <span v-if="extractResult.subjectName">姓名：{{ extractResult.subjectName }}</span>
          <span v-if="extractResult.subjectNo">编号：{{ extractResult.subjectNo }}</span>
        </div>

        <el-table :data="extractResult.matchedFields || []" size="small" border max-height="280">
          <el-table-column label="字段" min-width="140">
            <template #default="{ row }">
              <span>{{ row.label }}</span>
              <span v-if="(row.addedInVersion || 1) > 1" class="v-new-badge">v{{ row.addedInVersion }}</span>
            </template>
          </el-table-column>
          <el-table-column label="提取值" min-width="110">
            <template #default="{ row }">
              <span>{{ Array.isArray(row.value) ? row.value.join('、') : row.value }}</span>
            </template>
          </el-table-column>
        </el-table>

        <el-button type="primary" size="small" style="width: 100%; margin-top: 10px" @click="applyToForm">
          回填表单
        </el-button>
      </div>
    </div>
  </el-drawer>
</template>

<script setup>
import { ref, onBeforeUnmount } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api/http'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  template: { type: Object, default: null }
})

const emit = defineEmits(['update:modelValue', 'apply'])

const rawText = ref('')
const loading = ref(false)
const extractResult = ref(null)
const recording = ref(false)

const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition
let recognition = null

function toggleSpeech() {
  if (!SpeechRecognition) {
    ElMessage.warning('当前浏览器不支持语音识别，请直接输入文本')
    return
  }
  if (recording.value) {
    recognition?.stop()
    recording.value = false
    return
  }
  recognition = new SpeechRecognition()
  recognition.lang = 'zh-CN'
  recognition.continuous = true
  recognition.interimResults = false
  recognition.onresult = (event) => {
    let transcript = ''
    for (let i = event.resultIndex; i < event.results.length; i++) {
      transcript += event.results[i][0].transcript
    }
    rawText.value = (rawText.value ? rawText.value + ' ' : '') + transcript
  }
  recognition.onerror = () => { recording.value = false }
  recognition.onend = () => { recording.value = false }
  recording.value = true
  recognition.start()
}

onBeforeUnmount(() => {
  if (recognition) {
    try { recognition.stop() } catch { /* ignore */ }
  }
})

function useSample(type) {
  if (type === 'ercp_pct') {
    rawText.value =
      '患者林雪梅，住院号 ERCP2026108，女，48岁，未孕，分娩孕产史标注 P1G2，联系电话 13866668888，身高 163cm，体重 62kg。' +
      '入院日期 2026-12-01，出院日期 2026-12-08。既往胆道疾病：结石、胆管炎。伴右上腹疼痛及寒战高热，最高体温 39.1℃，' +
      '降钙素原 5.1 ng/mL，皮肤巩膜黄疸明显，术前白细胞 14.2，术前总胆红素 142.5。术前影像学工具 CT、MRCP，影像学发现胆胰结石，最大结石直径 14mm，结石位置位于胆总管。' +
      'ERCP 手术日期 2026-12-02，手术术式 EST联合EPBD，手术难度级别 3级，困难插管：是，放置胆管支架：是，金属支架。' +
      '术后血清淀粉酶 450 U/L，伴术后持续性腹痛，确诊术后胰腺炎 PEP：是，中度，住院总费用 29800 元。'
  } else if (type === 'ercp_female') {
    rawText.value =
      '患者黄晓敏，住院号 ERCP2026109，女，37岁，未孕，身高 165cm，体重 55kg，入院日期 2026-12-10，出院日期 2026-12-15。' +
      '右上腹疼痛：是，无寒战高热，无皮肤巩膜黄疸，影像学发现胆胰结石，最大结石直径 7.5mm，位于胆总管。' +
      'ERCP 手术日期 2026-12-11，单纯EST，手术难度级别 2级，无困难插管，未放置胆管支架。术后血清淀粉酶 92 U/L，无术后持续性腹痛，未确诊术后胰腺炎。'
  } else {
    rawText.value =
      '患者周明远，编号 CHK2026099，男，56岁，身高 174cm，体重 86kg。血压 156/98 mmHg，空腹血糖 8.2 mmol/L，吸烟史：规律吸烟，慢病标签：高血压、糖尿病、脂肪肝。'
  }
}

async function runExtract() {
  if (!rawText.value.trim()) {
    ElMessage.warning('请输入病历文本')
    return
  }
  loading.value = true
  try {
    const res = await api.aiExtractForm({
      templateCode: props.template.templateCode,
      rawText: rawText.value
    })
    extractResult.value = res.data
  } finally {
    loading.value = false
  }
}

function applyToForm() {
  if (!extractResult.value) return
  emit('apply', extractResult.value)
  emit('update:modelValue', false)
  ElMessage.success('已回填表单')
}
</script>

<style scoped>
.toolbar-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.result-panel {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid var(--border);
}

.result-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  font-weight: 600;
  color: var(--panel-head-text);
  margin-bottom: 8px;
}

.subject-meta {
  display: flex;
  gap: 14px;
  font-size: 12px;
  color: var(--text-sub);
  margin-bottom: 8px;
}
</style>
