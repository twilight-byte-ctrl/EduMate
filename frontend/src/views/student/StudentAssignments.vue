<template>
  <div class="page my-assignments">
    <PageHeader title="我的作业" subtitle="老师布置的练习作业，提交后会自动判分，批阅后可查看评语">
      <template #tag>
        <el-tag v-if="course?.courseName" type="success" effect="plain" round>{{ course.courseName }}</el-tag>
        <el-tag effect="plain" round>{{ summary.total || 0 }} 份作业</el-tag>
      </template>
      <CourseSwitch />
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
    </PageHeader>

    <section class="card card--pad summary-strip">
      <div class="summary-item">
        <span class="summary-item__value">{{ summary.pending || 0 }}</span>
        <span class="summary-item__label">待完成</span>
      </div>
      <div class="summary-item">
        <span class="summary-item__value">{{ summary.submitted || 0 }}</span>
        <span class="summary-item__label">已提交</span>
      </div>
      <div class="summary-item">
        <span class="summary-item__value">{{ summary.graded || 0 }}</span>
        <span class="summary-item__label">已批阅</span>
      </div>
      <div class="summary-item">
        <span class="summary-item__value summary-item__value--warn">{{ summary.overdue || 0 }}</span>
        <span class="summary-item__label">已过期</span>
      </div>
      <div class="summary-strip__spacer"></div>
      <el-radio-group v-model="filter" size="small">
        <el-radio-button value="ALL">全部</el-radio-button>
        <el-radio-button value="PENDING">待完成</el-radio-button>
        <el-radio-button value="SUBMITTED">已提交</el-radio-button>
        <el-radio-button value="GRADED">已批阅</el-radio-button>
      </el-radio-group>
    </section>

    <div v-if="!loading && !filtered.length" class="card card--pad">
      <EmptyState title="暂时没有作业" description="老师布置的作业会出现在这里，截止前记得完成。" />
    </div>

    <div v-loading="loading" class="assignment-list">
      <article v-for="item in filtered" :key="item.id" class="assignment-card" :class="`is-${statusMeta(item.status).key}`">
        <header class="assignment-card__head">
          <div class="assignment-card__title-row">
            <span class="assignment-card__title">{{ item.title }}</span>
            <el-tag size="small" :type="statusMeta(item.status).type" effect="plain">
              {{ statusMeta(item.status).label }}
            </el-tag>
          </div>
          <span class="assignment-card__due">
            截止 {{ item.dueAt ? formatDate(item.dueAt, true) : '不限' }}
          </span>
        </header>

        <div class="assignment-card__meta">
          <span class="chip">{{ item.exerciseCount }} 道题</span>
          <span v-if="item.score !== null && item.score !== undefined" class="chip chip--brand">
            得分 {{ item.score }}
          </span>
          <span v-if="item.submittedAt" class="chip">提交于 {{ formatDate(item.submittedAt, true) }}</span>
        </div>

        <p v-if="item.comment" class="assignment-card__comment">教师评语：{{ item.comment }}</p>

        <footer class="assignment-card__foot">
          <span class="muted">{{ actionHint(item) }}</span>
          <el-button size="small" type="primary" @click="open(item)">
            {{ primaryLabel(item) }}
          </el-button>
        </footer>
      </article>
    </div>

    <el-dialog v-model="dialogVisible" :title="detail?.title || '作业'" width="760px" class="assignment-dialog">
      <div v-loading="detailLoading">
        <template v-if="detail">
          <div class="dialog-head">
            <div class="dialog-head__meta">
              <span class="chip">{{ detail.exerciseCount }} 道题</span>
              <span class="chip">截止 {{ detail.dueAt ? formatDate(detail.dueAt, true) : '不限' }}</span>
              <el-tag size="small" :type="statusMeta(detail.status).type" effect="plain">
                {{ statusMeta(detail.status).label }}
              </el-tag>
            </div>
            <div v-if="detail.score !== null && detail.score !== undefined" class="dialog-score">
              <span class="dialog-score__value">{{ detail.score }}</span>
              <span class="dialog-score__label">得分</span>
            </div>
          </div>

          <el-alert
            v-if="detail.comment"
            :title="`教师评语：${detail.comment}`"
            type="success"
            :closable="false"
            show-icon
            class="dialog-comment"
          />

          <div class="question-list">
            <section v-for="(ex, index) in detail.exercises" :key="ex.id" class="question">
              <header class="question__head">
                <span class="question__index">{{ index + 1 }}</span>
                <span class="question__type">{{ exerciseTypeLabel(ex.type) }}</span>
                <span v-if="ex.title" class="question__title">{{ ex.title }}</span>
              </header>
              <p class="question__stem">{{ ex.stem }}</p>

              <el-radio-group
                v-if="ex.type === 'SINGLE'"
                v-model="answers[ex.id]"
                :disabled="locked"
                class="question__options"
              >
                <el-radio v-for="opt in optionsOf(ex)" :key="opt.key" :value="opt.key" class="question__option">
                  <span class="question__option-key">{{ opt.key }}</span>
                  <span>{{ opt.text }}</span>
                </el-radio>
              </el-radio-group>

              <el-checkbox-group
                v-else-if="ex.type === 'MULTIPLE'"
                v-model="multiAnswers[ex.id]"
                :disabled="locked"
                class="question__options"
              >
                <el-checkbox v-for="opt in optionsOf(ex)" :key="opt.key" :value="opt.key" class="question__option">
                  <span class="question__option-key">{{ opt.key }}</span>
                  <span>{{ opt.text }}</span>
                </el-checkbox>
              </el-checkbox-group>

              <el-radio-group
                v-else-if="ex.type === 'JUDGE'"
                v-model="answers[ex.id]"
                :disabled="locked"
                class="question__options"
              >
                <el-radio value="对">正确</el-radio>
                <el-radio value="错">错误</el-radio>
              </el-radio-group>

              <el-input
                v-else
                v-model="answers[ex.id]"
                :disabled="locked"
                placeholder="填写答案"
                class="question__input"
              />
            </section>
          </div>
        </template>
      </div>

      <template #footer>
        <span v-if="result" class="dialog-result">
          本次作答 {{ result.answered }}/{{ result.total }} 题，答对 {{ result.correct }} 题，得分
          <strong>{{ result.score }}</strong>
        </span>
        <el-button @click="dialogVisible = false">关闭</el-button>
        <el-button
          v-if="!locked"
          type="primary"
          :loading="submitting"
          :disabled="!answeredCount"
          @click="submit"
        >
          {{ answeredCount ? `提交作业（已答 ${answeredCount} 题）` : '请先作答' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchMyAssignment, fetchMyAssignments, submitMyAssignment } from '@/api/student'
import { exerciseTypeLabel, formatDate, toList } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import CourseSwitch from '@/components/CourseSwitch.vue'
import { useCourse } from '@/composables/useCourse'

const { courseId, course } = useCourse()

const STATUS_META = {
  PENDING: { key: 'pending', label: '待完成', type: 'info', hint: '还没有提交，完成作答后提交即可' },
  SUBMITTED: { key: 'submitted', label: '已提交', type: 'success', hint: '已提交，等待老师批阅' },
  GRADED: { key: 'graded', label: '已批阅', type: 'primary', hint: '老师已批阅，可查看得分与评语' },
  OVERDUE: { key: 'overdue', label: '已过期', type: 'danger', hint: '已过截止时间，仍可补交' },
  LATE: { key: 'overdue', label: '迟交', type: 'warning', hint: '迟交作业' }
}

const loading = ref(false)
const items = ref([])
const summary = ref({})
const filter = ref('ALL')

const dialogVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)
const submitting = ref(false)
const result = ref(null)
const answers = reactive({})
const multiAnswers = reactive({})

const locked = computed(() => detail.value?.status === 'GRADED')

const filtered = computed(() => {
  if (filter.value === 'ALL') return items.value
  if (filter.value === 'PENDING') return items.value.filter((i) => ['PENDING', 'OVERDUE'].includes(i.status))
  return items.value.filter((i) => i.status === filter.value)
})

const answeredCount = computed(() => {
  if (!detail.value) return 0
  return detail.value.exercises.filter((ex) => currentAnswer(ex.id, ex.type)).length
})

function statusMeta(status) {
  return STATUS_META[status] || STATUS_META.PENDING
}

function optionsOf(ex) {
  return (Array.isArray(ex.options) ? ex.options : [])
    .map((opt, i) => {
      if (typeof opt === 'string') return { key: String.fromCharCode(65 + i), text: opt }
      return { key: opt.key || opt.optionKey || String.fromCharCode(65 + i), text: opt.text || opt.content || '' }
    })
    .filter((opt) => opt.text)
}

function currentAnswer(id, type) {
  if (type === 'MULTIPLE') return (multiAnswers[id] || []).slice().sort().join(',')
  return String(answers[id] ?? '').trim()
}

function primaryLabel(item) {
  if (item.status === 'GRADED') return '查看详情'
  if (item.status === 'SUBMITTED') return '查看/重做'
  return '开始作答'
}

function actionHint(item) {
  return statusMeta(item.status).hint
}

async function load() {
  loading.value = true
  try {
    const data = await fetchMyAssignments({ page: 1, size: 50 })
    items.value = toList(data)
    summary.value = data?.summary || {}
  } catch {
    items.value = []
    summary.value = {}
  } finally {
    loading.value = false
  }
}

async function open(item) {
  dialogVisible.value = true
  detailLoading.value = true
  detail.value = null
  result.value = null
  Object.keys(answers).forEach((k) => delete answers[k])
  Object.keys(multiAnswers).forEach((k) => delete multiAnswers[k])
  try {
    const data = await fetchMyAssignment(item.id)
    detail.value = data
    prefill(data)
  } catch {
    dialogVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

function prefill(data) {
  const stored = new Map((data?.answers || []).map((a) => [Number(a.exerciseId), a.answer]))
  ;(data?.exercises || []).forEach((ex) => {
    const saved = stored.get(Number(ex.id))
    if (ex.type === 'MULTIPLE') {
      multiAnswers[ex.id] = saved ? String(saved).split(/[,，]/).map((s) => s.trim()).filter(Boolean) : []
    } else if (saved !== undefined) {
      answers[ex.id] = saved
    }
  })
}

async function submit() {
  const payload = detail.value.exercises
    .map((ex) => ({ exerciseId: ex.id, answer: currentAnswer(ex.id, ex.type) }))
    .filter((item) => item.answer)
  if (!payload.length) {
    ElMessage.warning('至少作答一道题才能提交')
    return
  }
  submitting.value = true
  try {
    const data = await submitMyAssignment(detail.value.id, payload)
    result.value = data
    ElMessage.success(`已提交：答对 ${data.correct}/${data.total} 题，得分 ${data.score}`)
    await load()
    const fresh = await fetchMyAssignment(detail.value.id)
    detail.value = fresh
    prefill(fresh)
  } catch {
    /* 拦截器已提示 */
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.summary-strip {
  display: flex;
  align-items: center;
  gap: 32px;
  flex-wrap: wrap;
}

.summary-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.summary-item__value {
  font-size: 22px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.summary-item__value--warn {
  color: #d97706;
}

.summary-item__label {
  font-size: 13px;
  color: var(--muted);
}

.summary-strip__spacer {
  flex: 1;
}

.assignment-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
  gap: 16px;
}

.assignment-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 18px 20px;
  border-radius: 16px;
  background: #fff;
  border: 1px solid var(--line);
  border-left: 4px solid var(--line);
  box-shadow: 0 10px 26px rgba(15, 23, 42, 0.04);
}

.assignment-card.is-pending {
  border-left-color: #6366f1;
}

.assignment-card.is-submitted {
  border-left-color: #10b981;
}

.assignment-card.is-graded {
  border-left-color: #3b82f6;
}

.assignment-card.is-overdue {
  border-left-color: var(--danger);
}

.assignment-card__head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-start;
}

.assignment-card__title-row {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
}

.assignment-card__title {
  font-size: 16px;
  font-weight: 600;
}

.assignment-card__due {
  font-size: 13px;
  color: var(--muted);
  white-space: nowrap;
}

.assignment-card__meta {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.assignment-card__comment {
  margin: 0;
  padding: 10px 12px;
  border-radius: 10px;
  background: #f0fdf4;
  color: #166534;
  font-size: 13px;
  line-height: 1.6;
}

.assignment-card__foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.dialog-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  margin-bottom: 12px;
}

.dialog-head__meta {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  align-items: center;
}

.dialog-score {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.dialog-score__value {
  font-size: 30px;
  font-weight: 700;
  color: var(--brand);
}

.dialog-score__label {
  font-size: 13px;
  color: var(--muted);
}

.dialog-comment {
  margin-bottom: 12px;
}

.question-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-height: 56vh;
  overflow-y: auto;
  padding-right: 4px;
}

.question {
  padding: 16px 18px;
  border-radius: 14px;
  background: #f8fafc;
  border: 1px solid var(--line);
}

.question__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  font-size: 13px;
  color: var(--muted);
}

.question__index {
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: var(--brand);
  color: #fff;
  font-weight: 600;
}

.question__title {
  color: var(--text);
  font-weight: 500;
}

.question__stem {
  margin: 0 0 12px;
  font-size: 14px;
  line-height: 1.7;
}

.question__options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.question__option {
  width: 100%;
  margin: 0;
  height: auto;
  padding: 6px 0;
  align-items: flex-start;
}

.question__option-key {
  display: inline-block;
  min-width: 20px;
  font-weight: 600;
  color: var(--brand);
}

.question__input {
  max-width: 420px;
}

.dialog-result {
  margin-right: auto;
  font-size: 13px;
  color: var(--muted);
}

@media (max-width: 720px) {
  .assignment-list {
    grid-template-columns: 1fr;
  }

  .summary-strip {
    gap: 18px;
  }
}
</style>
