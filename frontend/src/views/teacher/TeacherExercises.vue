<template>
  <div class="page exercises">
    <PageHeader title="题库管理" subtitle="维护课程题目与解析，支持上架下架与按知识点组织">
      <template #tag>
        <el-tag effect="plain" round>共 {{ total }} 道题目</el-tag>
      </template>
      <el-button @click="openImport">
        <el-icon><Upload /></el-icon>
        批量导入
      </el-button>
      <el-button type="primary" @click="openCreate">
        <el-icon><Plus /></el-icon>
        新建题目
      </el-button>
    </PageHeader>

    <section class="card filter-card">
      <el-form inline class="filter-form" @submit.prevent>
        <el-form-item label="关键词">
          <el-input
            v-model="filters.keyword"
            placeholder="搜索题干"
            clearable
            class="filter-input"
            @keyup.enter="reload"
            @clear="reload"
          />
        </el-form-item>
        <el-form-item label="题型">
          <el-select v-model="filters.type" placeholder="全部题型" clearable class="filter-select">
            <el-option
              v-for="(label, value) in EXERCISE_TYPE_LABEL"
              :key="value"
              :label="label"
              :value="value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="知识点">
          <el-select v-model="filters.kpId" placeholder="全部知识点" clearable filterable class="filter-select">
            <el-option v-for="kp in knowledgePoints" :key="kp.id" :label="kp.name" :value="kp.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" placeholder="全部状态" clearable class="filter-select">
            <el-option label="已上架" value="PUBLISHED" />
            <el-option label="未上架" value="DRAFT" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" plain :loading="loading" @click="reload">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>
    </section>

    <section class="card table-card">
      <el-table v-loading="loading" :data="rows" stripe class="data-table">
        <el-table-column label="题目" min-width="360">
          <template #default="{ row }">
            <div class="stem-cell">
              <div class="stem-cell__tags">
                <span class="chip chip--brand">{{ exerciseTypeLabel(row.type) }}</span>
                <span class="chip">{{ difficultyLabel(row.difficulty) }}</span>
              </div>
              <p class="stem-cell__text">{{ row.stem }}</p>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="知识点" min-width="150">
          <template #default="{ row }">
            <div class="kp-tags">
              <span v-for="name in row.kpNames.slice(0, 2)" :key="name" class="chip">{{ name }}</span>
              <span v-if="row.kpNames.length > 2" class="chip chip--muted">+{{ row.kpNames.length - 2 }}</span>
              <span v-if="!row.kpNames.length" class="muted">未关联</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'PUBLISHED' ? 'success' : 'info'" size="small" effect="plain">
              {{ row.status === 'PUBLISHED' ? '已上架' : '未上架' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="150">
          <template #default="{ row }">
            <span class="muted">{{ formatDate(row.updatedAt, true) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="190" align="right">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button
              text
              :type="row.status === 'PUBLISHED' ? 'warning' : 'success'"
              size="small"
              :loading="row._statusLoading"
              @click="toggleStatus(row)"
            >
              {{ row.status === 'PUBLISHED' ? '下架' : '上架' }}
            </el-button>
            <el-button text type="danger" size="small" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState compact title="没有匹配的题目" description="调整筛选条件，或新建一道题目。" />
        </template>
      </el-table>

      <div class="table-card__footer">
        <span class="muted">第 {{ page }} 页</span>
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

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑题目' : '新建题目'"
      width="720px"
      class="exercise-dialog"
      :close-on-click-modal="false"
    >
      <el-form ref="formRef" :model="form" label-position="top" class="exercise-form">
        <div class="form-row">
          <el-form-item label="题型" required>
            <el-radio-group v-model="form.type" @change="onTypeChange">
              <el-radio-button value="SINGLE">单选题</el-radio-button>
              <el-radio-button value="MULTIPLE">多选题</el-radio-button>
              <el-radio-button value="JUDGE">判断题</el-radio-button>
              <el-radio-button value="FILL">填空题</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="状态">
            <el-switch
              v-model="form.status"
              active-value="PUBLISHED"
              inactive-value="DRAFT"
              active-text="上架"
              inactive-text="草稿"
            />
          </el-form-item>
        </div>

        <el-form-item label="题干" required>
          <el-input
            v-model="form.stem"
            type="textarea"
            :rows="3"
            maxlength="800"
            show-word-limit
            placeholder="请输入题干，支持 Markdown 简单语法"
          />
        </el-form-item>

        <el-form-item v-if="hasOptions" label="选项" required>
          <div class="options-editor">
            <div v-for="(opt, index) in form.options" :key="opt.key" class="options-editor__row">
              <span class="options-editor__key">{{ opt.key }}</span>
              <el-input v-model="opt.text" size="small" :placeholder="`选项 ${opt.key} 内容`" />
              <el-button
                text
                type="danger"
                size="small"
                :disabled="form.options.length <= 2"
                @click="removeOption(index)"
              >
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
            <el-button text type="primary" size="small" :disabled="form.options.length >= 8" @click="addOption">
              <el-icon><Plus /></el-icon>
              添加选项
            </el-button>
          </div>
        </el-form-item>

        <el-form-item label="正确答案" required>
          <el-select
            v-if="form.type === 'SINGLE'"
            v-model="form.answer"
            placeholder="请选择正确选项"
            class="answer-select"
          >
            <el-option v-for="opt in form.options" :key="opt.key" :label="`${opt.key}. ${opt.text}`" :value="opt.key" />
          </el-select>
          <el-checkbox-group v-else-if="form.type === 'MULTIPLE'" v-model="multiAnswer" class="answer-multi">
            <el-checkbox v-for="opt in form.options" :key="opt.key" :value="opt.key">
              {{ opt.key }}
            </el-checkbox>
          </el-checkbox-group>
          <el-radio-group v-else-if="form.type === 'JUDGE'" v-model="form.answer">
            <el-radio value="T">正确</el-radio>
            <el-radio value="F">错误</el-radio>
          </el-radio-group>
          <el-input
            v-else
            v-model="form.answer"
            type="textarea"
            :rows="2"
            placeholder="填写标准答案，多个答案用分号分隔"
          />
        </el-form-item>

        <el-form-item label="答案解析">
          <el-input
            v-model="form.analysis"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="解释考点、易错点与解题思路，学生提交后可见"
          />
        </el-form-item>

        <div class="form-row">
          <el-form-item label="知识点（可多选）">
            <el-select v-model="form.kpIds" multiple filterable placeholder="选择关联知识点" class="full">
              <el-option v-for="kp in knowledgePoints" :key="kp.id" :label="kp.name" :value="kp.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="难度">
            <div class="difficulty-editor">
              <el-slider v-model="form.difficulty" :min="0" :max="1" :step="0.05" class="difficulty-editor__slider" />
              <span class="difficulty-editor__value">{{ difficultyLabel(form.difficulty) }} · {{ Number(form.difficulty).toFixed(2) }}</span>
            </div>
          </el-form-item>
        </div>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="importVisible" title="批量导入题目" width="620px" :close-on-click-modal="false">
      <el-alert type="info" :closable="false" class="import-alert">
        <template #title>支持 .xlsx / .csv，首行为表头</template>
        <p class="import-alert__text">
          必填列：<strong>题干</strong>、<strong>答案</strong>；可选列：题型、选项、解析、难度、知识点编码、标题。
          选项用 <code>A.内容|B.内容</code> 或 <code>A、内容;B、内容</code> 分隔；题目会导入到当前教师的授课课程。
        </p>
      </el-alert>

      <div class="import-tools">
        <el-button text type="primary" size="small" @click="downloadTemplate">
          <el-icon><Download /></el-icon>
          下载 CSV 模板
        </el-button>
      </div>

      <el-upload
        drag
        :show-file-list="false"
        :auto-upload="true"
        :http-request="doImport"
        accept=".xlsx,.xls,.csv"
        :disabled="importing"
      >
        <el-icon class="import-upload__icon"><UploadFilled /></el-icon>
        <div class="import-upload__text">
          {{ importing ? '正在上传并解析…' : '将文件拖到此处，或点击选择文件' }}
        </div>
      </el-upload>

      <div v-if="importResult" class="import-result">
        <div class="import-result__summary">
          <span>共 {{ importResult.total }} 行</span>
          <span class="is-ok">成功 {{ importResult.success }}</span>
          <span class="is-bad">失败 {{ importResult.failed }}</span>
        </div>
        <el-table
          v-if="importResult.errors?.length"
          :data="importResult.errors"
          size="small"
          max-height="200"
          stripe
        >
          <el-table-column prop="row" label="行号" width="80" />
          <el-table-column prop="message" label="失败原因" />
        </el-table>
        <p v-else class="import-result__ok">全部导入成功，可关闭窗口查看题库。</p>
      </div>

      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
        <el-button v-if="importResult?.success" type="primary" @click="finishImport">查看导入结果</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createTeacherExercise,
  deleteTeacherExercise,
  fetchTeacherExercises,
  importTeacherExercises,
  updateTeacherExercise
} from '@/api/teacher'
import { fetchKnowledgePoints } from '@/api/meta'
import {
  difficultyLabel,
  exerciseTypeLabel,
  EXERCISE_TYPE_LABEL,
  formatDate,
  toList,
  toTotal
} from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const loading = ref(false)
const knowledgePoints = ref([])

const filters = reactive({ keyword: '', type: '', kpId: null, status: '' })

const dialogVisible = ref(false)
const editingId = ref(null)
const saving = ref(false)
const formRef = ref(null)
const multiAnswer = ref([])

const importVisible = ref(false)
const importing = ref(false)
const importResult = ref(null)

const form = reactive({
  type: 'SINGLE',
  stem: '',
  options: [],
  answer: '',
  analysis: '',
  kpIds: [],
  difficulty: 0.5,
  status: 'PUBLISHED'
})

const hasOptions = computed(() => form.type === 'SINGLE' || form.type === 'MULTIPLE')

function emptyOptions() {
  return ['A', 'B', 'C', 'D'].map((key) => ({ key, text: '' }))
}

function letterAt(index) {
  return String.fromCharCode(65 + index)
}

function normalizeRow(item) {
  const kpNames = []
  if (Array.isArray(item.kpNames)) kpNames.push(...item.kpNames)
  else if (item.kpName) kpNames.push(item.kpName)
  if (Array.isArray(item.knowledgePoints)) {
    item.knowledgePoints.forEach((kp) => {
      const name = typeof kp === 'string' ? kp : kp.name || kp.kpName
      if (name && !kpNames.includes(name)) kpNames.push(name)
    })
  }
  return {
    id: item.id ?? item.exerciseId,
    type: item.type || 'SINGLE',
    stem: item.stem || '',
    options: Array.isArray(item.options) ? item.options : [],
    answer: item.answer ?? '',
    analysis: item.analysis || item.solution || '',
    difficulty: Number(item.difficulty ?? 0.5),
    kpIds: item.kpIds || item.knowledgePointIds || (item.kpId ? [item.kpId] : []),
    kpNames,
    status: item.status === 'PUBLISHED' || item.published === true ? 'PUBLISHED' : 'DRAFT',
    updatedAt: item.updatedAt || item.updateTime || item.createdAt || '',
    raw: item
  }
}

function loadKnowledgePoints() {
  fetchKnowledgePoints()
    .then((data) => {
      knowledgePoints.value = toList(data)
        .map((item) => ({ id: item.id ?? item.kpId, name: item.name || item.kpName }))
        .filter((item) => item.id !== undefined && item.name)
    })
    .catch(() => {
      knowledgePoints.value = []
    })
}

async function load() {
  loading.value = true
  try {
    const data = await fetchTeacherExercises({
      page: page.value,
      size: pageSize,
      keyword: filters.keyword.trim() || undefined,
      type: filters.type || undefined,
      kpId: filters.kpId || undefined,
      status: filters.status || undefined
    })
    rows.value = toList(data).map(normalizeRow)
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

function resetFilters() {
  filters.keyword = ''
  filters.type = ''
  filters.kpId = null
  filters.status = ''
  reload()
}

function openCreate() {
  editingId.value = null
  form.type = 'SINGLE'
  form.stem = ''
  form.options = emptyOptions()
  form.answer = ''
  form.analysis = ''
  form.kpIds = filters.kpId ? [filters.kpId] : []
  form.difficulty = 0.5
  form.status = 'PUBLISHED'
  multiAnswer.value = []
  dialogVisible.value = true
}

function readAnswer(raw) {
  return raw && typeof raw === 'object' ? raw.answer ?? raw.correctAnswer ?? '' : raw
}

function optionsFromRaw(options) {
  if (!Array.isArray(options) || !options.length) return emptyOptions()
  return options.map((opt, index) => ({
    key: opt.key || letterAt(index),
    text: opt.text || opt.content || String(opt)
  }))
}

function openEdit(row) {
  editingId.value = row.id
  form.type = ['SINGLE', 'MULTIPLE', 'JUDGE', 'FILL'].includes(row.type) ? row.type : 'SINGLE'
  form.stem = row.stem
  form.options = optionsFromRaw(row.options)
  form.analysis = row.analysis
  form.kpIds = [...toListIds(row)]
  form.difficulty = Number(row.difficulty ?? 0.5)
  form.status = row.status
  const answer = readAnswer(row.answer)
  if (form.type === 'MULTIPLE') {
    multiAnswer.value = String(answer).split('').filter((c) => /[A-Z]/.test(c))
    form.answer = multiAnswer.value.join('')
  } else {
    multiAnswer.value = []
    form.answer = answer
  }
  if (form.type === 'JUDGE' && form.answer === '正确') form.answer = 'T'
  if (form.type === 'JUDGE' && form.answer === '错误') form.answer = 'F'
  dialogVisible.value = true
}

function toListIds(row) {
  if (Array.isArray(row.kpIds) && row.kpIds.length) return row.kpIds
  return row.kpIds ? [row.kpIds] : []
}

function onTypeChange() {
  if (form.type === 'SINGLE' || form.type === 'MULTIPLE') {
    if (!form.options.length) form.options = emptyOptions()
  }
  if (form.type === 'FILL' || form.type === 'JUDGE') {
    form.options = []
  }
  multiAnswer.value = []
  form.answer = ''
}

function addOption() {
  form.options.push({ key: letterAt(form.options.length), text: '' })
}

function removeOption(index) {
  form.options.splice(index, 1)
  form.options.forEach((opt, i) => {
    opt.key = letterAt(i)
  })
}

function validate() {
  if (!form.stem.trim()) {
    ElMessage.warning('请填写题干')
    return false
  }
  if (hasOptions.value) {
    if (form.options.length < 2) {
      ElMessage.warning('选择题至少需要两个选项')
      return false
    }
    if (form.options.some((opt) => !String(opt.text).trim())) {
      ElMessage.warning('请填写完整的选项内容')
      return false
    }
  }
  if (form.type === 'MULTIPLE') {
    if (!multiAnswer.value.length) {
      ElMessage.warning('请选择正确答案')
      return false
    }
  } else if (!String(form.answer).trim()) {
    ElMessage.warning('请填写正确答案')
    return false
  }
  return true
}

function buildPayload() {
  const answer = form.type === 'MULTIPLE' ? [...multiAnswer.value].sort().join('') : String(form.answer).trim()
  return {
    type: form.type,
    stem: form.stem.trim(),
    options: hasOptions.value
      ? form.options.map((opt) => ({ key: opt.key, text: opt.text.trim() }))
      : [],
    answer,
    analysis: form.analysis.trim(),
    difficulty: Number(form.difficulty),
    kpIds: form.kpIds,
    knowledgePointIds: form.kpIds,
    status: form.status
  }
}

async function submit() {
  if (!validate()) return
  saving.value = true
  try {
    const payload = buildPayload()
    if (editingId.value) {
      await updateTeacherExercise(editingId.value, payload)
      ElMessage.success('题目已更新')
    } else {
      await createTeacherExercise(payload)
      ElMessage.success('题目已创建')
    }
    dialogVisible.value = false
    load()
  } catch {
    /* 拦截器提示 */
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row) {
  const next = row.status === 'PUBLISHED' ? 'DRAFT' : 'PUBLISHED'
  row._statusLoading = true
  try {
    await updateTeacherExercise(row.id, { status: next })
    row.status = next
    ElMessage.success(next === 'PUBLISHED' ? '题目已上架' : '题目已下架')
  } catch {
    /* 拦截器提示 */
  } finally {
    row._statusLoading = false
  }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm('删除后不可恢复，且会影响已引用该题的作业，确认删除？', '删除题目', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteTeacherExercise(row.id)
    ElMessage.success('题目已删除')
    if (rows.value.length === 1 && page.value > 1) page.value -= 1
    load()
  } catch {
    /* 拦截器提示 */
  }
}

function openImport() {
  importResult.value = null
  importing.value = false
  importVisible.value = true
}

async function doImport(options) {
  const file = options?.file
  if (!file) return
  importing.value = true
  importResult.value = null
  try {
    const data = await importTeacherExercises(file)
    importResult.value = {
      total: Number(data?.total ?? 0),
      success: Number(data?.success ?? 0),
      failed: Number(data?.failed ?? 0),
      errors: toList(data?.errors)
    }
    if (importResult.value.success > 0) {
      ElMessage.success(`已导入 ${importResult.value.success} 道题目`)
      load()
    }
    if (importResult.value.failed > 0) {
      ElMessage.warning(`${importResult.value.failed} 行未导入，请查看失败原因`)
    }
  } catch {
    importResult.value = null
  } finally {
    importing.value = false
  }
}

function finishImport() {
  importVisible.value = false
  loadKnowledgePoints()
  reload()
}

function downloadTemplate() {
  const headers = ['题干', '题型', '选项', '答案', '解析', '难度', '知识点编码']
  const sample = [
    '下列关于栈的特性描述正确的是',
    'SINGLE',
    'A.先进先出|B.后进先出|C.可以随机访问|D.只能在队尾插入',
    'B',
    '栈是后进先出（LIFO）结构。',
    '0.35',
    'DS-02'
  ]
  const escape = (value) => `"${String(value).replaceAll('"', '""')}"`
  const csv = '\uFEFF' + [headers, sample].map((row) => row.map(escape).join(',')).join('\r\n')
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = '题目导入模板.csv'
  link.click()
  URL.revokeObjectURL(url)
}

onMounted(() => {
  loadKnowledgePoints()
  load()
})
</script>

<style scoped>
.filter-card {
  padding: 14px 16px 0;
  margin-bottom: 14px;
}
.filter-form :deep(.el-form-item) {
  margin-bottom: 14px;
}
.filter-input {
  width: 210px;
}
.filter-select {
  width: 148px;
}
.table-card {
  padding: 0;
  overflow: hidden;
}
.stem-cell__tags {
  display: flex;
  gap: 5px;
  margin-bottom: 5px;
}
.stem-cell__text {
  font-size: 13px;
  line-height: 1.65;
  color: var(--ink-2);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.kp-tags {
  display: flex;
  gap: 4px;
  flex-wrap: wrap;
}
.chip--muted {
  background: var(--bg);
  color: var(--muted);
}
.table-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  border-top: 1px solid var(--line);
}
.exercise-form :deep(.el-form-item) {
  margin-bottom: 16px;
}
.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
  align-items: start;
}
.options-editor {
  width: 100%;
  display: grid;
  gap: 7px;
}
.options-editor__row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.options-editor__key {
  flex: none;
  width: 22px;
  height: 22px;
  border-radius: 6px;
  display: grid;
  place-items: center;
  font-size: 13px;
  font-weight: 700;
  color: var(--brand);
  background: var(--brand-soft);
}
.answer-select {
  width: 100%;
}
.answer-multi {
  display: flex;
  gap: 14px;
}
.full {
  width: 100%;
}
.difficulty-editor {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
}
.difficulty-editor__slider {
  flex: 1;
}
.difficulty-editor__value {
  font-size: 13px;
  color: var(--muted);
  min-width: 92px;
  text-align: right;
}
:deep(.exercise-dialog .el-dialog__body) {
  max-height: 64vh;
  overflow-y: auto;
  padding-bottom: 4px;
}
.import-alert {
  margin-bottom: 12px;
}
.import-alert__text {
  margin: 4px 0 0;
  font-size: 13px;
  line-height: 1.75;
  color: var(--muted);
}
.import-alert__text code {
  padding: 1px 4px;
  border-radius: 4px;
  background: rgba(225, 94, 23, 0.08);
  color: var(--brand);
  font-size: 13px;
}
.import-tools {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 6px;
}
.import-upload__icon {
  font-size: 34px;
  color: var(--brand);
  margin-bottom: 6px;
}
.import-upload__text {
  font-size: 13px;
  color: var(--muted);
}
.import-result {
  margin-top: 14px;
}
.import-result__summary {
  display: flex;
  gap: 14px;
  align-items: center;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--surface-2);
  font-size: 13px;
  color: var(--muted);
}
.import-result__summary .is-ok {
  color: var(--success);
  font-weight: 600;
}
.import-result__summary .is-bad {
  color: var(--danger);
  font-weight: 600;
}
.import-result__ok {
  margin: 10px 0 0;
  font-size: 13px;
  color: var(--success);
}
@media (max-width: 900px) {
  .form-row {
    grid-template-columns: 1fr;
  }
  .filter-input,
  .filter-select {
    width: 100%;
  }
}
</style>