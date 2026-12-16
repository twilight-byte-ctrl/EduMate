import http from './http'

/* ------------------------------ 总览 ------------------------------ */
export function fetchOverview() {
  return http.get('/admin/overview')
}

export function generateDemoData() {
  return http.post('/admin/demo/generate')
}

/* ------------------------------ 课程 / 班级 ------------------------------ */
export function fetchAdminCourses(params) {
  return http.get('/admin/courses', { params })
}

export function createCourse(payload) {
  return http.post('/admin/courses', payload)
}

export function updateCourse(id, payload) {
  return http.put(`/admin/courses/${id}`, payload)
}

export function deleteCourse(id) {
  return http.delete(`/admin/courses/${id}`)
}

export function fetchAdminClasses(params) {
  return http.get('/admin/classes', { params })
}

export function createClass(payload) {
  return http.post('/admin/classes', payload)
}

export function updateClass(id, payload) {
  return http.put(`/admin/classes/${id}`, payload)
}

export function deleteClass(id) {
  return http.delete(`/admin/classes/${id}`)
}

/* ------------------------------ 账号 ------------------------------ */
export function fetchUsers(params) {
  return http.get('/admin/users', { params })
}

export function createUser(payload) {
  return http.post('/admin/users', payload)
}

export function updateUser(id, payload) {
  return http.put(`/admin/users/${id}`, payload)
}

/** 契约将停用/重置密码归入 PUT /admin/users/{id}，用字段区分动作 */
export function resetUserPassword(id) {
  return http.put(`/admin/users/${id}`, { resetPassword: true })
}

/* ------------------------------ 数据导入 ------------------------------ */
export function importFile(type, file, onUploadProgress) {
  const formData = new FormData()
  formData.append('file', file)
  return http.post(`/admin/import/${type}`, formData, {
    timeout: 180000,
    onUploadProgress
  })
}

export function fetchImportTasks(params) {
  return http.get('/admin/import/tasks', { params })
}

export function downloadImportErrors(taskId) {
  return http.get(`/admin/import/tasks/${taskId}/errors`, {
    responseType: 'blob',
    timeout: 60000
  })
}

/* ------------------------------ 数据质量 / ETL ------------------------------ */
export function fetchDataQuality() {
  return http.get('/admin/data-quality')
}

export function fetchQualityHistory() {
  return http.get('/admin/data-quality/history', { silent: true })
}

export function runEtl() {
  return http.post('/admin/etl/run')
}

/* ------------------------------ 导出 ------------------------------ */
export function exportAdminData(type, params) {
  return http.get(`/admin/export/${type}`, {
    params,
    responseType: 'blob',
    timeout: 120000
  })
}

/* ------------------------------ 审计日志 ------------------------------ */
export function fetchAuditLogs(params) {
  return http.get('/admin/audit-logs', { params })
}

/* ------------------------------ 模型版本 ------------------------------ */
export function fetchModelVersions(params) {
  return http.get('/admin/model-versions', { params })
}

export function createModelVersion(payload) {
  return http.post('/admin/model-versions', payload)
}

export function activateModelVersion(version) {
  return http.post(`/admin/model-versions/${encodeURIComponent(version)}/activate`)
}

/* ------------------------------ 知识库 ------------------------------ */
export function fetchKnowledgeBase(params) {
  return http.get('/admin/knowledge-base', { params })
}

export function createKnowledgeBase(payload) {
  return http.post('/admin/knowledge-base', payload)
}

/** 契约未定义编辑；按 REST 惯例约定 PUT，404/405 时页面给出提示 */
export function updateKnowledgeBase(id, payload) {
  return http.put(`/admin/knowledge-base/${id}`, payload, { silent: true })
}

export function deleteKnowledgeBase(id) {
  return http.delete(`/admin/knowledge-base/${id}`)
}