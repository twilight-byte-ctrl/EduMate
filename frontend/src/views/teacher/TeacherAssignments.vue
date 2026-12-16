<template>
  <div class="page assignments">
    <PageHeader title="作业管理" subtitle="从题库挑题或让 AI 出题，一键发布作业，跟踪提交与批阅">
      <template #tag>
        <el-tag effect="plain" round>共 {{ total }} 份作业</el-tag>
      </template>
      <template #actions>
        <el-button :loading="loading" @click="load">
          <el-icon><Refresh /></el-icon>
          刷新
        </el-button>
      </template>
    </PageHeader>

    <el-tabs v-model="activeTab" class="assign-tabs">
      <el-tab-pane label="新建作业" name="create">
        <div class="layout-two">
          <section class="card form-card">
            <h3 class="section-title">基本信息</h3>
            <el-form label-position="top" class="assign-form" @submit.prevent>
              <el-form-item label="作业标题" required>
                <el-input
                  v-model="form.title"
                  maxlength="60"
                  show-word-limit
                  placeholder="例如：第 4 章 循环结构 课后练习"
                />
              </el-form-item>
              <div class="form-row">
                <el-form-item label="选择班级" required>
                  <el-select v-model="form.classId" placeholder="请选择班级" filterable class="full">
                    <el-option v-for="item in classes" :key="item.id" :label="item.name" :value="item.id" />
                  </el-select>
                </el-form-item>
                <el-form-item label="截止时间">
                  <el-date-picker
                    v-model="form.dueAt"
                    type="datetime"
                    placeholder="默认 7 天后"
                    value-format="YYYY-MM-DD HH:mm:ss"
                    class="full"
                  />
                </el-form-item>
              </div>
              <p class="form-hint">发布后系统会为该班每位学生生成一条「未提交」记录，学生端作业列表立即生效。</p>
            </el-form>
          </section>

          <section class="card form-card">
            <div class="exercises-head">
              <h3 class="section-title">题目</h3>
              <el-radio-group v-model="source" size="small">
                <el-radio-button value="BANK">从题库选题</el-radio-button>
                <el-radio-button value="AI">AI 出题</el-radio-button>
              </el-radio-group>
            </div>

            <template v-if="source === 'BANK'">
              <div class="bank-actions">
                <el-button type="primary" plain size="small" @click="openPicker">
                  <el-icon><Plus /></el-icon>
                  从题库选题
                </el-button>
                <span class="muted">已选 {{ form.exercises.length }} 道</span>
              </div>
              <div v-if="form.exercises.length" class="selected-list">
                <div v-for="(item, index) in form.exercises" :key="item.id" class="selected-item">
                  <span class="selected-item__index">{{ index + 1 }}</span>
                  <div class="selected-item__body">
                    <p class="selected-item__stem">{{ item.stem }}</p>
                    <span class="chip chip--brand">{{ exerciseTypeLabel(item.type) }}</span>
                  </div>
                  <el-button text type="danger" size="small" @click="removeItem(index)">
                    <el-icon><Delete /></el-icon>
                  </el-button>
                </div>
              </div>
              <EmptyState v-else compact title="还没有选择题目" description="从题库中挑选题目，组成本次作业。" />
            </template>

            <template v-else>
              <el-form label-position="top" class="ai-form" @submit.prevent>
                <div class="ai-row">
                  <el-form-item label="知识点" class="ai-row__kp">
                    <el-select v-model="aiForm.kpId" filterable placeholder="选择知识点" class="full">
                      <el-option v-for="item in knowledgePoints" :key="item.id" :label="item.name" :value="item.id" />
                    </el-select>
                  </el-form-item>
                  <el-form-item label=" ">
                    <el-button type="primary" :loading="aiLoading" @click="generateAi">
                      <el-icon><MagicStick /></el-icon>
                      {{ aiItems.length ? '换一批' : '生成题目' }}
                    </el-button>
                  </el-form-item>
                </div>
                <el-form-item label="各题型题数">
                  <div class="ai-counts">
                    <label v-for="(meta, type) in AI_TYPES" :key="type" class="ai-counts__item">
                      <span class="ai-counts__label">{{ meta.label }}</span>
                      <el-input-number v-model="aiForm.typeCounts[type]" :min="0" :max="12" size="small" />
                    </label>
                    <span class="ai-counts__total">共 {{ aiTotal }} 道</span>
                  </div>
                </el-form-item>
                <p class="ai-hint">
                  按题型分别出题，通常 10~25 秒；题型越多并发执行，耗时不叠加。
                </p>
              </el-form>

              <el-alert
                v-if="aiDegraded"
                class="ai-alert"
                type="warning"
                :closable="false"
                show-icon
                title="本次为兜底结果"
                description="模型资源不足或返回异常，已使用题库题目兜底，请核对后再发布。"
              />

              <el-alert
                v-if="aiShortfallText"
                class="ai-alert"
                type="info"
                :closable="false"
                show-icon
                :title="aiShortfallText"
              />
              <div v-if="aiItems.length" class="selected-list">
                <div v-for="(item, index) in aiItems" :key="item.key" class="selected-item selected-item--ai">
                  <span class="selected-item__index">{{ index + 1 }}</span>
                  <div class="selected-item__body">
                    <p class="selected-item__stem">{{ item.stem }}</p>
                    <div class="selected-item__meta">
                      <span class="chip chip--brand">{{ exerciseTypeLabel(item.type) }}</span>
                      <span class="chip">{{ difficultyLabel(item.difficulty) }}</span>
                      <el-button text type="primary" size="small" @click="item.open = !item.open">
                        {{ item.open ? '收起' : '预览 / 编辑' }}
                      </el-button>
                    </div>
                    <div v-if="item.open" class="ai-preview">
                      <el-form label-position="top" size="small">
                        <el-form-item label="题干">
                          <el-input v-model="item.stem" type="textarea" :autosize="{ minRows: 2, maxRows: 5 }" />
                        </el-form-item>
                        <el-form-item v-if="item.options && item.options.length" label="选项">
                          <div v-for="opt in item.options" :key="opt.key" class="ai-preview__option">
                            <span class="ai-preview__key">{{ opt.key }}</span>
                            <el-input v-model="opt.text" />
                          </div>
                        </el-form-item>
                        <el-form-item label="答案">
                          <el-input v-model="item.answer" />
                        </el-form-item>
                        <el-form-item label="解析">
                          <el-input v-model="item.solution" type="textarea" :autosize="{ minRows: 2, maxRows: 4 }" />
                        </el-form-item>
                      </el-form>
                    </div>
                  </div>
                  <div class="selected-item__actions">
                    <el-checkbox v-model="item.reviewed" size="small">已确认</el-checkbox>
                    <el-button text type="danger" size="small" @click="removeAi(index)">
                      <el-icon><Delete /></el-icon>
                    </el-button>
                  </div>
                </div>
              </div>
              <EmptyState
                v-else
                compact
                title="还没有生成题目"
                description="选择知识点、题型与数量，让 AI 生成作业题目。"
              />
            </template>

            <div class="form-actions">
              <el-button @click="resetForm">清空</el-button>
              <el-button type="primary" :loading="saving" :disabled="!canPublish" @click="publish">
                <el-icon><Promotion /></el-icon>
                发布作业
              </el-button>
            </div>
          </section>
        </div>
      </el-tab-pane>

      <el-tab-pane label="作业列表" name="list">
        <section class="card filter-card">
          <el-form inline class="filter-form" @submit.prevent>
            <el-form-item label="班级">
              <el-select v-model="filterClassId" placeholder="全部班级" clearable class="filter-select" @change="reload">
                <el-option v-for="item in classes" :key="item.id" :label="item.name" :value="item.id" />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-button :loading="loading" @click="reload">刷新列表</el-button>
            </el-form-item>
          </el-form>
        </section>

        <section class="card table-card">
          <el-table v-loading="loading" :data="rows" stripe class="data-table">
            <el-table-column prop="title" label="作业标题" min-width="220">
              <template #default="{ row }">
                <div class="assign-title">
                  <span>{{ row.title }}</span>
                  <span class="muted">#{{ row.id }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="className" label="班级" width="140" />
            <el-table-column label="题目数" width="90">
              <template #default="{ row }">
                <span class="num">{{ row.exerciseCount }}</span>
              </template>
            </el-table-column>
            <el-table-column label="提交进度" min-width="190">
              <template #default="{ row }">
                <div class="progress-cell">
                  <el-progress
                    :percentage="row.submitRate"
                    :stroke-width="7"
                    :color="row.submitRate >= 80 ? '#268c72' : row.submitRate >= 40 ? '#e26925' : '#d99420'"
                    :show-text="false"
                  />
                  <span class="progress-cell__text">
                    {{ row.submittedCount }}/{{ row.studentCount }} · {{ row.submitRate }}%
                  </span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="截止时间" width="170">
              <template #default="{ row }">
                <span class="muted">{{ formatDate(row.dueAt, true) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" fixed="right" width="200" align="right">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="openDetail(row)">详情</el-button>
                <el-button text size="small" @click="openEdit(row)">编辑</el-button>
                <el-button text type="danger" size="small" @click="remove(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState compact title="还没有布置过作业" description="在「新建作业」中选择题目后发布。" />
            </template>
          </el-table>

          <div v-if="total > pageSize" class="pager">
            <el-pagination
              v-model:current-page="page"
              :page-size="pageSize"
              :total="total"
              layout="prev, pager, next, total"
              background
              @current-change="load"
            />
          </div>
        </section>
      </el-tab-pane>
    </el-tabs>

    <ExercisePickerDialog v-model="pickerVisible" :excluded-ids="selectedIds" @confirm="appendItems" />

    <el-drawer v-model="detailVisible" :title="detailTitle" size="640px" class="assign-drawer">
      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <div class="detail-stats">
            <div class="detail-stat">
              <span class="detail-stat__value">{{ detail.stats.exerciseCount }}</span>
              <span class="detail-stat__label">题目数</span>
            </div>
            <div class="detail-stat">
              <span class="detail-stat__value">{{ detail.stats.studentCount }}</span>
              <span class="detail-stat__label">应交人数</span>
            </div>
            <div class="detail-stat">
              <span class="detail-stat__value">{{ detail.stats.submittedCount }}</span>
              <span class="detail-stat__label">已提交</span>
            </div>
            <div class="detail-stat">
              <span class="detail-stat__value">{{ Math.round(detail.stats.submitRate * 100) }}%</span>
              <span class="detail-stat__label">提交率</span>
            </div>
          </div>

          <h4 class="detail-title">题目清单</h4>
          <div class="detail-exercises">
            <div v-for="(item, index) in detail.exercises" :key="item.id" class="draft-exercise">
              <span class="draft-exercise__index">{{ index + 1 }}</span>
              <span class="draft-exercise__stem">{{ item.title || item.stem }}</span>
              <span class="chip">{{ exerciseTypeLabel(item.type) }}</span>
            </div>
            <EmptyState v-if="!detail.exercises.length" compact title="题目已被删除" description="这份作业引用的题目可能已被移除。" />
          </div>

          <div class="detail-head">
            <h4 class="detail-title">学生提交情况</h4>
            <el-switch v-model="onlyUnsubmitted" active-text="仅看未交" />
          </div>
          <el-table :data="studentRows" size="small" max-height="360" stripe>
            <el-table-column prop="studentNo" label="学号" width="120" />
            <el-table-column prop="studentName" label="姓名" width="100" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="submitMeta(row.status).type" effect="plain">
                  {{ submitMeta(row.status).label }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="提交时间" min-width="150">
              <template #default="{ row }">
                <span class="muted">{{ row.submittedAt ? formatDate(row.submittedAt, true) : '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="得分" width="80" align="right">
              <template #default="{ row }">
                <span class="num">{{ row.score ?? '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" fixed="right" width="90" align="center">
              <template #default="{ row }">
                <el-button
                  v-if="row.status === 'SUBMITTED' || row.status === 'GRADED'"
                  text
                  size="small"
                  type="primary"
                  @click="openGrade(row)"
                >
                  {{ row.status === 'GRADED' ? '改批' : '批阅' }}
                </el-button>
                <span v-else class="muted">—</span>
              </template>
            </el-table-column>
          </el-table>
        </template>
      </div>
    </el-drawer>

    <el-dialog v-model="editVisible" title="编辑作业" width="480px">
      <el-form label-position="top">
        <el-form-item label="作业标题">
          <el-input v-model="editForm.title" maxlength="60" show-word-limit />
        </el-form-item>
        <el-form-item label="截止时间">
          <el-date-picker
            v-model="editForm.dueAt"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            class="full"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="editSaving" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="gradeVisible" title="批阅作业" width="440px">
      <div v-if="gradeTarget" class="grade-head">
        <span class="grade-head__name">{{ gradeTarget.studentName }}</span>
        <span class="muted">{{ gradeTarget.studentNo }} · 系统自动判分 {{ gradeTarget.score ?? '—' }}</span>
      </div>
      <el-form label-position="top">
        <el-form-item label="最终得分（0-100）">
          <el-input-number v-model="gradeForm.score" :min="0" :max="100" :step="1" class="full" />
        </el-form-item>
        <el-form-item label="评语（可选）">
          <el-input
            v-model="gradeForm.comment"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="例如：思路清晰，第 3 题注意边界条件"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="gradeVisible = false">取消</el-button>
        <el-button type="primary" :loading="grading" @click="saveGrade">保存批阅</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createAssignment,
  deleteAssignment,
  fetchAssignmentDetail,
  fetchAssignments,
  fetchTeacherClasses,
  generatePrep,
  gradeSubmission,
  publishPrepDraft,
  updateAssignment,
  updatePrepDraft
} from '@/api/teacher'
import { fetchKnowledgePoints } from '@/api/meta'
import { difficultyLabel, exerciseTypeLabel, formatDate, toList, toTotal } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import ExercisePickerDialog from '@/components/teacher/ExercisePickerDialog.vue'

const AI_TYPES = {
  SINGLE: { label: '单选题' },
  MULTIPLE: { label: '多选题' },
  JUDGE: { label: '判断题' },
  FILL: { label: '填空题' }
}

const SUBMIT_META = {
  PENDING: { label: '未提交', type: 'info' },
  SUBMITTED: { label: '已提交', type: 'success' },
  GRADED: { label: '已批阅', type: 'primary' },
  LATE: { label: '迟交', type: 'warning' }
}

const activeTab = ref('create')
const source = ref('BANK')
const classes = ref([])
const knowledgePoints = ref([])
const loading = ref(false)
const saving = ref(false)
const pickerVisible = ref(false)

const aiLoading = ref(false)
const aiDegraded = ref(false)
const aiShortfall = ref({})
const aiShortfallText = computed(() => {
  const entries = Object.entries(aiShortfall.value || {}).filter(([, n]) => Number(n) > 0)
  if (!entries.length) return ''
  const text = entries.map(([type, n]) => `${exerciseTypeLabel(type)} 缺 ${n} 道`).join('、')
  return `题库与模型都没能补足目标题数：${text}；可减少题数或换知识点重试。`
})
const aiItems = ref([])
const aiDraftId = ref(null)
const aiForm = reactive({
  kpId: null,
  typeCounts: { SINGLE: 3, MULTIPLE: 0, JUDGE: 0, FILL: 3 }
})
const aiTotal = computed(() => Object.values(aiForm.typeCounts).reduce((sum, n) => sum + (Number(n) || 0), 0))

const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const filterClassId = ref(null)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)
const onlyUnsubmitted = ref(false)

const editVisible = ref(false)
const editSaving = ref(false)
const editingId = ref(null)
const editForm = reactive({ title: '', dueAt: '' })

const gradeVisible = ref(false)
const grading = ref(false)
const gradeTarget = ref(null)
const gradeForm = reactive({ score: 0, comment: '' })

const form = reactive({
  title: '',
  classId: null,
  dueAt: '',
  exercises: []
})

const selectedIds = computed(() => form.exercises.map((item) => item.id))
const canPublish = computed(() => {
  if (!form.classId || !form.title.trim()) return false
  if (source.value === 'BANK') return form.exercises.length > 0
  return aiItems.value.length > 0 && aiItems.value.every((item) => item.reviewed)
})
const detailTitle = computed(() => detail.value?.assignment?.title || '作业详情')
const studentRows = computed(() => {
  const list = toList(detail.value?.students).map((row) => ({
    studentId: row.studentId ?? row.id,
    studentNo: row.studentNo || '—',
    studentName: row.studentName || '—',
    status: String(row.status || 'PENDING').toUpperCase(),
    submittedAt: row.submittedAt || '',
    score: row.score ?? null
  }))
  return onlyUnsubmitted.value ? list.filter((row) => row.status === 'PENDING') : list
})

function submitMeta(status) {
  return SUBMIT_META[status] || { label: status || '—', type: 'info' }
}

function loadClasses() {
  fetchTeacherClasses()
    .then((data) => {
      classes.value = toList(data).map((item) => ({
        id: item.classId ?? item.id,
        name: item.name || item.className || `班级 ${item.classId ?? item.id}`,
        courseId: item.courseId ?? null
      }))
      if (!form.classId && classes.value.length) form.classId = classes.value[0].id
      loadKnowledgePoints()
    })
    .catch(() => {
      classes.value = []
    })
}

function loadKnowledgePoints() {
  const current = classes.value.find((item) => item.id === form.classId)
  fetchKnowledgePoints(current?.courseId || undefined)
    .then((data) => {
      knowledgePoints.value = toList(data).map((item) => ({
        id: item.id ?? item.kpId,
        name: item.name || item.kpName
      }))
      if (!knowledgePoints.value.some((item) => item.id === aiForm.kpId)) {
        aiForm.kpId = knowledgePoints.value[0]?.id ?? null
      }
    })
    .catch(() => {
      knowledgePoints.value = []
    })
}

function dropAiDraft() {
  aiDraftId.value = null
  aiItems.value = []
  aiDegraded.value = false
  aiShortfall.value = {}
}

watch(
  () => form.classId,
  () => {
    loadKnowledgePoints()
    dropAiDraft()
  }
)

function countIds(value) {
  if (Array.isArray(value)) return value.length
  return String(value || '')
    .split(',')
    .filter((part) => part.trim()).length
}

function normalizeRow(row) {
  const studentCount = Number(row.studentCount ?? 0)
  const submittedCount = Number(row.submittedCount ?? 0)
  const rate = studentCount ? Math.round((submittedCount * 100) / studentCount) : 0
  return {
    id: row.id,
    classId: row.classId,
    className: row.className || '—',
    title: row.title || '未命名作业',
    exerciseCount: countIds(row.exerciseIds),
    studentCount,
    submittedCount,
    submitRate: rate,
    dueAt: row.dueAt || '',
    createdAt: row.createdAt || ''
  }
}

async function load() {
  loading.value = true
  try {
    const data = await fetchAssignments({
      page: page.value,
      size: pageSize,
      classId: filterClassId.value || undefined
    })
    rows.value = toList(data).map(normalizeRow)
    total.value = toTotal(data, rows.value.length)
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function reload() {
  page.value = 1
  load()
}

function resetForm() {
  form.title = ''
  form.dueAt = ''
  form.exercises = []
  dropAiDraft()
}

function openPicker() {
  if (!form.classId) {
    ElMessage.warning('请先选择班级，题目需属于该班课程')
    return
  }
  pickerVisible.value = true
}

function appendItems(items) {
  const existed = new Set(selectedIds.value)
  const added = toList(items)
    .filter((item) => !existed.has(item.id))
    .map((item) => ({
      id: item.id,
      stem: item.stem || item.title || '',
      type: item.type
    }))
  form.exercises.push(...added)
  if (!form.title && added.length) {
    form.title = added[0].stem.slice(0, 24)
  }
}

function removeItem(index) {
  form.exercises.splice(index, 1)
}

function removeAi(index) {
  aiItems.value.splice(index, 1)
}

async function generateAi() {
  if (!form.classId) {
    ElMessage.warning('请先选择班级')
    return
  }
  if (!aiForm.kpId) {
    ElMessage.warning('请选择知识点')
    return
  }
  if (aiTotal.value < 1) {
    ElMessage.warning('请至少给一种题型设置题数')
    return
  }
  if (aiTotal.value > 12) {
    ElMessage.warning('单次最多生成 12 道题')
    return
  }
  aiLoading.value = true
  try {
    const typeCounts = {}
    Object.entries(aiForm.typeCounts).forEach(([type, n]) => {
      if (Number(n) > 0) typeCounts[type] = Number(n)
    })
    const data = await generatePrep({
      classId: form.classId,
      kpId: aiForm.kpId,
      typeCounts,
      withOutline: false
    })
    aiDraftId.value = data?.draftId ?? data?.id ?? null
    aiDegraded.value = Boolean(data?.degraded)
    aiShortfall.value = data?.shortfall || {}
    aiItems.value = toList(data?.exercises).map((item, index) => ({
      ...item,
      key: `${index}-${item.stem?.slice(0, 12) || index}`,
      open: false,
      reviewed: item.reviewed === true
    }))
    if (!form.title.trim()) {
      const kpName = knowledgePoints.value.find((item) => item.id === aiForm.kpId)?.name || '课后练习'
      form.title = `${kpName} · 课后作业`
    }
    if (!aiItems.value.length) {
      ElMessage.warning('AI 没有生成可用题目，请调整题型或数量后重试')
    } else if (aiDegraded.value) {
      ElMessage.warning(`已生成 ${aiItems.value.length} 道题（兜底结果），请核对后再发布`)
    } else {
      ElMessage.success(`已生成 ${aiItems.value.length} 道题`)
    }
  } catch {
    /* 拦截器提示 */
  } finally {
    aiLoading.value = false
  }
}

async function publish() {
  if (!form.classId) {
    ElMessage.warning('请选择班级')
    return
  }
  if (!form.title.trim()) {
    ElMessage.warning('请填写作业标题')
    return
  }
  saving.value = true
  try {
    if (source.value === 'BANK') {
      if (!form.exercises.length) {
        ElMessage.warning('请至少选择一道题目')
        return
      }
      await createAssignment({
        classId: form.classId,
        title: form.title.trim(),
        dueAt: form.dueAt || undefined,
        exerciseIds: selectedIds.value
      })
      ElMessage.success('作业已发布，已为学生生成提交记录')
    } else {
      if (!aiDraftId.value || !aiItems.value.length) {
        ElMessage.warning('请先生成题目')
        return
      }
      const unconfirmed = aiItems.value.filter((item) => !item.reviewed).length
      if (unconfirmed) {
        ElMessage.warning(`还有 ${unconfirmed} 道题未确认，请逐题预览后勾选「已确认」`)
        return
      }
      const exercises = aiItems.value.map(({ key, open, ...rest }) => ({
        ...rest,
        kpId: rest.kpId ?? aiForm.kpId,
        reviewed: true
      }))
      await updatePrepDraft(aiDraftId.value, { title: form.title.trim(), exercises })
      const data = await publishPrepDraft(aiDraftId.value, {
        createAssignment: true,
        title: form.title.trim(),
        dueAt: form.dueAt || undefined
      })
      ElMessage.success(`已发布 ${data?.publishedCount ?? exercises.length} 道题，并生成作业 #${data?.assignmentId ?? '—'}`)
    }
    resetForm()
    activeTab.value = 'list'
    reload()
  } catch {
    /* 拦截器提示 */
  } finally {
    saving.value = false
  }
}

async function openDetail(row) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  onlyUnsubmitted.value = false
  try {
    const data = await fetchAssignmentDetail(row.id)
    detail.value = {
      assignment: data?.assignment || {},
      exercises: toList(data?.exercises),
      students: toList(data?.students),
      stats: {
        studentCount: Number(data?.stats?.studentCount ?? 0),
        submittedCount: Number(data?.stats?.submittedCount ?? 0),
        submitRate: Number(data?.stats?.submitRate ?? 0),
        exerciseCount: Number(data?.stats?.exerciseCount ?? 0)
      }
    }
  } catch {
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

function openEdit(row) {
  editingId.value = row.id
  editForm.title = row.title
  editForm.dueAt = row.dueAt || ''
  editVisible.value = true
}

async function saveEdit() {
  if (!editForm.title.trim()) {
    ElMessage.warning('请填写作业标题')
    return
  }
  editSaving.value = true
  try {
    await updateAssignment(editingId.value, {
      title: editForm.title.trim(),
      dueAt: editForm.dueAt || undefined
    })
    ElMessage.success('作业已更新')
    editVisible.value = false
    load()
  } catch {
    /* 拦截器提示 */
  } finally {
    editSaving.value = false
  }
}

function openGrade(row) {
  gradeTarget.value = row
  gradeForm.score = Number(row.score ?? 0)
  gradeForm.comment = row.comment || ''
  gradeVisible.value = true
}

async function saveGrade() {
  if (!gradeTarget.value) return
  const score = Number(gradeForm.score)
  if (Number.isNaN(score) || score < 0 || score > 100) {
    ElMessage.warning('分数需在 0-100 之间')
    return
  }
  grading.value = true
  try {
    await gradeSubmission(detail.value?.assignment?.id || detail.value?.id, gradeTarget.value.studentId, {
      score,
      comment: gradeForm.comment.trim() || undefined
    })
    ElMessage.success(`已批阅 ${gradeTarget.value.studentName}：${score} 分`)
    gradeVisible.value = false
    if (detail.value?.assignment?.id || detail.value?.id) {
      await openDetail({ id: detail.value?.assignment?.id || detail.value?.id })
    }
    load()
  } catch {
    /* 拦截器提示 */
  } finally {
    grading.value = false
  }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(
      `删除「${row.title}」会同时清除全部学生提交记录，且不可恢复，确认删除？`,
      '删除作业',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteAssignment(row.id)
    ElMessage.success('作业已删除')
    if (rows.value.length === 1 && page.value > 1) page.value -= 1
    load()
  } catch {
    /* 拦截器提示 */
  }
}

onMounted(() => {
  loadClasses()
  load()
})
</script>

<style scoped>
.assign-tabs {
  margin-top: 2px;
}
.form-card {
  padding: 16px;
}
.section-title {
  margin: 0 0 12px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ink);
}
.form-hint {
  margin: 2px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--muted);
}
.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.exercises-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.exercises-head .section-title {
  margin: 0;
}
.bank-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.ai-form :deep(.el-form-item) {
  margin-bottom: 10px;
}
.ai-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 10px;
  align-items: end;
}
.ai-row__kp {
  min-width: 0;
}
.ai-counts {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 18px;
}
.ai-counts__item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--text-2);
  font-size: 13px;
}
.ai-counts__label {
  white-space: nowrap;
}
.ai-counts__total {
  color: var(--text-3);
  font-size: 13px;
}
.ai-hint {
  margin: -2px 0 12px;
  color: var(--text-3);
  font-size: 13px;
}
.ai-alert {
  margin-bottom: 10px;
}
.selected-list {
  display: grid;
  gap: 8px;
  max-height: 340px;
  overflow-y: auto;
}
.selected-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
}
.selected-item__index {
  flex: none;
  width: 20px;
  height: 20px;
  border-radius: 6px;
  background: rgba(225, 94, 23, 0.1);
  color: var(--brand);
  font-size: 13px;
  font-weight: 600;
  display: grid;
  place-items: center;
}
.selected-item__body {
  flex: 1;
  min-width: 0;
}
.selected-item--ai {
  align-items: flex-start;
}

.selected-item__meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 4px;
}

.selected-item__actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.ai-preview {
  margin-top: 8px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--el-fill-color-lighter);
}

.ai-preview__option {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.ai-preview__key {
  width: 18px;
  color: var(--el-text-color-secondary);
  font-weight: 600;
}

.selected-item__stem {
  margin: 0 0 6px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--ink);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.form-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 14px;
}
.filter-card {
  padding: 14px 16px 0;
  margin-bottom: 14px;
}
.filter-form :deep(.el-form-item) {
  margin-bottom: 14px;
}
.filter-select {
  width: 200px;
}
.assign-title {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 13px;
  color: var(--ink);
}
.assign-title .muted {
  font-size: 13px;
}
.progress-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}
.progress-cell :deep(.el-progress) {
  flex: 1;
}
.progress-cell__text {
  font-size: 13px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.num {
  font-variant-numeric: tabular-nums;
  font-weight: 600;
  color: var(--ink);
}
.pager {
  display: flex;
  justify-content: flex-end;
  padding: 12px 4px 4px;
}
.detail-body {
  min-height: 200px;
}
.detail-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 18px;
}
.detail-stat {
  padding: 12px;
  border-radius: 10px;
  border: 1px solid var(--line);
  background: var(--surface-2);
  text-align: center;
}
.detail-stat__value {
  display: block;
  font-size: 18px;
  font-weight: 700;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
.detail-stat__label {
  font-size: 13px;
  color: var(--muted);
}
.detail-title {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 18px 0 8px;
}
.detail-head .detail-title {
  margin: 0;
}
.detail-exercises {
  display: grid;
  gap: 8px;
}
.draft-exercise {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 9px;
  background: var(--surface-2);
  font-size: 13px;
  color: var(--ink);
}
.draft-exercise__index {
  flex: none;
  width: 18px;
  height: 18px;
  border-radius: 5px;
  background: #fff;
  border: 1px solid var(--line);
  font-size: 13px;
  font-weight: 600;
  color: var(--muted);
  display: grid;
  place-items: center;
}
.draft-exercise__stem {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.grade-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 12px;
}
.grade-head__name {
  font-size: 14px;
  font-weight: 600;
  color: var(--ink);
}
@media (max-width: 900px) {
  .form-row,
  .detail-stats,
  .ai-row {
    grid-template-columns: 1fr;
  }
}
</style>
