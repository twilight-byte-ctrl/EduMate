import http from './http'

/* ------------------------------ 班级与看板 ------------------------------ */
export function fetchTeacherClasses() {
  return http.get('/teacher/classes')
}

export function fetchDashboard(classId) {
  return http.get('/teacher/dashboard', { params: { classId } })
}

export function fetchDashboardKnowledgePoints(classId) {
  return http.get('/teacher/dashboard/knowledge-points', { params: { classId } })
}

export function fetchDashboardStudents(params) {
  return http.get('/teacher/dashboard/students', { params })
}

export function fetchStudentDetail(studentId) {
  return http.get(`/teacher/students/${studentId}`)
}

/* ------------------------------ 预警 ------------------------------ */
export function fetchWarnings(params) {
  return http.get('/teacher/warnings', { params })
}

export function updateWarning(id, payload) {
  return http.patch(`/teacher/warnings/${id}`, payload)
}

export function exportWarnings(classId) {
  return http.get('/teacher/warnings/export', {
    params: classId ? { classId } : {},
    responseType: 'blob',
    timeout: 60000
  })
}

export function fetchWarningRules(classId) {
  return http.get('/teacher/warning-rules', { params: { classId } })
}

export function saveWarningRules(classId, rules) {
  return http.put('/teacher/warning-rules', rules, { params: { classId } })
}

/** 契约未定义批量生成；按 REST 惯例约定该路径，404 时页面提示 */
export function generateWarnings(classId) {
  return http.post('/teacher/warnings/generate', { classId }, { silent: true })
}

export function fetchQaLog(params) {
  return http.get('/teacher/qa-log', { params })
}

/* ------------------------------ 备课助手 ------------------------------ */
export function generatePrep(payload) {
  return http.post('/teacher/prep/generate', payload, { timeout: 120000 })
}

export function fetchPrepDrafts(params) {
  return http.get('/teacher/prep/drafts', { params })
}

export function fetchPrepDraft(id) {
  return http.get(`/teacher/prep/drafts/${id}`)
}

export function updatePrepDraft(id, payload) {
  return http.put(`/teacher/prep/drafts/${id}`, payload)
}

export function publishPrepDraft(id, exerciseIds) {
  return http.post(`/teacher/prep/drafts/${id}/publish`, { exerciseIds })
}

export function deletePrepDraft(id) {
  return http.delete(`/teacher/prep/drafts/${id}`)
}

/* ------------------------------ 题库 ------------------------------ */
export function fetchTeacherExercises(params) {
  return http.get('/teacher/exercises', { params })
}

export function createTeacherExercise(payload) {
  return http.post('/teacher/exercises', payload)
}

export function updateTeacherExercise(id, payload) {
  return http.put(`/teacher/exercises/${id}`, payload)
}

export function deleteTeacherExercise(id) {
  return http.delete(`/teacher/exercises/${id}`)
}

/* ------------------------------ 作业（契约未定义，任务书标注可选） ------------------------------ */
export function fetchAssignments(params) {
  return http.get('/teacher/assignments', { params, silent: true })
}

export function createAssignment(payload) {
  return http.post('/teacher/assignments', payload, { silent: true })
}

export function fetchTeacherNotifications() {
  return http.get('/notifications', { silent: true })
}