<template>
  <div class="page admin-courses">
    <PageHeader title="课程与班级" subtitle="维护课程体系、教学班级及任课教师绑定">
      <el-button v-if="activeTab === 'courses'" type="primary" @click="openCourseCreate">
        <el-icon><Plus /></el-icon>
        新建课程
      </el-button>
      <el-button v-else type="primary" @click="openClassCreate">
        <el-icon><Plus /></el-icon>
        新建班级
      </el-button>
    </PageHeader>

    <el-tabs v-model="activeTab" class="entity-tabs">
      <el-tab-pane label="课程管理" name="courses">
        <section class="card table-card">
          <div class="table-toolbar">
            <el-input
              v-model="courseKeyword"
              placeholder="搜索课程名称 / 编号"
              clearable
              class="toolbar-input"
              @keyup.enter="loadCourses(1)"
              @clear="loadCourses(1)"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-button :loading="courseLoading" @click="loadCourses(1)">查询</el-button>
          </div>
          <el-table v-loading="courseLoading" :data="courseRows" stripe class="data-table">
            <el-table-column label="课程" min-width="240">
              <template #default="{ row }">
                <div class="course-cell">
                  <span class="course-cell__badge">{{ row.name.slice(0, 1) }}</span>
                  <div>
                    <p class="course-cell__name">{{ row.name }}</p>
                    <p class="course-cell__code">{{ row.code || '未设置课程编号' }}</p>
                  </div>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="描述" min-width="220">
              <template #default="{ row }">
                <span class="muted clamp-2">{{ row.description || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="知识点" width="90" align="center">
              <template #default="{ row }">{{ row.kpCount ?? '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'" size="small" effect="plain">
                  {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" fixed="right" width="150" align="right">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="openCourseEdit(row)">编辑</el-button>
                <el-button text type="danger" size="small" @click="removeCourse(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState compact title="暂无课程" description="新建课程后，可在班级中关联。" />
            </template>
          </el-table>
          <div class="table-card__footer">
            <span class="muted">共 {{ courseTotal }} 门课程</span>
            <el-pagination
              v-model:current-page="coursePage"
              :page-size="pageSize"
              :total="courseTotal"
              layout="prev, pager, next"
              background
              @current-change="loadCourses"
            />
          </div>
        </section>
      </el-tab-pane>

      <el-tab-pane label="班级管理" name="classes">
        <section class="card table-card">
          <div class="table-toolbar">
            <el-input
              v-model="classKeyword"
              placeholder="搜索班级名称 / 编号"
              clearable
              class="toolbar-input"
              @keyup.enter="loadClasses(1)"
              @clear="loadClasses(1)"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-button :loading="classLoading" @click="loadClasses(1)">查询</el-button>
          </div>
          <el-table v-loading="classLoading" :data="classRows" stripe class="data-table">
            <el-table-column label="班级" min-width="180">
              <template #default="{ row }">
                <p class="class-name">{{ row.name }}</p>
                <p class="class-no">{{ row.classNo || '未设置班级编号' }}</p>
              </template>
            </el-table-column>
            <el-table-column prop="courseName" label="所属课程" min-width="160">
              <template #default="{ row }">
                <span class="muted">{{ row.courseName || '未关联' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="teacherName" label="任课教师" width="130">
              <template #default="{ row }">
                <span class="muted">{{ row.teacherName || '未绑定' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="学生数" width="90" align="center">
              <template #default="{ row }">{{ row.studentCount ?? '—' }}</template>
            </el-table-column>
            <el-table-column label="操作" fixed="right" width="150" align="right">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="openClassEdit(row)">编辑</el-button>
                <el-button text type="danger" size="small" @click="removeClass(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState compact title="暂无班级" description="新建班级并绑定课程与教师。" />
            </template>
          </el-table>
          <div class="table-card__footer">
            <span class="muted">共 {{ classTotal }} 个班级</span>
            <el-pagination
              v-model:current-page="classPage"
              :page-size="pageSize"
              :total="classTotal"
              layout="prev, pager, next"
              background
              @current-change="loadClasses"
            />
          </div>
        </section>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="courseDialog" :title="courseEditingId ? '编辑课程' : '新建课程'" width="480px" :close-on-click-modal="false">
      <el-form ref="courseFormRef" :model="courseForm" :rules="courseRules" label-position="top">
        <el-form-item label="课程名称" prop="name">
          <el-input v-model="courseForm.name" maxlength="40" placeholder="例如：数据结构" />
        </el-form-item>
        <el-form-item label="课程编号" prop="code">
          <el-input v-model="courseForm.code" maxlength="30" placeholder="例如：CS201" />
        </el-form-item>
        <el-form-item label="课程描述">
          <el-input v-model="courseForm.description" type="textarea" :rows="3" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="courseForm.status" active-value="ACTIVE" inactive-value="DISABLED" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="courseDialog = false">取消</el-button>
        <el-button type="primary" :loading="courseSaving" @click="submitCourse">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="classDialog" :title="classEditingId ? '编辑班级' : '新建班级'" width="520px" :close-on-click-modal="false">
      <el-form ref="classFormRef" :model="classForm" :rules="classRules" label-position="top">
        <div class="form-row">
          <el-form-item label="班级名称" prop="name">
            <el-input v-model="classForm.name" maxlength="40" placeholder="例如：计科2401班" />
          </el-form-item>
          <el-form-item label="班级编号" prop="classNo">
            <el-input v-model="classForm.classNo" maxlength="30" placeholder="例如：CS2401" />
          </el-form-item>
        </div>
        <el-form-item label="所属课程" prop="courseId">
          <el-select v-model="classForm.courseId" placeholder="选择课程" filterable class="full">
            <el-option v-for="course in allCourses" :key="course.id" :label="course.name" :value="course.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="任课教师">
          <el-select v-model="classForm.teacherId" placeholder="选择教师" filterable clearable class="full">
            <el-option
              v-for="teacher in teachers"
              :key="teacher.id"
              :label="`${teacher.name}（${teacher.username}）`"
              :value="teacher.id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="classDialog = false">取消</el-button>
        <el-button type="primary" :loading="classSaving" @click="submitClass">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createClass,
  createCourse,
  deleteClass,
  deleteCourse,
  fetchAdminClasses,
  fetchAdminCourses,
  fetchUsers,
  updateClass,
  updateCourse
} from '@/api/admin'
import { toList, toTotal } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const activeTab = ref('courses')
const pageSize = 10

const courseRows = ref([])
const courseTotal = ref(0)
const coursePage = ref(1)
const courseKeyword = ref('')
const courseLoading = ref(false)
const courseDialog = ref(false)
const courseEditingId = ref(null)
const courseSaving = ref(false)
const courseFormRef = ref(null)
const courseForm = reactive({ name: '', code: '', description: '', status: 'ACTIVE' })
const courseRules = {
  name: [{ required: true, message: '请输入课程名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入课程编号', trigger: 'blur' }]
}

const classRows = ref([])
const classTotal = ref(0)
const classPage = ref(1)
const classKeyword = ref('')
const classLoading = ref(false)
const classDialog = ref(false)
const classEditingId = ref(null)
const classSaving = ref(false)
const classFormRef = ref(null)
const classForm = reactive({ name: '', classNo: '', courseId: null, teacherId: null })
const classRules = {
  name: [{ required: true, message: '请输入班级名称', trigger: 'blur' }],
  classNo: [{ required: true, message: '请输入班级编号', trigger: 'blur' }],
  courseId: [{ required: true, message: '请选择课程', trigger: 'change' }]
}

const allCourses = ref([])
const teachers = ref([])

function normalizeCourse(item) {
  return {
    id: item.id ?? item.courseId,
    name: item.name || item.courseName || '未命名课程',
    code: item.code || item.courseNo || '',
    description: item.description || item.introduction || '',
    kpCount: item.kpCount ?? item.knowledgePointCount,
    status: item.status === 'DISABLED' || item.enabled === false ? 'DISABLED' : 'ACTIVE'
  }
}

function normalizeClass(item) {
  return {
    id: item.id ?? item.classId,
    name: item.name || item.className || '未命名班级',
    classNo: item.classNo || item.code || item.classCode || '',
    courseId: item.courseId ?? item.course?.id,
    courseName: item.courseName || item.course?.name || '',
    teacherId: item.teacherId ?? item.teacher?.id,
    teacherName: item.teacherName || item.teacher?.name || '',
    studentCount: item.studentCount ?? item.students
  }
}

async function loadCourses(targetPage = coursePage.value) {
  courseLoading.value = true
  coursePage.value = targetPage
  try {
    const data = await fetchAdminCourses({
      page: targetPage,
      size: pageSize,
      keyword: courseKeyword.value.trim() || undefined
    })
    courseRows.value = toList(data).map(normalizeCourse)
    courseTotal.value = toTotal(data, courseRows.value.length)
  } catch {
    courseRows.value = []
    courseTotal.value = 0
  } finally {
    courseLoading.value = false
  }
}

async function loadClasses(targetPage = classPage.value) {
  classLoading.value = true
  classPage.value = targetPage
  try {
    const data = await fetchAdminClasses({
      page: targetPage,
      size: pageSize,
      keyword: classKeyword.value.trim() || undefined
    })
    classRows.value = toList(data).map(normalizeClass)
    classTotal.value = toTotal(data, classRows.value.length)
  } catch {
    classRows.value = []
    classTotal.value = 0
  } finally {
    classLoading.value = false
  }
}

async function loadCourseOptions() {
  try {
    const data = await fetchAdminCourses({ page: 1, size: 200 })
    allCourses.value = toList(data).map(normalizeCourse)
  } catch {
    allCourses.value = []
  }
}

async function loadTeachers() {
  try {
    const data = await fetchUsers({ page: 1, size: 200, role: 'TEACHER' })
    teachers.value = toList(data)
      .map((item) => ({ id: item.id ?? item.userId, name: item.name || item.realName || '', username: item.username || '' }))
      .filter((item) => item.id !== undefined)
  } catch {
    teachers.value = []
  }
}

function openCourseCreate() {
  courseEditingId.value = null
  courseForm.name = ''
  courseForm.code = ''
  courseForm.description = ''
  courseForm.status = 'ACTIVE'
  courseDialog.value = true
}

function openCourseEdit(row) {
  courseEditingId.value = row.id
  courseForm.name = row.name
  courseForm.code = row.code
  courseForm.description = row.description
  courseForm.status = row.status
  courseDialog.value = true
}

async function submitCourse() {
  if (!courseFormRef.value) return
  try {
    await courseFormRef.value.validate()
  } catch {
    return
  }
  courseSaving.value = true
  try {
    const payload = {
      name: courseForm.name.trim(),
      code: courseForm.code.trim(),
      description: courseForm.description.trim(),
      status: courseForm.status
    }
    if (courseEditingId.value) {
      await updateCourse(courseEditingId.value, payload)
      ElMessage.success('课程已更新')
    } else {
      await createCourse(payload)
      ElMessage.success('课程已创建')
    }
    courseDialog.value = false
    loadCourses(1)
    loadCourseOptions()
  } catch {
    /* 拦截器提示 */
  } finally {
    courseSaving.value = false
  }
}

async function removeCourse(row) {
  try {
    await ElMessageBox.confirm(`删除课程「${row.name}」？已关联的班级与题目可能受影响。`, '删除课程', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteCourse(row.id)
    ElMessage.success('课程已删除')
    if (courseRows.value.length === 1 && coursePage.value > 1) coursePage.value -= 1
    loadCourses()
    loadCourseOptions()
  } catch {
    /* 拦截器提示 */
  }
}

function openClassCreate() {
  classEditingId.value = null
  classForm.name = ''
  classForm.classNo = ''
  classForm.courseId = null
  classForm.teacherId = null
  classDialog.value = true
  loadCourseOptions()
  loadTeachers()
}

function openClassEdit(row) {
  classEditingId.value = row.id
  classForm.name = row.name
  classForm.classNo = row.classNo
  classForm.courseId = row.courseId ?? null
  classForm.teacherId = row.teacherId ?? null
  classDialog.value = true
  loadCourseOptions()
  loadTeachers()
}

async function submitClass() {
  if (!classFormRef.value) return
  try {
    await classFormRef.value.validate()
  } catch {
    return
  }
  classSaving.value = true
  try {
    const payload = {
      name: classForm.name.trim(),
      classNo: classForm.classNo.trim(),
      courseId: classForm.courseId,
      teacherId: classForm.teacherId
    }
    if (classEditingId.value) {
      await updateClass(classEditingId.value, payload)
      ElMessage.success('班级已更新')
    } else {
      await createClass(payload)
      ElMessage.success('班级已创建')
    }
    classDialog.value = false
    loadClasses(1)
  } catch {
    /* 拦截器提示 */
  } finally {
    classSaving.value = false
  }
}

async function removeClass(row) {
  try {
    await ElMessageBox.confirm(`删除班级「${row.name}」？该班学生的班级归属将被清空。`, '删除班级', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteClass(row.id)
    ElMessage.success('班级已删除')
    if (classRows.value.length === 1 && classPage.value > 1) classPage.value -= 1
    loadClasses()
  } catch {
    /* 拦截器提示 */
  }
}

onMounted(() => {
  loadCourses(1)
  loadClasses(1)
  loadCourseOptions()
})
</script>

<style scoped>
.entity-tabs :deep(.el-tabs__header) {
  margin-bottom: 14px;
}
.table-card {
  padding: 0;
  overflow: hidden;
}
.table-toolbar {
  display: flex;
  gap: 9px;
  padding: 13px 16px;
  border-bottom: 1px solid var(--line);
}
.toolbar-input {
  width: 260px;
}
.table-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  border-top: 1px solid var(--line);
}
.course-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}
.course-cell__badge {
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  font-size: 13px;
  font-weight: 700;
  color: var(--brand);
  background: var(--brand-soft);
}
.course-cell__name {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
  line-height: 1.35;
}
.course-cell__code {
  font-size: 13px;
  color: var(--muted);
}
.clamp-2 {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 13px;
  line-height: 1.6;
}
.class-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
  line-height: 1.35;
}
.class-no {
  font-size: 13px;
  color: var(--muted);
}
.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.full {
  width: 100%;
}
@media (max-width: 640px) {
  .form-row {
    grid-template-columns: 1fr;
  }
  .toolbar-input {
    width: 100%;
  }
}
</style>