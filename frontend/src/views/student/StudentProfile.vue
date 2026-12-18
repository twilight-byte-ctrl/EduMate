<template>
  <div class="page profile">
    <PageHeader
      title="学习画像"
      subtitle="以知识点为粒度，持续追踪你的掌握度变化与薄弱环节"
    >
      <template #tag>
        <el-tag v-if="student?.className" effect="plain" round>{{ student.className }}</el-tag>
        <el-tag v-if="courseName" effect="plain" type="success" round>{{ courseName }}</el-tag>
      </template>
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
      <el-button type="primary" @click="$router.push('/student/practice')">去练习</el-button>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="平均掌握度" :value="percentNumber(summary.avgMastery)" suffix="%" icon="TrendCharts" tone="brand" :sub="`已评估 ${summary.evaluatedKp || 0} / ${summary.totalKp || 0}`" />
      <StatCard label="答题正确率" :value="percentNumber(summary.correctRate)" suffix="%" icon="Aim" tone="success" :sub="`累计作答 ${summary.totalAnswers || 0} 次`" />
      <StatCard label="累计作答时长" :value="formatMinutes(summary.studyMinutes)" suffix="" icon="Timer" tone="purple" :sub="`学习 ${summary.studyDays || 0} 天`" />
      <StatCard label="薄弱知识点" :value="summary.weakCount ?? groups.filter((g) => g.status === 'WEAK').length" suffix="个" icon="Warning" tone="danger" :sub="`班级排名 ${summary.rank || '—'} / ${summary.classSize || '—'}`" />
    </div>

    <div class="grid grid-2-1">
      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">学习指标解读</h3>
            <p class="card__sub">查看数据来源、计算方法与学习建议</p>
          </div>
        </div>
        <ul v-if="insights.length" class="metric-list">
          <li v-for="item in insights" :key="item.key" class="metric">
            <div class="metric__head">
              <span class="metric__label">{{ item.label }}</span>
              <strong class="metric__value">{{ metricText(item) }}</strong>
              <el-button v-if="item.actionPath" text type="primary" size="small" @click="$router.push(item.actionPath)">
                {{ item.action || '查看' }}
              </el-button>
            </div>
            <p class="metric__source"><b>来源</b>{{ item.source }}</p>
            <p class="metric__method"><b>算法</b>{{ item.method }}</p>
            <p class="metric__advice">{{ item.advice }}</p>
          </li>
        </ul>
        <EmptyState v-else compact title="暂无指标说明" description="完成练习后系统会给出每个指标的来源与建议。" />
      </section>

      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">今日提升计划</h3>
            <p class="card__sub">依据薄弱知识点与高频错因自动生成</p>
          </div>
        </div>
        <ol v-if="plan.length" class="plan-list">
          <li v-for="(step, index) in plan" :key="index" class="plan">
            <span class="plan__step">{{ index + 1 }}</span>
            <div class="plan__body">
              <p class="plan__title">{{ step.title }}</p>
              <p class="plan__detail">{{ step.detail }}</p>
              <el-button v-if="step.path" text type="primary" size="small" @click="$router.push(step.path)">
                去完成
                <el-icon class="el-icon--right"><ArrowRight /></el-icon>
              </el-button>
            </div>
          </li>
        </ol>
        <EmptyState v-else compact title="暂无计划" description="先完成一次练习，系统会安排今日提升步骤。" />
      </section>
    </div>

    <div class="grid grid-2-1">
      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">近 14 天掌握度与正确率趋势</h3>
            <p class="card__sub">{{ trendBasis }}</p>
          </div>
          <div class="legend">
            <span class="legend__item"><i style="background: #e26925"></i>掌握度</span>
            <span class="legend__item"><i style="background: #268c72"></i>正确率</span>
            <span class="legend__item"><i style="background: #efcba2"></i>作答量</span>
          </div>
        </div>
        <div v-if="trendDelta" class="trend-delta" :class="trendDelta.delta >= 0 ? 'is-up' : 'is-down'">
          较期初 {{ trendDelta.delta >= 0 ? '+' : '' }}{{ trendDelta.delta }}pt
          <em>{{ trendDelta.from }} → {{ trendDelta.to }}</em>
        </div>
        <BaseChart v-if="trend.length" :option="trendOption" :height="288" />
        <EmptyState v-else compact title="暂无趋势数据" description="完成几次练习后即可生成趋势曲线。" />
      </section>

      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">高频错因</h3>
            <p class="card__sub">来自最近答错题目的自动归类</p>
          </div>
        </div>
        <div v-if="errorTags.length" class="tag-cloud">
          <span
            v-for="tag in errorTags"
            :key="tag.tag"
            class="tag-cloud__item"
            :style="{ fontSize: `${12 + Math.min(tag.count, 6)}px` }"
          >
            {{ tag.tag }}
            <b>{{ tag.count }}</b>
          </span>
        </div>
        <EmptyState v-else compact title="暂无错因数据" description="答错题目后系统会自动打上错因标签。" />
        <div class="profile-note">
          <el-icon><InfoFilled /></el-icon>
          掌握度综合正确率、题目难度与遗忘曲线计算，≥85% 视为已掌握。
        </div>
      </section>
    </div>

    <section class="card card--pad knowledge" v-loading="loading">
      <div class="card__head">
        <div>
          <h3 class="card__title">知识点掌握明细</h3>
          <p class="card__sub">按状态分组，薄弱项优先补强</p>
        </div>
        <div class="filters">
          <el-input v-model="keyword" placeholder="搜索知识点" clearable style="width: 180px">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select v-model="statusFilter" style="width: 132px">
            <el-option label="全部状态" value="ALL" />
            <el-option label="薄弱" value="WEAK" />
            <el-option label="学习中" value="BASIC" />
            <el-option label="已掌握" value="MASTERED" />
            <el-option label="未评估" value="UNASSESSED" />
          </el-select>
        </div>
      </div>

      <EmptyState
        v-if="!loading && !filteredGroups.length"
        title="没有匹配的知识点"
        description="尝试调整筛选条件或搜索关键词。"
      />

      <div v-for="section in sections" :key="section.key" class="k-section">
        <div class="k-section__head">
          <span class="k-section__dot" :style="{ background: section.meta.color }"></span>
          <span class="k-section__title">{{ section.meta.label }}</span>
          <span class="k-section__count">{{ section.items.length }} 个知识点</span>
        </div>
        <div class="k-list">
          <div v-for="kp in section.items" :key="kp.kpId" class="k-row">
            <div class="k-row__main">
              <div class="k-row__title">
                <span v-if="kp.code" class="k-row__code">{{ kp.code }}</span>
                <span class="k-row__name">{{ kp.name }}</span>
                <el-tag size="small" :type="section.meta.type" effect="light" round>{{ section.meta.label }}</el-tag>
              </div>
              <p v-if="kp.prerequisiteName" class="k-row__prereq">
                <el-icon><Connection /></el-icon>
                前驱知识点：{{ kp.prerequisiteName }}
                <span v-if="kp.prerequisiteScore !== undefined && kp.prerequisiteScore !== null" class="muted">
                  当前掌握 {{ percentNumber(kp.prerequisiteScore) }}%
                </span>
              </p>
              <div class="k-row__tags" v-if="kp.errorTags?.length">
                <span v-for="tag in kp.errorTags" :key="tag.tag || tag" class="chip chip--danger">
                  {{ tag.tag || tag }}{{ tag.count ? ` ×${tag.count}` : '' }}
                </span>
              </div>
            </div>
            <div class="k-row__mastery">
              <MasteryBar :score="kp.score" />
              <span class="k-row__score" :style="{ color: masteryColor(kp.score) }">{{ percentNumber(kp.score) }}%</span>
            </div>
            <div class="k-row__stats">
              <span>作答 {{ kp.attempts || 0 }}</span>
              <span>正确率 {{ percentNumber(kp.accuracy) }}%</span>
              <span>{{ kp.lastAt || '暂无记录' }}</span>
            </div>
            <el-button size="small" text type="primary" @click="practice(kp)">练习</el-button>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { currentStudentId } from '@/store'
import { useCourse } from '@/composables/useCourse'
import { fetchProfile } from '@/api/student'
import {
  formatMinutes,
  kpStatusMeta,
  masteryColor,
  percentNumber,
  toList
} from '@/utils/format'
import BaseChart from '@/components/BaseChart.vue'
import EmptyState from '@/components/EmptyState.vue'
import MasteryBar from '@/components/MasteryBar.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'

const router = useRouter()
const { courseId, course } = useCourse()
const loading = ref(true)
const profile = ref(null)
const keyword = ref('')
const statusFilter = ref('ALL')

const student = computed(() => profile.value?.student || {})
const courseName = computed(() => course.value?.courseName || profile.value?.course?.courseName || '')
const summary = computed(() => profile.value?.summary || {})
const insights = computed(() => toList(profile.value?.insights))
const plan = computed(() => toList(profile.value?.plan))
const groups = computed(() =>
  toList(profile.value?.groups).map((g) => ({
    ...g,
    name: g.name || g.kpName || '未命名知识点',
    errorTags: g.errorTags || []
  }))
)
const trend = computed(() => toList(profile.value?.trend))
const trendPoints = computed(() =>
  trend.value.filter((t) => typeof t.mastery === 'number' && !Number.isNaN(t.mastery))
)

// 掌握度日间波动通常只有 1~2 个百分点，y 轴写死 0~100 会把曲线压成一条直线，故按数据区间缩放（与教师端看板口径一致）。
const trendAxis = computed(() => {
  const values = trendPoints.value.map((t) => t.mastery * 100)
  if (!values.length) return { min: 0, max: 100 }
  const min = Math.min(...values)
  const max = Math.max(...values)
  const pad = Math.max(3, (max - min) * 0.35)
  return {
    min: Math.max(0, Math.floor(min - pad)),
    max: Math.min(100, Math.ceil(max + pad))
  }
})

const trendDelta = computed(() => {
  const points = trendPoints.value
  if (points.length < 2) return null
  const first = points[0]
  const last = points[points.length - 1]
  const delta = Math.round((last.mastery - first.mastery) * 1000) / 10
  return {
    delta,
    days: points.length,
    from: String(first.date || '').slice(5),
    to: String(last.date || '').slice(5)
  }
})

const errorTags = computed(() => toList(profile.value?.errorTags).slice(0, 12))
const trendBasis = computed(() => {
  const estimated = trend.value.some((t) => t.estimated)
  return estimated
    ? '当前库还没有每日快照，曲线为「累计正确率贝叶斯平滑」估算值（后续作答会逐日落库为真实快照）'
    : '掌握度取 mastery_daily 每日快照：与画像同源，口径一致'
})

function metricText(item) {
  const unit = item.unit || ''
  const value = item.value
  if (value === null || value === undefined) return '—'
  if (unit === '%') return `${percentNumber(value)}%`
  if (typeof value === 'number' && value > 0 && value < 1 && ['mastery', 'rate', 'ratio'].includes(item.key)) {
    return `${percentNumber(value)}%`
  }
  return `${value}${unit}`
}

const filteredGroups = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return groups.value.filter((g) => {
    const matchStatus = statusFilter.value === 'ALL' || g.status === statusFilter.value
    const matchKw = !kw || g.name.toLowerCase().includes(kw) || (g.code || '').toLowerCase().includes(kw)
    return matchStatus && matchKw
  })
})

const ORDER = ['WEAK', 'BASIC', 'MASTERED', 'PROFICIENT', 'UNASSESSED']
const sections = computed(() => {
  const buckets = new Map()
  filteredGroups.value.forEach((g) => {
    const key = g.status || 'UNASSESSED'
    if (!buckets.has(key)) buckets.set(key, [])
    buckets.get(key).push(g)
  })
  return ORDER.filter((key) => buckets.has(key)).map((key) => ({
    key,
    meta: kpStatusMeta(key),
    items: buckets.get(key)
  }))
})

const trendOption = computed(() => {
  const dates = trend.value.map((t) => String(t.date || '').slice(5))
  const mastery = trend.value.map((t) => t.mastery == null ? null : Math.round(Number(t.mastery) * 1000) / 10)
  const answers = trend.value.map((t) => Number(t.answers || 0))
  const accuracyAvailable = trend.value.some((t) => t.accuracy !== undefined && t.accuracy !== null)
  const series = [
    {
      name: '掌握度',
      type: 'line',
      smooth: true,
      connectNulls: true,
      symbol: 'circle',
      symbolSize: 5,
      data: mastery,
      lineStyle: { width: 2.5, color: '#e26925' },
      itemStyle: { color: '#e26925' },
      areaStyle: {
        color: {
          type: 'linear',
          x: 0,
          y: 0,
          x2: 0,
          y2: 1,
          colorStops: [
            { offset: 0, color: 'rgba(225, 94, 23,0.18)' },
            { offset: 1, color: 'rgba(225, 94, 23,0.01)' }
          ]
        }
      }
    },
    {
      name: '作答量',
      type: 'bar',
      yAxisIndex: 2,
      barWidth: 9,
      data: answers,
      itemStyle: { color: '#efcba2', borderRadius: [3, 3, 0, 0] }
    }
  ]
  if (accuracyAvailable) {
    series.splice(1, 0, {
      name: '正确率',
      type: 'line',
      yAxisIndex: 1,
      smooth: true,
      connectNulls: true,
      symbol: 'none',
      data: trend.value.map((t) => Math.round(Number(t.accuracy || 0) * 1000) / 10),
      lineStyle: { width: 1.8, color: '#268c72', type: 'dashed' },
      itemStyle: { color: '#268c72' }
    })
  }
  return {
    grid: { left: 44, right: 44, top: 18, bottom: 26 },
    tooltip: {
      trigger: 'axis',
      formatter: (items) => {
        if (!items?.length) return ''
        const rows = items.map((item) => {
          const unit = item.seriesName === '作答量' ? ' 题' : '%'
          const value = item.value == null ? '—' : item.value
          return `${item.marker}${item.seriesName}：${value}${value === '—' ? '' : unit}`
        })
        return `${items[0].axisValue}<br/>${rows.join('<br/>')}`
      }
    },
    xAxis: {
      type: 'category',
      data: dates,
      boundaryGap: true,
      axisLine: { lineStyle: { color: '#ece4d8' } },
      axisLabel: { color: '#706357', fontSize: 13 }
    },
    yAxis: [
      {
        type: 'value',
        name: '掌握度',
        nameTextStyle: { color: '#9a8b7a', fontSize: 11.5, padding: [0, 0, 0, 6] },
        min: trendAxis.value.min,
        max: trendAxis.value.max,
        axisLabel: { formatter: '{value}%', color: '#706357', fontSize: 13 },
        splitLine: { lineStyle: { color: '#f3ede4' } }
      },
      {
        type: 'value',
        min: 0,
        max: 100,
        show: false
      },
      {
        type: 'value',
        minInterval: 1,
        axisLabel: { color: '#706357', fontSize: 13 },
        splitLine: { show: false }
      }
    ],
    series
  }
})

async function load() {
  loading.value = true
  try {
    profile.value = await fetchProfile(currentStudentId(), courseId.value)
  } catch {
    profile.value = profile.value || null
  } finally {
    loading.value = false
  }
}

function practice(kp) {
  router.push({ name: 'student-practice', query: { kpId: kp.kpId } })
}

onMounted(load)
watch(courseId, load)
</script>

<style scoped>
.legend {
  display: flex;
  gap: 12px;
  font-size: 13px;
  color: var(--muted);
}
.legend__item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.legend__item i {
  width: 8px;
  height: 8px;
  border-radius: 2px;
}
.trend-delta {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 4px;
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12.5px;
  font-weight: 600;
}
.trend-delta em {
  font-style: normal;
  font-weight: 400;
  opacity: 0.75;
}
.trend-delta.is-up {
  color: #177a5c;
  background: rgba(38, 140, 114, 0.12);
}
.trend-delta.is-down {
  color: #b4453a;
  background: rgba(239, 77, 77, 0.12);
}
.tag-cloud {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 4px 0 16px;
}
.tag-cloud__item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 8px;
  color: #b42318;
  background: #fef3f2;
  border: 1px solid #fee4e2;
  line-height: 1.3;
}
.tag-cloud__item b {
  font-size: 13px;
  color: #d92d20;
}
.profile-note {
  display: flex;
  gap: 6px;
  margin-top: 10px;
  padding-top: 12px;
  border-top: 1px dashed var(--line);
  font-size: 13px;
  line-height: 1.65;
  color: var(--muted-2);
}
.profile-note .el-icon {
  flex: none;
  margin-top: 2px;
}

.k-section + .k-section {
  margin-top: 18px;
}
.k-section__head {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 6px 2px 10px;
  border-bottom: 1px solid var(--line);
}
.k-section__dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}
.k-section__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.k-section__count {
  font-size: 13px;
  color: var(--muted-2);
}
.k-list {
  display: grid;
}
.k-row {
  display: grid;
  grid-template-columns: minmax(0, 2.4fr) minmax(140px, 1fr) minmax(150px, 1fr) 48px;
  align-items: center;
  gap: 16px;
  padding: 11px 2px;
  border-bottom: 1px solid var(--bg);
}
.k-row:last-child {
  border-bottom: none;
}
.k-row__title {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
}
.k-row__code {
  flex: none;
  padding: 1px 5px;
  border-radius: 4px;
  font-size: 10px;
  color: var(--brand-700);
  background: var(--brand-50);
  font-family: 'SFMono-Regular', Consolas, monospace;
}
.k-row__name {
  font-size: 13px;
  font-weight: 550;
  color: var(--ink-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.k-row__prereq {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 4px;
  font-size: 13px;
  color: var(--muted-2);
  flex-wrap: wrap;
}
.k-row__tags {
  display: flex;
  gap: 5px;
  margin-top: 5px;
  flex-wrap: wrap;
}
.k-row__mastery {
  display: flex;
  align-items: center;
  gap: 9px;
}
.k-row__score {
  flex: none;
  width: 40px;
  text-align: right;
  font-size: 13px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.k-row__stats {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 13px;
  color: var(--muted-2);
}
.k-row__stats span:last-child {
  color: var(--line-strong);
}

.metric-list {
  list-style: none;
  display: grid;
  gap: 10px;
}
.metric {
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
}
.metric__head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.metric__label {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
}
.metric__value {
  font-size: 15px;
  color: var(--brand-700);
  font-variant-numeric: tabular-nums;
}
.metric__head .el-button {
  margin-left: auto;
}
.metric__source,
.metric__method {
  margin-top: 4px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--muted-2);
}
.metric__source b,
.metric__method b {
  display: inline-block;
  margin-right: 5px;
  padding: 0 4px;
  border-radius: 3px;
  font-size: 10px;
  font-weight: 600;
  color: var(--brand-700);
  background: var(--brand-50);
}
.metric__advice {
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.65;
  color: var(--ink-2);
}
.plan-list {
  display: grid;
  gap: 10px;
  padding: 0;
  margin: 0;
  list-style: none;
}
.plan {
  display: flex;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
}
.plan__step {
  flex: none;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-size: 13px;
  font-weight: 700;
  color: #fff;
  background: var(--brand);
}
.plan__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
}
.plan__detail {
  margin-top: 3px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--muted-2);
}
.plan__body .el-button {
  margin-top: 4px;
  padding-left: 0;
}

@media (max-width: 1024px) {
  .k-row {
    grid-template-columns: minmax(0, 1fr) minmax(150px, 0.9fr) 44px;
  }
  .k-row__stats {
    display: none;
  }
}
@media (max-width: 640px) {
  .k-row {
    grid-template-columns: minmax(0, 1fr) 44px;
    gap: 10px;
  }
  .k-row__mastery {
    grid-column: 1 / -1;
    order: 3;
  }
  .knowledge .filters {
    width: 100%;
  }
  .knowledge .filters :deep(.el-input),
  .knowledge .filters :deep(.el-select) {
    flex: 1;
    width: auto !important;
  }
}
</style>
