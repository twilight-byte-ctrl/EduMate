<template>
  <div class="page admin-dashboard">
    <PageHeader title="管理总览" subtitle="平台运行数据与关键指标一览">
      <template #tag>
        <el-tag effect="plain" round>{{ today }}</el-tag>
      </template>
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        刷新数据
      </el-button>
    </PageHeader>

    <div class="stat-grid">
      <div v-for="card in statCards" :key="card.key" class="stat-card" :class="`stat-card--${card.tone}`">
        <div class="stat-card__icon">
          <el-icon :size="18"><component :is="card.icon" /></el-icon>
        </div>
        <div class="stat-card__body">
          <p class="stat-card__label">{{ card.label }}</p>
          <strong class="stat-card__value">{{ formatNumber(card.value) }}</strong>
          <span class="stat-card__hint">{{ card.hint }}</span>
        </div>
      </div>
    </div>

    <div class="dashboard-grid">
      <section class="card chart-card">
        <div class="card-head">
          <div>
            <h3 class="card-title">近 7 天活跃趋势</h3>
            <p class="card-sub">平台日活用户与作答量</p>
          </div>
          <el-tag size="small" effect="plain" round>近 7 天</el-tag>
        </div>
        <BaseChart :option="trendOption" height="260px" />
        <p v-if="!trend.length" class="chart-note">
          暂无趋势数据：后端 <code>/admin/overview</code> 需返回 <code>trend</code> 字段（日期 / 活跃用户 / 作答量）。
        </p>
      </section>

      <section class="card status-card">
        <div class="card-head">
          <div>
            <h3 class="card-title">系统状态</h3>
            <p class="card-sub">模型版本与数据质量</p>
          </div>
        </div>
        <ul class="status-list">
          <li>
            <span class="status-list__label">当前模型</span>
            <span class="status-list__value">{{ overview.activeModel || '未配置' }}</span>
          </li>
          <li>
            <span class="status-list__label">数据质量评分</span>
            <span class="status-list__value">
              {{ overview.dataQualityScore != null ? `${Number(overview.dataQualityScore).toFixed(1)} 分` : '—' }}
            </span>
          </li>
          <li>
            <span class="status-list__label">最近 ETL</span>
            <span class="status-list__value">{{ overview.lastEtlAt ? formatDate(overview.lastEtlAt, true) : '尚未运行' }}</span>
          </li>
          <li>
            <span class="status-list__label">知识库条目</span>
            <span class="status-list__value">{{ formatNumber(overview.knowledgePoints) }}</span>
          </li>
          <li>
            <span class="status-list__label">累计答疑</span>
            <span class="status-list__value">{{ formatNumber(overview.qaCount) }}</span>
          </li>
        </ul>
        <div class="status-actions">
          <el-button plain type="primary" size="small" @click="router.push('/admin/models')">模型管理</el-button>
          <el-button plain size="small" @click="router.push('/admin/data')">数据质量</el-button>
        </div>
      </section>
    </div>

    <section class="card todo-card">
      <div class="card-head">
        <div>
          <h3 class="card-title">待处理事项</h3>
          <p class="card-sub">建议优先处理以下平台事务</p>
        </div>
      </div>
      <div class="todo-list">
        <div v-for="item in todoItems" :key="item.title" class="todo-item">
          <span class="todo-item__dot" :class="`todo-item__dot--${item.tone}`"></span>
          <div class="todo-item__body">
            <p class="todo-item__title">{{ item.title }}</p>
            <p class="todo-item__desc">{{ item.desc }}</p>
          </div>
          <el-button text type="primary" size="small" @click="router.push(item.to)">{{ item.action }}</el-button>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { fetchOverview } from '@/api/admin'
import { formatDate, formatNumber, toList } from '@/utils/format'
import BaseChart from '@/components/BaseChart.vue'
import PageHeader from '@/components/PageHeader.vue'

const router = useRouter()
const overview = ref({})
const loading = ref(false)
const today = new Date().toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', day: 'numeric' })

const trend = computed(() => toList(overview.value.trend))

const statCards = computed(() => [
  { key: 'users', label: '用户总数', value: overview.value.users, hint: '全平台账号', tone: 'blue' },
  { key: 'students', label: '学生人数', value: overview.value.students, hint: '在读学生', tone: 'teal' },
  { key: 'teachers', label: '教师人数', value: overview.value.teachers, hint: '授课教师', tone: 'purple' },
  { key: 'courses', label: '课程数量', value: overview.value.courses, hint: '已建课程', tone: 'orange' },
  { key: 'classes', label: '班级数量', value: overview.value.classes, hint: '教学班级', tone: 'blue' },
  { key: 'exercises', label: '题目总量', value: overview.value.exercises, hint: '题库沉淀', tone: 'teal' }
])

const trendOption = computed(() => {
  const labels = trend.value.map((item) => String(item.date || '').slice(5))
  const active = trend.value.map((item) => Number(item.activeUsers ?? item.active ?? item.users ?? 0))
  const answers = trend.value.map((item) => Number(item.answers ?? item.answerCount ?? 0))
  return {
    tooltip: { trigger: 'axis' },
    legend: { right: 0, top: 0, itemWidth: 8, itemHeight: 8, textStyle: { color: '#5b6b82', fontSize: 11 } },
    grid: { left: 8, right: 12, top: 36, bottom: 4, containLabel: true },
    xAxis: { type: 'category', data: labels, axisTick: { show: false } },
    yAxis: [
      { type: 'value', splitLine: { lineStyle: { type: 'dashed', color: '#e6ebf3' } } },
      { type: 'value', splitLine: { show: false } }
    ],
    series: [
      {
        name: '活跃用户',
        type: 'line',
        smooth: true,
        data: active,
        symbol: 'circle',
        symbolSize: 5,
        lineStyle: { width: 2.5, color: '#2f6feb' },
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
              { offset: 1, color: 'rgba(47,111,235,0)' }
            ]
          }
        }
      },
      {
        name: '作答量',
        type: 'bar',
        yAxisIndex: 1,
        barWidth: 10,
        itemStyle: { color: 'rgba(23,162,184,0.45)', borderRadius: [3, 3, 0, 0] },
        data: answers
      }
    ]
  }
})

const todoItems = computed(() => {
  const items = []
  const quality = Number(overview.value.dataQualityScore ?? 100)
  if (quality < 90) {
    items.push({
      title: '数据质量待优化',
      desc: `当前质量评分 ${quality.toFixed(1)} 分，建议运行 ETL 并检查缺失字段。`,
      action: '去处理',
      to: '/admin/data',
      tone: 'warning'
    })
  }
  items.push({
    title: '核对本学期开课与班级',
    desc: '检查课程与班级关联关系，确保学生名册可正常导入。',
    action: '课程管理',
    to: '/admin/courses',
    tone: 'info'
  })
  items.push({
    title: '审阅模型版本评测',
    desc: '确认激活版本与知识库内容，保障答疑质量。',
    action: '模型管理',
    to: '/admin/models',
    tone: 'info'
  })
  items.push({
    title: '关注学业预警学生',
    desc: '查看教师侧预警清单，必要时介入跟进。',
    action: '查看预警',
    to: '/teacher/warnings',
    tone: 'danger'
  })
  return items
})

async function load() {
  loading.value = true
  try {
    overview.value = (await fetchOverview()) || {}
  } catch {
    overview.value = {}
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.stat-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 14px;
}
.stat-card {
  display: flex;
  gap: 10px;
  padding: 14px;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: var(--radius);
  box-shadow: var(--shadow-card);
}
.stat-card__icon {
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  color: var(--brand);
  background: var(--brand-soft);
}
.stat-card--teal .stat-card__icon {
  color: var(--teal);
  background: var(--teal-soft);
}
.stat-card--purple .stat-card__icon {
  color: #7b61ff;
  background: #f0edff;
}
.stat-card--orange .stat-card__icon {
  color: #d9822b;
  background: #fdf1e2;
}
.stat-card__body {
  min-width: 0;
}
.stat-card__label {
  font-size: 11.5px;
  color: var(--muted);
  white-space: nowrap;
}
.stat-card__value {
  display: block;
  margin: 2px 0;
  font-size: 21px;
  font-weight: 750;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
.stat-card__hint {
  font-size: 11px;
  color: var(--muted);
}
.dashboard-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  gap: 14px;
  margin-bottom: 14px;
}
.chart-card {
  padding: 16px 18px 12px;
}
.card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}
.card-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
}
.card-sub {
  margin-top: 3px;
  font-size: 11.5px;
  color: var(--muted);
}
.chart-note {
  margin-top: 6px;
  font-size: 11.5px;
  color: var(--muted);
  line-height: 1.6;
}
.chart-note code {
  background: #f2f5fa;
  padding: 1px 5px;
  border-radius: 4px;
}
.status-card {
  padding: 16px 18px;
}
.status-list {
  display: grid;
  gap: 2px;
}
.status-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 0;
  border-bottom: 1px dashed var(--line);
  font-size: 12.5px;
}
.status-list li:last-child {
  border-bottom: none;
}
.status-list__label {
  color: var(--muted);
}
.status-list__value {
  color: var(--ink);
  font-weight: 600;
  text-align: right;
}
.status-actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}
.todo-card {
  padding: 16px 18px;
}
.todo-list {
  display: grid;
  gap: 4px;
}
.todo-item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 11px 4px;
  border-bottom: 1px dashed var(--line);
}
.todo-item:last-child {
  border-bottom: none;
}
.todo-item__dot {
  flex: none;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--brand);
}
.todo-item__dot--warning {
  background: var(--warning);
}
.todo-item__dot--danger {
  background: var(--danger);
}
.todo-item__body {
  flex: 1;
  min-width: 0;
}
.todo-item__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.todo-item__desc {
  font-size: 11.5px;
  color: var(--muted);
  margin-top: 2px;
}
@media (max-width: 1280px) {
  .stat-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .dashboard-grid {
    grid-template-columns: 1fr;
  }
}
@media (max-width: 640px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>