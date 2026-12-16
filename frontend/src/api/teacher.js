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

/** 给学生发一条学习提醒并标记预警为「已联系」，返回 {success,status,notified} */
export function contactWarning(id, message) {
  return http.post(`/teacher/warnings/${id}/contact`, { message }, { timeout: 20000 })
}

/** 让大模型根据预警原因起草一条提醒消息，返回 {message,degraded,model} */
export function draftWarningMessage(id) {
  return http.post(`/teacher/warnings/${id}/draft-message`, null, { timeout: 40000 })
}

/** 学生名册（与预警解耦）：{items:[{studentId,studentNo,name,classId,className,avgMastery,answers,openWarnings,lastMessageAt}],total,page,size} */
export function fetchMessageStudents(params) {
  return http.get('/teacher/students', { params })
}

/** 让大模型按学生当前学情起草一对一消息 */
export function draftStudentMessage(id) {
  return http.post(`/teacher/students/${id}/draft-message`, null, { timeout: 40000 })
}

/** 给任意学生发消息 */
export function sendStudentMessage(id, message) {
  return http.post(`/teacher/students/${id}/message`, { message }, { timeout: 20000 })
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
  return http.put('/teacher/warning-rules', { ...rules, classId }, { params: { classId } })
}

/** 按当前规则扫描班级学生并生成/更新/解除预警，返回 {scanned,created,updated,resolved} */
export function generateWarnings(classId) {
  return http.post('/teacher/warnings/generate', { classId }, { timeout: 60000 })
}

export function fetchWarningStats(classId) {
  return http.get('/teacher/warnings/stats', { params: { classId } })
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

export function publishPrepDraft(id, payload) {
  return http.post(`/teacher/prep/drafts/${id}/publish`, payload || {})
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

/** 批量导入题库：Excel(.xlsx/.xls) 或 CSV，返回 {total,success,failed,ids,errors,courseId} */
export function importTeacherExercises(file, courseId) {
  const form = new FormData()
  form.append('file', file)
  if (courseId) form.append('courseId', courseId)
  return http.post('/teacher/exercises/import', form, { timeout: 120000 })
}

/* ------------------------------ 作业 ------------------------------ */
export function fetchAssignments(params) {
  return http.get('/teacher/assignments', { params })
}

export function fetchAssignmentDetail(id) {
  return http.get(`/teacher/assignments/${id}`)
}

export function createAssignment(payload) {
  return http.post('/teacher/assignments', payload)
}

export function updateAssignment(id, payload) {
  return http.put(`/teacher/assignments/${id}`, payload)
}

export function deleteAssignment(id) {
  return http.delete(`/teacher/assignments/${id}`)
}

/** 批阅：给出分数与评语，提交状态置为已批改 */
export function gradeSubmission(assignmentId, studentId, payload) {
  return http.put(`/teacher/assignments/${assignmentId}/submissions/${studentId}/grade`, payload)
}

export function fetchTeacherNotifications() {
  return http.get('/notifications', { silent: true })
}
