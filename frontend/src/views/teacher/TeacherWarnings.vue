<template>
  <div class="page warnings">
    <PageHeader title="学业预警" subtitle="依据掌握度与作业完成情况识别风险学生，及时跟进">
      <template #tag>
        <el-select v-model="classId" class="class-select" placeholder="选择班级" @change="onClassChange">
          <el-option v-for="item in classes" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </template>
      <el-tag v-if="rulesDirty" class="rules-dirty__tag" type="warning" effect="light" round>
        规则有未保存修改
      </el-tag>
      <el-button :disabled="!classId" :loading="exporting" @click="exportCsv">
        <el-icon><Download /></el-icon>
        导出 CSV
      </el-button>
    </PageHeader>

    <div class="grid warning-grid">
      <section class="card card--pad rules-card" v-loading="rulesLoading">
        <div class="card__head">
          <div>
            <h3 class="card__title">预警规则</h3>
            <p class="card__sub">满足任一条件即进入预警名单</p>
          </div>
        </div>
        <el-form label-position="top" class="rules-form" @submit.prevent>
          <el-form-item label="掌握度低于">
            <div class="rules-form__row">
              <el-slider
                v-model="rules.masteryThreshold"
                :min="0.2"
                :max="0.9"
                :step="0.05"
                :show-tooltip="false"
                class="rules-form__slider"
              />
              <span class="rules-form__value">{{ Math.round(rules.masteryThreshold * 100) }}%</span>
            </div>
            <div class="rules-form__hint">
              低于 {{ Math.round(rules.masteryThreshold * 100) }}% 记为中风险；低于
              {{ Math.round(highLineOf(rules.masteryThreshold) * 100) }}% 记为高风险（保存后生效）
            </div>
            <div v-if="rulesDirty" class="rules-form__dirty">
              当前生效：阈值 {{ Math.round(savedRules.masteryThreshold * 100) }}%，高风险线
              {{ Math.round(highLineOf(savedRules.masteryThreshold) * 100) }}%。上方的
              {{ Math.round(rules.masteryThreshold * 100) }}% 还没有保存，点「保存并重算」后才会按新阈值重算。
            </div>
          </el-form-item>
          <el-form-item label="连续未交作业">
            <div class="rules-form__row">
              <el-input-number v-model="rules.missingHomeworkCount" :min="0" :max="20" size="small" />
              <span class="rules-form__hint">次及以上触发预警（0 = 不按作业判断）</span>
            </div>
          </el-form-item>
          <el-form-item label="自动生成">
            <el-switch v-model="rules.autoGenerate" active-text="每次进入/每日自动重算" />
          </el-form-item>
          <el-button type="primary" plain :loading="savingRules" :disabled="!classId" @click="saveRules">
            保存并重算
          </el-button>
        </el-form>
        <div class="rules-tip">
          点「保存并重算」会立即按当前规则重扫本班：不满足条件的记录自动解除，条件变化的记录只刷新等级与原因
          （已联系的记录不会被改回未联系）；规则没改也可以点，用于学生新作答、作业过期后的重新扫描。
          学生掌握度回到阈值以上时，系统也会自动解除对应预警，不需要人工点解除。
        </div>
        <div v-if="stats" class="rules-stats">
          <div class="rules-stats__item">
            <span>未联系</span><strong>{{ stats.pending }}</strong>
          </div>
          <div class="rules-stats__item">
            <span>已联系</span><strong>{{ stats.contacted }}</strong>
          </div>
          <div class="rules-stats__item">
            <span>已解除</span><strong>{{ stats.resolved }}</strong>
          </div>
          <div class="rules-stats__item rules-stats__item--high">
            <span>高风险</span><strong>{{ stats.high }}</strong>
          </div>
        </div>
      </section>

      <section class="card warnings-card">
        <div class="warnings-card__toolbar">
          <div class="warnings-card__filters">
            <el-select v-model="filters.level" placeholder="预警级别" clearable class="filter-select" @change="reload">
              <el-option label="高" value="HIGH" />
              <el-option label="中" value="MEDIUM" />
              <el-option label="低" value="LOW" />
            </el-select>
            <el-select v-model="filters.status" placeholder="处理状态" clearable class="filter-select" @change="reload">
              <el-option label="未解除" value="OPEN" />
              <el-option label="未联系" value="PENDING" />
              <el-option label="已联系" value="CONTACTED" />
              <el-option label="已解除" value="RESOLVED" />
            </el-select>
            <span class="warnings-card__hint muted">学生达标后自动解除预警</span>
          </div>
          <el-button :loading="loading" @click="load">
            <el-icon><Refresh /></el-icon>
            刷新
          </el-button>
        </div>

        <el-table v-loading="loading" :data="rows" stripe class="data-table">
          <el-table-column label="学生" min-width="150">
            <template #default="{ row }">
              <div class="student-cell">
                <span class="student-cell__avatar">{{ initials(row.studentName) }}</span>
                <div>
                  <div class="student-cell__name">{{ row.studentName }}</div>
                  <div class="student-cell__no">{{ row.studentNo }}</div>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="级别" width="86">
            <template #default="{ row }">
              <el-tag :type="warningLevelMeta(row.level).type" size="small" effect="light">
                {{ warningLevelMeta(row.level).label }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="预警原因" min-width="220">
            <template #default="{ row }">
              <span class="reason-text">{{ row.reason }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="warningStatusMeta(row.status).type" size="small" effect="plain">
                {{ warningStatusMeta(row.status).label }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="生成时间" width="150">
            <template #default="{ row }">
              <span class="muted">{{ formatDate(row.createdAt, true) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="备注" min-width="140">
            <template #default="{ row }">
              <span class="muted note-text">{{ row.note || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" fixed="right" width="92" align="right">
            <template #default="{ row }">
              <el-button text type="primary" size="small" @click="openHandle(row)">处理</el-button>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              compact
              :title="classId ? '暂无预警记录' : '请先选择班级'"
              description="满足规则的学生会自动出现在这里。"
            />
          </template>
        </el-table>

        <div class="warnings-card__footer">
          <span class="muted">共 {{ total }} 条预警</span>
          <el-pagination
            v-model:current-page="page"
            :page-size="pageSize"
            :total="total"
            layout="prev, pager, next"
            background
            @current-change="load"
          />
        </div>
      </section>
    </div>

    <el-dialog v-model="handleVisible" title="处理预警" width="460px">
      <div v-if="activeRow" class="handle-meta">
        <span class="handle-meta__name">{{ activeRow.studentName }}</span>
        <el-tag :type="warningLevelMeta(activeRow.level).type" size="small" effect="light">
          {{ warningLevelMeta(activeRow.level).label }}级预警
        </el-tag>
        <el-tag v-if="activeRow.status === 'CONTACTED'" type="success" size="small" effect="plain">
          已联系
        </el-tag>
      </div>
      <el-form label-position="top">
        <el-form-item>
          <template #label>
            <span class="message-label">
              <span>发送给学生的消息</span>
              <el-button text type="primary" size="small" :loading="drafting" @click="generateMessage">
                {{ handleForm.message ? '换一版' : 'AI 帮我写' }}
              </el-button>
            </span>
          </template>
          <el-input
            v-model="handleForm.message"
            type="textarea"
            :rows="4"
            maxlength="200"
            show-word-limit
            placeholder="例如：这周《排序》章节掌握度偏低，建议今天完成 3 道基础练习，做完回我一条消息"
          />
          <div class="rules-form__hint">
            消息会推送到学生端「消息中心」；学生按建议练习、掌握度回到阈值以上后，这条预警会自动解除。
          </div>
        </el-form-item>
        <el-form-item v-if="activeRow && activeRow.note" label="上次联系内容">
          <span class="muted">{{ activeRow.note }}</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="handleVisible = false">取消</el-button>
        <el-button type="primary" :loading="handling" @click="submitContact">
          发送消息并标记已联系
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  contactWarning,
  draftWarningMessage,
  exportWarnings,
  fetchTeacherClasses,
  fetchWarnings,
  fetchWarningRules,
  fetchWarningStats,
  saveWarningRules
} from '@/api/teacher'
import {
  downloadBlob,
  fileFromDisposition,
  formatDate,
  initials,
  toList,
  toTotal,
  warningLevelMeta,
  warningStatusMeta
} from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const classes = ref([])
const classId = ref(null)
const loading = ref(false)
const rulesLoading = ref(false)
const savingRules = ref(false)
const exporting = ref(false)

const filters = reactive({ level: '', status: 'OPEN' })
const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 10

const rules = reactive({ masteryThreshold: 0.6, missingHomeworkCount: 3, autoGenerate: false })
// 当前已保存（生效）的规则：用于区分「滑块上的临时值」与「真正参与重算的值」
const savedRules = reactive({ masteryThreshold: 0.4, missingHomeworkCount: 2, autoGenerate: true })
const stats = ref(null)

function highLineOf(threshold) {
  return Math.max(0.15, Number(threshold || 0) - 0.1)
}

const rulesDirty = computed(() =>
  Math.abs(Number(rules.masteryThreshold) - Number(savedRules.masteryThreshold)) > 0.001 ||
  Number(rules.missingHomeworkCount) !== Number(savedRules.missingHomeworkCount) ||
  Boolean(rules.autoGenerate) !== Boolean(savedRules.autoGenerate)
)

const handleVisible = ref(false)
const activeRow = ref(null)
const handling = ref(false)
const drafting = ref(false)
const handleForm = reactive({ message: '' })

function normalizeWarning(item) {
  const level = String(item.level || item.warningLevel || 'MEDIUM').toUpperCase()
  return {
    id: item.id ?? item.warningId,
    studentName: item.studentName || item.name || '未知学生',
    studentNo: item.studentNo || item.username || '—',
    level: ['HIGH', 'MEDIUM', 'LOW'].includes(level) ? level : 'MEDIUM',
    reason:
      item.reason ||
      item.message ||
      item.description ||
      item.triggerReason ||
      '掌握度低于班级平均水平',
    status: String(item.status || 'PENDING').toUpperCase(),
    note: item.note || item.remark || '',
    createdAt: item.createdAt || item.time || item.createdTime || ''
  }
}

async function loadClasses() {
  try {
    const data = await fetchTeacherClasses()
    classes.value = toList(data)
      .map((item) => ({
        id: item.classId ?? item.id,
        name: item.className || item.name || '未命名班级'
      }))
      .filter((item) => item.id !== undefined && item.id !== null)
    if (classes.value.length) {
      classId.value = classes.value[0].id
      await Promise.all([loadRules(), load()])
    }
  } catch {
    classes.value = []
  }
}

async function load() {
  if (!classId.value) return
  loading.value = true
  try {
    const data = await fetchWarnings({
      classId: classId.value,
      page: page.value,
      size: pageSize,
      level: filters.level || undefined,
      status: filters.status || undefined
    })
    rows.value = toList(data).map(normalizeWarning)
    total.value = toTotal(data, rows.value.length)
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function reload() {
  page.value = 1
  load()
}

async function loadRules() {
  if (!classId.value) return
  rulesLoading.value = true
  try {
    const data = await fetchWarningRules(classId.value)
    if (data && typeof data === 'object') {
      const threshold = data.masteryThreshold ?? data.mastery ?? data.threshold
      if (threshold !== undefined && threshold !== null) {
        const n = Number(threshold)
        rules.masteryThreshold = n > 1 ? Math.min(0.9, n / 100) : n
      }
      const misses = data.missingHomeworkCount ?? data.consecutiveMisses ?? data.missedCount
      if (misses !== undefined && misses !== null) rules.missingHomeworkCount = Number(misses)
      if (data.autoGenerate !== undefined) rules.autoGenerate = Boolean(data.autoGenerate)
      savedRules.masteryThreshold = Number(rules.masteryThreshold)
      savedRules.missingHomeworkCount = Number(rules.missingHomeworkCount)
      savedRules.autoGenerate = Boolean(rules.autoGenerate)
    }
  } catch {
    /* 使用默认值 */
  } finally {
    rulesLoading.value = false
  }
  loadStats()
}

async function loadStats() {
  try {
    const data = await fetchWarningStats(classId.value)
    stats.value = {
      high: Number(data?.high ?? 0),
      medium: Number(data?.medium ?? 0),
      low: Number(data?.low ?? 0),
      pending: Number(data?.pending ?? 0),
      contacted: Number(data?.contacted ?? 0),
      resolved: Number(data?.resolved ?? 0)
    }
  } catch {
    stats.value = null
  }
}

async function saveRules() {
  if (!classId.value) {
    ElMessage.warning('请先选择班级')
    return
  }
  savingRules.value = true
  try {
    const result = await saveWarningRules(classId.value, {
      masteryThreshold: Number(rules.masteryThreshold),
      missingHomeworkCount: Number(rules.missingHomeworkCount),
      autoGenerate: Boolean(rules.autoGenerate)
    })
    savedRules.masteryThreshold = Number(rules.masteryThreshold)
    savedRules.missingHomeworkCount = Number(rules.missingHomeworkCount)
    savedRules.autoGenerate = Boolean(rules.autoGenerate)
    const created = Number(result?.created ?? 0)
    const updated = Number(result?.updated ?? 0)
    const resolved = Number(result?.resolved ?? 0)
    if (result && created + updated + resolved === 0) {
      ElMessage.info(
        `规则已保存，扫描 ${result.scanned ?? 0} 人：按当前规则没有新增或变更的预警（现有记录已与最新掌握度一致）`
      )
    } else {
      ElMessage.success(
        `规则已保存并重算：扫描 ${result?.scanned ?? '—'} 人，新增 ${created} 条，更新 ${updated} 条，解除 ${resolved} 条`
      )
    }
    reload()
    loadStats()
  } catch {
    /* 拦截器提示 */
  } finally {
    savingRules.value = false
  }
}

async function exportCsv() {
  exporting.value = true
  try {
    const response = await exportWarnings(classId.value)
    const filename = fileFromDisposition(response.headers, `warnings-${Date.now()}.csv`)
    downloadBlob(response.data, filename)
    ElMessage.success('导出已开始')
  } catch {
    /* 拦截器提示 */
  } finally {
    exporting.value = false
  }
}

function openHandle(row) {
  activeRow.value = row
  handleForm.message = ''
  handleVisible.value = true
  generateMessage()
}

/** 一键让大模型根据预警原因写一条给学生看的提醒；失败时后端回退模板。 */
async function generateMessage() {
  if (!activeRow.value) return
  drafting.value = true
  try {
    const data = await draftWarningMessage(activeRow.value.id)
    if (data?.message) handleForm.message = data.message
    if (data?.degraded) ElMessage.info('大模型暂时不可用，已填入模板文案，可直接改完发送')
  } catch {
    /* 拦截器提示 */
  } finally {
    drafting.value = false
  }
}

async function submitContact() {
  if (!activeRow.value) return
  const message = handleForm.message.trim()
  if (!message) {
    ElMessage.warning('请先写一条要发给学生的消息')
    return
  }
  handling.value = true
  try {
    const result = await contactWarning(activeRow.value.id, message)
    ElMessage.success(
      result?.notified
        ? '消息已发送到学生端消息中心，预警标记为「已联系」'
        : '预警已标记为「已联系」'
    )
    handleVisible.value = false
    reload()
    loadStats()
  } catch {
    /* 拦截器提示 */
  } finally {
    handling.value = false
  }
}

function onClassChange() {
  page.value = 1
  loadRules()
  load()
}

onMounted(loadClasses)
</script>

<style scoped>
.class-select {
  width: 190px;
}
.warning-grid {
  grid-template-columns: 300px minmax(0, 1fr);
  align-items: start;
}
.warning-grid .card {
  margin-bottom: 0;
}
.rules-form__row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}
.rules-form__slider {
  flex: 1;
}
.rules-form__value {
  font-size: 13px;
  font-weight: 650;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
  min-width: 34px;
  text-align: right;
}
.rules-form__hint {
  margin-left: 8px;
  font-size: 13px;
  color: var(--muted-2);
}
.message-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
}
.rules-form__dirty {
  margin-top: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  background: #fff8ec;
  border: 1px solid #f7e2b8;
  color: #8a5a12;
  font-size: 13px;
  line-height: 1.6;
}
.rules-dirty__tag {
  margin-right: 4px;
}
.rules-dirty__tag :deep(.el-tag__content) {
  font-size: 13px;
}
.rules-tip {
  margin-top: 14px;
  padding: 10px 11px;
  border-radius: 9px;
  background: var(--surface-2);
  border: 1px dashed #e3eaf5;
  font-size: 13px;
  line-height: 1.75;
  color: var(--muted-2);
}
.rules-stats {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  margin-top: 12px;
}
.rules-stats__item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  border-radius: 9px;
  border: 1px solid var(--line);
  background: var(--surface-2);
  font-size: 13px;
  color: var(--muted);
}
.rules-stats__item strong {
  font-size: 13px;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
.rules-stats__item--high strong {
  color: var(--danger);
}
.rules-stats__item--medium strong {
  color: var(--warning);
}
.rules-stats__item--low strong {
  color: var(--brand);
}
.warnings-card {
  padding: 0;
  overflow: hidden;
}
.warnings-card__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 13px 16px;
  border-bottom: 1px solid var(--line);
  flex-wrap: wrap;
}
.warnings-card__filters {
  display: flex;
  gap: 9px;
  flex-wrap: wrap;
  align-items: center;
}
.warnings-card__hint {
  font-size: 13px;
}
.filter-select {
  width: 130px;
}
.warnings-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  border-top: 1px solid var(--line);
}
.student-cell {
  display: flex;
  align-items: center;
  gap: 9px;
}
.student-cell__avatar {
  width: 26px;
  height: 26px;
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
.reason-text {
  font-size: 13px;
  line-height: 1.6;
  color: #4b5565;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.note-text {
  font-size: 13px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.handle-meta {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-bottom: 14px;
}
.handle-meta__name {
  font-size: 14px;
  font-weight: 650;
  color: var(--ink);
}
@media (max-width: 1100px) {
  .warning-grid {
    grid-template-columns: 1fr;
  }
}
</style>
