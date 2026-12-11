<template>
  <div class="page path-page">
    <PageHeader title="学习路径" subtitle="系统依据知识点依赖与掌握度，为你编排今日的三条学习路径">
      <template #tag>
        <el-tag v-if="generatedAt" effect="plain" round>更新于 {{ generatedAt }}</el-tag>
      </template>
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        重新评估
      </el-button>
      <el-button type="primary" @click="$router.push('/student/practice')">自由练习</el-button>
    </PageHeader>

    <div class="stat-grid" v-loading="loading">
      <StatCard label="今日任务" :value="tasks.length" suffix="个" icon="List" tone="brand" sub="按依赖顺序完成效果最佳" />
      <StatCard label="已完成" :value="doneCount" suffix="个" icon="CircleCheck" tone="success" :sub="`完成率 ${doneRate}%`" />
      <StatCard label="预计用时" :value="estimatedMinutes" suffix="分钟" icon="Timer" tone="purple" sub="完成全部推荐任务" />
      <StatCard label="薄弱优先" :value="weakTaskCount" suffix="个" icon="Warning" tone="warning" sub="掌握度低于 60% 的知识点" />
    </div>

    <div v-if="!loading && !tasks.length" class="card card--pad">
      <EmptyState
        title="今天还没有学习任务"
        description="完成一次练习，系统会基于最新掌握度生成个性化路径。"
      >
        <el-button type="primary" @click="$router.push('/student/practice')">先去练习</el-button>
      </EmptyState>
    </div>

    <div v-else class="path-grid" v-loading="loading">
      <section v-for="mode in modes" :key="mode.key" class="card path-card" :class="`path-card--${mode.tone}`">
        <header class="path-card__head">
          <span class="path-card__icon">
            <el-icon :size="18"><component :is="mode.icon" /></el-icon>
          </span>
          <div class="path-card__heading">
            <h3>{{ mode.title }}</h3>
            <p>{{ mode.desc }}</p>
          </div>
          <span class="path-card__count">{{ mode.tasks.length }} 个任务</span>
        </header>

        <div v-if="!mode.tasks.length" class="path-card__empty">
          <el-icon><Select /></el-icon>
          当前无推荐任务
        </div>

        <div v-else class="path-card__tasks">
          <article
            v-for="task in mode.tasks"
            :key="task.kpId"
            class="path-task"
            :class="{ 'path-task--done': task.status === 'DONE', 'path-task--skipped': task.status === 'SKIPPED' }"
          >
            <div class="path-task__top">
              <span class="path-task__kp">{{ task.kpName }}</span>
              <el-tag size="small" :type="pathStatusMeta(task.status).type" effect="light" round>
                {{ pathStatusMeta(task.status).label }}
              </el-tag>
            </div>
            <p class="path-task__reason">{{ task.reason || '巩固该知识点的核心概念与典型题型' }}</p>
            <div class="path-task__meta">
              <span><el-icon><List /></el-icon>{{ task.exerciseCount || 5 }} 题</span>
              <span><el-icon><Timer /></el-icon>{{ task.estimatedMinutes || 15 }} 分钟</span>
              <span><el-icon><TrendCharts /></el-icon>{{ percentNumber(task.score) }}%</span>
            </div>
            <div v-if="task.degraded" class="path-task__degraded">
              <el-icon><InfoFilled /></el-icon>
              掌握度数据不足，已降级为基础推荐
            </div>
            <footer class="path-task__actions">
              <el-button type="primary" size="small" :plain="task.status === 'DONE'" @click="startTask(task, mode)">
                {{ task.status === 'DONE' ? '再练一次' : '开始练习' }}
              </el-button>
              <el-button
                v-if="task.status === 'TODO'"
                size="small"
                text
                type="info"
                @click="skip(task)"
              >
                跳过
              </el-button>
            </footer>
          </article>
        </div>
      </section>
    </div>

    <section class="card card--pad history" v-loading="loading">
      <div class="card__head">
        <div>
          <h3 class="card__title">近 7 天路径完成记录</h3>
          <p class="card__sub">用于回顾学习节奏，跳过的任务会在下次评估时重新安排</p>
        </div>
      </div>
      <div v-if="!history.length" class="history-empty">
        <EmptyState compact title="暂无历史记录" description="完成今日任务后，这里会出现记录。" />
      </div>
      <div v-else class="history-list">
        <div v-for="day in history" :key="day.date" class="history-row">
          <div class="history-row__date">
            <strong>{{ String(day.date || '').slice(5) }}</strong>
            <span>{{ day.date ? weekday(day.date) : '' }}</span>
          </div>
          <div class="history-row__body">
            <div class="history-row__tasks">
              <span
                v-for="t in day.tasks"
                :key="t.kpId"
                class="history-chip"
                :class="`history-chip--${(t.status || 'todo').toLowerCase()}`"
              >
                {{ t.kpName }}
              </span>
              <span v-if="!day.tasks?.length" class="muted">未生成任务</span>
            </div>
            <span class="history-row__summary">
              完成 {{ day.doneCount ?? (day.tasks || []).filter((t) => t.status === 'DONE').length }} /
              {{ day.tasks?.length || 0 }}
            </span>
          </div>
        </div>
      </div>
    </section>

    <PlanPracticeDialog v-model="planVisible" :task="planTask" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchPathHistory, fetchTodayPath, skipPathTask } from '@/api/student'
import { pathStatusMeta, percentNumber, toList } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import PlanPracticeDialog from '@/components/PlanPracticeDialog.vue'
import StatCard from '@/components/StatCard.vue'

const loading = ref(true)
const pathData = ref(null)
const history = ref([])
const planVisible = ref(false)
const planTask = ref(null)

const MODES = [
  {
    key: 'BASE',
    title: '夯实基础',
    desc: '从最薄弱的前驱知识点入手，补齐概念与基本题型',
    icon: 'School',
    tone: 'brand'
  },
  {
    key: 'FOCUS',
    title: '专项突破',
    desc: '聚焦高频错因与中等难度题，短周期内快速提分',
    icon: 'Aim',
    tone: 'warning'
  },
  {
    key: 'ADVANCE',
    title: '能力提升',
    desc: '挑战综合应用题，建立知识点之间的联系',
    icon: 'TrophyBase',
    tone: 'success'
  }
]

const tasks = computed(() => toList(pathData.value?.tasks))
const generatedAt = computed(() => pathData.value?.generatedAt || '')

const doneCount = computed(() => tasks.value.filter((t) => t.status === 'DONE').length)
const doneRate = computed(() => (tasks.value.length ? Math.round((doneCount.value / tasks.value.length) * 100) : 0))
const estimatedMinutes = computed(() => tasks.value.reduce((sum, t) => sum + (Number(t.estimatedMinutes) || 15), 0))
const weakTaskCount = computed(() => tasks.value.filter((t) => Number(t.score) < 0.6).length)

const modes = computed(() =>
  MODES.map((mode, index) => {
    const explicit = tasks.value.filter((t) => t.mode === mode.key)
    const assigned = explicit.length
      ? explicit
      : tasks.value.filter((t, i) => {
          if (tasks.value.some((x) => x.mode)) return false
          if (index === MODES.length - 1) return i >= index
          return i === index
        })
    return { ...mode, tasks: assigned }
  })
)

function weekday(dateStr) {
  const date = new Date(String(dateStr).replace(/-/g, '/'))
  if (Number.isNaN(date.getTime())) return ''
  return `周${'日一二三四五六'[date.getDay()]}`
}

function startTask(task, mode) {
  planTask.value = {
    kpId: task.kpId,
    kpName: task.kpName,
    exerciseCount: task.exerciseCount,
    estimatedMinutes: task.estimatedMinutes,
    reason: task.reason || mode.desc
  }
  planVisible.value = true
}

async function skip(task) {
  try {
    await ElMessageBox.confirm(
      `跳过后，系统会在下一次生成路径时重新评估「${task.kpName}」。`,
      '跳过该任务？',
      { type: 'warning', confirmButtonText: '跳过', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  try {
    await skipPathTask(task.kpId)
    ElMessage.success('已跳过，本次记录已保存')
    await load()
  } catch {
    /* 错误提示由拦截器处理 */
  }
}

async function load() {
  loading.value = true
  const [pathRes, historyRes] = await Promise.allSettled([fetchTodayPath(), fetchPathHistory(7)])
  if (pathRes.status === 'fulfilled') pathData.value = pathRes.value
  if (historyRes.status === 'fulfilled') {
    const data = historyRes.value
    const list = Array.isArray(data) ? data : data?.days || data?.items || []
    history.value = list.map((day) => ({
      ...day,
      tasks: toList(day.tasks || day.records)
    }))
  }
  loading.value = false
}

onMounted(load)
</script>

<style scoped>
.path-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 16px;
}
.path-card {
  border-top: 3px solid transparent;
  overflow: hidden;
}
.path-card--brand {
  border-top-color: var(--brand);
}
.path-card--warning {
  border-top-color: #f79009;
}
.path-card--success {
  border-top-color: #12b76a;
}
.path-card__head {
  display: flex;
  align-items: flex-start;
  gap: 11px;
  padding: 16px 18px 13px;
}
.path-card__icon {
  flex: none;
  width: 36px;
  height: 36px;
  display: grid;
  place-items: center;
  border-radius: 10px;
}
.path-card--brand .path-card__icon {
  color: var(--brand);
  background: var(--brand-50);
}
.path-card--warning .path-card__icon {
  color: #b54708;
  background: #fff6e8;
}
.path-card--success .path-card__icon {
  color: #0b8a64;
  background: #eafaf3;
}
.path-card__heading {
  flex: 1;
  min-width: 0;
}
.path-card__heading h3 {
  font-size: 14.5px;
  font-weight: 650;
  color: var(--ink);
}
.path-card__heading p {
  margin-top: 3px;
  font-size: 11.5px;
  line-height: 1.55;
  color: var(--muted);
}
.path-card__count {
  flex: none;
  font-size: 11px;
  color: var(--muted-2);
  padding-top: 3px;
}
.path-card__tasks {
  display: grid;
  gap: 10px;
  padding: 0 14px 14px;
}
.path-card__empty {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 30px 0 36px;
  font-size: 12px;
  color: var(--muted-2);
}

.path-task {
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 12px;
  background: #fbfcff;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}
.path-task:hover {
  border-color: #cddcf8;
  box-shadow: 0 8px 20px -18px rgba(27, 49, 89, 0.5);
}
.path-task--done {
  background: #f7fbf9;
}
.path-task--skipped {
  background: #fafbfc;
  opacity: 0.82;
}
.path-task__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.path-task__kp {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.path-task__reason {
  margin-top: 5px;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--muted);
  min-height: 36px;
}
.path-task__meta {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 6px;
  font-size: 11px;
  color: var(--muted-2);
  flex-wrap: wrap;
}
.path-task__meta span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}
.path-task__degraded {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 7px;
  padding: 4px 7px;
  border-radius: 5px;
  font-size: 10.5px;
  color: #b54708;
  background: #fffaeb;
}
.path-task__actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
}
.path-task__actions .el-button:first-child {
  flex: 1;
}

.history {
  margin-top: 16px;
}
.history-list {
  display: grid;
  gap: 2px;
}
.history-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 11px 4px;
  border-bottom: 1px solid #f2f5fa;
}
.history-row:last-child {
  border-bottom: none;
}
.history-row__date {
  flex: none;
  width: 62px;
  display: grid;
  gap: 1px;
  text-align: center;
}
.history-row__date strong {
  font-size: 13px;
  font-weight: 650;
  color: var(--ink-2);
  font-variant-numeric: tabular-nums;
}
.history-row__date span {
  font-size: 10.5px;
  color: var(--muted-2);
}
.history-row__body {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.history-row__tasks {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.history-chip {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 20px;
  color: var(--ink-2);
  background: #f2f5fa;
}
.history-chip--done {
  color: #08795a;
  background: #eafaf3;
}
.history-chip--skipped {
  color: var(--muted);
  background: #f4f6fa;
  text-decoration: line-through;
}
.history-row__summary {
  flex: none;
  font-size: 11.5px;
  color: var(--muted);
}
.history-empty {
  padding: 8px 0 14px;
}

@media (max-width: 1180px) {
  .path-grid {
    grid-template-columns: repeat(3, minmax(200px, 1fr));
    overflow-x: auto;
  }
}
@media (max-width: 1024px) {
  .path-grid {
    grid-template-columns: minmax(0, 1fr);
    overflow: visible;
  }
}
</style>