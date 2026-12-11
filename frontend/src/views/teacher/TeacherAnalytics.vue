<template>
  <div class="page teacher-analytics">
    <PageHeader title="学情分析" subtitle="横向对比各班级掌握度与活跃度，定位需要重点关注的班级">
      <template #tag>
        <el-tag effect="plain" round>{{ classes.length }} 个班级</el-tag>
      </template>
      <el-button :loading="loading" @click="loadAll">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
    </PageHeader>

    <section class="card compare-card">
      <div class="compare-card__head">
        <div>
          <h3 class="card__title">班级对比</h3>
          <p class="card__sub">点击行可查看该班级的详细分布与薄弱知识点</p>
        </div>
        <el-tag v-if="!sufficientCount" type="warning" effect="light" size="small">
          部分班级样本不足，指标仅供参考
        </el-tag>
      </div>

      <el-table
        v-loading="loading"
        :data="classRows"
        stripe
        highlight-current-row
        :current-row-key="selectedClassId"
        row-key="classId"
        @current-change="onRowChange"
      >
        <el-table-column label="班级" min-width="180">
          <template #default="{ row }">
            <div class="class-cell">
              <span class="class-cell__name">{{ row.className }}</span>
              <el-tag v-if="!row.dataSufficient" size="small" effect="plain" type="warning">数据不足</el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="学生数" width="100" align="right">
          <template #default="{ row }">
            <span class="muted">{{ row.studentCount ?? '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="平均掌握度" width="150">
          <template #default="{ row }">
            <MasteryBar :score="toRatio(row.avgMastery)" size="sm" />
          </template>
        </el-table-column>
        <el-table-column label="中位数" width="100" align="right">
          <template #default="{ row }">
            <span class="mono">{{ row.medianMastery != null ? pct(toRatio(row.medianMastery)) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="活跃率" width="110" align="right">
          <template #default="{ row }">
            <span class="mono">{{ row.activeRate != null ? pct(toRatio(row.activeRate)) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="本周作答" width="110" align="right">
          <template #default="{ row }">
            <span class="mono">{{ formatNumber(row.weekAnswers) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="薄弱知识点" width="120" align="right">
          <template #default="{ row }">
            <span class="mono" :class="{ 'is-warning': (row.weakCount || 0) > 0 }">{{ row.weakCount ?? 0 }}</span>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState compact title="暂无班级数据" description="确认已创建班级并导入学生名册。" />
        </template>
      </el-table>
    </section>

    <div class="detail-grid">
      <section class="card chart-card">
        <div class="chart-card__head">
          <div>
            <h3 class="card__title">掌握度分布</h3>
            <p class="card__sub">{{ selectedClassName }} · 按区间统计学生人数</p>
          </div>
        </div>
        <BaseChart :option="distributionOption" :height="290" empty-text="该班级暂无可用的掌握度分布" />
      </section>

      <section class="card chart-card">
        <div class="chart-card__head">
          <div>
            <h3 class="card__title">薄弱知识点</h3>
            <p class="card__sub">{{ selectedClassName }} · 掌握度最低的 8 个知识点</p>
          </div>
        </div>
        <BaseChart :option="weakOption" :height="290" empty-text="该班级暂无薄弱知识点数据" />
      </section>
    </div>

    <section class="card trend-card">
      <div class="trend-card__head">
        <div>
          <h3 class="card__title">掌握度趋势</h3>
          <p class="card__sub">{{ selectedClassName }} · 近 14 天平均掌握度与作答量</p>
        </div>
      </div>
      <BaseChart :option="trendOption" :height="300" empty-text="暂无趋势数据，需至少两天有效作答记录" />
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { fetchDashboard, fetchTeacherClasses } from '@/api/teacher'
import { formatNumber, pct, toList, toRatio } from '@/utils/format'
import { CHART_COLORS, AXIS_STYLE, CHART_TEXT_STYLE } from '@/utils/echarts'
import BaseChart from '@/components/BaseChart.vue'
import EmptyState from '@/components/EmptyState.vue'
import MasteryBar from '@/components/MasteryBar.vue'
import PageHeader from '@/components/PageHeader.vue'

const loading = ref(false)
const classes = ref([])
const dashboards = ref([])
const selectedClassId = ref('')

const classRows = computed(() =>
  dashboards.value.map((item) => ({
    classId: item.classId,
    className: item.className,
    studentCount: item.studentCount,
    avgMastery: item.avgMastery,
    medianMastery: item.medianMastery,
    activeRate: item.activeRate,
    weekAnswers: item.weekAnswers,
    weakCount: toList(item.weakKps).length,
    dataSufficient: item.dataSufficient !== false
  }))
)

const sufficientCount = computed(() => classRows.value.filter((item) => item.dataSufficient).length)

const selected = computed(
  () => dashboards.value.find((item) => String(item.classId) === String(selectedClassId.value)) || dashboards.value[0] || {}
)

const selectedClassName = computed(() => selected.value.className || '全部班级')

const distributionOption = computed(() => {
  let distribution = selected.value.distribution
  let rows = []
  if (Array.isArray(distribution)) {
    rows = distribution.map((item) => ({
      range: item.range || item.label || item.name || '',
      count: Number(item.count ?? item.value ?? 0)
    }))
  } else if (distribution && typeof distribution === 'object') {
    rows = Object.entries(distribution).map(([range, count]) => ({ range, count: Number(count) || 0 }))
  }
  if (!rows.length) return {}
  return {
    grid: { top: 26, right: 18, bottom: 28, left: 44 },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    xAxis: {
      type: 'category',
      data: rows.map((item) => item.range),
      ...AXIS_STYLE,
      axisLabel: { ...AXIS_STYLE.axisLabel, fontSize: 11 }
    },
    yAxis: { type: 'value', ...AXIS_STYLE, name: '人数', nameTextStyle: { ...CHART_TEXT_STYLE, fontSize: 10 } },
    series: [
      {
        type: 'bar',
        data: rows.map((item) => item.count),
        barWidth: '46%',
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: {
            type: 'linear',
            x: 0,
            y: 0,
            x2: 0,
            y2: 1,
            colorStops: [
              { offset: 0, color: '#5b8def' },
              { offset: 1, color: '#2f6feb' }
            ]
          }
        },
        label: { show: true, position: 'top', ...CHART_TEXT_STYLE, fontSize: 10 }
      }
    ]
  }
})

const weakOption = computed(() => {
  const rows = toList(selected.value.weakKps)
    .map((item) => ({
      name: item.name || item.kpName || `知识点 ${item.kpId ?? ''}`,
      mastery: toRatio(item.mastery ?? item.score)
    }))
    .sort((a, b) => a.mastery - b.mastery)
    .slice(0, 8)
    .reverse()
  if (!rows.length) return {}
  return {
    grid: { top: 16, right: 44, bottom: 22, left: 110 },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      valueFormatter: (value) => `${Math.round(value * 100)}%`
    },
    xAxis: {
      type: 'value',
      max: 1,
      ...AXIS_STYLE,
      axisLabel: { ...AXIS_STYLE.axisLabel, formatter: (value) => `${Math.round(value * 100)}%` }
    },
    yAxis: {
      type: 'category',
      data: rows.map((item) => item.name),
      ...AXIS_STYLE,
      axisLabel: { ...AXIS_STYLE.axisLabel, fontSize: 10.5, width: 96, overflow: 'truncate' }
    },
    series: [
      {
        type: 'bar',
        data: rows.map((item) => item.mastery),
        barWidth: '52%',
        itemStyle: {
          borderRadius: [0, 5, 5, 0],
          color: (params) => (params.value < 0.4 ? '#ef6a6a' : params.value < 0.7 ? '#f0b13f' : '#4f9bea')
        },
        label: {
          show: true,
          position: 'right',
          ...CHART_TEXT_STYLE,
          fontSize: 10,
          formatter: (params) => `${Math.round(params.value * 100)}%`
        }
      }
    ]
  }
})

const trendOption = computed(() => {
  const rows = toList(selected.value.trend)
  if (!rows.length) return {}
  return {
    grid: { top: 34, right: 44, bottom: 26, left: 46 },
    tooltip: { trigger: 'axis' },
    legend: { right: 6, top: 0, itemWidth: 10, itemHeight: 8, textStyle: { ...CHART_TEXT_STYLE, fontSize: 10.5 } },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: rows.map((item) => String(item.date || '').slice(5)),
      ...AXIS_STYLE
    },
    yAxis: [
      {
        type: 'value',
        max: 1,
        ...AXIS_STYLE,
        axisLabel: { ...AXIS_STYLE.axisLabel, formatter: (value) => `${Math.round(value * 100)}%` }
      },
      { type: 'value', ...AXIS_STYLE, splitLine: { show: false } }
    ],
    series: [
      {
        name: '平均掌握度',
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 5,
        data: rows.map((item) => toRatio(item.avgMastery ?? item.mastery)),
        lineStyle: { width: 2.4, color: CHART_COLORS[0] },
        itemStyle: { color: CHART_COLORS[0] },
        areaStyle: { color: 'rgba(47,111,235,0.10)' }
      },
      {
        name: '作答量',
        type: 'bar',
        yAxisIndex: 1,
        barWidth: '34%',
        data: rows.map((item) => Number(item.answers ?? 0)),
        itemStyle: { color: 'rgba(91,141,239,0.26)', borderRadius: [4, 4, 0, 0] }
      }
    ]
  }
})

function normalizeClass(item, index) {
  return {
    classId: item.classId ?? item.id ?? index,
    className: item.className || item.name || '未命名班级'
  }
}

async function loadAll() {
  loading.value = true
  try {
    const data = await fetchTeacherClasses()
    classes.value = toList(data).map(normalizeClass)
    const results = await Promise.allSettled(
      classes.value.map((item) => fetchDashboard(item.classId))
    )
    dashboards.value = results
      .map((result, index) => {
        if (result.status !== 'fulfilled' || !result.value) return null
        const raw = result.value
        return {
          classId: raw.classId ?? classes.value[index]?.classId,
          className: raw.className || classes.value[index]?.className || '未命名班级',
          studentCount: raw.studentCount,
          avgMastery: raw.avgMastery,
          medianMastery: raw.medianMastery,
          activeRate: raw.activeRate,
          weekAnswers: raw.weekAnswers,
          distribution: raw.distribution,
          weakKps: raw.weakKps,
          trend: raw.trend,
          dataSufficient: raw.dataSufficient
        }
      })
      .filter(Boolean)
    if (dashboards.value.length) {
      const currentExists = dashboards.value.some(
        (item) => String(item.classId) === String(selectedClassId.value)
      )
      if (!currentExists) selectedClassId.value = dashboards.value[0].classId
    }
  } catch {
    classes.value = []
    dashboards.value = []
  } finally {
    loading.value = false
  }
}

function onRowChange(row) {
  if (row) selectedClassId.value = row.classId
}

onMounted(loadAll)
</script>

<style scoped>
.compare-card {
  padding: 0;
  overflow: hidden;
  margin-bottom: 14px;
}
.compare-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 15px 16px;
  border-bottom: 1px solid var(--line);
}
.class-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}
.class-cell__name {
  font-weight: 600;
  color: var(--ink);
}
.mono {
  font-variant-numeric: tabular-nums;
  font-size: 12px;
}
.is-warning {
  color: var(--warning);
  font-weight: 600;
}
.detail-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 14px;
}
.chart-card {
  padding: 16px 17px;
}
.chart-card__head,
.trend-card__head {
  margin-bottom: 6px;
}
.trend-card {
  padding: 16px 17px;
}
@media (max-width: 1024px) {
  .detail-grid {
    grid-template-columns: 1fr;
  }
}
</style>