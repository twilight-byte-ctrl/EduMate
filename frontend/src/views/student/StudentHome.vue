<template>
  <div class="page dashboard">
    <PageHeader :title="`${greetingText}，${displayName}`" :subtitle="subtitle">
      <template #tag>
        <el-tag v-if="className" effect="plain" round>{{ className }}</el-tag>
      </template>
      <el-button type="primary" @click="goPractice">
        <el-icon><EditPen /></el-icon>
        开始练习
      </el-button>
    </PageHeader>

    <div class="stat-grid" v-loading="loading">
      <StatCard
        label="本周学习时长"
        :value="formatMinutes(studyMinutes)"
        suffix=""
        icon="Timer"
        tone="brand"
        :sub="`累计答题 ${summary.totalAnswers || 0} 次`"
      />
      <StatCard
        label="平均掌握度"
        :value="percentNumber(summary.avgMastery)"
        suffix="%"
        icon="TrendCharts"
        tone="success"
        :sub="`已评估 ${summary.evaluatedKp || 0} / ${summary.totalKp || 0} 个知识点`"
      />
      <StatCard
        label="答题正确率"
        :value="percentNumber(summary.correctRate)"
        suffix="%"
        icon="Aim"
        tone="purple"
        :sub="`薄弱知识点 ${summary.weakCount || weakKps.length} 个`"
      />
      <StatCard
        label="学习天数"
        :value="summary.studyDays || 0"
        suffix="天"
        icon="Calendar"
        tone="warning"
        :sub="`班级排名 ${summary.rank || '—'} / ${summary.classSize || '—'}`"
      />
    </div>

    <div class="grid grid-2-1">
      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">今日学习路径</h3>
            <p class="card__sub">根据掌握度与知识点依赖动态生成，建议按顺序完成</p>
          </div>
          <el-button text type="primary" @click="$router.push('/student/path')">
            完整路径
            <el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>

        <div v-if="!loading && !pathTasks.length">
          <EmptyState
            compact
            title="今天还没有生成学习路径"
            description="完成一次练习后，系统会根据掌握度为你安排任务。"
          />
        </div>
        <div v-else class="task-list">
          <div
            v-for="(task, index) in pathTasks"
            :key="task.kpId || index"
            class="task"
            :class="{ 'task--done': task.status === 'DONE' }"
          >
            <div class="task__index">{{ String(index + 1).padStart(2, '0') }}</div>
            <div class="task__main">
              <div class="task__title">
                <span>{{ task.kpName }}</span>
                <el-tag v-if="task.status === 'DONE'" size="small" type="success" effect="light">已完成</el-tag>
                <el-tag v-else-if="task.status === 'SKIPPED'" size="small" type="info" effect="light">已跳过</el-tag>
                <span v-if="task.degraded" class="chip chip--warning">降级推荐</span>
              </div>
              <p class="task__reason">{{ task.reason || '巩固该知识点的核心概念与常见题型' }}</p>
              <div class="task__meta">
                <span>{{ task.exerciseCount || 5 }} 道题</span>
                <i></i>
                <span>预计 {{ task.estimatedMinutes || 15 }} 分钟</span>
                <i></i>
                <span>当前掌握度 {{ percentNumber(task.score) }}%</span>
              </div>
            </div>
            <el-button
              v-if="task.status !== 'DONE'"
              type="primary"
              size="small"
              plain
              @click="openPlan(task)"
            >
              开始
            </el-button>
            <el-tag v-else size="small" type="success" effect="plain" round>已掌握</el-tag>
          </div>
        </div>
      </section>

      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">消息通知</h3>
            <p class="card__sub">作业、预警与系统消息</p>
          </div>
          <el-button text type="primary" @click="$router.push('/student/notifications')">
            全部
            <el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>
        <div v-if="!loading && !notifications.length" class="notice-empty">
          <EmptyState compact title="暂无新消息" description="有新的学习提醒会显示在这里。" />
        </div>
        <ul v-else class="notice-list">
          <li
            v-for="item in notifications"
            :key="item.id"
            class="notice"
            :class="{ 'notice--unread': !item.read }"
            @click="openNotification(item)"
          >
            <span class="notice__dot"></span>
            <div class="notice__body">
              <p class="notice__title">{{ item.title }}</p>
              <p class="notice__content">{{ item.content }}</p>
              <span class="notice__time">{{ item.time }}</span>
            </div>
          </li>
        </ul>
      </section>
    </div>

    <div class="grid grid-2-1">
      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">掌握度概览</h3>
            <p class="card__sub">已掌握 / 学习中 / 薄弱 知识点占比</p>
          </div>
          <el-button text type="primary" @click="$router.push('/student/profile')">
            学习画像
            <el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>
        <div class="mastery-wrap">
          <BaseChart v-if="groups.length" :option="donutOption" :height="236" />
          <EmptyState v-else compact title="暂无掌握度数据" description="完成练习后即可看到知识点掌握情况。" />
          <div v-if="groups.length" class="mastery-legend">
            <div v-for="item in statusSummary" :key="item.label" class="mastery-legend__item">
              <span class="mastery-legend__dot" :style="{ background: item.color }"></span>
              <span class="mastery-legend__label">{{ item.label }}</span>
              <strong>{{ item.count }}</strong>
              <span class="mastery-legend__pct">{{ item.pct }}%</span>
            </div>
            <div class="mastery-delta" :class="{ 'is-down': masteryDelta < 0 }">
              <el-icon><TopRight v-if="masteryDelta >= 0" /><BottomRight v-else /></el-icon>
              较上周 {{ masteryDelta >= 0 ? '+' : '' }}{{ percentNumber(masteryDelta) }}%
            </div>
          </div>
        </div>
      </section>

      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">薄弱知识点 Top 5</h3>
            <p class="card__sub">优先补强，收益最高</p>
          </div>
        </div>
        <div v-if="!loading && !weakKps.length" class="weak-empty">
          <EmptyState compact title="暂无薄弱知识点" description="保持练习，系统会持续评估。" />
        </div>
        <ul v-else class="weak-list">
          <li v-for="(kp, index) in weakKps" :key="kp.kpId || index" class="weak">
            <div class="weak__head">
              <span class="weak__rank">{{ index + 1 }}</span>
              <span class="weak__name">{{ kp.name }}</span>
              <span class="weak__score" :style="{ color: masteryColor(kp.score) }">{{ percentNumber(kp.score) }}%</span>
            </div>
            <MasteryBar :score="kp.score" size="sm" />
            <div v-if="kp.tags?.length" class="weak__tags">
              <span v-for="tag in kp.tags.slice(0, 3)" :key="tag" class="chip chip--danger">{{ tag }}</span>
            </div>
          </li>
        </ul>
      </section>
    </div>

    <div class="grid grid-1-2">
      <section class="card card--pad">
        <div class="card__head">
          <div>
            <h3 class="card__title">快捷入口</h3>
            <p class="card__sub">常用功能一键直达</p>
          </div>
        </div>
        <div class="quick-grid">
          <button v-for="item in quickEntries" :key="item.label" type="button" class="quick" @click="$router.push(item.to)">
            <span class="quick__icon" :class="`quick__icon--${item.tone}`">
              <el-icon :size="18"><component :is="item.icon" /></el-icon>
            </span>
            <span class="quick__label">{{ item.label }}</span>
            <span class="quick__desc">{{ item.desc }}</span>
          </button>
        </div>
      </section>

      <section class="card" v-loading="loading">
        <div class="card__head card--pad-top">
          <div>
            <h3 class="card__title">最近错题</h3>
            <p class="card__sub">及时复盘，避免重复失分</p>
          </div>
          <el-button text type="primary" @click="$router.push('/student/mistakes')">
            错题本
            <el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>
        <el-table
          v-if="mistakes.length"
          :data="mistakes"
          size="small"
          class="mistake-table"
          @row-click="goMistakes"
        >
          <el-table-column prop="title" label="题目" min-width="180" show-overflow-tooltip />
          <el-table-column prop="kpName" label="知识点" width="130" show-overflow-tooltip />
          <el-table-column label="错误标签" width="130">
            <template #default="{ row }">
              <span class="chip chip--danger">{{ row.errorTag || '待归类' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="lastAt" label="最近错误" width="120" />
        </el-table>
        <div v-else class="mistake-empty">
          <EmptyState compact title="最近没有错题" description="继续保持，稳扎稳打。" />
        </div>
      </section>
    </div>

    <PlanPracticeDialog v-model="planVisible" :task="planTask" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { store, currentStudentId } from '@/store'
import {
  fetchMistakes,
  fetchNotifications,
  fetchProfile,
  fetchTodayPath,
  fetchWeeklyReport
} from '@/api/student'
import {
  formatMinutes,
  greeting,
  masteryColor,
  percentNumber,
  pick,
  toList
} from '@/utils/format'
import BaseChart from '@/components/BaseChart.vue'
import EmptyState from '@/components/EmptyState.vue'
import MasteryBar from '@/components/MasteryBar.vue'
import PageHeader from '@/components/PageHeader.vue'
import PlanPracticeDialog from '@/components/PlanPracticeDialog.vue'
import StatCard from '@/components/StatCard.vue'

const router = useRouter()
const loading = ref(true)
const profile = ref(null)
const pathData = ref(null)
const weekly = ref({})
const mistakes = ref([])
const notifications = ref([])

const planVisible = ref(false)
const planTask = ref(null)

const displayName = computed(() => store.user?.name || store.user?.username || '同学')
const className = computed(() => profile.value?.student?.className || store.user?.className || '')
const greetingText = computed(() => greeting())
const subtitle = computed(() => {
  const today = new Date().toLocaleDateString('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' })
  return `${className.value || '当前班级'} · ${today} · 保持节奏，今天也有小进步`
})

const summary = computed(() => profile.value?.summary || {})
const groups = computed(() => profile.value?.groups || [])
const studyMinutes = computed(() => pick(weekly.value, ['minutes', 'studyMinutes', 'totalMinutes'], summary.value.studyMinutes || 0))
const masteryDelta = computed(() => Number(pick(weekly.value, ['masteryDelta', 'delta'], 0)) || 0)

const pathTasks = computed(() => toList(pathData.value).slice(0, 3))

const statusSummary = computed(() => {
  const total = groups.value.length || 1
  const count = (statuses) => groups.value.filter((g) => statuses.includes(g.status)).length
  const mastered = count(['MASTERED'])
  const learning = count(['BASIC', 'PROFICIENT', 'UNASSESSED'])
  const weak = count(['WEAK'])
  return [
    { label: '已掌握', count: mastered, pct: Math.round((mastered / total) * 100), color: '#22b07d' },
    { label: '学习中', count: learning, pct: Math.round((learning / total) * 100), color: '#2f6feb' },
    { label: '薄弱', count: weak, pct: Math.round((weak / total) * 100), color: '#ef4444' }
  ]
})

const weakKps = computed(() => {
  const list = groups.value.filter((g) => g.status === 'WEAK' || g.status === 'BASIC')
  return [...list]
    .sort((a, b) => (a.score ?? 0) - (b.score ?? 0))
    .slice(0, 5)
    .map((g) => ({
      ...g,
      name: g.name || g.kpName,
      tags: (g.errorTags || []).map((t) => (typeof t === 'string' ? t : t.tag)).filter(Boolean)
    }))
})

const donutOption = computed(() => ({
  color: ['#22b07d', '#2f6feb', '#ef4444'],
  tooltip: { trigger: 'item', formatter: '{b}：{c} 个（{d}%）' },
  legend: { show: false },
  title: {
    text: `${percentNumber(summary.value.avgMastery)}%`,
    subtext: '平均掌握度',
    left: '30%',
    top: '38%',
    textAlign: 'center',
    textStyle: { fontSize: 26, fontWeight: 700, color: '#1c2739' },
    subtextStyle: { fontSize: 11, color: '#8a94a6' }
  },
  series: [
    {
      type: 'pie',
      radius: ['62%', '80%'],
      center: ['30%', '50%'],
      avoidLabelOverlap: false,
      itemStyle: { borderColor: '#fff', borderWidth: 3, borderRadius: 4 },
      label: { show: false },
      emphasis: { scale: true, scaleSize: 4 },
      data: statusSummary.value
        .filter((s) => s.count > 0)
        .map((s) => ({ name: s.label, value: s.count }))
    }
  ]
}))

const quickEntries = [
  { label: '开始练习', desc: '按知识点智能组卷', icon: 'EditPen', to: '/student/practice', tone: 'brand' },
  { label: '智能答疑', desc: 'AI 引导式讲解', icon: 'ChatDotRound', to: '/student/qa', tone: 'purple' },
  { label: '学习路径', desc: '三条路径因材施教', icon: 'Guide', to: '/student/path', tone: 'success' },
  { label: '错题本', desc: '复盘高频错因', icon: 'Notebook', to: '/student/mistakes', tone: 'warning' }
]

function normalizeNotification(item) {
  const read = item.read ?? item.isRead ?? item.status === 'READ'
  return {
    id: item.id ?? item.notificationId,
    title: item.title || '通知',
    content: item.content || item.summary || '',
    read: Boolean(read),
    time: item.time || item.createdAt || '',
    link: item.link || item.url || ''
  }
}

async function load() {
  loading.value = true
  const results = await Promise.allSettled([
    fetchProfile(currentStudentId()),
    fetchTodayPath(),
    fetchMistakes({ page: 1, size: 5 }),
    fetchWeeklyReport(),
    fetchNotifications({ page: 1, size: 5 })
  ])
  const [profileRes, pathRes, mistakesRes, weeklyRes, noticeRes] = results
  if (profileRes.status === 'fulfilled') profile.value = profileRes.value
  if (pathRes.status === 'fulfilled') pathData.value = pathRes.value
  if (mistakesRes.status === 'fulfilled') {
    mistakes.value = toList(mistakesRes.value).slice(0, 5).map((item) => ({
      ...item,
      title: item.title || item.exerciseTitle || item.stem || '练习题目',
      kpName: item.kpName || item.knowledgePoint || '',
      errorTag: item.errorTag || item.tag || '',
      lastAt: item.lastAt || item.wrongAt || item.time || ''
    }))
  }
  if (weeklyRes.status === 'fulfilled') weekly.value = weeklyRes.value || {}
  if (noticeRes.status === 'fulfilled') {
    notifications.value = toList(noticeRes.value).slice(0, 5).map(normalizeNotification)
  }
  loading.value = false
}

function openPlan(task) {
  planTask.value = {
    kpId: task.kpId,
    kpName: task.kpName,
    exerciseCount: task.exerciseCount,
    estimatedMinutes: task.estimatedMinutes,
    reason: task.reason
  }
  planVisible.value = true
}

function goPractice() {
  router.push('/student/practice')
}

function goMistakes() {
  router.push('/student/mistakes')
}

function openNotification(item) {
  if (item.link && item.link.startsWith('/')) router.push(item.link)
  else router.push('/student/notifications')
}

onMounted(load)
</script>

<style scoped>
.dashboard .stat-grid {
  margin-bottom: 16px;
}

.task-list {
  display: grid;
  gap: 10px;
}
.task {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 12px 14px;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: linear-gradient(180deg, #fbfcff, #fff);
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}
.task:hover {
  border-color: #cddcf8;
  box-shadow: 0 6px 18px -14px rgba(27, 49, 89, 0.4);
}
.task--done {
  background: #fafcfb;
}
.task__index {
  flex: none;
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  border-radius: 9px;
  font-size: 12px;
  font-weight: 700;
  color: var(--brand);
  background: var(--brand-50);
  font-variant-numeric: tabular-nums;
}
.task__main {
  flex: 1;
  min-width: 0;
}
.task__title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ink);
}
.task__reason {
  margin-top: 2px;
  font-size: 12px;
  color: var(--muted);
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.task__meta {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-top: 5px;
  font-size: 11.5px;
  color: var(--muted-2);
}
.task__meta i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: #c9d2e2;
}

.notice-list {
  list-style: none;
  display: grid;
  gap: 2px;
}
.notice {
  display: flex;
  gap: 10px;
  padding: 9px 8px;
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.15s ease;
}
.notice:hover {
  background: #f6f9ff;
}
.notice__dot {
  flex: none;
  width: 6px;
  height: 6px;
  margin-top: 6px;
  border-radius: 50%;
  background: #d3dae6;
}
.notice--unread .notice__dot {
  background: var(--brand);
  box-shadow: 0 0 0 3px rgba(47, 111, 235, 0.12);
}
.notice__body {
  min-width: 0;
}
.notice__title {
  font-size: 12.5px;
  font-weight: 550;
  color: var(--ink-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.notice__content {
  margin-top: 1px;
  font-size: 11.5px;
  color: var(--muted);
  line-height: 1.55;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.notice__time {
  display: block;
  margin-top: 3px;
  font-size: 10.5px;
  color: var(--muted-2);
}
.notice-empty {
  padding: 18px 0;
}

.mastery-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
}
.mastery-wrap > :deep(.base-chart) {
  flex: 1;
  min-width: 0;
}
.mastery-legend {
  flex: 1;
  min-width: 0;
  display: grid;
  gap: 10px;
  padding-right: 8px;
}
.mastery-legend__item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
  color: var(--ink-2);
}
.mastery-legend__dot {
  width: 8px;
  height: 8px;
  border-radius: 3px;
}
.mastery-legend__label {
  flex: 1;
}
.mastery-legend__item strong {
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}
.mastery-legend__pct {
  width: 38px;
  text-align: right;
  font-size: 11.5px;
  color: var(--muted-2);
  font-variant-numeric: tabular-nums;
}
.mastery-delta {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 4px;
  padding: 5px 9px;
  border-radius: 7px;
  width: fit-content;
  font-size: 11.5px;
  font-weight: 550;
  color: #08795a;
  background: var(--success-soft);
}
.mastery-delta.is-down {
  color: #b42318;
  background: var(--danger-soft);
}

.weak-list {
  list-style: none;
  display: grid;
  gap: 13px;
}
.weak__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.weak__rank {
  flex: none;
  width: 18px;
  height: 18px;
  border-radius: 5px;
  display: grid;
  place-items: center;
  font-size: 10.5px;
  font-weight: 700;
  color: #b54708;
  background: #fff4e5;
}
.weak__name {
  flex: 1;
  min-width: 0;
  font-size: 12.5px;
  font-weight: 550;
  color: var(--ink-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.weak__score {
  font-size: 12.5px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.weak__tags {
  display: flex;
  gap: 5px;
  margin-top: 6px;
  flex-wrap: wrap;
}
.weak-empty {
  padding: 20px 0;
}

.quick-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.quick {
  display: grid;
  gap: 3px;
  padding: 13px;
  text-align: left;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: #fff;
  cursor: pointer;
  transition: all 0.16s ease;
}
.quick:hover {
  border-color: #cddcf8;
  background: #f9fbff;
  transform: translateY(-2px);
  box-shadow: 0 10px 22px -18px rgba(27, 49, 89, 0.5);
}
.quick__icon {
  width: 32px;
  height: 32px;
  display: grid;
  place-items: center;
  border-radius: 9px;
  margin-bottom: 5px;
}
.quick__icon--brand {
  color: var(--brand);
  background: var(--brand-50);
}
.quick__icon--purple {
  color: #6d4aff;
  background: var(--purple-soft);
}
.quick__icon--success {
  color: #0b8a64;
  background: var(--success-soft);
}
.quick__icon--warning {
  color: #b54708;
  background: var(--warning-soft);
}
.quick__label {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
}
.quick__desc {
  font-size: 11px;
  color: var(--muted-2);
}

.card--pad-top {
  padding: 18px 20px 0;
}
.mistake-table {
  margin-top: 12px;
}
.mistake-table :deep(.el-table__row) {
  cursor: pointer;
}
.mistake-empty {
  padding: 10px 0 18px;
}

@media (max-width: 1100px) {
  .mastery-wrap {
    flex-direction: column;
    align-items: stretch;
  }
  .mastery-legend {
    padding-right: 0;
  }
}
@media (max-width: 640px) {
  .quick-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .task {
    align-items: flex-start;
  }
}
</style>