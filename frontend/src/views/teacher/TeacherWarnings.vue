<template>
  <div class="page warnings">
    <PageHeader title="学业预警" subtitle="依据掌握度与作业完成情况识别风险学生，及时跟进">
      <template #tag>
        <el-select v-model="classId" class="class-select" placeholder="选择班级" @change="onClassChange">
          <el-option v-for="item in classes" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </template>
      <el-button type="primary" :disabled="!classId" :loading="generating" @click="batchGenerate">
        <el-icon><MagicStick /></el-icon>
        批量生成
      </el-button>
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
              <el-slider v-model="rules.masteryThreshold" :min="0.2" :max="0.9" :step="0.05" class="rules-form__slider" />
              <span class="rules-form__value">{{ Math.round(rules.masteryThreshold * 100) }}%</span>
            </div>
          </el-form-item>
          <el-form-item label="连续未交作业次数">
            <el-input-number v-model="rules.consecutiveMisses" :min="1" :max="10" size="small" />
            <span class="rules-form__hint">次及以上</span>
          </el-form-item>
          <el-form-item label="自动生成">
            <el-switch v-model="rules.autoGenerate" active-text="每日自动检测" />
          </el-form-item>
          <el-button type="primary" plain :loading="savingRules" :disabled="!classId" @click="saveRules">
            保存规则
          </el-button>
        </el-form>
        <div class="rules-tip">
          规则保存后仅影响后续生成的预警记录，历史记录不受影响。当前后端规则字段未在契约中细化，
          这里按「掌握度阈值 / 连续未交次数 / 自动生成」提交。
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
              <el-option
                v-for="(meta, key) in WARNING_STATUS_META"
                :key="key"
                :label="meta.label"
                :value="key"
              />
            </el-select>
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
          <el-table-column label="操作" width="92" align="right">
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

    <el-dialog v-model="handleVisible" title="处理预警" width="420px">
      <div v-if="activeRow" class="handle-meta">
        <span class="handle-meta__name">{{ activeRow.studentName }}</span>
        <el-tag :type="warningLevelMeta(activeRow.level).type" size="small" effect="light">
          {{ warningLevelMeta(activeRow.level).label }}级预警
        </el-tag>
      </div>
      <el-form label-position="top">
        <el-form-item label="处理状态">
          <el-radio-group v-model="handleForm.status">
            <el-radio-button value="PENDING">待处理</el-radio-button>
            <el-radio-button value="FOLLOWED">已关注</el-radio-button>
            <el-radio-button value="CONTACTED">已联系</el-radio-button>
            <el-radio-button value="RESOLVED">已解除</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="跟进备注">
          <el-input
            v-model="handleForm.note"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="例如：已电话沟通，学生承诺本周补齐作业"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="handleVisible = false">取消</el-button>
        <el-button type="primary" :loading="handling" @click="submitHandle">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  exportWarnings,
  fetchTeacherClasses,
  fetchWarnings,
  fetchWarningRules,
  generateWarnings,
  saveWarningRules,
  updateWarning
} from '@/api/teacher'
import {
  downloadBlob,
  fileFromDisposition,
  formatDate,
  initials,
  toList,
  toTotal,
  WARNING_STATUS_META,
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
const generating = ref(false)
const exporting = ref(false)

const filters = reactive({ level: '', status: '' })
const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 10

const rules = reactive({ masteryThreshold: 0.6, consecutiveMisses: 3, autoGenerate: false })

const handleVisible = ref(false)
const activeRow = ref(null)
const handling = ref(false)
const handleForm = reactive({ status: 'FOLLOWED', note: '' })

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
      const misses = data.consecutiveMisses ?? data.missedCount ?? data.missCount
      if (misses !== undefined && misses !== null) rules.consecutiveMisses = Number(misses)
      if (data.autoGenerate !== undefined) rules.autoGenerate = Boolean(data.autoGenerate)
    }
  } catch {
    /* 使用默认值 */
  } finally {
    rulesLoading.value = false
  }
}

async function saveRules() {
  if (!classId.value) {
    ElMessage.warning('请先选择班级')
    return
  }
  savingRules.value = true
  try {
    await saveWarningRules(classId.value, {
      masteryThreshold: Number(rules.masteryThreshold),
      consecutiveMisses: Number(rules.consecutiveMisses),
      autoGenerate: Boolean(rules.autoGenerate)
    })
    ElMessage.success('预警规则已保存')
  } catch {
    /* 拦截器提示 */
  } finally {
    savingRules.value = false
  }
}

async function batchGenerate() {
  if (!classId.value) {
    ElMessage.warning('请先选择班级')
    return
  }
  try {
    await ElMessageBox.confirm(
      '将按当前规则扫描班级学生并生成预警记录，是否继续？',
      '批量生成预警',
      { type: 'warning', confirmButtonText: '开始生成', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  generating.value = true
  try {
    await generateWarnings(classId.value)
    ElMessage.success('批量生成完成')
    reload()
  } catch {
    ElMessage.warning('后端暂未提供批量生成接口（POST /teacher/warnings/generate），请先手动触发或补充接口')
  } finally {
    generating.value = false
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
  handleForm.status = ['PENDING', 'FOLLOWED', 'CONTACTED', 'RESOLVED'].includes(row.status)
    ? row.status
    : 'FOLLOWED'
  handleForm.note = row.note || ''
  handleVisible.value = true
}

async function submitHandle() {
  if (!activeRow.value) return
  handling.value = true
  try {
    await updateWarning(activeRow.value.id, {
      status: handleForm.status,
      note: handleForm.note
    })
    ElMessage.success('预警状态已更新')
    handleVisible.value = false
    load()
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
  font-size: 12px;
  font-weight: 650;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
  min-width: 34px;
  text-align: right;
}
.rules-form__hint {
  margin-left: 8px;
  font-size: 11.5px;
  color: var(--muted-2);
}
.rules-tip {
  margin-top: 14px;
  padding: 10px 11px;
  border-radius: 9px;
  background: #f8fafd;
  border: 1px dashed #e3eaf5;
  font-size: 11px;
  line-height: 1.75;
  color: var(--muted-2);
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
  font-size: 10.5px;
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
.reason-text {
  font-size: 12px;
  line-height: 1.6;
  color: #4b5565;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.note-text {
  font-size: 11.5px;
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