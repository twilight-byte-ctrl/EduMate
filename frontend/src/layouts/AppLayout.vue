<template>
  <div class="app-shell">
    <aside class="sidebar" :class="{ 'sidebar--open': drawerOpen }">
      <div class="brand" role="button" tabindex="0" @click="goHome" @keydown.enter="goHome">
        <div class="brand__mark">
          <svg viewBox="0 0 32 32" fill="none" aria-hidden="true">
            <path d="M16 5l11 5.4-11 5.4L5 10.4 16 5z" fill="#fff" />
            <path d="M9 15.2v4.9c0 2.2 3.1 4 7 4s7-1.8 7-4v-4.9l-7 3.4-7-3.4z" fill="#fff" opacity=".82" />
            <circle cx="27" cy="10.4" r="1.6" fill="#bcd2ff" />
          </svg>
        </div>
        <div class="brand__text">
          <strong>智学伴</strong>
          <span>EduMate</span>
        </div>
      </div>

      <div class="sidebar__section">{{ roleSection }}</div>

      <nav class="nav">
        <router-link
          v-for="item in menus"
          :key="item.key"
          :to="item.path"
          class="nav__item"
          :class="{ 'is-active': route.meta.nav === item.key }"
          @click="drawerOpen = false"
        >
          <el-icon class="nav__icon"><component :is="item.icon" /></el-icon>
          <span class="nav__label">{{ item.label }}</span>
          <span
            v-if="item.key === 'student-notifications' && store.unreadCount > 0"
            class="nav__badge"
          >{{ store.unreadCount > 99 ? '99+' : store.unreadCount }}</span>
        </router-link>
      </nav>

      <div class="sidebar__footer">
        <div class="user-mini">
          <div class="avatar">{{ avatarText }}</div>
          <div class="user-mini__meta">
            <strong>{{ user.name || user.username }}</strong>
            <span>
              {{ roleLabel(user.role) }}
              <template v-if="user.className"> · {{ user.className }}</template>
            </span>
          </div>
        </div>
      </div>
    </aside>

    <div v-if="drawerOpen" class="sidebar-mask" @click="drawerOpen = false"></div>

    <div class="main">
      <header class="topbar">
        <button class="icon-btn menu-btn" aria-label="打开菜单" @click="drawerOpen = true">
          <el-icon :size="19"><Expand /></el-icon>
        </button>

        <nav class="breadcrumb" aria-label="面包屑">
          <span class="breadcrumb__root">{{ roleLabel(user.role) }}</span>
          <el-icon class="breadcrumb__sep" :size="12"><ArrowRight /></el-icon>
          <span class="breadcrumb__current">{{ route.meta.title || '工作台' }}</span>
        </nav>

        <div class="topbar__right">
          <div v-if="user.role === 'STUDENT' && user.className" class="class-chip">
            <el-icon><School /></el-icon>
            {{ user.className }}
          </div>

          <el-popover
            v-if="user.role !== 'ADMIN'"
            v-model:visible="notifyVisible"
            placement="bottom-end"
            :width="366"
            trigger="click"
            popper-class="notify-popper"
            @show="loadNotifications"
          >
            <template #reference>
              <button class="icon-btn" aria-label="消息通知">
                <el-icon :size="19"><Bell /></el-icon>
                <span v-if="store.unreadCount > 0" class="bell-badge">
                  {{ store.unreadCount > 99 ? '99+' : store.unreadCount }}
                </span>
              </button>
            </template>

            <div class="notify">
              <div class="notify__head">
                <div class="notify__title">
                  消息通知
                  <span v-if="store.unreadCount" class="chip chip--danger">{{ store.unreadCount }} 条未读</span>
                </div>
                <el-button
                  text
                  type="primary"
                  size="small"
                  :disabled="!hasUnread || markingAll"
                  :loading="markingAll"
                  @click="markAllRead"
                >全部已读</el-button>
              </div>

              <div v-if="notifyLoading" class="notify__loading">
                <el-skeleton :rows="3" animated />
              </div>
              <div v-else-if="!notifications.length" class="notify__empty">
                <span>🔔</span>
                <p>暂时没有新消息</p>
              </div>
              <div v-else class="notify__list">
                <button
                  v-for="item in notifications"
                  :key="item.id"
                  class="notify__item"
                  :class="{ 'is-unread': !item.read }"
                  @click="openNotification(item)"
                >
                  <span class="notify__dot" :class="{ 'is-unread': !item.read }"></span>
                  <span class="notify__body">
                    <span class="notify__item-title">{{ item.title }}</span>
                    <span v-if="item.content" class="notify__item-text">{{ item.content }}</span>
                    <span class="notify__time">{{ fromNow(item.time) }}</span>
                  </span>
                </button>
              </div>

              <div v-if="user.role === 'STUDENT' && notifications.length" class="notify__footer">
                <el-button text type="primary" size="small" @click="goNotifications">
                  查看全部消息
                </el-button>
              </div>
            </div>
          </el-popover>

          <el-dropdown trigger="click" @command="handleUserCommand">
            <button class="user-trigger">
              <span class="avatar avatar--sm">{{ avatarText }}</span>
              <span class="user-trigger__name">{{ user.name || user.username }}</span>
              <el-icon :size="12"><ArrowDown /></el-icon>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon>个人资料
                </el-dropdown-item>
                <el-dropdown-item command="password">
                  <el-icon><Lock /></el-icon>修改密码
                </el-dropdown-item>
                <el-dropdown-item command="logout" divided>
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="content">
        <router-view v-slot="{ Component }">
          <transition name="fade-slide" mode="out-in">
            <component :is="Component" :key="route.path" />
          </transition>
        </router-view>
      </main>
    </div>

    <el-dialog v-model="profileVisible" title="个人资料" width="480px">
      <div class="profile-panel">
        <div class="profile-panel__head">
          <div class="avatar avatar--lg">{{ avatarText }}</div>
          <div>
            <strong>{{ user.name || user.username }}</strong>
            <p>{{ roleLabel(user.role) }} · {{ user.username }}</p>
          </div>
        </div>
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="账号">{{ user.username || '—' }}</el-descriptions-item>
          <el-descriptions-item label="角色">{{ roleLabel(user.role) }}</el-descriptions-item>
          <el-descriptions-item label="学号 / 工号">
            {{ user.studentNo || user.teacherNo || user.userId || '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="班级">{{ user.className || '—' }}</el-descriptions-item>
        </el-descriptions>
      </div>
      <template #footer>
        <el-button type="primary" @click="profileVisible = false">知道了</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="passwordVisible"
      title="修改密码"
      width="440px"
      :close-on-click-modal="false"
      @closed="resetPasswordForm"
    >
      <el-form
        ref="passwordFormRef"
        :model="passwordForm"
        :rules="passwordRules"
        label-position="top"
      >
        <el-form-item label="原密码" prop="oldPassword">
          <el-input
            v-model="passwordForm.oldPassword"
            type="password"
            show-password
            placeholder="请输入当前密码"
            autocomplete="current-password"
          />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input
            v-model="passwordForm.newPassword"
            type="password"
            show-password
            placeholder="6-32 位，建议字母 + 数字组合"
            autocomplete="new-password"
          />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input
            v-model="passwordForm.confirmPassword"
            type="password"
            show-password
            placeholder="请再次输入新密码"
            autocomplete="new-password"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="passwordVisible = false">取消</el-button>
        <el-button type="primary" :loading="passwordSaving" @click="submitPassword">
          确认修改
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { changePassword } from '@/api/auth'
import { readAllNotifications, readNotification, fetchNotifications } from '@/api/student'
import { clearAuth, currentRole, setUnreadCount, store } from '@/store'
import { fromNow, initials, roleLabel, toList } from '@/utils/format'

const route = useRoute()
const router = useRouter()

const drawerOpen = ref(false)
const notifyVisible = ref(false)
const notifyLoading = ref(false)
const markingAll = ref(false)
const notifications = ref([])
const profileVisible = ref(false)
const passwordVisible = ref(false)
const passwordSaving = ref(false)
const passwordFormRef = ref(null)

const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

const passwordRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度需为 6-32 位', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== passwordForm.newPassword) callback(new Error('两次输入的密码不一致'))
        else callback()
      },
      trigger: 'blur'
    }
  ]
}

const MENUS = {
  STUDENT: [
    { key: 'student-home', path: '/student', label: '学习首页', icon: 'HomeFilled' },
    { key: 'student-profile', path: '/student/profile', label: '学习画像', icon: 'DataLine' },
    { key: 'student-path', path: '/student/path', label: '学习路径', icon: 'Guide' },
    { key: 'student-practice', path: '/student/practice', label: '练习中心', icon: 'EditPen' },
    { key: 'student-mistakes', path: '/student/mistakes', label: '错题本', icon: 'Notebook' },
    { key: 'student-qa', path: '/student/qa', label: '智能答疑', icon: 'ChatDotRound' },
    { key: 'student-report', path: '/student/report', label: '学习报告', icon: 'TrendCharts' },
    { key: 'student-notifications', path: '/student/notifications', label: '消息中心', icon: 'Bell' }
  ],
  TEACHER: [
    { key: 'teacher-dashboard', path: '/teacher', label: '班级看板', icon: 'DataBoard' },
    { key: 'teacher-warnings', path: '/teacher/warnings', label: '学业预警', icon: 'Warning' },
    { key: 'teacher-prep', path: '/teacher/prep', label: '备课助手', icon: 'MagicStick' },
    { key: 'teacher-exercises', path: '/teacher/exercises', label: '题库管理', icon: 'Collection' },
    { key: 'teacher-assignments', path: '/teacher/assignments', label: '作业管理', icon: 'Memo' },
    { key: 'teacher-analytics', path: '/teacher/analytics', label: '学情分析', icon: 'PieChart' }
  ],
  ADMIN: [
    { key: 'admin-overview', path: '/admin', label: '平台总览', icon: 'Odometer' },
    { key: 'admin-users', path: '/admin/users', label: '账号管理', icon: 'User' },
    { key: 'admin-courses', path: '/admin/courses', label: '课程与班级', icon: 'School' },
    { key: 'admin-import', path: '/admin/import', label: '数据导入', icon: 'UploadFilled' },
    { key: 'admin-data', path: '/admin/data', label: '数据质量', icon: 'DataAnalysis' },
    { key: 'admin-models', path: '/admin/models', label: '模型管理', icon: 'Cpu' },
    { key: 'admin-audit', path: '/admin/audit', label: '审计日志', icon: 'Tickets' },
    { key: 'admin-reports', path: '/admin/reports', label: '报表导出', icon: 'Download' }
  ]
}

const ROLE_SECTION = {
  STUDENT: '学习空间 · LEARNING',
  TEACHER: '教学空间 · TEACHING',
  ADMIN: '平台治理 · ADMINISTRATION'
}

const user = computed(() => store.user || {})
const menuRole = computed(() => currentRole() || 'STUDENT')
const menus = computed(() => MENUS[menuRole.value] || [])
const roleSection = computed(() => ROLE_SECTION[menuRole.value] || '工作台')
const avatarText = computed(() => user.value.avatarText || initials(user.value.name || user.value.username))
const hasUnread = computed(() => notifications.value.some((item) => !item.read))

function goHome() {
  if (menuRole.value) router.push(menus.value[0]?.path || '/')
}

function handleResize() {
  if (window.innerWidth > 1024) drawerOpen.value = false
}

function normalizeNotification(raw) {
  return {
    id: raw.id ?? raw.notificationId ?? raw.msgId,
    title: raw.title || raw.content || raw.message || '学习提醒',
    content: raw.content && raw.title ? raw.content : raw.message && raw.title ? raw.message : '',
    read: Boolean(raw.read ?? raw.isRead ?? raw.readAt),
    time: raw.createdAt || raw.createTime || raw.time || raw.created_time,
    link: raw.link || raw.url || ''
  }
}

async function loadNotifications() {
  if (menuRole.value === 'ADMIN') return
  notifyLoading.value = true
  try {
    const data = await fetchNotifications({ size: 10 })
    notifications.value = toList(data).map(normalizeNotification)
    const unread = data?.unreadCount ?? data?.unread
    setUnreadCount(
      typeof unread === 'number' ? unread : notifications.value.filter((item) => !item.read).length
    )
  } catch {
    notifications.value = []
  } finally {
    notifyLoading.value = false
  }
}

async function openNotification(item) {
  if (!item.read) {
    try {
      await readNotification(item.id)
      item.read = true
      setUnreadCount(Math.max(0, store.unreadCount - 1))
    } catch {
      /* 已读失败不阻断跳转 */
    }
  }
  if (item.link && item.link.startsWith('/')) {
    notifyVisible.value = false
    router.push(item.link)
  }
}

async function markAllRead() {
  if (!hasUnread.value) return
  markingAll.value = true
  try {
    try {
      await readAllNotifications()
    } catch {
      // 契约未定义“全部已读”，逐条已读兜底
      await Promise.allSettled(
        notifications.value.filter((item) => !item.read).map((item) => readNotification(item.id))
      )
    }
    notifications.value.forEach((item) => {
      item.read = true
    })
    setUnreadCount(0)
    ElMessage.success('已全部标记为已读')
  } finally {
    markingAll.value = false
  }
}

function goNotifications() {
  notifyVisible.value = false
  router.push('/student/notifications')
}

function handleUserCommand(command) {
  if (command === 'profile') profileVisible.value = true
  else if (command === 'password') passwordVisible.value = true
  else if (command === 'logout') logout()
}

async function logout() {
  try {
    await ElMessageBox.confirm('退出后需要重新登录，确定退出吗？', '退出登录', {
      type: 'warning',
      confirmButtonText: '退出登录',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  clearAuth()
  router.replace('/login')
}

function resetPasswordForm() {
  passwordForm.oldPassword = ''
  passwordForm.newPassword = ''
  passwordForm.confirmPassword = ''
  passwordFormRef.value?.clearValidate()
}

async function submitPassword() {
  try {
    await passwordFormRef.value.validate()
  } catch {
    return
  }
  passwordSaving.value = true
  try {
    await changePassword({
      oldPassword: passwordForm.oldPassword,
      newPassword: passwordForm.newPassword
    })
    ElMessage.success('密码修改成功')
    passwordVisible.value = false
  } catch {
    /* 错误提示已由拦截器统一处理 */
  } finally {
    passwordSaving.value = false
  }
}

watch(
  () => route.fullPath,
  () => {
    drawerOpen.value = false
  }
)

onMounted(() => {
  window.addEventListener('resize', handleResize)
  if (menuRole.value !== 'ADMIN') loadNotifications()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
})
</script>

<style scoped>
.app-shell {
  min-height: 100vh;
  background: var(--bg);
}

/* ---------------- 侧边栏 ---------------- */
.sidebar {
  position: fixed;
  inset: 0 auto 0 0;
  z-index: 30;
  width: var(--sidebar-w);
  display: flex;
  flex-direction: column;
  color: #fff;
  background:
    radial-gradient(120% 60% at 0% 0%, rgba(72, 130, 255, 0.28), transparent 55%),
    linear-gradient(180deg, #17294b 0%, #111d36 100%);
}

.brand {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 22px 20px 16px;
  cursor: pointer;
  user-select: none;
}
.brand__mark {
  width: 38px;
  height: 38px;
  border-radius: 11px;
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, #5b95ff, #2f6feb);
  box-shadow: 0 6px 16px -6px rgba(47, 111, 235, 0.9);
}
.brand__mark svg {
  width: 23px;
  height: 23px;
}
.brand__text strong {
  display: block;
  font-size: 16.5px;
  letter-spacing: 0.6px;
  line-height: 1.2;
}
.brand__text span {
  display: block;
  margin-top: 2px;
  font-size: 10px;
  letter-spacing: 2px;
  color: rgba(255, 255, 255, 0.46);
  text-transform: uppercase;
}

.sidebar__section {
  padding: 6px 22px 10px;
  font-size: 10.5px;
  letter-spacing: 1.2px;
  color: rgba(255, 255, 255, 0.34);
}

.nav {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 4px 12px 16px;
}
.nav::-webkit-scrollbar-thumb {
  background: rgba(255, 255, 255, 0.16);
}
.nav__item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  height: 41px;
  padding: 0 12px;
  border-radius: 9px;
  color: rgba(230, 239, 255, 0.7);
  font-size: 13.5px;
  transition: background 0.18s ease, color 0.18s ease;
}
.nav__item:hover {
  background: rgba(255, 255, 255, 0.06);
  color: #fff;
}
.nav__item.is-active {
  color: #fff;
  background: linear-gradient(90deg, rgba(91, 149, 255, 0.26), rgba(91, 149, 255, 0.06));
}
.nav__item.is-active::before {
  content: '';
  position: absolute;
  left: -12px;
  top: 9px;
  bottom: 9px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: #5b95ff;
}
.nav__icon {
  font-size: 16px;
  opacity: 0.92;
}
.nav__item.is-active .nav__icon {
  color: #8db6ff;
}
.nav__label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.nav__badge {
  flex: none;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 999px;
  background: #f04438;
  color: #fff;
  font-size: 10px;
  line-height: 18px;
  text-align: center;
  font-weight: 600;
}

.sidebar__footer {
  padding: 14px 16px 18px;
  border-top: 1px solid rgba(255, 255, 255, 0.07);
}
.user-mini {
  display: flex;
  align-items: center;
  gap: 10px;
}
.user-mini__meta {
  min-width: 0;
}
.user-mini__meta strong {
  display: block;
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.user-mini__meta span {
  display: block;
  font-size: 10.5px;
  color: rgba(255, 255, 255, 0.45);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.avatar {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-size: 13.5px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(135deg, #5b95ff, #2f6feb);
}
.avatar--sm {
  width: 30px;
  height: 30px;
  font-size: 12px;
}
.avatar--lg {
  width: 52px;
  height: 52px;
  font-size: 20px;
  border-radius: 16px;
}

/* ---------------- 主区域 ---------------- */
.main {
  min-height: 100vh;
  margin-left: var(--sidebar-w);
  display: flex;
  flex-direction: column;
}
.topbar {
  position: sticky;
  top: 0;
  z-index: 20;
  height: var(--header-h);
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 0 26px;
  background: rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid var(--line);
}
.breadcrumb {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  font-size: 13px;
  color: var(--muted);
}
.breadcrumb__sep {
  color: var(--muted-2);
}
.breadcrumb__current {
  color: var(--ink);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.topbar__right {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 8px;
}
.class-chip {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 11px;
  border-radius: 999px;
  background: var(--brand-50);
  color: var(--brand-700);
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
}
.icon-btn {
  position: relative;
  width: 36px;
  height: 36px;
  display: grid;
  place-items: center;
  border: none;
  border-radius: 10px;
  background: transparent;
  color: var(--muted);
  cursor: pointer;
  transition: background 0.18s ease, color 0.18s ease;
}
.icon-btn:hover {
  background: #f3f6fc;
  color: var(--brand);
}
.bell-badge {
  position: absolute;
  top: 1px;
  right: 0;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border: 2px solid #fff;
  border-radius: 999px;
  background: var(--danger);
  color: #fff;
  font-size: 9.5px;
  line-height: 12px;
  font-weight: 600;
  text-align: center;
}
.user-trigger {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 6px;
  border: none;
  border-radius: 10px;
  background: transparent;
  color: var(--ink-2);
  cursor: pointer;
  transition: background 0.18s ease;
}
.user-trigger:hover {
  background: #f3f6fc;
}
.user-trigger__name {
  max-width: 92px;
  font-size: 13px;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.content {
  flex: 1;
  padding: 24px 26px 44px;
}
.menu-btn {
  display: none;
}

/* ---------------- 通知面板 ---------------- */
.notify__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--line);
}
.notify__title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  font-weight: 650;
  color: var(--ink);
}
.notify__loading {
  padding: 14px 4px;
}
.notify__empty {
  padding: 28px 0;
  text-align: center;
  color: var(--muted-2);
  font-size: 12.5px;
}
.notify__empty span {
  font-size: 24px;
}
.notify__empty p {
  margin-top: 6px;
}
.notify__list {
  max-height: 340px;
  overflow-y: auto;
  margin: 4px -6px 0;
  padding: 0 6px;
}
.notify__item {
  width: 100%;
  display: flex;
  align-items: flex-start;
  gap: 9px;
  padding: 10px 8px;
  border: none;
  border-radius: 9px;
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background 0.16s ease;
}
.notify__item:hover {
  background: #f6f9ff;
}
.notify__dot {
  flex: none;
  width: 7px;
  height: 7px;
  margin-top: 6px;
  border-radius: 50%;
  background: #d6dde9;
}
.notify__dot.is-unread {
  background: var(--brand);
  box-shadow: 0 0 0 3px rgba(47, 111, 235, 0.12);
}
.notify__body {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.notify__item-title {
  font-size: 13px;
  font-weight: 500;
  color: var(--ink-2);
  line-height: 1.45;
}
.notify__item-text {
  font-size: 12px;
  color: var(--muted);
  line-height: 1.5;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.notify__time {
  font-size: 11px;
  color: var(--muted-2);
}
.notify__footer {
  padding-top: 8px;
  border-top: 1px solid var(--line);
  text-align: center;
}

/* ---------------- 个人资料 ---------------- */
.profile-panel__head {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 18px;
}
.profile-panel__head strong {
  font-size: 16px;
}
.profile-panel__head p {
  margin-top: 2px;
  font-size: 12.5px;
  color: var(--muted);
}

/* ---------------- 响应式 ---------------- */
.sidebar-mask {
  display: none;
}
@media (max-width: 1024px) {
  .sidebar {
    transform: translateX(-100%);
    transition: transform 0.26s ease;
    box-shadow: 24px 0 60px rgba(15, 23, 42, 0.28);
  }
  .sidebar--open {
    transform: none;
  }
  .sidebar-mask {
    display: block;
    position: fixed;
    inset: 0;
    z-index: 25;
    background: rgba(15, 23, 42, 0.45);
    backdrop-filter: blur(1px);
  }
  .main {
    margin-left: 0;
  }
  .menu-btn {
    display: grid;
  }
  .topbar {
    padding: 0 14px;
    gap: 8px;
  }
  .content {
    padding: 18px 14px 36px;
  }
  .class-chip {
    display: none;
  }
}
@media (max-width: 520px) {
  .breadcrumb__root,
  .breadcrumb__sep {
    display: none;
  }
  .user-trigger__name {
    display: none;
  }
}
</style>