<template>
  <div class="page admin-data">
    <PageHeader title="数据质量与运维" subtitle="监控数据完整性，运行 ETL 并导出标准化数据">
      <template #tag>
        <el-tag effect="plain" round>
          最近 ETL：{{ quality.lastEtlAt ? formatDate(quality.lastEtlAt, true) : '尚未运行' }}
        </el-tag>
      </template>
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
      <el-button type="primary" :loading="etlRunning" @click="startEtl">
        <el-icon><MagicStick /></el-icon>
        立即运行 ETL
      </el-button>
    </PageHeader>

    <div v-loading="loading" class="data-grid">
      <section class="card score-card">
        <div class="score-card__head">
          <h3 class="card__title">数据质量分</h3>
          <p class="card__sub">最近一次清洗中，有效作答占全部作答的比例</p>
        </div>
        <div v-if="quality.checked" class="score-card__body">
          <el-progress
            type="dashboard"
            :percentage="quality.score"
            :width="150"
            :stroke-width="10"
            :color="scoreColor"
          >
            <template #default="{ percentage }">
              <span class="score-card__value">{{ percentage }}</span>
              <span class="score-card__label">{{ scoreLabel }}</span>
            </template>
          </el-progress>
          <div class="score-card__meta">
            <div class="score-meta-row">
              <span class="muted">有效作答</span>
              <strong>{{ quality.valid }} / {{ quality.total }}</strong>
            </div>
            <div class="score-meta-row">
              <span class="muted">问题类型</span>
              <strong :class="{ 'is-danger': issues.length > 0 }">{{ issues.length }}</strong>
            </div>
            <div class="score-meta-row">
              <span class="muted">近期清洗批次</span>
              <strong>{{ etlTasks.length }}</strong>
            </div>
            <el-alert
              v-if="quality.score < 90"
              class="score-card__alert"
              type="warning"
              :closable="false"
              show-icon
              title="存在影响分析准确性的数据问题"
            />
          </div>
        </div>
        <EmptyState v-else compact :title="failed ? '暂时无法读取检测结果' : '尚未检测'"
          :description="failed ? '请稍后刷新页面。' : '运行 ETL 后可查看质量分和异常记录。'" />
      </section>

      <section class="card export-card">
        <div class="export-card__head">
          <h3 class="card__title">数据导出</h3>
          <p class="card__sub">导出为标准 CSV，可用于线下分析或备份</p>
        </div>
        <div class="export-list">
          <div v-for="item in exportTypes" :key="item.value" class="export-item">
            <span class="export-item__icon" :style="{ background: item.bg, color: item.color }">
              <el-icon :size="16"><component :is="item.icon" /></el-icon>
            </span>
            <div class="export-item__body">
              <strong>{{ item.label }}</strong>
              <small>{{ item.desc }}</small>
            </div>
            <el-button
              size="small"
              plain
              :loading="exporting === item.value"
              @click="runExport(item)"
            >
              导出
            </el-button>
          </div>
        </div>
      </section>
    </div>

    <div v-if="quality.checked" class="data-grid data-grid--main">
      <section class="card dimension-card">
        <div class="dimension-card__head">
          <div>
            <h3 class="card__title">{{ dimensions.length ? '质量维度' : '清洗规则' }}</h3>
            <p v-if="dimensions.length" class="card__sub">得分低于 90 的维度建议优先修复</p>
          </div>
        </div>
        <div v-if="dimensions.length" class="dimension-list">
          <div v-for="item in dimensions" :key="item.key" class="dimension-item">
            <div class="dimension-item__top">
              <span class="dimension-item__name">{{ item.label }}</span>
              <span class="dimension-item__score" :style="{ color: scoreColorOf(item.score) }">
                {{ item.score }}<em>分</em>
              </span>
            </div>
            <el-progress
              :percentage="item.score"
              :stroke-width="6"
              :show-text="false"
              :color="scoreColorOf(item.score)"
            />
            <p class="dimension-item__desc">{{ item.desc }}</p>
          </div>
        </div>
        <ul v-else-if="quality.rules.length" class="rules">
          <li v-for="rule in quality.rules" :key="rule">{{ rule }}</li>
        </ul>
        <EmptyState v-else compact title="本次清洗没有规则明细" />
      </section>

      <section class="card issues-card">
        <div class="issues-card__head">
          <div>
            <h3 class="card__title">数据问题</h3>
            <p class="card__sub">按类型查看异常记录，修复后可重新运行 ETL</p>
          </div>
          <el-tag :type="issues.length ? 'danger' : 'success'" effect="light" size="small">
            {{ issues.length ? `${issues.length} 项待处理` : '暂无问题' }}
          </el-tag>
        </div>
        <div v-if="issues.length" class="issue-list">
          <div v-for="(issue, index) in issues" :key="index" class="issue-item">
            <el-tag
              :type="severityMeta(issue.severity).type"
              size="small"
              effect="light"
              class="issue-item__tag"
            >
              {{ severityMeta(issue.severity).label }}
            </el-tag>
            <div class="issue-item__body">
              <p class="issue-item__message">{{ issue.message || issue.description || issue.type }}</p>
              <p class="issue-item__meta">
                <span v-if="issue.table || issue.target">对象：{{ issue.table || issue.target }}</span>
                <span v-if="issue.count !== undefined && issue.count !== null">影响记录：{{ issue.count }}</span>
              </p>
            </div>
          </div>
        </div>
        <EmptyState v-else compact title="数据状态良好" description="当前没有检测到孤立记录、缺失字段或异常值。" />
      </section>
    </div>

    <section class="card etl-card">
      <div class="etl-card__head">
        <div>
          <h3 class="card__title">ETL 运行记录</h3>
          <p class="card__sub">清洗重复作答、重算掌握度并刷新统计快照</p>
        </div>
      </div>
      <el-table :data="etlTasks" stripe>
        <el-table-column prop="taskId" label="任务 ID" width="155">
          <template #default="{ row }">{{ row.taskId || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="etlStatusMeta(row.status).type" size="small" effect="light">
              {{ etlStatusMeta(row.status).label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="处理记录" width="120">
          <template #default="{ row }">
            <span class="muted">{{ row.processed ?? row.count ?? '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="110">
          <template #default="{ row }">
            <span class="muted">{{ row.durationMs ? formatDuration(Math.round(row.durationMs / 1000)) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="记录时间" width="170">
          <template #default="{ row }">
            <span class="muted">{{ formatDate(row.startedAt || row.createdAt, true) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="message" label="说明" min-width="200">
          <template #default="{ row }">
            <span class="muted">{{ row.message || row.error || '—' }}</span>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState compact title="暂无 ETL 记录" description="点击右上角「立即运行 ETL」开始第一次清洗。" />
        </template>
      </el-table>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { exportAdminData, fetchDataQuality, fetchQualityHistory, runEtl } from '@/api/admin'
import {
  downloadBlob,
  fileFromDisposition,
  formatDate,
  formatDuration,
  toList
} from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const loading = ref(false)
const failed = ref(false)
const exporting = ref('')
const etlRunning = ref(false)

const quality = ref({
  score: 0,
  lastEtlAt: '',
  dimensions: [],
  issues: [],
  etlTasks: []
})

const dimensions = computed(() => quality.value.dimensions)
const issues = computed(() => quality.value.issues)
const etlTasks = computed(() => quality.value.etlTasks)
const scoreLabel = computed(() => {
  const score = quality.value.score
  if (score >= 95) return '优秀'
  if (score >= 90) return '良好'
  if (score >= 75) return '一般'
  return '较差'
})

const exportTypes = [
  {
    value: 'answers',
    label: '作答明细',
    desc: '含学生、题目、答案、对错与作答时长',
    icon: 'EditPen',
    color: '#e26925',
    bg: '#fff0dd'
  },
  {
    value: 'mastery',
    label: '掌握度快照',
    desc: '学生 × 知识点的掌握度与状态',
    icon: 'DataAnalysis',
    color: '#268c72',
    bg: '#e7f5ef'
  },
  {
    value: 'warnings',
    label: '预警记录',
    desc: '预警级别、原因、处理状态与备注',
    icon: 'Warning',
    color: '#d99420',
    bg: '#fff2d6'
  }
]

const DIMENSION_LABELS = {
  completeness: '完整性',
  consistency: '一致性',
  accuracy: '准确性',
  timeliness: '时效性',
  validity: '有效性',
  uniqueness: '唯一性'
}

function scoreColorOf(score) {
  const num = Number(score)
  if (!Number.isFinite(num)) return '#d8cdbf'
  if (num >= 90) return '#268c72'
  if (num >= 75) return '#e26925'
  if (num >= 60) return '#d99420'
  return '#da5045'
}

const scoreColor = computed(() => scoreColorOf(quality.value.score))

function severityMeta(severity) {
  const value = String(severity || '').toUpperCase()
  if (value === 'HIGH' || value === 'ERROR' || value === 'CRITICAL') return { label: '严重', type: 'danger' }
  if (value === 'MEDIUM' || value === 'WARN' || value === 'WARNING') return { label: '警告', type: 'warning' }
  return { label: '提示', type: 'info' }
}

function etlStatusMeta(status) {
  const value = String(status || '').toUpperCase()
  if (value === 'SUCCESS' || value === 'COMPLETED' || value === 'DONE') return { label: '成功', type: 'success' }
  if (value === 'RUNNING' || value === 'PROCESSING') return { label: '运行中', type: 'primary' }
  if (value === 'FAILED' || value === 'ERROR') return { label: '失败', type: 'danger' }
  return { label: status || '未知', type: 'info' }
}

function normalizeQuality(data, history) {
  const raw = data || {}
  const dimSource = toList(
    raw.dimensions || raw.checks || raw.qualityDimensions || raw.items
  )
  const dimensions = dimSource.map((item, index) => {
    const key = String(item.key || item.code || item.name || item.dimension || `dim-${index}`)
    const label = item.label || item.title || DIMENSION_LABELS[key.toLowerCase()] || item.name || key
    let score = Number(
      item.score ?? item.value ?? item.percentage ?? item.rate ?? item.quality
    )
    if (!Number.isFinite(score)) score = 0
    if (score <= 1 && score > 0) score = Math.round(score * 100)
    score = Math.max(0, Math.min(100, Math.round(score)))
    return {
      key,
      label,
      score,
      desc: item.description || item.desc || item.message || ''
    }
  })

  const issues = toList(raw.issues || raw.problems || raw.anomalies).map((item) => ({
    ...item,
    severity: item.severity || item.level,
    message: item.message || item.description,
    count: item.count ?? item.affected ?? item.total
  }))

  const report = raw.report || {}
  if (!issues.length) {
    const categories = { missing: '作答内容缺失', duplicate: '重复提交', abnormal: '作答时长异常', orphan: '找不到对应学生或题目' }
    for (const [key, message] of Object.entries(categories)) {
      const count = report[key] ?? raw[key]
      if (count > 0) issues.push({ severity: 'WARN', message, count })
    }
  }
  const batches = toList(history || raw.etlTasks || raw.tasks || raw.etlHistory || raw.history)
  const etlTasks = (batches.length ? batches : raw.batchNo ? [raw] : []).map((item) => ({
    ...item,
    taskId: item.batchNo ?? item.taskId ?? item.id,
    status: item.status || (item.batchNo ? 'DONE' : ''),
    processed: item.processed ?? item.total,
    message: item.message || (item.valid != null ? '有效作答 ' + item.valid + ' 条' : ''),
    durationMs: item.durationMs ?? (item.batchNo === raw.batchNo ? report.durationMs : null),
    startedAt: item.startedAt || item.startTime || item.createdAt
  }))

  let score = Number(raw.qualityScore ?? raw.score ?? raw.dataQualityScore ?? raw.overallScore)
  if (!Number.isFinite(score)) {
    score = dimensions.length
      ? Math.round(dimensions.reduce((sum, item) => sum + item.score, 0) / dimensions.length)
      : 0
  }
  if (score <= 1 && score > 0) score *= 100

  return {
    total: raw.total,
    valid: raw.valid,
    checked: Boolean(raw.batchNo || raw.lastEtlAt || raw.score != null || dimensions.length),
    rules: toList(report.rules),
    score: Math.max(0, Math.min(100, Math.round(score * 10) / 10)),
    lastEtlAt: raw.createdAt || raw.lastEtlAt || raw.lastRunAt || etlTasks[0]?.startedAt || '',
    dimensions,
    issues,
    etlTasks
  }
}

async function load() {
  loading.value = true
  try {
    failed.value = false
    const [data, history] = await Promise.all([fetchDataQuality(), fetchQualityHistory().catch(() => null)])
    quality.value = normalizeQuality(data, history)
  } catch {
    failed.value = true
    quality.value = normalizeQuality(null)
  } finally {
    loading.value = false
  }
}

async function startEtl() {
  try {
    await ElMessageBox.confirm(
      '将重新清洗作答数据并重算全部掌握度，预计耗时数十秒。运行期间部分统计可能短暂不一致，是否继续？',
      '运行 ETL',
      { type: 'warning', confirmButtonText: '开始运行', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  etlRunning.value = true
  try {
    const data = await runEtl()
    ElMessage.success(data?.status === 'DONE' ? '数据清洗完成' : 'ETL 已启动')
    await load()
  } catch {
    /* 拦截器提示 */
  } finally {
    etlRunning.value = false
  }
}

async function runExport(item) {
  exporting.value = item.value
  try {
    const response = await exportAdminData(item.value)
    const filename = fileFromDisposition(response.headers, `${item.value}-${Date.now()}.csv`)
    downloadBlob(response.data, filename)
    ElMessage.success('导出已开始下载')
  } catch {
    /* 拦截器提示 */
  } finally {
    exporting.value = ''
  }
}

onMounted(load)
</script>

<style scoped>
.rules { padding-left: 20px; color: var(--ink-2); line-height: 2; }
.rules li::marker { color: var(--brand); }
.data-grid {
  display: grid;
  grid-template-columns: minmax(340px, 1fr) minmax(340px, 1fr);
  gap: 14px;
  margin-bottom: 14px;
}
.data-grid--main {
  grid-template-columns: minmax(360px, 0.9fr) minmax(380px, 1.1fr);
  align-items: start;
}
.score-card,
.export-card,
.dimension-card,
.issues-card {
  padding: 17px 19px;
}
.score-card__head,
.export-card__head,
.dimension-card__head,
.issues-card__head,
.etl-card__head {
  margin-bottom: 12px;
}
.score-card__body {
  display: flex;
  align-items: center;
  gap: 18px;
}
.score-card__value {
  display: block;
  font-size: 30px;
  font-weight: 700;
  color: var(--ink);
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}
.score-card__label {
  display: block;
  margin-top: 2px;
  font-size: 13px;
  color: var(--muted);
}
.score-card__meta {
  flex: 1;
  display: grid;
  gap: 9px;
}
.score-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
}
.score-meta-row strong {
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
.score-meta-row strong.is-danger {
  color: var(--danger);
}
.score-card__alert {
  border-radius: 8px;
  padding: 7px 10px;
}
.export-list {
  display: grid;
  gap: 9px;
}
.export-item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 10px 11px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fdfefe;
}
.export-item__icon {
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  display: grid;
  place-items: center;
}
.export-item__body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.export-item__body strong {
  font-size: 13px;
  color: var(--ink);
}
.export-item__body small {
  font-size: 13px;
  color: var(--muted);
}
.dimension-list {
  display: grid;
  gap: 14px;
}
.dimension-item__top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 5px;
}
.dimension-item__name {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.dimension-item__score {
  font-size: 14px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.dimension-item__score em {
  font-size: 10px;
  font-style: normal;
  color: var(--muted);
  margin-left: 1px;
}
.dimension-item__desc {
  margin: 5px 0 0;
  font-size: 13px;
  color: var(--muted);
  line-height: 1.6;
}
.issue-list {
  display: grid;
  gap: 9px;
  max-height: 330px;
  overflow: auto;
}
.issue-item {
  display: flex;
  gap: 10px;
  padding: 9px 10px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: #fff;
}
.issue-item__tag {
  flex: none;
  margin-top: 1px;
}
.issue-item__message {
  margin: 0;
  font-size: 13px;
  color: var(--ink);
  line-height: 1.55;
}
.issue-item__meta {
  margin: 4px 0 0;
  display: flex;
  gap: 12px;
  font-size: 13px;
  color: var(--muted);
}
.etl-card {
  padding: 0;
  overflow: hidden;
}
.etl-card__head {
  padding: 15px 16px;
  margin: 0;
  border-bottom: 1px solid var(--line);
}
@media (max-width: 1100px) {
  .data-grid,
  .data-grid--main {
    grid-template-columns: 1fr;
  }
  .score-card__body {
    flex-wrap: wrap;
  }
}
</style>