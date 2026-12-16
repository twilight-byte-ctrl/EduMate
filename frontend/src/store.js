import { reactive } from 'vue'
import { roleHome as resolveRoleHome } from '@/utils/format'

/** 按角色返回默认首页，供登录与路由守卫复用 */
export const roleHome = resolveRoleHome

const TOKEN_KEY = 'edumate.token'
const USER_KEY = 'edumate.user'
const CLASS_KEY = 'edumate.classId'
const COURSE_KEY = 'edumate.courseId'
const COURSES_KEY = 'edumate.courses'

function safeParse(raw) {
  try {
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

export const store = reactive({
  token: localStorage.getItem(TOKEN_KEY) || '',
  user: safeParse(localStorage.getItem(USER_KEY)),
  /** 学生/教师顶部消息角标 */
  unreadCount: 0,
  /** 教师端当前选中的班级（跨页面共享） */
  activeClassId: Number(localStorage.getItem(CLASS_KEY)) || null,
  /** 学生端当前选中的课程（跨页面共享） */
  activeCourseId: Number(localStorage.getItem(COURSE_KEY)) || null
})

export function getToken() {
  return store.token || localStorage.getItem(TOKEN_KEY) || ''
}

export function setAuth(token, user) {
  store.token = token || ''
  store.user = user || null
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
  if (user) localStorage.setItem(USER_KEY, JSON.stringify(user))
  else localStorage.removeItem(USER_KEY)
  cacheCourses(user?.courses)
}

export function setUser(user) {
  store.user = user || null
  if (user) localStorage.setItem(USER_KEY, JSON.stringify(user))
  else localStorage.removeItem(USER_KEY)
  cacheCourses(user?.courses)
}

/** 选课列表单独落一份缓存：老会话缓存里的 user 可能没有 courses 字段 */
function cacheCourses(list) {
  if (Array.isArray(list) && list.length) {
    localStorage.setItem(COURSES_KEY, JSON.stringify(list))
  } else if (!list) {
    localStorage.removeItem(COURSES_KEY)
  }
}

export function setCourses(list) {
  cacheCourses(list)
  if (store.user) store.user = { ...store.user, courses: Array.isArray(list) ? list : [] }
}

export function clearAuth() {
  store.token = ''
  store.user = null
  store.unreadCount = 0
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
  localStorage.removeItem(COURSES_KEY)
}

export function currentRole() {
  return store.user?.role || ''
}

export function currentUserId() {
  return store.user?.userId || store.user?.id || null
}

export function currentStudentId() {
  return store.user?.studentId || store.user?.id || null
}

export function currentName() {
  return store.user?.name || store.user?.username || ''
}

export function setActiveClass(classId) {
  store.activeClassId = classId || null
  if (classId) localStorage.setItem(CLASS_KEY, String(classId))
  else localStorage.removeItem(CLASS_KEY)
}

export function setUnreadCount(count) {
  store.unreadCount = Math.max(0, Number(count) || 0)
}

/** 当前登录学生选修的课程（登录/刷新 me 后由后端下发，另外本地缓存一份兜底） */
export function studentCourses() {
  const own = store.user?.courses
  if (Array.isArray(own) && own.length) return own
  const cached = safeParse(localStorage.getItem(COURSES_KEY))
  return Array.isArray(cached) ? cached : []
}

export function setActiveCourse(courseId) {
  store.activeCourseId = courseId || null
  if (courseId) localStorage.setItem(COURSE_KEY, String(courseId))
  else localStorage.removeItem(COURSE_KEY)
}

/** 选中的课程不在选修列表里（或尚未选择）时，回退到主修课程，再回退到第一门。 */
export function resolveCourseId() {
  const list = studentCourses()
  if (!list.length) return store.activeCourseId || store.user?.courseId || null
  const hit = list.find((c) => Number(c.courseId) === Number(store.activeCourseId))
  if (hit) return Number(hit.courseId)
  const primary = list.find((c) => c.primary) || list[0]
  return Number(primary.courseId)
}