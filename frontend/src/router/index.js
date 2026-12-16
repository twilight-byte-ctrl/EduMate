import { createRouter, createWebHashHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { clearAuth, currentRole, getToken, roleHome, setUser, store } from '@/store'
import { fetchMe } from '@/api/auth'

const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { public: true, title: '登录' }
  },
  {
    path: '/',
    component: () => import('@/layouts/AppLayout.vue'),
    redirect: () => (store.user ? roleHome(store.user.role) : '/login'),
    children: [
      {
        path: 'student',
        name: 'student-home',
        component: () => import('@/views/student/StudentHome.vue'),
        meta: { title: '学习首页', roles: ['STUDENT'], nav: 'student-home' }
      },
      {
        path: 'student/profile',
        name: 'student-profile',
        component: () => import('@/views/student/StudentProfile.vue'),
        meta: { title: '学习画像', roles: ['STUDENT'], nav: 'student-profile' }
      },
      {
        path: 'student/path',
        name: 'student-path',
        component: () => import('@/views/student/StudentPath.vue'),
        meta: { title: '学习路径', roles: ['STUDENT'], nav: 'student-path' }
      },
      {
        path: 'student/practice',
        name: 'student-practice',
        component: () => import('@/views/student/StudentPractice.vue'),
        meta: { title: '练习中心', roles: ['STUDENT'], nav: 'student-practice' }
      },
      {
        path: 'student/practice/:id',
        name: 'student-practice-detail',
        component: () => import('@/views/student/StudentPracticeDetail.vue'),
        meta: { title: '题目作答', roles: ['STUDENT'], nav: 'student-practice' }
      },
      {
        path: 'student/mistakes',
        name: 'student-mistakes',
        component: () => import('@/views/student/StudentMistakes.vue'),
        meta: { title: '错题本', roles: ['STUDENT'], nav: 'student-mistakes' }
      },
      {
        path: 'student/assignments',
        name: 'student-assignments',
        component: () => import('@/views/student/StudentAssignments.vue'),
        meta: { title: '我的作业', roles: ['STUDENT'], nav: 'student-assignments' }
      },
      {
        path: 'student/qa',
        name: 'student-qa',
        component: () => import('@/views/student/StudentQa.vue'),
        meta: { title: '智能答疑', roles: ['STUDENT'], nav: 'student-qa' }
      },
      {
        path: 'student/report',
        name: 'student-report',
        component: () => import('@/views/student/StudentReport.vue'),
        meta: { title: '学习报告', roles: ['STUDENT'], nav: 'student-report' }
      },
      {
        path: 'student/notifications',
        name: 'student-notifications',
        component: () => import('@/views/student/StudentNotifications.vue'),
        meta: { title: '消息中心', roles: ['STUDENT'], nav: 'student-notifications' }
      },

      {
        path: 'teacher',
        name: 'teacher-dashboard',
        component: () => import('@/views/teacher/TeacherDashboard.vue'),
        meta: { title: '班级看板', roles: ['TEACHER'], nav: 'teacher-dashboard' }
      },
      {
        path: 'teacher/warnings',
        name: 'teacher-warnings',
        component: () => import('@/views/teacher/TeacherWarnings.vue'),
        meta: { title: '学业预警', roles: ['TEACHER'], nav: 'teacher-warnings' }
      },
      {
        path: 'teacher/students',
        name: 'teacher-students',
        component: () => import('@/views/teacher/TeacherStudents.vue'),
        meta: { title: '学生沟通', roles: ['TEACHER'], nav: 'teacher-students' }
      },
      {
        path: 'teacher/exercises',
        name: 'teacher-exercises',
        component: () => import('@/views/teacher/TeacherExercises.vue'),
        meta: { title: '题库管理', roles: ['TEACHER'], nav: 'teacher-exercises' }
      },
      {
        path: 'teacher/assignments',
        name: 'teacher-assignments',
        component: () => import('@/views/teacher/TeacherAssignments.vue'),
        meta: { title: '作业管理', roles: ['TEACHER'], nav: 'teacher-assignments' }
      },
      {
        path: 'teacher/analytics',
        name: 'teacher-analytics',
        component: () => import('@/views/teacher/TeacherAnalytics.vue'),
        meta: { title: '班级对比', roles: ['TEACHER'], nav: 'teacher-analytics' }
      },

      {
        path: 'admin',
        name: 'admin-overview',
        component: () => import('@/views/admin/AdminDashboard.vue'),
        meta: { title: '平台总览', roles: ['ADMIN'], nav: 'admin-overview' }
      },
      {
        path: 'admin/users',
        name: 'admin-users',
        component: () => import('@/views/admin/AdminUsers.vue'),
        meta: { title: '账号管理', roles: ['ADMIN'], nav: 'admin-users' }
      },
      {
        path: 'admin/courses',
        name: 'admin-courses',
        component: () => import('@/views/admin/AdminCourses.vue'),
        meta: { title: '课程与班级', roles: ['ADMIN'], nav: 'admin-courses' }
      },
      {
        path: 'admin/import',
        name: 'admin-import',
        component: () => import('@/views/admin/AdminImport.vue'),
        meta: { title: '数据导入', roles: ['ADMIN'], nav: 'admin-import' }
      },
      {
        path: 'admin/data',
        name: 'admin-data',
        component: () => import('@/views/admin/AdminData.vue'),
        meta: { title: '数据质量', roles: ['ADMIN'], nav: 'admin-data' }
      },
      {
        path: 'admin/models',
        name: 'admin-models',
        component: () => import('@/views/admin/AdminModels.vue'),
        meta: { title: '模型管理', roles: ['ADMIN'], nav: 'admin-models' }
      },
      {
        path: 'admin/audit',
        name: 'admin-audit',
        component: () => import('@/views/admin/AdminAudit.vue'),
        meta: { title: '审计日志', roles: ['ADMIN'], nav: 'admin-audit' }
      },
      {
        path: 'admin/reports',
        name: 'admin-reports',
        component: () => import('@/views/admin/AdminReports.vue'),
        meta: { title: '报表导出', roles: ['ADMIN'], nav: 'admin-reports' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { public: true, title: '页面不存在' }
  }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

router.beforeEach(async (to) => {
  const token = getToken()

  if (to.meta.public) {
    if (to.path === '/login' && token) return roleHome(currentRole())
    return true
  }

  if (!token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  if (!store.user) {
    try {
      const data = await fetchMe()
      const user = data?.user || data
      if (!user || !user.role) throw new Error('用户信息缺失')
      setUser(user)
    } catch {
      clearAuth()
      return { path: '/login', query: { redirect: to.fullPath } }
    }
  }

  const role = currentRole()
  if (!role) {
    clearAuth()
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  if (to.meta.roles && !to.meta.roles.includes(role)) {
    ElMessage.warning('没有访问该页面的权限，已返回你的工作台')
    return roleHome(role)
  }

  return true
})

router.afterEach((to) => {
  document.title = to.meta?.title ? `${to.meta.title} · 智学伴 EduMate` : '智学伴 EduMate · 个性化学习平台'
})

export default router
