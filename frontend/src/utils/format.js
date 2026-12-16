const ROLE_LABEL = { STUDENT: '学生', TEACHER: '教师', ADMIN: '管理员' }

export function roleLabel(role) {
  return ROLE_LABEL[role] || role || '—'
}

export function roleHome(role) {
  if (role === 'TEACHER') return '/teacher'
  if (role === 'ADMIN') return '/admin'
  return '/student'
}

export function pct(value, digits = 0) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return '—'
  return `${(Number(value) * 100).toFixed(digits)}%`
}

export function percentNumber(value, digits = 0) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return 0
  return Number((Number(value) * 100).toFixed(digits))
}

/**
 * 兼容 0-1 与 0-100 两种掌握度表示，统一转换为 0-1。
 * 后端契约是 0-1，但看板/报表接口可能返回百分数，做一层兜底。
 */
export function toRatio(value) {
  if (value === null || value === undefined) return null
  const n = Number(value)
  if (Number.isNaN(n)) return null
  if (n > 1) return Math.min(1, n / 100)
  return Math.max(0, n)
}

export function formatNumber(value, digits = 0) {
  const num = Number(value)
  if (!Number.isFinite(num)) return '—'
  return num.toLocaleString('zh-CN', {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits
  })
}

export function formatMinutes(minutes) {
  const m = Number(minutes) || 0
  if (m < 60) return `${Math.round(m)} 分钟`
  const h = Math.floor(m / 60)
  const rest = Math.round(m % 60)
  return rest ? `${h} 小时 ${rest} 分` : `${h} 小时`
}

export function formatDuration(seconds) {
  const s = Number(seconds) || 0
  if (s < 60) return `${s} 秒`
  const m = Math.floor(s / 60)
  const rest = s % 60
  return rest ? `${m} 分 ${rest} 秒` : `${m} 分钟`
}

export function formatDate(value, withTime = false) {
  if (!value) return '—'
  const str = String(value).replace('T', ' ')
  if (withTime) return str.slice(0, 16)
  return str.slice(0, 10)
}

export function fromNow(value) {
  if (!value) return '—'
  const time = new Date(String(value).replace(' ', 'T')).getTime()
  if (Number.isNaN(time)) return String(value)
  const diff = Date.now() - time
  if (diff < 60 * 1000) return '刚刚'
  if (diff < 60 * 60 * 1000) return `${Math.floor(diff / 60000)} 分钟前`
  if (diff < 24 * 60 * 60 * 1000) return `${Math.floor(diff / 3600000)} 小时前`
  if (diff < 7 * 24 * 60 * 60 * 1000) return `${Math.floor(diff / 86400000)} 天前`
  return formatDate(value)
}

export function greeting() {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 11) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
}

/** 0-1 掌握度对应的语义色 */
export function masteryColor(score) {
  if (score === null || score === undefined) return '#d8cdbf'
  const s = Number(score)
  if (s >= 0.85) return '#268c72'
  if (s >= 0.6) return '#e26925'
  if (s >= 0.4) return '#d99420'
  return '#da5045'
}

export function masteryLabel(score) {
  if (score === null || score === undefined) return '未评估'
  const s = Number(score)
  if (s >= 0.85) return '已掌握'
  if (s >= 0.6) return '已掌握'
  if (s >= 0.4) return '学习中'
  return '薄弱'
}

export const KP_STATUS_META = {
  MASTERED: { label: '已掌握', type: 'success', color: '#268c72' },
  PROFICIENT: { label: '已掌握', type: 'success', color: '#268c72' },
  BASIC: { label: '学习中', type: 'warning', color: '#d99420' },
  WEAK: { label: '薄弱', type: 'danger', color: '#da5045' },
  UNASSESSED: { label: '未评估', type: 'info', color: '#706357' }
}

export function kpStatusMeta(status) {
  return KP_STATUS_META[status] || { label: status || '未评估', type: 'info', color: '#706357' }
}

export const EXERCISE_TYPE_LABEL = {
  SINGLE: '单选题',
  MULTIPLE: '多选题',
  JUDGE: '判断题',
  FILL: '填空题',
  SHORT: '简答题'
}

export function exerciseTypeLabel(type) {
  return EXERCISE_TYPE_LABEL[type] || type || '题目'
}

export const DIFFICULTY_LEVELS = [
  { label: '简单', value: 'EASY', min: 0, max: 0.4 },
  { label: '中等', value: 'MEDIUM', min: 0.4, max: 0.7 },
  { label: '困难', value: 'HARD', min: 0.7, max: 1 }
]

export function difficultyLabel(difficulty) {
  if (difficulty === null || difficulty === undefined) return '未标注'
  const d = Number(difficulty)
  if (d < 0.4) return '简单'
  if (d < 0.7) return '中等'
  return '困难'
}

export function difficultyType(difficulty) {
  if (difficulty === null || difficulty === undefined) return 'info'
  const d = Number(difficulty)
  if (d < 0.4) return 'success'
  if (d < 0.7) return 'warning'
  return 'danger'
}

export const WARNING_STATUS_META = {
  PENDING: { label: '未联系', type: 'warning' },
  // 老数据里的「跟进中」并入「已联系」，保留映射避免历史记录显示原始状态码
  FOLLOWED: { label: '已联系', type: 'success' },
  FOLLOWING: { label: '已联系', type: 'success' },
  CONTACTED: { label: '已联系', type: 'success' },
  RESOLVED: { label: '已解除', type: 'info' }
}

export function warningStatusMeta(status) {
  return WARNING_STATUS_META[status] || { label: status || '未联系', type: 'warning' }
}

export const WARNING_LEVEL_META = {
  HIGH: { label: '高', type: 'danger' },
  MEDIUM: { label: '中', type: 'warning' },
  LOW: { label: '低', type: 'info' }
}

export function warningLevelMeta(level) {
  return WARNING_LEVEL_META[level] || { label: level || '—', type: 'info' }
}

export const QA_MODE_META = {
  HINT: { label: '提示', desc: '先给思路，不直接给答案' },
  FULL: { label: '讲解', desc: '完整解析与知识点串讲' },
  SOCRATIC: { label: '苏格拉底', desc: '追问引导，逐步推导' }
}

export const PATH_STATUS_META = {
  TODO: { label: '待完成', type: 'warning' },
  DONE: { label: '已完成', type: 'success' },
  SKIPPED: { label: '已跳过', type: 'info' }
}

export function pathStatusMeta(status) {
  return PATH_STATUS_META[status] || { label: status || '待完成', type: 'info' }
}

/** 后端分页/数组两种形态统一成数组 */
export function toList(data) {
  if (!data) return []
  if (Array.isArray(data)) return data
  if (Array.isArray(data.items)) return data.items
  if (Array.isArray(data.list)) return data.list
  if (Array.isArray(data.records)) return data.records
  if (Array.isArray(data.rows)) return data.rows
  return []
}

export function toTotal(data, fallback = 0) {
  if (!data) return fallback
  if (typeof data.total === 'number') return data.total
  if (typeof data.count === 'number') return data.count
  return toList(data).length || fallback
}

/** 取第一个非空字段，兼容后端字段命名差异 */
export function pick(obj, keys, fallback = undefined) {
  if (!obj) return fallback
  for (const key of keys) {
    const value = obj[key]
    if (value !== undefined && value !== null && value !== '') return value
  }
  return fallback
}

export function clamp(value, min = 0, max = 1) {
  const n = Number(value)
  if (Number.isNaN(n)) return min
  return Math.min(max, Math.max(min, n))
}

export function initials(name) {
  if (!name) return '学'
  return String(name).slice(0, 1)
}

/** 触发浏览器下载 */
export function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename || 'download'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  setTimeout(() => URL.revokeObjectURL(url), 1500)
}

export function fileFromDisposition(headers, fallback) {
  const disposition = headers?.['content-disposition'] || headers?.['Content-Disposition'] || ''
  const utf8 = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (utf8) {
    try {
      return decodeURIComponent(utf8[1])
    } catch {
      return utf8[1]
    }
  }
  const plain = /filename="?([^";]+)"?/i.exec(disposition)
  return plain ? plain[1] : fallback
}
