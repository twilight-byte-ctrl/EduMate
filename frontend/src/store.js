import { reactive } from 'vue'
import { roleHome as resolveRoleHome } from '@/utils/format'

/** 按角色返回默认首页，供登录与路由守卫复用 */
export const roleHome = resolveRoleHome

const TOKEN_KEY = 'edumate.token'
const USER_KEY = 'edumate.user'
const CLASS_KEY = 'edumate.classId'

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
  activeClassId: Number(localStorage.getItem(CLASS_KEY)) || null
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
}

export function setUser(user) {
  store.user = user || null
  if (user) localStorage.setItem(USER_KEY, JSON.stringify(user))
  else localStorage.removeItem(USER_KEY)
}

export function clearAuth() {
  store.token = ''
  store.user = null
  store.unreadCount = 0
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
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