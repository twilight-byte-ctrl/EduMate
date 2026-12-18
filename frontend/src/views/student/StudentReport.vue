<template>
  <div class="page report">
    <PageHeader title="学习报告" subtitle="回顾阶段学习表现，找到下一阶段最值得投入的方向">
      <template #tag>
        <el-tag v-if="courseName" effect="plain" type="success" round>{{ courseName }}</el-tag>
        <el-radio-group v-model="period" size="small" @change="load">
          <el-radio-button value="week">近 7 天</el-radio-button>
          <el-radio-button value="month">近 30 天</el-radio-button>
        </el-radio-group>
      </template>
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
    </PageHeader>

    <div class="stat-grid">
      <StatCard
        label="平均掌握度"
        :value="percentNumber(kpis.mastery)"
        suffix="%"
        icon="TrendCharts"
        tone="brand"
        :sub="deltaText"
      />
      <StatCard
        label="答题正确率"
        :value="percentNumber(kpis.correctRate)"
        suffix="%"
        icon="Aim"
        tone="success"
        :sub="`共作答 ${kpis.answers} 次`"
      />
      <StatCard
        label="学习时长"
        :value="formatMinutes(kpis.minutes)"
        suffix=""
        icon="Timer"
        tone="purple"
        :sub="`学习 ${kpis.studyDays} 天`"
      />
      <StatCard
        label="薄弱知识点"
        :value="weakKps.length"
        suffix="个"
        icon="Warning"
        tone="warning"
        sub="建议优先补强"
      />
    </div>

    <div class="grid grid-2-1">
      <div class="trend-stack">
        <section class="card card--pad" v-loading="loading">
          <div class="card__head">
            <div>
              <h3 class="card__title">{{ period === 'week' ? '近 7 天掌握度变化' : '近 30 天掌握度变化' }}</h3>
              <p class="card__sub">掌握度折线 · 纵轴按数据区间自适应，日间波动更易看清</p>
            </div>
          </div>
          <BaseChart v-if="trend.length" :option="trendOption" :height="240" />
          <EmptyState v-else compact title="暂无趋势数据" description="完成练习后即可生成本阶段趋势。" />
        </section>

        <section class="card card--pad" v-loading="loading">
          <div class="card__head">
            <div>
              <h3 class="card__title">{{ period === 'week' ? '近 7 天每日作答量' : '近 30 天每日作答量' }}</h3>
              <p class="card__sub">柱高为当天提交题数，与掌握度折线分开看，避免两条不同量纲的线互相干扰</p>
            </div>
          </div>
          <BaseChart v-if="trend.length" :option="answersOption" :height="200" />
          <EmptyState v-else compact title="暂无作答数据" description="完成练习后即可生成每日作答量。" />
        </section>
      </div>

      <section class="card card--pad advice" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">
              <el-icon class="advice__icon"><MagicStick /></el-icon>
              AI 学习建议
            </h3>
            <p class="card__sub">基于掌握度、错因与学习节奏生成</p>
          </div>
        </div>
        <ul v-if="advice.length" class="advice__list">
          <li v-for="(item, index) in advice" :key="index">
            <span class="advice__index">{{ index + 1 }}</span>
            <p>{{ item }}</p>
          </li>
        </ul>
        <EmptyState v-else compact title="暂无建议" description="完成更多练习后，AI 会给出针对性的学习建议。" />
        <div class="advice__cta">
          <el-button type="primary" plain @click="$router.push('/student/path')">查看学习路径</el-button>
        </div>
      </section>
    </div>

    <div class="grid grid-2-1">
      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">本阶段提升计划</h3>
            <p class="card__sub">依据薄弱知识点与高频错因生成，按顺序执行即可</p>
          </div>
        </div>
        <ol v-if="planSteps.length" class="plan-list">
          <li v-for="item in planSteps" :key="item.step" class="plan">
            <span class="plan__step">{{ item.step }}</span>
            <div class="plan__body">
              <p class="plan__title">{{ item.title }}</p>
              <p class="plan__detail">{{ item.detail }}</p>
              <el-button v-if="item.path" text type="primary" size="small" @click="$router.push(item.path)">
                去完成
                <el-icon class="el-icon--right"><ArrowRight /></el-icon>
              </el-button>
            </div>
          </li>
        </ol>
        <EmptyState v-else compact title="暂无提升计划" description="完成本阶段练习后，系统会给出可执行的提升步骤。" />
      </section>

      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">口径与班级对标</h3>
            <p class="card__sub">每个数字都标注来源与算法，避免「数字对不上」</p>
          </div>
        </div>
        <div v-if="compare" class="compare">
          <div class="compare__verdict">{{ compare.verdict }}</div>
          <div class="compare__grid">
            <div class="compare__item">
              <span>我的掌握度</span>
              <strong>{{ percentNumber(compare.mastery) }}%</strong>
            </div>
            <div class="compare__item">
              <span>班级平均</span>
              <strong>{{ percentNumber(compare.classAvg) }}%</strong>
            </div>
            <div class="compare__item">
              <span>差值</span>
              <strong :class="Number(compare.gap) >= 0 ? 'is-up' : 'is-down'">
                {{ Number(compare.gap) >= 0 ? '+' : '' }}{{ percentNumber(compare.gap) }}%
              </strong>
            </div>
            <div class="compare__item">
              <span>班级排名</span>
              <strong>{{ compare.rank || '—' }} / {{ compare.classSize || '—' }}</strong>
            </div>
          </div>
        </div>
        <ul v-if="methodology.length" class="method-list">
          <li v-for="m in methodology" :key="m.key" class="method">
            <b>{{ m.label }}</b>
            <p>{{ m.formula }}</p>
            <em>{{ m.source }}</em>
          </li>
        </ul>
      </section>
    </div>

    <div class="grid grid-1-2">
      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">知识点掌握雷达</h3>
            <p class="card__sub">取掌握度最低的 6 个知识点</p>
          </div>
        </div>
        <BaseChart v-if="radarKps.length" :option="radarOption" :height="292" />
        <EmptyState v-else compact title="暂无评估数据" description="完成练习后即可生成雷达图。" />
      </section>

      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">本阶段薄弱点</h3>
            <p class="card__sub">按掌握度从低到高排序，点击直接练习</p>
          </div>
          <el-button text type="primary" @click="$router.push('/student/profile')">全部知识点</el-button>
        </div>
        <div v-if="!loading && !weakKps.length" class="weak-empty">
          <EmptyState compact title="本阶段没有明显薄弱点" description="保持当前节奏，尝试挑战更高难度。" />
        </div>
        <ul v-else class="report-weak">
          <li v-for="(kp, index) in weakKps" :key="kp.kpId || index" class="report-weak__item">
            <span class="report-weak__rank">{{ index + 1 }}</span>
            <div class="report-weak__body">
              <div class="report-weak__head">
                <span class="report-weak__name">{{ kp.name }}</span>
                <span class="report-weak__score" :style="{ color: masteryColor(kp.score) }">{{ percentNumber(kp.score) }}%</span>
              </div>
              <MasteryBar :score="kp.score" size="sm" />
            </div>
            <el-button size="small" plain type="primary" @click="practice(kp)">练习</el-button>
          </li>
        </ul>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { fetchMonthlyReport, fetchProfile, fetchStudentReport, fetchWeeklyReport } from '@/api/student'
import { useCourse } from '@/composables/useCourse'
import {
  formatMinutes,
  masteryColor,
  percentNumber,
  toList,
  toRatio
} from '@/utils/format'
import { currentStudentId } from '@/store'
import BaseChart from '@/components/BaseChart.vue'
import EmptyState from '@/components/EmptyState.vue'
import MasteryBar from '@/components/MasteryBar.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'

const router = useRouter()
const { courseId, course } = useCourse()
const loading = ref(true)
const period = ref('week')
const report = ref(null)
const weekly = ref(null)
const profile = ref(null)
const usedFallback = ref(false)

const summary = computed(() => report.value?.summary || {})
const courseName = computed(() => course.value?.courseName || report.value?.course?.courseName || '')
const methodology = computed(() => toList(report.value?.methodology))
const compare = computed(() => report.value?.compare || null)
const planSteps = computed(() => toList(report.value?.plan))

const kpis = computed(() => ({
  mastery: toRatio(
    summary.value.avgMastery ?? summary.value.mastery ?? profile.value?.summary?.avgMastery ?? 0
  ),
  correctRate: toRatio(
    summary.value.correctRate ?? profile.value?.summary?.correctRate ?? 0
  ),
  minutes:
    summary.value.studyMinutes ??
    summary.value.minutes ??
    (usedFallback.value ? weekly.value?.minutes : null) ??
    profile.value?.summary?.studyMinutes ??
    0,
  answers: summary.value.totalAnswers ?? summary.value.answers ?? profile.value?.summary?.totalAnswers ?? 0,
  studyDays: summary.value.activeDays ?? summary.value.studyDays ?? profile.value?.summary?.studyDays ?? 0
}))

const delta = computed(() => {
  const raw = Number(summary.value?.masteryChange ?? report.value?.masteryDelta ?? 0) || 0
  return toRatio(Math.abs(raw)) * Math.sign(raw)
})
const deltaText = computed(() => {
  if (summary.value?.masteryChange == null && report.value?.masteryDelta == null) return '暂无变化数据'
  return `较期初 ${delta.value >= 0 ? '+' : ''}${percentNumber(delta.value, 1)} 个百分点`
})

const trend = computed(() => {
  const daily = toList(report.value?.daily)
  if (daily.length) {
    return daily.map((d) => ({
      date: d.date || d.label,
      mastery: d.mastery,
      answers: d.answers || 0
    }))
  }
  const source = toList(report.value?.trend)
  if (source.length) return source
  return toList(profile.value?.trend).slice(period.value === 'week' ? -7 : -14)
})

// 掌握度日间波动通常只有 1~2 个百分点，y 轴写死 0~100 会把曲线压成一条直线，故按数据区间缩放（与教师端看板、学生画像页口径一致）。
const trendAxis = computed(() => {
  const values = trend.value
    .map((t) => (t.mastery == null ? null : toRatio(t.mastery) * 100))
    .filter((v) => typeof v === 'number' && !Number.isNaN(v))
  if (!values.length) return { min: 0, max: 100 }
  const min = Math.min(...values)
  const max = Math.max(...values)
  const pad = Math.max(3, (max - min) * 0.35)
  return {
    min: Math.max(0, Math.floor(min - pad)),
    max: Math.min(100, Math.ceil(max + pad))
  }
})

const weakKps = computed(() => {
  const fromReport = toList(report.value?.weakKps || report.value?.weakKnowledgePoints)
  if (fromReport.length) {
    return fromReport.slice(0, 6).map((kp) => ({
      ...kp,
      name: kp.name || kp.kpName,
      score: toRatio(kp.score ?? kp.mastery)
    }))
  }
  const groups = toList(profile.value?.groups)
  return [...groups]
    .filter((g) => g.status === 'WEAK' || g.status === 'BASIC')
    .sort((a, b) => (a.score ?? 0) - (b.score ?? 0))
    .slice(0, 6)
    .map((g) => ({ ...g, name: g.name || g.kpName, score: toRatio(g.score) }))
})

const advice = computed(() => {
  const list = report.value?.suggestions || report.value?.advice
  if (Array.isArray(list) && list.length) {
    return list.map((item) => (typeof item === 'string' ? item : item.content || item.title)).filter(Boolean)
  }
  if (typeof list === 'string' && list.trim()) return [list.trim()]

  const result = []
  const names = weakKps.value.slice(0, 2).map((kp) => `「${kp.name}」`)
  if (names.length) {
    result.push(`当前薄弱点集中在${names.join('、')}，建议先用「提示」模式做 1 组专项练习，再独立完成 5 道同类题。`)
  } else {
    result.push('本阶段掌握度较稳定，可以尝试提高练习难度，挑战综合应用题。')
  }
  const rate = percentNumber(kpis.value.correctRate)
  result.push(
    Number(kpis.value.correctRate) < 0.7
      ? `整体正确率为 ${rate}%，提交前建议先复述题干条件，并检查是否遗漏多选选项。`
      : `整体正确率为 ${rate}%，保持每天 20-30 分钟练习节奏，重点巩固错题。`
  )
  result.push('错题本中的题目建议间隔 2-3 天重练一次，配合「苏格拉底」模式追问自己为什么。')
  return result
})

const radarKps = computed(() =>
  [...toList(profile.value?.groups)]
    .filter((g) => g.score !== null && g.score !== undefined)
    .sort((a, b) => (a.score ?? 0) - (b.score ?? 0))
    .slice(0, 6)
    .map((g) => ({ ...g, score: toRatio(g.score) }))
)

const trendOption = computed(() => {
  const list = trend.value
  return {
    grid: { left: 52, right: 24, top: 18, bottom: 28 },
    tooltip: {
      trigger: 'axis',
      formatter: (items) => {
        if (!items?.length) return ''
        const item = items[0]
        const index = items[0].dataIndex
        const estimated = trend.value[index]?.masteryEstimated
        const value = item.value == null ? '暂无' : `${item.value}%`
        return `${item.axisValue}<br/>${item.marker}掌握度：${value}${estimated ? '<br/><span style="color:#9a8b7a">当日无快照，沿用最近一次快照</span>' : ''}`
      }
    },
    xAxis: {
      type: 'category',
      data: list.map((t) => String(t.date || '').replace(/^\d{4}-/, '')),
      axisLine: { lineStyle: { color: '#ece4d8' } },
      axisLabel: { color: '#706357', fontSize: 13 }
    },
    yAxis: {
      type: 'value',
      min: trendAxis.value.min,
      max: trendAxis.value.max,
      axisLabel: { formatter: '{value}%', color: '#706357', fontSize: 13 },
      splitLine: { lineStyle: { color: '#f3ede4' } }
    },
    series: [
      {
        name: '掌握度',
        type: 'line',
        smooth: true,
        connectNulls: true,
        symbol: 'circle',
        symbolSize: 5,
        data: list.map((t) => t.mastery == null ? null : Math.round(toRatio(t.mastery) * 1000) / 10),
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
              { offset: 0, color: 'rgba(225, 94, 23,0.16)' },
              { offset: 1, color: 'rgba(225, 94, 23,0.01)' }
            ]
          }
        }
      }
    ]
  }
})

const answersOption = computed(() => {
  const list = trend.value
  return {
    grid: { left: 44, right: 24, top: 18, bottom: 28 },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (items) => {
        if (!items?.length) return ''
        const item = items[0]
        const point = trend.value[item.dataIndex] || {}
        const right = point.correct != null ? `，答对 ${point.correct} 题` : ''
        return `${item.axisValue}<br/>${item.marker}作答量：${item.value ?? 0} 题${right}`
      }
    },
    xAxis: {
      type: 'category',
      data: list.map((t) => String(t.date || '').replace(/^\d{4}-/, '')),
      axisLine: { lineStyle: { color: '#ece4d8' } },
      axisLabel: { color: '#706357', fontSize: 13 }
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: '#706357', fontSize: 13 },
      splitLine: { lineStyle: { color: '#f3ede4' } }
    },
    series: [
      {
        name: '作答量',
        type: 'bar',
        barMaxWidth: 26,
        data: list.map((t) => Number(t.answers || 0)),
        itemStyle: { color: '#79bba8', borderRadius: [3, 3, 0, 0] }
      }
    ]
  }
})

const radarOption = computed(() => ({
  tooltip: {},
  radar: {
    indicator: radarKps.value.map((kp) => ({ name: kp.name, max: 100 })),
    radius: '62%',
    axisName: { color: '#706357', fontSize: 13 },
    splitLine: { lineStyle: { color: '#ece4d8' } },
    splitArea: { areaStyle: { color: ['#fffcf6', '#fffcf6'] } },
    axisLine: { lineStyle: { color: '#ece4d8' } }
  },
  series: [
    {
      type: 'radar',
      symbolSize: 4,
      data: [
        {
          value: radarKps.value.map((kp) => Math.round(Number(kp.score || 0) * 100)),
          name: '掌握度',
          areaStyle: { color: 'rgba(225, 94, 23,0.18)' },
          lineStyle: { color: '#e26925', width: 2 },
          itemStyle: { color: '#e26925' }
        }
      ]
    }
  ]
}))

function practice(kp) {
  router.push({ name: 'student-practice', query: { kpId: kp.kpId } })
}

async function load() {
  loading.value = true
  usedFallback.value = false
  const cid = courseId.value
  const [reportRes, profileRes, weeklyRes] = await Promise.allSettled([
    period.value === 'month' ? fetchMonthlyReport(cid) : fetchStudentReport({ period: 'week', courseId: cid }),
    fetchProfile(currentStudentId(), cid),
    fetchWeeklyReport(cid)
  ])
  if (reportRes.status === 'fulfilled') {
    report.value = reportRes.value
  } else {
    usedFallback.value = true
    report.value = null
  }
  if (profileRes.status === 'fulfilled') profile.value = profileRes.value
  if (weeklyRes.status === 'fulfilled') weekly.value = weeklyRes.value
  loading.value = false
}

onMounted(load)
watch(courseId, load)
</script>

<style scoped>
.report .stat-grid {
  margin-bottom: 16px;
}
.trend-stack {
  display: grid;
  gap: 16px;
  align-content: start;
}
.advice__icon {
  margin-right: 3px;
  color: var(--purple);
}
.advice__list {
  list-style: none;
  display: grid;
  gap: 10px;
}
.advice__list li {
  display: flex;
  gap: 9px;
  padding: 10px 11px;
  border-radius: 9px;
  background: #f8f7ff;
  border: 1px solid var(--purple-soft);
}
.advice__index {
  flex: none;
  width: 19px;
  height: 19px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  font-size: 13px;
  font-weight: 700;
  color: var(--purple);
  background: #ede8ff;
  margin-top: 1px;
}
.advice__list p {
  font-size: 13px;
  line-height: 1.75;
  color: #4a4266;
}
.advice__cta {
  margin-top: 12px;
  padding-top: 11px;
  border-top: 1px dashed var(--line);
  text-align: right;
}
.report-weak {
  list-style: none;
  display: grid;
  gap: 6px;
}
.report-weak__item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 8px 10px;
  border-radius: 9px;
  transition: background 0.15s ease;
}
.report-weak__item:hover {
  background: var(--surface-2);
}
.report-weak__rank {
  flex: none;
  width: 20px;
  height: 20px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  font-size: 13px;
  font-weight: 700;
  color: #b54708;
  background: var(--warning-soft);
}
.report-weak__body {
  flex: 1;
  min-width: 0;
}
.report-weak__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 5px;
}
.report-weak__name {
  font-size: 13px;
  font-weight: 550;
  color: var(--ink-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.report-weak__score {
  font-size: 13px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.weak-empty {
  padding: 20px 0;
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
  background: var(--surface-2);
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

.compare {
  margin-bottom: 12px;
  padding: 11px 12px;
  border-radius: 10px;
  background: linear-gradient(180deg, var(--brand-50), #fff);
  border: 1px solid #e6eefc;
}
.compare__verdict {
  font-size: 13px;
  font-weight: 600;
  color: var(--brand-700);
  margin-bottom: 9px;
}
.compare__grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}
.compare__item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.compare__item span {
  font-size: 13px;
  color: var(--muted-2);
}
.compare__item strong {
  font-size: 13.5px;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
.compare__item strong.is-up {
  color: #0f9d70;
}
.compare__item strong.is-down {
  color: var(--danger);
}

.method-list {
  display: grid;
  gap: 8px;
  padding: 0;
  margin: 0;
  list-style: none;
}
.method {
  padding-bottom: 8px;
  border-bottom: 1px dashed var(--line);
}
.method:last-child {
  border-bottom: none;
  padding-bottom: 0;
}
.method b {
  font-size: 13px;
  color: var(--ink-2);
}
.method p {
  margin-top: 2px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--muted);
}
.method em {
  display: inline-block;
  margin-top: 2px;
  padding: 0 5px;
  border-radius: 3px;
  font-size: 10px;
  font-style: normal;
  color: var(--brand-700);
  background: var(--brand-50);
}

@media (max-width: 1024px) {
  .report-weak__item {
    flex-wrap: wrap;
  }
  .compare__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
