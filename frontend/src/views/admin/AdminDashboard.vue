<template>
  <div class="page admin-dashboard">
    <PageHeader campus title="平台总览" :subtitle="today + ' · 平台运行与教学数据'">
      <el-button type="primary" @click="router.push('/admin/reports')">
        <el-icon><Download /></el-icon>报表导出
      </el-button>
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>刷新数据
      </el-button>
    </PageHeader>

    <div class="stat-grid">
      <StatCard v-for="card in statCards" :key="card.key"
        :label="card.label" :value="overview[card.key]" :icon="card.icon" :tone="card.tone" />
    </div>

    <div class="dashboard-grid">
      <section v-if="trend.length" class="card chart-card">
        <div class="card-head">
          <div>
            <h3 class="card-title">近 7 天活跃趋势</h3>
            <p class="card-sub">平台日活用户与作答量</p>
          </div>
          <el-tag size="small" effect="plain" round>近 7 天</el-tag>
        </div>
        <BaseChart :option="trendOption" height="260px" />
      </section>
      <section v-else class="card card--pad">
        <div class="card__head">
          <div>
            <h3 class="card__title">教学活动</h3>
            <p class="card__sub">平台累计作答、答疑与当前预警</p>
          </div>
          <el-button text type="primary" @click="router.push('/admin/audit')">
            审计日志 <el-icon><ArrowRight /></el-icon>
          </el-button>
        </div>
        <div class="activity">
          <div v-for="item in activity" :key="item.key">
            <span>{{ item.label }}</span>
            <strong>{{ formatNumber(overview[item.key]) }}</strong>
          </div>
        </div>
        <h3 class="recent-title">最近操作</h3>
        <ul v-if="overview.recentAudit?.length" class="status-list">
          <li v-for="log in overview.recentAudit.slice(0, 4)" :key="log.id">
            <strong>{{ auditActor(log) }}</strong>
            <span>{{ actionMeta(log.action).label }}</span>
            <time class="muted">{{ formatDate(log.createdAt, true) }}</time>
          </li>
        </ul>
        <p v-else class="muted">暂无操作记录</p>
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
            <span class="status-list__value">{{ overview.model?.version || overview.activeModel || '未配置' }}</span>
          </li>
          <li>
            <span class="status-list__label">数据质量评分</span>
            <span class="status-list__value">
              {{ qualityScore != null ? qualityScore + ' 分' : '待检测' }}
            </span>
          </li>
          <li>
            <span class="status-list__label">最近 ETL</span>
            <span class="status-list__value">{{ lastEtlAt ? formatDate(lastEtlAt, true) : '尚未运行' }}</span>
          </li>
          <li>
            <span class="status-list__label">知识库条目</span>
            <span class="status-list__value">{{ formatNumber(overview.kbChunks) }}</span>
          </li>
          <li>
            <span class="status-list__label">知识点数量</span>
            <span class="status-list__value">{{ formatNumber(overview.knowledgePoints) }}</span>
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
          <h3 class="card-title">管理快捷入口</h3>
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
import { actionMeta } from '@/utils/audit'
import StatCard from '@/components/StatCard.vue'
import BaseChart from '@/components/BaseChart.vue'
import PageHeader from '@/components/PageHeader.vue'

const router = useRouter()
const overview = ref({})
const loading = ref(false)
const today = new Date().toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', day: 'numeric' })

const trend = computed(() => toList(overview.value.trend))

function auditActor(log) {
  if (log.username && log.username !== 'anonymous') return log.username
  if (log.action === 'LOGIN' && /^app_user:\d+$/.test(log.target)) {
    return '账号 #' + log.target.split(':')[1]
  }
  return '未记录账号'
}

const statCards = [
  { key: 'users', label: '用户总数', icon: 'User', tone: 'brand' },
  { key: 'students', label: '学生人数', icon: 'Reading', tone: 'success' },
  { key: 'teachers', label: '教师人数', icon: 'DataBoard', tone: 'purple' },
  { key: 'courses', label: '课程数量', icon: 'Collection', tone: 'warning' },
  { key: 'classes', label: '班级数量', icon: 'School', tone: 'brand' },
  { key: 'exercises', label: '题目总量', icon: 'EditPen', tone: 'success' }
]
const activity = [
  { key: 'answers', label: '累计作答' },
  { key: 'qaCount', label: '累计答疑' },
  { key: 'warnings', label: '未解除预警' }
]
const qualityScore = computed(() => {
  const quality = overview.value.dataQuality
  if (!quality?.batchNo || quality.qualityScore == null) return overview.value.dataQualityScore
  return Number((quality.qualityScore * 100).toFixed(1))
})
const lastEtlAt = computed(() => overview.value.dataQuality?.createdAt || overview.value.lastEtlAt)

const trendOption = computed(() => {
  const labels = trend.value.map((item) => String(item.date || '').slice(5))
  const active = trend.value.map((item) => Number(item.activeUsers ?? item.active ?? item.users ?? 0))
  const answers = trend.value.map((item) => Number(item.answers ?? item.answerCount ?? 0))
  return {
    tooltip: { trigger: 'axis' },
    legend: { right: 0, top: 0, itemWidth: 8, itemHeight: 8, textStyle: { color: '#706357', fontSize: 13 } },
    grid: { left: 8, right: 12, top: 36, bottom: 4, containLabel: true },
    xAxis: { type: 'category', data: labels, axisTick: { show: false } },
    yAxis: [
      { type: 'value', splitLine: { lineStyle: { type: 'dashed', color: '#ece4d8' } } },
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
              { offset: 1, color: 'rgba(225, 94, 23,0)' }
            ]
          }
        }
      },
      {
        name: '作答量',
        type: 'bar',
        yAxisIndex: 1,
        barWidth: 10,
        itemStyle: { color: 'rgba(39,138,109,0.45)', borderRadius: [3, 3, 0, 0] },
        data: answers
      }
    ]
  }
})

const todoItems = computed(() => {
  const items = []
  const quality = Number(qualityScore.value ?? 100)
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
    title: '汇总学业预警',
    desc: '导出预警记录，查看各班级的处理进度。',
    action: '报表导出',
    to: '/admin/reports',
    tone: 'warning'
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
.stat-grid :deep(.stat-card__icon) {
  width: 32px;
  height: 32px;
  top: 12px;
  right: 12px;
  border-radius: 10px;
}
.activity {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  padding: 16px 0;
  background: var(--surface-2);
  border-radius: var(--radius);
  text-align: center;
  font-size: 14px;
  color: var(--muted);
}
.activity > div + div { border-left: 1px solid var(--line); }
.activity strong {
  display: block;
  font-size: 26px;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
.activity > div:last-child strong { color: var(--danger); }
.recent-title { font-size: 16px; margin: 14px 0 4px; }
.status-list time { margin-left: auto; }
.dashboard-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.75fr) minmax(340px, 1fr);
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
  font-size: 18px;
  font-weight: 700;
  color: var(--ink);
}
.card-sub {
  margin-top: 3px;
  font-size: 14px;
  color: var(--muted);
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
  font-size: 14px;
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
  font-size: 14px;
  font-weight: 600;
  color: var(--ink);
}
.todo-item__desc {
  font-size: 14px;
  color: var(--muted);
  margin-top: 2px;
}
@media (max-width: 1170px) {
  .stat-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 900px) {
  .dashboard-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
@media (max-width: 640px) {
  .activity { font-size: 13px; }
  .activity strong { font-size: 20px; }
  .status-list li { flex-wrap: wrap; }
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>