<template>
  <div class="page teacher-dash">
    <PageHeader title="班级看板" subtitle="掌握班级整体学习状态，及时发现需要关注的学生">
      <template #tag>
        <el-select
          v-model="classId"
          class="class-select"
          placeholder="选择班级"
          :loading="classesLoading"
          @change="onClassChange"
        >
          <el-option v-for="item in classes" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </template>
      <el-button :loading="loading" @click="refresh">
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
        <StatCard label="班级人数" :value="kpi.studentCount" suffix="人" icon="User" tone="brand" :sub="className" />
        <StatCard
          label="平均掌握度"
          :value="percentNumber(toRatio(kpi.avgMastery))"
          suffix="%"
          icon="TrendCharts"
          tone="success"
          sub="全班知识点平均掌握"
        />
        <StatCard
          label="活跃人数"
          :value="kpi.activeCount"
          suffix="人"
          icon="Sunny"
          tone="purple"
          :sub="`活跃率 ${percentNumber(activeRate)}%`"
        />
        <div class="stat-click" @click="$router.push('/teacher/warnings')">
          <StatCard
            label="预警人数"
            :value="kpi.warningCount"
            suffix="人"
            icon="Warning"
            tone="danger"
            sub="点击进入学业预警"
          />
        </div>
      </div>

      <div class="grid grid-2">
        <section class="card card--pad" v-loading="loading">
          <div class="card__head">
            <div>
              <h3 class="card__title">掌握度分布</h3>
              <p class="card__sub">按已掌握 / 学习中 / 薄弱统计人数</p>
            </div>
          </div>
          <BaseChart v-if="distribution.length" :option="distributionOption" :height="270" />
          <EmptyState v-else compact title="暂无分布数据" description="学生完成练习后自动汇总。" />
        </section>

        <section class="card card--pad" v-loading="loading">
          <div class="card__head">
            <div>
              <h3 class="card__title">知识点掌握雷达</h3>
              <p class="card__sub">掌握度最低的 8 个知识点</p>
            </div>
          </div>
          <BaseChart v-if="radarKps.length" :option="radarOption" :height="270" />
          <EmptyState v-else compact title="暂无知识点数据" description="等待学生作答后生成。" />
        </section>
      </div>

      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">掌握度趋势</h3>
            <p class="card__sub">近阶段班级平均掌握度变化</p>
          </div>
        </div>
        <BaseChart v-if="trend.length" :option="trendOption" :height="240" />
        <EmptyState v-else compact title="暂无趋势数据" description="完成一段时间的学习后即可查看趋势。" />
      </section>

      <section class="card students-card">
        <div class="students-card__head">
          <div>
            <h3 class="card__title">学生列表</h3>
            <p class="card__sub">共 {{ studentTotal }} 名学生，点击行查看详情</p>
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
          <el-table-column label="活跃度" width="110">
            <template #default="{ row }">
              <span class="muted">{{ row.activeDays === null ? '—' : `${row.activeDays} 天` }}</span>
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
          <el-table-column label="操作" width="96" align="right">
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
        <el-descriptions :column="1" border class="student-detail__desc">
          <el-descriptions-item label="平均掌握度">{{ percentNumber(activeStudent.mastery) }}%</el-descriptions-item>
          <el-descriptions-item label="活跃天数">{{ activeStudent.activeDays ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="最近活跃">{{ activeStudent.lastActiveAt ? fromNow(activeStudent.lastActiveAt) : '—' }}</el-descriptions-item>
          <el-descriptions-item label="完成练习">{{ activeStudent.raw?.answeredCount ?? activeStudent.raw?.totalAnswers ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="正确率">{{ activeStudent.raw?.correctRate != null ? `${percentNumber(activeStudent.raw.correctRate)}%` : '—' }}</el-descriptions-item>
        </el-descriptions>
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
import { useRouter } from 'vue-router'
import {
  fetchDashboard,
  fetchDashboardKnowledgePoints,
  fetchDashboardStudents,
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

const classes = ref([])
const classesLoading = ref(false)
const classId = ref(null)
const board = ref(null)
const analytics = ref(null)
const loading = ref(false)

const className = computed(() => classes.value.find((c) => c.id === classId.value)?.name || '未选择班级')
const kpi = computed(() => {
  const b = board.value || {}
  const a = analytics.value || {}
  return {
    studentCount: Number(b.studentCount ?? a.studentCount ?? 0),
    avgMastery: Number(b.avgMastery ?? b.mastery ?? a.avgMastery ?? a.summary?.avgMastery ?? 0),
    activeCount: Number(b.activeCount ?? b.activeStudents ?? a.activeCount ?? a.activeStudents ?? 0),
    warningCount: Number(b.warningCount ?? b.warningStudents ?? a.warningCount ?? a.warnings ?? 0)
  }
})
const activeRate = computed(() =>
  kpi.value.studentCount ? (kpi.value.activeCount / kpi.value.studentCount) * 100 : 0
)

const distribution = computed(() => {
  const source = board.value?.distribution || analytics.value?.distribution || board.value?.masteryDistribution
  if (Array.isArray(source)) {
    return source
      .map((item) => ({ name: item.name || item.label || '未知', value: Number(item.value ?? item.count ?? 0) }))
      .filter((item) => item.name)
  }
  const map = source || {}
  return [
    { name: '已掌握', value: Number(map.mastered ?? map.masteredCount ?? 0), color: '#22b07d' },
    { name: '学习中', value: Number(map.learning ?? map.learningCount ?? 0), color: '#2f6feb' },
    { name: '薄弱', value: Number(map.weak ?? map.weakCount ?? 0), color: '#f04438' }
  ]
})

const radarKps = computed(() =>
  toList(
    board.value?.knowledgePoints || analytics.value?.knowledgePoints || analytics.value?.kpStats
  )
    .slice(0, 8)
    .map((kp) => ({
      name: kp.name || kp.kpName || '知识点',
      score: Number(kp.avgScore ?? kp.score ?? kp.mastery ?? 0) * (Number(kp.avgScore ?? kp.score ?? kp.mastery ?? 0) <= 1 ? 100 : 1)
    }))
)

const trend = computed(() =>
  toList(board.value?.trend || analytics.value?.trend).map((item) => ({
    date: String(item.date || item.day || '').slice(5),
    mastery: Math.round(Number(item.avgMastery ?? item.mastery ?? 0) * (Number(item.avgMastery ?? item.mastery ?? 0) <= 1 ? 1000 : 10)) / 10,
    active: Number(item.activeCount ?? item.activeStudents ?? 0)
  }))
)

const distributionOption = computed(() => ({
  grid: { left: 40, right: 20, top: 24, bottom: 28 },
  tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
  xAxis: {
    type: 'category',
    data: distribution.value.map((d) => d.name),
    axisLine: { lineStyle: { color: '#e6ebf4' } },
    axisTick: { show: false },
    axisLabel: { color: '#6b7789', fontSize: 11.5 }
  },
  yAxis: {
    type: 'value',
    minInterval: 1,
    axisLabel: { color: '#8a94a6', fontSize: 10.5 },
    splitLine: { lineStyle: { color: '#eff3f9' } }
  },
  series: [
    {
      type: 'bar',
      barWidth: 38,
      data: distribution.value.map((d, index) => ({
        value: d.value,
        itemStyle: {
          color: ['#22b07d', '#2f6feb', '#f04438'][index % 3],
          borderRadius: [6, 6, 0, 0]
        }
      })),
      label: { show: true, position: 'top', color: '#5b6679', fontSize: 11 }
    }
  ]
}))

const radarOption = computed(() => ({
  tooltip: {},
  radar: {
    indicator: radarKps.value.map((kp) => ({ name: kp.name, max: 100 })),
    radius: '64%',
    axisName: { color: '#6b7789', fontSize: 10.5 },
    splitLine: { lineStyle: { color: '#e8eef7' } },
    splitArea: { areaStyle: { color: ['#fbfcff', '#f6f9fe'] } },
    axisLine: { lineStyle: { color: '#e8eef7' } }
  },
  series: [
    {
      type: 'radar',
      symbolSize: 4,
      data: [
        {
          name: '平均掌握度',
          value: radarKps.value.map((kp) => Math.round(kp.score)),
          areaStyle: { color: 'rgba(47,111,235,0.18)' },
          lineStyle: { color: '#2f6feb', width: 2 },
          itemStyle: { color: '#2f6feb' }
        }
      ]
    }
  ]
}))

const trendOption = computed(() => ({
  grid: { left: 48, right: 46, top: 22, bottom: 30 },
  tooltip: { trigger: 'axis' },
  xAxis: {
    type: 'category',
    boundaryGap: false,
    data: trend.value.map((t) => t.date),
    axisLine: { lineStyle: { color: '#e6ebf4' } },
    axisLabel: { color: '#8a94a6', fontSize: 10.5 }
  },
  yAxis: [
    {
      type: 'value',
      min: 0,
      max: 100,
      axisLabel: { formatter: '{value}%', color: '#8a94a6', fontSize: 10.5 },
      splitLine: { lineStyle: { color: '#eff3f9' } }
    },
    {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: '#a8b2c4', fontSize: 10.5 },
      splitLine: { show: false }
    }
  ],
  series: [
    {
      name: '平均掌握度',
      type: 'line',
      smooth: true,
      symbol: 'circle',
      symbolSize: 5,
      data: trend.value.map((t) => t.mastery),
      lineStyle: { color: '#2f6feb', width: 2.5 },
      itemStyle: { color: '#2f6feb' },
      areaStyle: {
        color: {
          type: 'linear',
          x: 0,
          y: 0,
          x2: 0,
          y2: 1,
          colorStops: [
            { offset: 0, color: 'rgba(47,111,235,0.18)' },
            { offset: 1, color: 'rgba(47,111,235,0.01)' }
          ]
        }
      }
    },
    {
      name: '活跃人数',
      type: 'bar',
      yAxisIndex: 1,
      barWidth: 9,
      data: trend.value.map((t) => t.active),
      itemStyle: { color: '#e3ebf8', borderRadius: [3, 3, 0, 0] }
    }
  ]
}))

const keyword = ref('')
const warningOnly = ref(false)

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
      warning: warningOnly.value || undefined
    }),
  normalize: (item) => ({
    raw: item,
    id: item.id ?? item.studentId,
    name: item.name || item.studentName || item.realName || '未命名',
    studentNo: item.studentNo || item.username || item.no || '—',
    mastery: toRatio(item.mastery ?? item.avgMastery ?? item.score),
    activeDays: item.activeDays ?? item.studyDays ?? item.activeCount ?? null,
    lastActiveAt: item.lastActiveAt || item.lastActive || '',
    warning: Boolean(item.warning ?? item.hasWarning ?? (item.warningLevel && item.warningLevel !== 'NONE')),
    warningLevel: item.warningLevel || (item.warning ? 'MEDIUM' : 'NONE')
  }),
  pageSize: 10,
  immediate: false
})

const detailVisible = ref(false)
const activeStudent = ref(null)

function openStudent(row) {
  if (!row) return
  activeStudent.value = row
  detailVisible.value = true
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
        studentCount: item.studentCount ?? item.studentNum ?? 0
      }))
      .filter((item) => item.id !== undefined && item.id !== null)
    if (classes.value.length) {
      classId.value = pick(classes.value[0], ['id'])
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
.class-select {
  width: 196px;
}
.stat-click {
  cursor: pointer;
  border-radius: var(--radius);
  transition: box-shadow 0.18s ease;
}
.stat-click:hover {
  box-shadow: 0 8px 20px rgba(47, 111, 235, 0.12);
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
  font-size: 11px;
  font-weight: 650;
  color: #fff;
  background: linear-gradient(135deg, #4d86ff, #2f6feb);
  flex: none;
}
.student-cell__name {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
  line-height: 1.3;
}
.student-cell__no {
  font-size: 11px;
  color: var(--muted-2);
}
.mastery-cell {
  display: flex;
  align-items: center;
  gap: 9px;
  font-size: 11.5px;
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
  background: linear-gradient(135deg, #4d86ff, #2f6feb);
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
  background: #f8fafd;
  border: 1px solid #eef2f8;
  font-size: 11.5px;
  line-height: 1.7;
  color: var(--muted);
}
.full {
  width: 100%;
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