import http from './http'

export function fetchCourses(params) {
  return http.get('/meta/courses', { params })
}

export function fetchKnowledgePoints(courseId) {
  return http.get('/meta/knowledge-points', { params: courseId ? { courseId } : {} })
}

export function fetchClasses() {
  return http.get('/meta/classes')
}

export function fetchEnums() {
  return http.get('/meta/enums')
}