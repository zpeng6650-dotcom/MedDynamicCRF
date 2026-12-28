import axios from 'axios'
import { ElMessage } from 'element-plus'

const AI_CONFIG_KEY = 'med_dynamic_crf_ai_config'

export function getAiConfig() {
  try {
    const raw = localStorage.getItem(AI_CONFIG_KEY)
    if (raw) {
      return JSON.parse(raw)
    }
  } catch {
    // 忽略本地存储读取异常
  }
  return {
    apiKey: '',
    baseUrl: 'https://api.deepseek.com/v1',
    model: 'deepseek-chat'
  }
}

export function saveAiConfig(cfg) {
  localStorage.setItem(AI_CONFIG_KEY, JSON.stringify({
    apiKey: (cfg.apiKey || '').trim(),
    baseUrl: (cfg.baseUrl || 'https://api.deepseek.com/v1').trim(),
    model: (cfg.model || 'deepseek-chat').trim()
  }))
}

const http = axios.create({
  baseURL: '/api',
  timeout: 20000
})

// 自动将页面可选配置的在线 AI 参数通过请求头透传（源码零硬编码密钥）
http.interceptors.request.use((config) => {
  const ai = getAiConfig()
  if (ai.apiKey) {
    config.headers['X-AI-Api-Key'] = ai.apiKey
  }
  if (ai.baseUrl) {
    config.headers['X-AI-Base-Url'] = ai.baseUrl
  }
  if (ai.model) {
    config.headers['X-AI-Model'] = ai.model
  }
  return config
})

http.interceptors.response.use(
  (response) => {
    if (response.config.responseType === 'blob') {
      return response
    }
    const payload = response.data
    if (payload && typeof payload.code === 'number' && payload.code !== 200) {
      ElMessage.error(payload.message || '业务请求失败')
      return Promise.reject(new Error(payload.message || '业务请求失败'))
    }
    return payload
  },
  (error) => {
    const msg = error?.response?.data?.message || error.message || '网络请求异常，请确认后端 8080 端口已启动'
    ElMessage.error(msg)
    return Promise.reject(error)
  }
)

export const api = {
  // 模块一：模板与版本演进
  listTemplates: () => http.get('/templates'),
  getTemplate: (code) => http.get(`/templates/${encodeURIComponent(code)}`),
  createTemplate: (data) => http.post('/templates', data),
  appendField: (code, field) => http.post(`/templates/${encodeURIComponent(code)}/fields`, field),
  updateField: (code, fieldKey, patch) =>
    http.put(`/templates/${encodeURIComponent(code)}/fields/${encodeURIComponent(fieldKey)}`, patch),
  disableField: (code, fieldKey) =>
    http.delete(`/templates/${encodeURIComponent(code)}/fields/${encodeURIComponent(fieldKey)}`),
  addAlertRule: (code, rule) => http.post(`/templates/${encodeURIComponent(code)}/alerts`, rule),
  resetDemoData: () => http.post('/templates/reset-demo'),

  // 模块二：规则试算
  evaluateRules: (code, values) => http.post(`/rules/${encodeURIComponent(code)}/evaluate`, { values }),

  // 模块三：动态病例 CRUD 与 explain 透视
  queryRecords: (req) => http.post('/records/query', req),
  getRecordDetail: (id) => http.get(`/records/${encodeURIComponent(id)}`),
  createRecord: (req) => http.post('/records', req),
  updateRecord: (id, req) => http.put(`/records/${encodeURIComponent(id)}`, req),
  deleteRecord: (id) => http.delete(`/records/${encodeURIComponent(id)}`),
  explainQuery: (req) => http.post('/records/explain', req),

  // 模块四：聚合管道统计与导出
  getOverview: (code) => http.get(`/analytics/${encodeURIComponent(code)}/overview`),
  getFieldStats: (code, fieldKey) =>
    http.get(`/analytics/${encodeURIComponent(code)}/field-stats`, { params: { fieldKey } }),
  exportCsvUrl: (code) => `/api/analytics/${encodeURIComponent(code)}/export.csv`,

  // 模块五：双模 AI
  aiExtractForm: (req) => http.post('/ai/extract-form', req),
  aiAnalyzeData: (req) => http.post('/ai/analyze-data', req),
  listAiLogs: (code) => http.get('/ai/logs', { params: { templateCode: code } })
}

export default http
