import http, { API_BASE } from './http'
import { getToken } from '@/store'

/* ------------------------------ 学习画像 ------------------------------ */
export function fetchProfile(studentId, courseId) {
  return http.get(`/profile/${studentId}`, { params: courseId ? { courseId } : {} })
}

/* ------------------------------ 学习路径 ------------------------------ */
export function fetchTodayPath(courseId) {
  return http.get('/path/today', { params: courseId ? { courseId } : {} })
}

export function skipPathTask(kpId) {
  return http.post(`/path/tasks/${kpId}/skip`)
}

export function fetchPathHistory(days = 7, courseId) {
  return http.get('/path/history', { params: courseId ? { days, courseId } : { days } })
}

/* ------------------------------ 我的作业 ------------------------------ */
export function fetchMyAssignments(params) {
  return http.get('/student/assignments', { params })
}

export function fetchMyAssignment(id) {
  return http.get(`/student/assignments/${id}`)
}

/** 提交作业：answers = [{exerciseId, answer}]，后端逐题判分并写入作答记录 */
export function submitMyAssignment(id, answers) {
  return http.post(`/student/assignments/${id}/submit`, { answers }, { timeout: 60000 })
}

/* ------------------------------ 练习作答 ------------------------------ */
export function fetchExercises(params) {
  return http.get('/exercises', { params })
}

export function fetchExercise(id) {
  return http.get(`/exercises/${id}`)
}

export function submitAnswer(data) {
  return http.post('/answers', data)
}

export function fetchAnswerHistory(params) {
  return http.get('/answers/history', { params })
}

export function fetchMistakes(params) {
  return http.get('/mistakes', { params })
}

/* ------------------------------ 推荐 ------------------------------ */
export function fetchRecommendations(params) {
  return http.get('/recommend/exercises', { params })
}

export function fetchRecommendExplain(exerciseId) {
  return http.get('/recommend/explain', { params: { exerciseId } })
}

/* ------------------------------ 报告 / 通知 ------------------------------ */
export function fetchWeeklyReport(courseId) {
  return http.get('/reports/weekly', { params: courseId ? { courseId } : {} })
}

export function fetchMonthlyReport(courseId) {
  return http.get('/reports/monthly', { params: courseId ? { courseId } : {} })
}

/**
 * 任务书要求的学习报告接口：/reports/student/summary?range=week|month。
 * 参数 range 与 courseId 均由页面传入，失败时页面回退到 /reports/weekly|monthly。
 */
export function fetchStudentReport(params) {
  return http.get('/reports/student/summary', { params, silent: true })
}

export function fetchNotifications(params) {
  return http.get('/notifications', { params, silent: true })
}

export function readNotification(id) {
  return http.post(`/notifications/${id}/read`)
}

/** 契约未定义“全部已读”，按 REST 惯例约定该路径 */
export function readAllNotifications() {
  return http.post('/notifications/read-all', null, { silent: true })
}

/* ------------------------------ 智能答疑 ------------------------------ */
export function askQa(payload) {
  return http.post('/qa/ask', payload, { timeout: 60000 })
}

export function fetchQaHistory(params) {
  return http.get('/qa/history', { params })
}

export function sendQaFeedback(id, helpful) {
  return http.post(`/qa/${id}/feedback`, { helpful })
}

/**
 * SSE 流式答疑。同时通过 Header 与 ?token= 传递凭证，兼容不同后端实现。
 * 返回 done 事件数据；异常时抛出 Error（包含 HTTP 状态与后端 message）。
 */
export function streamQa(payload, handlers = {}) {
  const controller = new AbortController()
  const signal = controller.signal
  const token = getToken()
  const firstByteTimer = setTimeout(() => {
    controller.abort('first-byte-timeout')
  }, handlers.firstByteTimeout || 15000)

  const cleanup = () => clearTimeout(firstByteTimer)

  const request = (async () => {
    const url = `${API_BASE}/qa/stream?token=${encodeURIComponent(token)}`
    const response = await fetch(url, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
        Accept: 'text/event-stream'
      },
      body: JSON.stringify(payload),
      signal
    })

    if (!response.ok) {
      let message = `答疑服务异常（HTTP ${response.status}）`
      try {
        const body = await response.json()
        if (body?.message) message = body.message
      } catch {
        /* 非 JSON 响应忽略 */
      }
      throw new Error(message)
    }
    if (!response.body) throw new Error('当前浏览器不支持流式响应')

    const reader = response.body.getReader()
    const decoder = new TextDecoder('utf-8')
    let buffer = ''
    let doneData = null

    const dispatch = (block) => {
      let event = 'message'
      const dataLines = []
      for (const line of block.split('\n')) {
        if (line.startsWith('event:')) event = line.slice(6).trim()
        else if (line.startsWith('data:')) dataLines.push(line.slice(5).replace(/^ /, ''))
      }
      if (!dataLines.length) return
      const raw = dataLines.join('\n')
      let data = raw
      try {
        data = JSON.parse(raw)
      } catch {
        /* 纯文本 data 保留原样 */
      }

      if (event === 'meta') {
        clearTimeout(firstByteTimer)
        handlers.onMeta?.(data || {})
      } else if (event === 'delta') {
        clearTimeout(firstByteTimer)
        const text = typeof data === 'string' ? data : data?.content || data?.text || ''
        if (text) handlers.onDelta?.(text)
      } else if (event === 'done') {
        doneData = data
        handlers.onDone?.(data || {})
      } else if (event === 'error') {
        const message = typeof data === 'string' ? data : data?.message || '生成过程出现异常'
        throw new Error(message)
      } else if (event === 'message') {
        handlers.onMessage?.(data)
      }
    }

    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      buffer = (buffer + decoder.decode(value, { stream: true })).replace(/\r\n/g, '\n')
      let index = buffer.indexOf('\n\n')
      while (index >= 0) {
        const block = buffer.slice(0, index)
        buffer = buffer.slice(index + 2)
        if (block.trim()) dispatch(block)
        index = buffer.indexOf('\n\n')
      }
    }
    if (buffer.trim()) dispatch(buffer)
    clearTimeout(firstByteTimer)
    return doneData
  })()

  return { promise: request, abort: () => controller.abort('user-abort'), cleanup }
}