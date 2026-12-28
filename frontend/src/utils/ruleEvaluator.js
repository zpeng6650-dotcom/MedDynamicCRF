/**
 * 前后端同构规则求值器（与后端 RuleEvaluationService 逻辑 100% 同步）：
 * 1. 级联可见性拓扑求值（父字段隐藏则子字段自动隐藏）
 * 2. 派生公式毫秒级自动计算（BMI / 住院天数 DAYS_DIFF / RATIO）
 * 3. 跨指标临床预警实时判定
 * 4. 数据域提示文本与轻量化 Markdown 渲染工具
 */

function isBlank(val) {
  if (val === null || val === undefined) return true
  if (typeof val === 'string') return val.trim() === ''
  if (Array.isArray(val)) return val.length === 0
  return false
}

function toNum(val) {
  if (val === null || val === undefined || val === '') return null
  const n = Number(val)
  return Number.isFinite(n) ? n : null
}

function equalsFlexibly(a, b) {
  if (a === null || a === undefined || b === null || b === undefined) return false
  const na = toNum(a)
  const nb = toNum(b)
  if (na !== null && nb !== null) return na === nb
  return String(a).trim() === String(b).trim()
}

function matchSingleClause(clause, visibleSet, values) {
  if (!clause || !clause.dependsOn) return false
  if (!visibleSet.has(clause.dependsOn)) return false
  const actual = values[clause.dependsOn]
  if (isBlank(actual)) return false
  const op = (clause.operator || 'EQ').toUpperCase()
  const expected = clause.expectedValue

  switch (op) {
    case 'EQ':
      return equalsFlexibly(actual, expected)
    case 'NEQ':
      return !equalsFlexibly(actual, expected)
    case 'GT': {
      const a = toNum(actual)
      const b = toNum(expected)
      return a !== null && b !== null && a > b
    }
    case 'GTE': {
      const a = toNum(actual)
      const b = toNum(expected)
      return a !== null && b !== null && a >= b
    }
    case 'LT': {
      const a = toNum(actual)
      const b = toNum(expected)
      return a !== null && b !== null && a < b
    }
    case 'LTE': {
      const a = toNum(actual)
      const b = toNum(expected)
      return a !== null && b !== null && a <= b
    }
    case 'IN':
      if (Array.isArray(expected)) {
        return expected.some((item) => equalsFlexibly(actual, item))
      }
      return equalsFlexibly(actual, expected)
    case 'CONTAINS':
      if (Array.isArray(actual)) {
        return actual.some((item) => equalsFlexibly(item, expected))
      }
      return expected !== null && expected !== undefined && String(actual).includes(String(expected))
    default:
      return false
  }
}

function matchConditions(logic, conditions, visibleSet, values) {
  if (!conditions || conditions.length === 0) return true
  const isOr = (logic || 'AND').toUpperCase() === 'OR'
  for (const clause of conditions) {
    const ok = matchSingleClause(clause, visibleSet, values)
    if (isOr && ok) return true
    if (!isOr && !ok) return false
  }
  return !isOr
}

export function evaluateFormState(template, rawValues = {}) {
  const activeFields = (template?.fields || [])
    .filter((f) => f.active !== false)
    .slice()
    .sort((a, b) => (a.order || 0) - (b.order || 0))

  // 1. 迭代拓扑求值可见字段集合
  let visibleSet = new Set()
  for (const f of activeFields) {
    const vis = f.relation?.visibility
    if (!vis || !vis.conditions || vis.conditions.length === 0) {
      visibleSet.add(f.fieldKey)
    }
  }
  for (let round = 0; round < 5; round++) {
    const next = new Set()
    for (const f of activeFields) {
      const vis = f.relation?.visibility
      if (!vis || !vis.conditions || vis.conditions.length === 0) {
        next.add(f.fieldKey)
      } else if (matchConditions(vis.logic, vis.conditions, visibleSet, rawValues)) {
        next.add(f.fieldKey)
      }
    }
    if (next.size === visibleSet.size && [...next].every((k) => visibleSet.has(k))) {
      break
    }
    visibleSet = next
  }

  // 2. 派生公式计算
  const computedValues = {}
  const effectiveValues = { ...rawValues }
  for (const f of activeFields) {
    if (!visibleSet.has(f.fieldKey) || f.fieldType !== 'COMPUTED') continue
    const rule = f.relation?.compute
    if (!rule || !rule.formulaType || !Array.isArray(rule.sourceFields) || rule.sourceFields.length < 2) continue
    const [k1, k2] = rule.sourceFields
    const v1 = effectiveValues[k1]
    const v2 = effectiveValues[k2]
    if (isBlank(v1) || isBlank(v2)) continue

    let result = null
    const formula = rule.formulaType.toUpperCase()
    if (formula === 'BMI') {
      const h = toNum(v1)
      const w = toNum(v2)
      if (h && w && h > 0 && w > 0) {
        const m = h / 100
        const scale = f.domain?.precision ?? 1
        result = Number((w / (m * m)).toFixed(scale))
      }
    } else if (formula === 'DAYS_DIFF') {
      const d1 = new Date(String(v1).slice(0, 10))
      const d2 = new Date(String(v2).slice(0, 10))
      if (!Number.isNaN(d1.getTime()) && !Number.isNaN(d2.getTime())) {
        const diff = Math.round((d2.getTime() - d1.getTime()) / (1000 * 60 * 60 * 24))
        result = Math.max(0, diff)
      }
    } else if (formula === 'RATIO') {
      const a = toNum(v1)
      const b = toNum(v2)
      if (a !== null && b !== null && b !== 0) {
        const scale = f.domain?.precision ?? 2
        result = Number((a / b).toFixed(scale))
      }
    }
    if (result !== null) {
      computedValues[f.fieldKey] = result
      effectiveValues[f.fieldKey] = result
    }
  }

  // 3. 实时临床预警判定
  const triggeredAlerts = []
  for (const alert of template?.alertRules || []) {
    if (!alert.conditions || alert.conditions.length === 0) continue
    if (matchConditions(alert.logic, alert.conditions, visibleSet, effectiveValues)) {
      triggeredAlerts.push(alert)
    }
  }

  return {
    visibleSet,
    computedValues,
    triggeredAlerts
  }
}

export function formatDomainHint(field) {
  const d = field?.domain
  if (!d) return ''
  const parts = []
  if (d.min !== null && d.min !== undefined && d.max !== null && d.max !== undefined) {
    parts.push(`范围 ${d.min} ~ ${d.max}${d.unit ? ' ' + d.unit : ''}`)
  } else if (d.unit) {
    parts.push(`单位 ${d.unit}`)
  }
  if (d.regexPattern) {
    parts.push(d.regexMessage || '已启用格式正则校验')
  }
  if (field.fieldType === 'COMPUTED' && field.relation?.compute) {
    const formulaMap = { BMI: 'BMI 自动公式', DAYS_DIFF: '日期差自动计算', RATIO: '比值自动计算' }
    parts.push(formulaMap[field.relation.compute.formulaType] || '自动计算')
  }
  return parts.join(' · ')
}

export function renderSimpleMarkdown(md = '') {
  const escapeHtml = (s) =>
    s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')

  const lines = String(md).split('\n')
  const html = []
  let inUl = false
  let inOl = false

  const closeLists = () => {
    if (inUl) {
      html.push('</ul>')
      inUl = false
    }
    if (inOl) {
      html.push('</ol>')
      inOl = false
    }
  }

  const inlineFormat = (text) =>
    escapeHtml(text)
      .replace(/`([^`]+)`/g, '<code>$1</code>')
      .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')

  for (const rawLine of lines) {
    const line = rawLine.trim()
    if (!line) {
      closeLists()
      continue
    }
    if (line.startsWith('### ')) {
      closeLists()
      html.push(`<h3>${inlineFormat(line.slice(4))}</h3>`)
    } else if (line.startsWith('#### ')) {
      closeLists()
      html.push(`<h4>${inlineFormat(line.slice(5))}</h4>`)
    } else if (line.startsWith('- ')) {
      if (inOl) {
        html.push('</ol>')
        inOl = false
      }
      if (!inUl) {
        html.push('<ul>')
        inUl = true
      }
      html.push(`<li>${inlineFormat(line.slice(2))}</li>`)
    } else if (/^\d+\.\s+/.test(line)) {
      if (inUl) {
        html.push('</ul>')
        inUl = false
      }
      if (!inOl) {
        html.push('<ol>')
        inOl = true
      }
      html.push(`<li>${inlineFormat(line.replace(/^\d+\.\s+/, ''))}</li>`)
    } else {
      closeLists()
      html.push(`<p>${inlineFormat(line)}</p>`)
    }
  }
  closeLists()
  return html.join('')
}
