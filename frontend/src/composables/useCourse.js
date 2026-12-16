import { computed } from 'vue'
import { store, setActiveCourse, studentCourses, resolveCourseId } from '@/store'

/**
 * 学生端「当前课程」上下文。
 * 课程列表来自登录时后端下发的 user.courses（student_course 选课表），
 * 选中项存在 localStorage，跨页面共享，切换后各页 watch(courseId) 重新拉数。
 */
export function useCourse() {
  const courses = computed(() => studentCourses())
  const courseId = computed(() => resolveCourseId())
  const course = computed(
    () => courses.value.find((c) => Number(c.courseId) === Number(courseId.value)) || null
  )
  const multi = computed(() => courses.value.length > 1)

  function switchCourse(id) {
    if (!id || Number(id) === Number(courseId.value)) return
    setActiveCourse(Number(id))
  }

  /** 在接口参数里带上课程 id，避免各页重复写三元表达式 */
  function withCourse(params = {}) {
    return courseId.value ? { ...params, courseId: courseId.value } : { ...params }
  }

  return { courses, courseId, course, multi, switchCourse, withCourse, store }
}
