<template>
  <div class="page teacher-dash">
    <PageHeader campus title="班级看板" subtitle="查看班级学习进度，跟进需要帮助的学生">
      <el-select
        v-model="classId"
        class="class-select"
        placeholder="选择班级"
        :loading="classesLoading"
        @change="onClassChange"
      >
        <el-option v-for="item in classes" :key="item.id" :label="item.name" :value="item.id" />
      </el-select>
      <el-button type="primary" :loading="loading" @click="refresh">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
    </PageHeader>

    <section v-if="!loading && !classes.length" class="card card--pad empty-wrap">
      <EmptyState
        title="暂无班级"
        description="当前账号还没有关联班级，请联系管理员在「课程与班级」中为你分配班级。"
      />
    </section>

    <template v-else>
      <div class="stat-grid">
        <StatCard label="班级人数" :value="kpi.studentCount" suffix="人" icon="User" tone="brand" :sub="courseName" />
        <StatCard
          label="平均掌握度"
          :value="percentNumber(kpi.avgMastery)"
          suffix="%"
          icon="TrendCharts"
          tone="success"
          :sub="`中位数 ${percentNumber(kpi.medianMastery)}% · ${kpi.evaluatedCount} 人有数据`"
        />
        <StatCard
          label="活跃人数"
          :value="kpi.activeCount"
          suffix="人"
          icon="Sunny"
          tone="purple"
          :sub="`7 天活跃率 ${percentNumber(activeRate)}% · ${kpi.weekAnswers} 次作答`"
        />
        <div class="stat-click" role="link" tabindex="0" @keydown.enter="$router.push('/teacher/warnings')" @click="$router.push('/teacher/warnings')">
          <StatCard
            label="预警人数"
            :value="kpi.warningCount"
            suffix="人"
            icon="Warning"
            tone="danger"
            sub="查看未解除的学业预警"
          />
        </div>
      </div>

      <el-alert
        v-if="board && board.dataSufficient === false"
        class="scope-hint"
        type="warning"
        :closable="false"
        show-icon
        title="本班数据还不足"
        description="班级还没有产生有效作答或掌握度，看板指标会在学生完成第一次练习后出现。"
      />

      <div class="grid grid-2">
        <section class="card card--pad" v-loading="loading">
          <div class="card__head">
            <div>
              <h3 class="card__title">掌握度分布</h3>
              <p class="card__sub">按学生平均掌握度分组，共 {{ distributionTotal }} 人</p>
            </div>
          </div>
          <BaseChart v-if="distributionTotal" :option="distributionOption" :height="248" />
          <EmptyState v-else compact title="暂无分布数据" description="学生完成练习后自动汇总。" />
        </section>

        <section class="card card--pad" v-loading="loading">
          <div class="card__head">
            <div>
              <h3 class="card__title">知识点掌握雷达</h3>
              <p class="card__sub">本课程掌握度最低的 {{ radarKps.length }} 个知识点</p>
            </div>
          </div>
          <BaseChart v-if="radarKps.length" :option="radarOption" :height="248" />
          <EmptyState v-else compact title="暂无知识点数据" description="等待学生作答后生成。" />
        </section>
      </div>

      <div class="trend-row">
        <section class="card card--pad" v-loading="loading">
          <div class="card__head">
            <div>
              <h3 class="card__title">掌握度趋势</h3>
              <p class="card__sub">近 14 天班级平均掌握度</p>
            </div>
            <span
              v-if="trendDelta"
              class="trend-delta"
              :class="trendDelta.delta >= 0 ? 'is-up' : 'is-down'"
            >
              {{ trendDelta.delta >= 0 ? '+' : '' }}{{ trendDelta.delta }}pt
              <em>{{ trendDelta.days }} 天 · {{ trendDelta.from }} → {{ trendDelta.to }}</em>
            </span>
          </div>
          <BaseChart v-if="trend.length" :option="trendOption" :height="240" />
          <EmptyState v-else compact title="暂无趋势数据" description="完成一段时间的学习后即可查看趋势。" />
        </section>

        <section class="card card--pad" v-loading="loading">
          <div class="card__head">
            <div>
              <h3 class="card__title">每日活跃人数</h3>
              <p class="card__sub">近 14 天当天有作答记录的学生数，与掌握度分开呈现</p>
            </div>
            <span v-if="activeStats" class="active-stat">
              日均 {{ activeStats.avg }} 人
              <em>峰值 {{ activeStats.max }} 人 · {{ activeStats.maxDate }}</em>
            </span>
          </div>
          <BaseChart v-if="trend.length" :option="activeOption" :height="240" />
          <EmptyState v-else compact title="暂无活跃数据" description="学生作答后会按天汇总。" />
        </section>
      </div>

      <section class="card card--pad weak-card" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">薄弱知识点</h3>
            <p class="card__sub">按班级平均掌握度升序，未掌握 = 掌握度低于 60%</p>
          </div>
          <el-button text type="primary" @click="$router.push('/teacher/warnings')">
            按知识点查学生
          </el-button>
        </div>
        <div v-if="weakKps.length" class="weak-list">
          <button
            v-for="kp in weakKps"
            :key="kp.kpId"
            type="button"
            class="weak-item"
            @click="drillKp(kp)"
          >
            <div class="weak-item__head">
              <span class="weak-item__name">{{ kp.name }}</span>
              <span class="weak-item__code">{{ kp.code }}</span>
              <span class="weak-item__score">{{ percentNumber(kp.avgMastery) }}%</span>
            </div>
            <div class="weak-item__bar">
              <span :style="{ width: `${Math.round(Number(kp.avgMastery || 0) * 100)}%` }"></span>
            </div>
            <div class="weak-item__meta">
              已评估 {{ kp.evaluated }} 人 · 未掌握 {{ kp.unmasteredCount }} 人 · 薄弱占比
              {{ percentNumber(kp.weakRatio) }}%
            </div>
          </button>
        </div>
        <EmptyState v-else compact title="暂无薄弱知识点" description="本课程知识点尚未产生掌握度数据。" />
      </section>

      <section class="card students-card">
        <div class="students-card__head">
          <div>
            <h3 class="card__title">学生列表</h3>
            <p class="card__sub">
              共 {{ studentTotal }} 名学生，按掌握度升序，点击行查看详情
              <el-tag
                v-if="kpFilter"
                class="kp-filter"
                closable
                size="small"
                type="primary"
                effect="light"
                @close="clearKpFilter"
              >
                知识点筛选：{{ kpFilter.name }}
              </el-tag>
            </p>
          </div>
          <div class="students-card__tools">
            <el-switch v-model="warningOnly" active-text="只看预警" @change="reloadStudents" />
            <el-input
              v-model="keyword"
              class="students-card__search"
              placeholder="搜索姓名 / 学号"
              clearable
              @keyup.enter="reloadStudents"
              @clear="reloadStudents"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-button :loading="studentsLoading" @click="reloadStudents">查询</el-button>
          </div>
        </div>

        <el-table
          v-loading="studentsLoading"
          :data="studentRows"
          stripe
          class="data-table"
          @row-click="openStudent"
        >
          <el-table-column label="姓名" min-width="130">
            <template #default="{ row }">
              <div class="student-cell">
                <span class="student-cell__avatar">{{ initials(row.name) }}</span>
                <div>
                  <div class="student-cell__name">{{ row.name }}</div>
                  <div class="student-cell__no">{{ row.studentNo }}</div>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="掌握度" min-width="170">
            <template #default="{ row }">
              <div class="mastery-cell">
                <MasteryBar :score="row.mastery" size="sm" />
              </div>
            </template>
          </el-table-column>
          <el-table-column label="活跃度" width="120">
            <template #default="{ row }">
              <span class="muted">{{ row.activeDays === null ? '—' : `近 30 天 ${row.activeDays} 天` }}</span>
            </template>
          </el-table-column>
          <el-table-column label="作答" width="90">
            <template #default="{ row }">
              <span class="muted">{{ row.answers ?? '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="最近活跃" width="130">
            <template #default="{ row }">
              <span class="muted">{{ row.lastActiveAt ? fromNow(row.lastActiveAt) : '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="预警状态" width="120">
            <template #default="{ row }">
              <el-tag v-if="row.warning" :type="warningLevelMeta(row.warningLevel).type" size="small" effect="light">
                {{ warningLevelMeta(row.warningLevel).label }}
              </el-tag>
              <el-tag v-else type="success" size="small" effect="plain">正常</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" fixed="right" width="96" align="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click.stop="openStudent(row)">查看</el-button>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState compact title="没有匹配的学生" description="调整筛选条件后重试。" />
          </template>
        </el-table>

        <div v-if="studentTotal > studentPageSize" class="pagination-bar">
          <span class="muted">第 {{ studentPage }} 页</span>
          <el-pagination
            v-model:current-page="studentPage"
            :page-size="studentPageSize"
            :total="studentTotal"
            layout="prev, pager, next"
            background
            @current-change="loadStudents"
          />
        </div>
      </section>

      <section class="card card--pad explain-card">
        <div class="card__head">
          <div>
            <h3 class="card__title">口径说明</h3>
            <p class="card__sub">看板里每个数字的来源与算法，避免口径不一致</p>
          </div>
        </div>
        <ul class="explain-list">
          <li>
            <b>统计范围</b>
            <span>{{ board?.explain?.scope || '本班所属课程的全部知识点' }}</span>
          </li>
          <li>
            <b>掌握度</b>
            <span>{{ board?.explain?.mastery || '掌握度 = 0.3 × 最近 5 次正确率 + 0.7 × 历史掌握度' }}</span>
          </li>
          <li>
            <b>活跃人数</b>
            <span>{{ board?.explain?.active || '近 7 天在本课程有有效作答的去重学生数' }}</span>
          </li>
          <li>
            <b>数据新鲜度</b>
            <span>
              最近一次快照 {{ board?.lastEtlAt ? fromNow(board.lastEtlAt) : '尚未生成' }} ·
              未生成快照的日期留空
            </span>
          </li>
        </ul>
      </section>
    </template>

    <el-drawer v-model="detailVisible" title="学生详情" size="380px">
      <template v-if="activeStudent">
        <div class="student-detail__head">
          <span class="student-detail__avatar">{{ initials(activeStudent.name) }}</span>
          <div>
            <div class="student-detail__name">{{ activeStudent.name }}</div>
            <div class="muted">{{ activeStudent.studentNo }}</div>
          </div>
          <el-tag v-if="activeStudent.warning" :type="warningLevelMeta(activeStudent.warningLevel).type" effect="light">
            {{ warningLevelMeta(activeStudent.warningLevel).label }}
          </el-tag>
        </div>
        <el-descriptions v-loading="detailLoading" :column="1" border class="student-detail__desc">
          <el-descriptions-item label="平均掌握度">{{ percentNumber(activeStudent.mastery) }}%</el-descriptions-item>
          <el-descriptions-item label="近 30 天活跃">{{ activeStudent.activeDays ?? '—' }} 天</el-descriptions-item>
          <el-descriptions-item label="最近活跃">{{ activeStudent.lastActiveAt ? fromNow(activeStudent.lastActiveAt) : '—' }}</el-descriptions-item>
          <el-descriptions-item label="完成练习">{{ activeStudent.answers ?? detail?.summary?.totalAnswers ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="正确率">
            {{ detail?.summary?.correctRate != null ? `${percentNumber(detail.summary.correctRate)}%` : '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="班级排名">
            {{ detail?.summary?.rank ? `第 ${detail.summary.rank} / ${detail.summary.classSize} 名` : '—' }}
          </el-descriptions-item>
        </el-descriptions>
        <div v-if="weakOfDetail.length" class="student-detail__weak">
          <div class="student-detail__weak-title">薄弱知识点</div>
          <el-tag
            v-for="kp in weakOfDetail"
            :key="kp.kpId ?? kp.name"
            class="student-detail__weak-tag"
            type="danger"
            effect="plain"
            size="small"
          >
            {{ kp.name }} {{ percentNumber(kp.score ?? kp.mastery) }}%
          </el-tag>
        </div>
        <div class="student-detail__hint">
          需要为学生布置针对性练习？前往「作业」或「学业预警」发起跟进。
        </div>
        <el-button class="full" type="primary" plain @click="gotoWarnings">查看学业预警</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  fetchDashboard,
  fetchDashboardKnowledgePoints,
  fetchDashboardStudents,
  fetchStudentDetail,
  fetchTeacherClasses
} from '@/api/teacher'
import {
  fromNow,
  initials,
  percentNumber,
  pick,
  toList,
  toRatio,
  toTotal,
  warningLevelMeta
} from '@/utils/format'
import BaseChart from '@/components/BaseChart.vue'
import EmptyState from '@/components/EmptyState.vue'
import MasteryBar from '@/components/MasteryBar.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import { usePagedList } from '@/composables/usePagedList'

const router = useRouter()
const route = useRoute()

const classes = ref([])
const classesLoading = ref(false)
const classId = ref(null)
const board = ref(null)
const analytics = ref(null)
const loading = ref(false)

const className = computed(() => board.value?.className || classes.value.find((c) => c.id === classId.value)?.name || '未选择班级')
const courseName = computed(() => board.value?.courseName || classes.value.find((c) => c.id === classId.value)?.courseName || '未选择课程')
const kpi = computed(() => {
  const b = board.value || {}
  const a = analytics.value || {}
  const summary = b.summary || {}
  const num = (...values) => {
    for (const value of values) {
      if (value !== undefined && value !== null && value !== '') return Number(value)
    }
    return 0
  }
  return {
    studentCount: num(b.studentCount, summary.studentCount, a.studentCount),
    evaluatedCount: num(b.evaluatedCount, summary.evaluatedCount),
    avgMastery: num(b.avgMastery, summary.avgMastery, a.avgMastery),
    medianMastery: num(b.medianMastery, summary.medianMastery),
    activeCount: num(b.activeCount, summary.activeCount, b.activeStudents, summary.activeStudents),
    weekAnswers: num(b.weekAnswers, summary.weekAnswers),
    warningCount: num(b.warningCount, summary.warningCount, a.warningCount)
  }
})
const activeRate = computed(() =>
  kpi.value.studentCount ? kpi.value.activeCount / kpi.value.studentCount : 0
)

const distribution = computed(() => {
  const source = toList(board.value?.distribution || analytics.value?.distribution)
  return source.map((item) => ({
    name: item.label || item.range || item.bucket || item.key || '—',
    value: Number(item.count ?? item.value ?? 0)
  }))
})
const distributionTotal = computed(() => distribution.value.reduce((sum, item) => sum + item.value, 0))

const knowledgePoints = computed(() =>
  toList(board.value?.knowledgePoints || analytics.value?.knowledgePoints || analytics.value?.kpStats).map((kp) => ({
    kpId: kp.kpId ?? kp.id,
    code: kp.code || '',
    name: kp.name || kp.kpName || '知识点',
    mastery: Number(kp.avgMastery ?? kp.avgScore ?? kp.score ?? kp.mastery ?? 0),
    evaluated: Number(kp.evaluated ?? 0),
    unmasteredCount: Number(kp.unmasteredCount ?? 0),
    weakRatio: Number(kp.weakRatio ?? 0),
    weight: Number(kp.weight ?? 0)
  }))
)

const weakKps = computed(() => {
  const rows = toList(board.value?.weakKps).map((kp) => ({
    kpId: kp.kpId ?? kp.id,
    code: kp.code || '',
    name: kp.name || '知识点',
    avgMastery: Number(kp.avgMastery ?? kp.avgScore ?? 0),
    evaluated: Number(kp.evaluated ?? 0),
    unmasteredCount: Number(kp.unmasteredCount ?? 0),
    weakRatio: Number(kp.weakRatio ?? 0)
  }))
  return rows.length ? rows : knowledgePoints.value.filter((kp) => kp.evaluated > 0).slice(0, 5)
})

const radarKps = computed(() => {
  const evaluated = knowledgePoints.value.filter((kp) => kp.evaluated > 0)
  const pool = evaluated.length ? evaluated : knowledgePoints.value
  return pool
    .slice()
    .sort((a, b) => a.mastery - b.mastery)
    .slice(0, 8)
    .map((kp) => ({ name: kp.name, score: Math.round(kp.mastery * 100) }))
})

const trend = computed(() =>
  toList(board.value?.trend || analytics.value?.trend).map((item) => ({
    date: String(item.date || item.label || '').replace(/^\d{4}-/, ''),
    mastery:
      item.avgMastery === null || item.avgMastery === undefined
        ? null
        : Math.round(Number(item.avgMastery) * 1000) / 10,
    active: Number(item.activeCount ?? item.activeStudents ?? 0),
    answers: Number(item.answers ?? 0)
  }))
)

const trendPoints = computed(() =>
  trend.value.filter((item) => typeof item.mastery === 'number' && !Number.isNaN(item.mastery))
)

const trendDelta = computed(() => {
  const points = trendPoints.value
  if (points.length < 2) return null
  const first = points[0]
  const last = points[points.length - 1]
  const delta = Math.round((last.mastery - first.mastery) * 10) / 10
  return { delta, days: points.length, from: first.date, to: last.date }
})

// 掌握度日间波动只有 1~2 个百分点，y 轴若写死 0~100 会把变化压成一条直线，故按数据区间缩放。
const trendAxis = computed(() => {
  const values = trendPoints.value.map((item) => item.mastery)
  if (!values.length) return { min: 0, max: 100 }
  const min = Math.min(...values)
  const max = Math.max(...values)
  const pad = Math.max(1.5, (max - min) * 0.3)
  return {
    min: Math.max(0, Math.floor(min - pad)),
    max: Math.min(100, Math.ceil(max + pad))
  }
})

const distributionOption = computed(() => ({
  grid: { left: 44, right: 18, top: 28, bottom: 30 },
  tooltip: {
    trigger: 'axis',
    axisPointer: { type: 'shadow' },
    formatter: (items) => {
      const item = items?.[0]
      if (!item) return ''
      const total = distributionTotal.value || 1
      return `掌握度 ${item.name}<br/>人数 ${item.value}（${Math.round((item.value / total) * 1000) / 10}%）`
    }
  },
  xAxis: {
    type: 'category',
    data: distribution.value.map((d) => d.name),
    axisLine: { lineStyle: { color: '#ece4d8' } },
    axisTick: { show: false },
    axisLabel: { color: '#706357', fontSize: 13 }
  },
  yAxis: {
    type: 'value',
    minInterval: 1,
    name: '人数',
    nameTextStyle: { color: '#706357', fontSize: 13 },
    axisLabel: { color: '#706357', fontSize: 13 },
    splitLine: { lineStyle: { color: '#f3ede4' } }
  },
  series: [
    {
      type: 'bar',
      barWidth: 30,
      data: distribution.value.map((d, index) => ({
        value: d.value,
        itemStyle: {
          color: ['#cc423e', '#e47840', '#e5ae42', '#e26925', '#52ad90', '#268c72'][index % 6],
          borderRadius: [6, 6, 0, 0]
        }
      })),
      label: { show: true, position: 'top', color: '#706357', fontSize: 13 }
    }
  ]
}))

const radarOption = computed(() => ({
  tooltip: {},
  radar: {
    indicator: radarKps.value.map((kp) => ({ name: kp.name, max: 100 })),
    radius: '64%',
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
          name: '平均掌握度',
          value: radarKps.value.map((kp) => Math.round(kp.score)),
          areaStyle: { color: 'rgba(225, 94, 23,0.18)' },
          lineStyle: { color: '#e26925', width: 2 },
          itemStyle: { color: '#e26925' }
        }
      ]
    }
  ]
}))

const activeStats = computed(() => {
  const items = trend.value.map((item) => ({ date: item.date, active: item.active }))
  if (!items.length) return null
  const total = items.reduce((sum, item) => sum + item.active, 0)
  const peak = items.reduce((best, item) => (item.active > best.active ? item : best), items[0])
  return {
    avg: Math.round((total / items.length) * 10) / 10,
    max: peak.active,
    maxDate: peak.date
  }
})

const trendOption = computed(() => ({
  grid: { left: 44, right: 18, top: 26, bottom: 30 },
  tooltip: {
    trigger: 'axis',
    formatter: (items) => {
      const item = Array.isArray(items) ? items[0] : items
      if (!item) return ''
      const value =
        item.value === null || item.value === undefined ? '无快照（当天没有作答）' : `${item.value}%`
      return `${item.axisValueLabel}<br/>${item.marker}平均掌握度：${value}`
    }
  },
  xAxis: {
    type: 'category',
    boundaryGap: false,
    data: trend.value.map((t) => t.date),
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
      name: '平均掌握度',
      type: 'line',
      smooth: true,
      connectNulls: true,
      symbol: 'circle',
      symbolSize: 5,
      data: trend.value.map((t) => t.mastery),
      lineStyle: { color: '#e26925', width: 2.5 },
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
    }
  ]
}))

const activeOption = computed(() => ({
  grid: { left: 40, right: 18, top: 26, bottom: 30 },
  tooltip: {
    trigger: 'axis',
    axisPointer: { type: 'shadow' },
    formatter: (items) => {
      const item = Array.isArray(items) ? items[0] : items
      if (!item) return ''
      return `${item.axisValueLabel}<br/>${item.marker}活跃人数：${item.value} 人`
    }
  },
  xAxis: {
    type: 'category',
    data: trend.value.map((t) => t.date),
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
      name: '活跃人数',
      type: 'bar',
      barWidth: 12,
      data: trend.value.map((t) => t.active),
      itemStyle: { color: '#7aa5ec', borderRadius: [4, 4, 0, 0] }
    }
  ]
}))

const keyword = ref('')
const warningOnly = ref(false)
const kpFilter = ref(null)

const {
  rows: studentRows,
  total: studentTotal,
  page: studentPage,
  pageSize: studentPageSize,
  loading: studentsLoading,
  load: loadStudentsPage
} = usePagedList({
  request: (params) =>
    fetchDashboardStudents({
      classId: classId.value,
      page: params.page,
      size: params.size,
      keyword: params.keyword || undefined,
      warning: warningOnly.value || undefined,
      kpId: kpFilter.value?.kpId || undefined
    }),
  normalize: (item) => ({
    raw: item,
    id: item.studentId ?? item.id,
    name: item.name || item.studentName || item.realName || '未命名',
    studentNo: item.studentNo || item.username || item.no || '—',
    mastery: toRatio(item.mastery ?? item.avgMastery ?? item.score),
    activeDays: item.activeDays ?? item.studyDays ?? null,
    answers: item.answers ?? null,
    lastActiveAt: item.lastActiveAt || item.lastActive || '',
    warning: Boolean(item.warning ?? item.hasWarning ?? (item.warningLevel && item.warningLevel !== 'NONE')),
    warningLevel: item.warningLevel || 'NONE'
  }),
  pageSize: 10,
  immediate: false
})

function drillKp(kp) {
  kpFilter.value = kp
  reloadStudents()
}

function clearKpFilter() {
  kpFilter.value = null
  reloadStudents()
}

const detailVisible = ref(false)
const activeStudent = ref(null)
const detail = ref(null)
const detailLoading = ref(false)

const weakOfDetail = computed(() => toList(detail.value?.weakKps).slice(0, 5))

async function openStudent(row) {
  if (!row) return
  activeStudent.value = row
  detailVisible.value = true
  detail.value = null
  if (!row.id) return
  detailLoading.value = true
  try {
    detail.value = await fetchStudentDetail(row.id)
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

function gotoWarnings() {
  detailVisible.value = false
  router.push('/teacher/warnings')
}

function onClassChange() {
  studentPage.value = 1
  loadOverview()
}

function reloadStudents() {
  studentPage.value = 1
  loadStudents()
}

function loadStudents() {
  if (!classId.value) return
  loadStudentsPage({ keyword: keyword.value.trim(), page: studentPage.value })
}

async function loadOverview() {
  if (!classId.value) return
  loading.value = true
  const [boardRes, kpRes] = await Promise.allSettled([
    fetchDashboard(classId.value),
    fetchDashboardKnowledgePoints(classId.value)
  ])
  board.value = boardRes.status === 'fulfilled' ? boardRes.value : null
  if (board.value && kpRes.status === 'fulfilled') {
    const kps = toList(kpRes.value)
    if (kps.length) board.value = { ...board.value, knowledgePoints: kps }
  }
  analytics.value = null
  loading.value = false
}

async function loadClasses() {
  classesLoading.value = true
  try {
    const data = await fetchTeacherClasses()
    classes.value = toList(data)
      .map((item) => ({
        id: pick(item, ['classId', 'id']),
        name: pick(item, ['className', 'name', 'title']) || '未命名班级',
        courseName: item.courseName || '',
        studentCount: item.studentCount ?? item.studentNum ?? 0
      }))
      .filter((item) => item.id !== undefined && item.id !== null)
    if (classes.value.length) {
      const wantedClassId = route.query.classId
      const matched = wantedClassId
        ? classes.value.find((item) => String(item.id) === String(wantedClassId))
        : null
      classId.value = matched ? matched.id : pick(classes.value[0], ['id'])
      const wantedKpId = Number(route.query.kpId)
      if (wantedKpId) {
        kpFilter.value = {
          kpId: wantedKpId,
          name: String(route.query.kpName || '') || `知识点 ${wantedKpId}`
        }
      }
      await Promise.all([loadOverview(), loadStudents()])
    }
  } catch {
    classes.value = []
  } finally {
    classesLoading.value = false
  }
}

async function refresh() {
  await loadOverview()
  loadStudents()
}

onMounted(loadClasses)
</script>

<style scoped>
.teacher-dash > .stat-grid { margin-bottom: 16px; }
.grid > .card { margin-bottom: 0; }
.class-select {
  width: 196px;
  max-width: 48vw;
}
.stat-click {
  cursor: pointer;
  border-radius: var(--radius);
  transition: box-shadow 0.18s ease;
}
.stat-click:hover {
  box-shadow: 0 8px 20px rgba(225, 94, 23, 0.12);
}
.empty-wrap {
  padding: 36px 20px;
}
.grid {
  margin-bottom: 16px;
  align-items: stretch;
}
.card {
  margin-bottom: 16px;
}
.trend-delta {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
  background: var(--brand-50);
  color: var(--brand);
  white-space: nowrap;
}
.trend-delta.is-up {
  background: #effaf3;
  color: #1f9d55;
}
.trend-delta.is-down {
  background: #fdf1f0;
  color: #d64545;
}
.trend-delta em {
  font-style: normal;
  font-size: 13px;
  font-weight: 400;
  color: var(--muted);
}
.trend-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 16px;
}
.trend-row > .card {
  margin-bottom: 0;
  min-width: 0;
}
.active-stat {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
  background: var(--brand-50);
  color: var(--brand);
  white-space: nowrap;
}
.active-stat em {
  font-style: normal;
  font-size: 13px;
  font-weight: 400;
  color: var(--muted);
}
@media (max-width: 1180px) {
  .trend-row {
    grid-template-columns: minmax(0, 1fr);
  }
}
.students-card {
  padding: 0;
  overflow: hidden;
  margin-bottom: 0;
}
.students-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 15px 18px;
  border-bottom: 1px solid var(--line);
  flex-wrap: wrap;
}
.students-card__tools {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.students-card__search {
  width: 200px;
}
.student-cell {
  display: flex;
  align-items: center;
  gap: 9px;
}
.student-cell__avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-size: 13px;
  font-weight: 650;
  color: #fff;
  background: linear-gradient(135deg, var(--brand), var(--brand));
  flex: none;
}
.student-cell__name {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
  line-height: 1.3;
}
.student-cell__no {
  font-size: 13px;
  color: var(--muted-2);
}
.mastery-cell {
  display: flex;
  align-items: center;
  gap: 9px;
  font-size: 13px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.pagination-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 18px;
  border-top: 1px solid var(--line);
}
.student-detail__head {
  display: flex;
  align-items: center;
  gap: 11px;
  padding-bottom: 14px;
  margin-bottom: 14px;
  border-bottom: 1px solid var(--line);
}
.student-detail__avatar {
  width: 42px;
  height: 42px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  font-size: 15px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(135deg, var(--brand), var(--brand));
}
.student-detail__name {
  font-size: 15px;
  font-weight: 650;
  color: var(--ink);
}
.student-detail__desc {
  margin-bottom: 14px;
}
.student-detail__hint {
  padding: 10px 11px;
  margin-bottom: 12px;
  border-radius: 9px;
  background: var(--surface-2);
  border: 1px solid var(--bg);
  font-size: 13px;
  line-height: 1.7;
  color: var(--muted);
}
.full {
  width: 100%;
}
.scope-hint {
  margin-bottom: 14px;
}
.kp-filter {
  margin-left: 8px;
  vertical-align: middle;
}
.weak-list {
  display: grid;
  gap: 9px;
  grid-template-columns: repeat(auto-fill, minmax(230px, 1fr));
}
.weak-item {
  text-align: left;
  padding: 11px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fff;
  cursor: pointer;
  transition: all 0.16s ease;
}
.weak-item:hover {
  border-color: #c7d8f8;
  box-shadow: 0 6px 16px rgba(225, 94, 23, 0.1);
  transform: translateY(-1px);
}
.weak-item__head {
  display: flex;
  align-items: baseline;
  gap: 6px;
  margin-bottom: 7px;
}
.weak-item__name {
  font-size: 13px;
  font-weight: 620;
  color: var(--ink);
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.weak-item__code {
  font-size: 13px;
  color: var(--muted-2);
}
.weak-item__score {
  font-size: 13px;
  font-weight: 700;
  color: var(--danger);
  font-variant-numeric: tabular-nums;
}
.weak-item__bar {
  height: 5px;
  border-radius: 3px;
  background: var(--bg);
  overflow: hidden;
}
.weak-item__bar span {
  display: block;
  height: 100%;
  border-radius: 3px;
  background: linear-gradient(90deg, #f97066, #fdb022);
}
.weak-item__meta {
  margin-top: 6px;
  font-size: 13px;
  color: var(--muted-2);
  line-height: 1.5;
}
.explain-list {
  display: grid;
  gap: 7px;
  padding: 0;
  margin: 0;
  list-style: none;
}
.explain-list li {
  display: flex;
  gap: 10px;
  font-size: 13px;
  line-height: 1.65;
  color: var(--muted);
}
.explain-list b {
  flex: none;
  width: 76px;
  color: var(--ink-2);
}
.student-detail__weak {
  margin-bottom: 12px;
}
.student-detail__weak-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
  margin-bottom: 6px;
}
.student-detail__weak-tag {
  margin: 0 5px 5px 0;
}
@media (max-width: 640px) {
  .students-card__search {
    width: 100%;
  }
  .students-card__tools {
    width: 100%;
  }
}
</style>
