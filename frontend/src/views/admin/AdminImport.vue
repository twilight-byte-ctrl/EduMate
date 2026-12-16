<template>
  <div class="page admin-import">
    <PageHeader title="数据导入" subtitle="批量导入学生名册、作答记录、题库与知识库切片">
      <template #tag>
        <el-tag effect="plain" round>CSV / XLSX，单文件 ≤ 10MB</el-tag>
      </template>
      <el-button type="primary" plain @click="downloadTemplate">
        <el-icon><Download /></el-icon>
        下载名册模板
      </el-button>
    </PageHeader>

    <div class="import-grid">
      <section class="card import-card">
        <div class="import-card__head">
          <h3 class="card__title">选择导入类型</h3>
          <p class="card__sub">不同数据类型对应不同的模板列，请按提示准备文件</p>
        </div>
        <div class="type-list">
          <button
            v-for="item in importTypes"
            :key="item.value"
            type="button"
            class="type-item"
            :class="{ 'is-active': type === item.value }"
            @click="type = item.value"
          >
            <span class="type-item__icon">
              <el-icon :size="17"><component :is="item.icon" /></el-icon>
            </span>
            <span class="type-item__body">
              <strong>{{ item.label }}</strong>
              <small>{{ item.hint }}</small>
            </span>
            <el-icon v-if="type === item.value" class="type-item__check"><CircleCheckFilled /></el-icon>
          </button>
        </div>
        <el-alert
          class="type-tip"
          type="info"
          :closable="false"
          show-icon
          :title="currentType.hint"
          :description="currentType.desc"
        />
      </section>

      <section class="card upload-card">
        <div class="import-card__head">
          <h3 class="card__title">上传文件</h3>
          <p class="card__sub">支持拖拽上传；首行为表头，编码建议 UTF-8</p>
        </div>

        <el-upload
          v-model:file-list="fileList"
          drag
          :auto-upload="false"
          :limit="1"
          accept=".csv,.xlsx,.xls"
          :on-change="onFileChange"
          :on-exceed="onExceed"
          :on-remove="onFileRemove"
          class="upload-zone"
        >
          <el-icon class="upload-zone__icon"><UploadFilled /></el-icon>
          <div class="upload-zone__text">将文件拖到此处，或 <em>点击选择文件</em></div>
          <div class="upload-zone__hint">支持 .csv / .xlsx / .xls，大小不超过 10MB</div>
        </el-upload>

        <div v-if="uploading" class="progress-box">
          <el-progress :percentage="progress" :stroke-width="8" striped striped-flow />
          <span class="progress-box__text">正在上传并解析，请勿关闭页面…</span>
        </div>

        <div class="upload-actions">
          <el-button @click="resetUpload" :disabled="uploading">清空</el-button>
          <el-button
            type="primary"
            :disabled="!selectedFile || uploading"
            :loading="uploading"
            @click="submitImport"
          >
            <el-icon><Upload /></el-icon>
            开始导入
          </el-button>
        </div>

        <el-alert
          v-if="result"
          class="result-alert"
          :type="result.failed ? 'warning' : 'success'"
          :closable="false"
          show-icon
          :title="`导入完成：成功 ${result.success ?? 0} 条，失败 ${result.failed ?? 0} 条，跳过 ${result.skipped ?? 0} 条`"
        >
          <div v-if="result.errors && result.errors.length" class="result-errors">
            <p class="result-errors__title">失败明细（前 {{ Math.min(result.errors.length, 8) }} 条）：</p>
            <ul>
              <li v-for="(err, index) in result.errors.slice(0, 8)" :key="index">
                第 {{ err.row ?? '-' }} 行：{{ err.message || err.reason || '格式错误' }}
              </li>
            </ul>
            <el-button
              v-if="result.taskId"
              text
              type="primary"
              size="small"
              :loading="downloadingErrors"
              @click="downloadErrors(result.taskId)"
            >
              下载完整失败明细
            </el-button>
          </div>
        </el-alert>
      </section>
    </div>

    <section class="card tasks-card">
      <div class="tasks-card__head">
        <div>
          <h3 class="card__title">导入任务</h3>
          <p class="card__sub">保留最近 30 天的导入记录与失败明细</p>
        </div>
        <el-button :loading="tasksLoading" @click="loadTasks">
          <el-icon><Refresh /></el-icon>
          刷新
        </el-button>
      </div>

      <el-table v-loading="tasksLoading" :data="tasks" stripe class="data-table">
        <el-table-column prop="id" label="任务 ID" width="100" />
        <el-table-column label="类型" width="120">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ typeLabel(row.type) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="fileName" label="文件名" min-width="200">
          <template #default="{ row }">
            <span class="muted">{{ row.fileName || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="导入结果" min-width="200">
          <template #default="{ row }">
            <div class="task-stats">
              <span class="task-stats__ok">成功 {{ row.success ?? 0 }}</span>
              <span class="task-stats__fail">失败 {{ row.failed ?? 0 }}</span>
              <span class="task-stats__skip">跳过 {{ row.skipped ?? 0 }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="taskStatusMeta(row.status).type" size="small" effect="light">
              {{ taskStatusMeta(row.status).label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="导入时间" width="160">
          <template #default="{ row }">
            <span class="muted">{{ formatDate(row.createdAt, true) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="130" align="right">
          <template #default="{ row }">
            <el-button
              v-if="row.failed"
              text
              type="primary"
              size="small"
              :loading="row._downloading"
              @click="downloadErrors(row.id)"
            >
              失败明细
            </el-button>
            <span v-else class="muted">无失败</span>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState compact title="暂无导入记录" description="上传文件后，任务会出现在这里。" />
        </template>
      </el-table>

      <div class="tasks-card__footer">
        <span class="muted">第 {{ tasksPage }} 页</span>
        <el-pagination
          v-model:current-page="tasksPage"
          :page-size="tasksPageSize"
          :total="tasksTotal"
          layout="prev, pager, next"
          background
          @current-change="loadTasks"
        />
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  downloadImportErrors,
  fetchImportTasks,
  importFile
} from '@/api/admin'
import { downloadBlob, fileFromDisposition, formatDate, toList, toTotal } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const importTypes = [
  {
    value: 'roster',
    label: '学生名册',
    icon: 'User',
    hint: '列：学号, 姓名, 班级编号, 手机号',
    desc: '按学号去重，班级不存在时该行失败；导入后学生账号自动创建。'
  },
  {
    value: 'answers',
    label: '作答记录',
    icon: 'EditPen',
    hint: '列：学号, 题目编号, 答案, 作答时间',
    desc: '用于历史数据迁移，导入后会重算掌握度，可能触发生成预警。'
  },
  {
    value: 'exercises',
    label: '题库题目',
    icon: 'Files',
    hint: '列：题干, 题型, 选项, 答案, 难度, 知识点编号',
    desc: '题型取值 SINGLE / MULTIPLE / JUDGE / FILL；选项用竖线分隔。'
  },
  {
    value: 'knowledge-points',
    label: '知识库切片',
    icon: 'Collection',
    hint: '列：课程编号, 标题, 内容',
    desc: '导入后用于 AI 答疑的检索增强，内容支持 Markdown。'
  }
]

const type = ref('roster')
const fileList = ref([])
const selectedFile = ref(null)
const uploading = ref(false)
const progress = ref(0)
const result = ref(null)
const downloadingErrors = ref(false)

const tasks = ref([])
const tasksTotal = ref(0)
const tasksPage = ref(1)
const tasksPageSize = 10
const tasksLoading = ref(false)

const currentType = computed(() => importTypes.find((item) => item.value === type.value) || importTypes[0])

function typeLabel(value) {
  return importTypes.find((item) => item.value === value)?.label || value || '—'
}

function taskStatusMeta(status) {
  const value = String(status || '').toUpperCase()
  if (!value || value === 'SUCCESS' || value === 'COMPLETED') return { label: '成功', type: 'success' }
  if (value === 'PARTIAL' || value === 'PARTIAL_SUCCESS') return { label: '部分成功', type: 'warning' }
  if (value === 'FAILED' || value === 'ERROR') return { label: '失败', type: 'danger' }
  if (value === 'PROCESSING' || value === 'RUNNING') return { label: '处理中', type: 'primary' }
  return { label: status, type: 'info' }
}

function onFileChange(uploadFile) {
  const raw = uploadFile.raw
  if (!raw) return
  const name = raw.name || ''
  const ext = name.slice(name.lastIndexOf('.')).toLowerCase()
  if (!['.csv', '.xlsx', '.xls'].includes(ext)) {
    ElMessage.error('仅支持 .csv / .xlsx / .xls 文件')
    fileList.value = []
    selectedFile.value = null
    return
  }
  if (raw.size > 10 * 1024 * 1024) {
    ElMessage.error('文件大小不能超过 10MB')
    fileList.value = []
    selectedFile.value = null
    return
  }
  selectedFile.value = raw
  result.value = null
}

function onExceed(files) {
  if (!files.length) return
  fileList.value = []
  const file = files[0]
  file.uid = Date.now()
  fileList.value = [file]
  onFileChange(file)
}

function onFileRemove() {
  selectedFile.value = null
  result.value = null
}

function resetUpload() {
  fileList.value = []
  selectedFile.value = null
  progress.value = 0
  result.value = null
}

async function submitImport() {
  if (!selectedFile.value) {
    ElMessage.warning('请先选择文件')
    return
  }
  uploading.value = true
  progress.value = 4
  result.value = null
  try {
    const data = await importFile(type.value, selectedFile.value, (event) => {
      if (event.total) progress.value = Math.min(96, Math.round((event.loaded / event.total) * 96))
    })
    progress.value = 100
    result.value = {
      taskId: data?.taskId,
      total: data?.total,
      success: data?.success,
      failed: data?.failed,
      skipped: data?.skipped,
      errors: toList(data?.errors)
    }
    ElMessage.success('导入任务已完成')
    resetUpload()
    loadTasks(1)
  } catch {
    /* 拦截器提示 */
  } finally {
    uploading.value = false
    window.setTimeout(() => {
      progress.value = 0
    }, 600)
  }
}

async function loadTasks(targetPage = tasksPage.value) {
  tasksLoading.value = true
  tasksPage.value = targetPage
  try {
    const data = await fetchImportTasks({ page: targetPage, size: tasksPageSize })
    tasks.value = toList(data).map((item) => ({
      id: item.id ?? item.taskId,
      type: item.type || item.importType || '',
      fileName: item.fileName || item.filename || '',
      total: item.total,
      success: item.success,
      failed: item.failed,
      skipped: item.skipped,
      status: item.status || 'SUCCESS',
      createdAt: item.createdAt || item.createdTime || ''
    }))
    tasksTotal.value = toTotal(data, tasks.value.length)
  } catch {
    tasks.value = []
    tasksTotal.value = 0
  } finally {
    tasksLoading.value = false
  }
}

async function downloadErrors(taskId) {
  downloadingErrors.value = true
  try {
    const response = await downloadImportErrors(taskId)
    const filename = fileFromDisposition(response.headers, `import-errors-${taskId}.csv`)
    downloadBlob(response.data, filename)
    ElMessage.success('失败明细已开始下载')
  } catch {
    /* 拦截器提示 */
  } finally {
    downloadingErrors.value = false
  }
}

function downloadTemplate() {
  const rows = [
    ['学号', '姓名', '班级编号', '手机号'],
    ['s202401001', '张三', 'CS2401', '13800000000'],
    ['s202401002', '李四', 'CS2401', '13800000001']
  ]
  const csv = `\uFEFF${rows.map((row) => row.join(',')).join('\r\n')}`
  downloadBlob(new Blob([csv], { type: 'text/csv;charset=utf-8' }), '学生名册导入模板.csv')
  ElMessage.success('模板已下载')
}

onMounted(() => loadTasks(1))
</script>

<style scoped>
.import-grid {
  display: grid;
  grid-template-columns: minmax(320px, 0.95fr) minmax(360px, 1.05fr);
  gap: 14px;
  margin-bottom: 14px;
  align-items: start;
}
.import-card,
.upload-card {
  padding: 18px 20px;
}
.import-card__head {
  margin-bottom: 12px;
}
.type-list {
  display: grid;
  gap: 8px;
  margin-bottom: 12px;
}
.type-item {
  display: flex;
  align-items: center;
  gap: 11px;
  width: 100%;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fff;
  cursor: pointer;
  text-align: left;
  transition: border-color 0.18s ease, background 0.18s ease, box-shadow 0.18s ease;
}
.type-item:hover {
  border-color: var(--brand-line);
  background: var(--surface-2);
}
.type-item.is-active {
  border-color: var(--brand);
  background: var(--brand-soft);
  box-shadow: 0 0 0 2px rgba(225, 94, 23, 0.08);
}
.type-item__icon {
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  color: var(--brand);
  background: #fff;
  border: 1px solid #e6edf9;
}
.type-item__body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.type-item__body strong {
  font-size: 13px;
  color: var(--ink);
}
.type-item__body small {
  font-size: 13px;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.type-item__check {
  color: var(--brand);
}
.type-tip {
  border-radius: 9px;
}
.upload-zone :deep(.el-upload-dragger) {
  padding: 24px 16px;
  border-radius: 12px;
  border-color: #dbe5f4;
  background: var(--surface-2);
}
.upload-zone :deep(.el-upload-dragger:hover) {
  border-color: var(--brand);
}
.upload-zone__icon {
  font-size: 34px;
  color: var(--line-strong);
  margin-bottom: 8px;
}
.upload-zone__text {
  font-size: 13px;
  color: var(--muted);
}
.upload-zone__text em {
  color: var(--brand);
  font-style: normal;
  font-weight: 600;
}
.upload-zone__hint {
  margin-top: 5px;
  font-size: 13px;
  color: var(--muted-2);
}
.progress-box {
  margin-top: 12px;
}
.progress-box__text {
  display: block;
  margin-top: 6px;
  font-size: 13px;
  color: var(--muted);
}
.upload-actions {
  display: flex;
  justify-content: flex-end;
  gap: 9px;
  margin-top: 14px;
}
.result-alert {
  margin-top: 12px;
  border-radius: 9px;
}
.result-errors {
  margin-top: 6px;
}
.result-errors__title {
  font-size: 13px;
  color: var(--muted);
  margin-bottom: 4px;
}
.result-errors ul {
  margin: 0 0 4px;
  padding-left: 17px;
  display: grid;
  gap: 3px;
  font-size: 13px;
  line-height: 1.6;
}
.tasks-card {
  padding: 0;
  overflow: hidden;
}
.tasks-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 15px 16px;
  border-bottom: 1px solid var(--line);
}
.task-stats {
  display: flex;
  gap: 10px;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}
.task-stats__ok {
  color: var(--success);
}
.task-stats__fail {
  color: var(--danger);
}
.task-stats__skip {
  color: var(--muted);
}
.tasks-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  border-top: 1px solid var(--line);
}
@media (max-width: 1024px) {
  .import-grid {
    grid-template-columns: 1fr;
  }
}
</style>