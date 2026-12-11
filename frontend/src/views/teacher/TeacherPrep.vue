<template>
  <div class="page prep">
    <PageHeader title="备课助手" subtitle="按班级学情与难度配比生成分层备课材料，人工审核后发布为练习">
      <template #tag>
        <el-tag effect="plain" round type="warning">AI 生成内容，请人工审核</el-tag>
      </template>
    </PageHeader>

    <el-tabs v-model="tab" class="prep-tabs">
      <el-tab-pane label="备课工作台" name="workbench">
        <div class="grid prep-grid">
          <section class="card card--pad">
            <div class="card__head">
              <div>
                <h3 class="card__title">生成参数</h3>
                <p class="card__sub">选择班级与知识点，配置难度配比与题型</p>
              </div>
            </div>
            <el-form label-position="top" class="gen-form" @submit.prevent>
              <el-form-item label="班级" required>
                <el-select v-model="form.classId" placeholder="请选择班级" class="full">
                  <el-option v-for="item in classes" :key="item.id" :label="item.name" :value="item.id" />
                </el-select>
              </el-form-item>
              <el-form-item label="知识点" required>
                <el-select v-model="form.kpId" placeholder="请选择知识点" filterable class="full">
                  <el-option v-for="item in knowledgePoints" :key="item.id" :label="item.name" :value="item.id" />
                </el-select>
              </el-form-item>
              <div class="gen-form__row">
                <el-form-item label="题量">
                  <el-input-number v-model="form.count" :min="3" :max="20" size="small" />
                </el-form-item>
                <el-form-item label="风格">
                  <el-input v-model="form.style" size="small" placeholder="讲义+分层练习" />
                </el-form-item>
              </div>
              <el-form-item label="题型">
                <el-select v-model="form.types" multiple collapse-tags placeholder="默认单选 + 填空" class="full">
                  <el-option
                    v-for="(label, value) in EXERCISE_TYPE_LABEL"
                    :key="value"
                    :label="label"
                    :value="value"
                  />
                </el-select>
              </el-form-item>
              <el-form-item label="难度配比（基础 : 进阶 : 拓展）">
                <div class="ratio">
                  <div v-for="row in ratioRows" :key="row.key" class="ratio__row">
                    <span class="ratio__label">{{ row.label }}</span>
                    <el-slider v-model="ratio[row.key]" :min="0" :max="100" :step="5" class="ratio__slider" />
                    <span class="ratio__value">{{ ratio[row.key] }}%</span>
                  </div>
                  <div class="ratio__footer">
                    <span :class="['ratio__sum', ratioTotal === 100 ? 'is-ok' : 'is-bad']">
                      合计 {{ ratioTotal }}%
                    </span>
                    <el-button text type="primary" size="small" @click="resetRatio">重置为 50:30:20</el-button>
                  </div>
                </div>
              </el-form-item>
              <el-button
                type="primary"
                class="full"
                :loading="generating"
                :disabled="generating || ratioTotal !== 100"
                @click="generate"
              >
                <el-icon><MagicStick /></el-icon>
                {{ generating ? 'AI 生成中…' : '生成备课材料' }}
              </el-button>
            </el-form>
          </section>

          <section class="card card--pad tips-card">
            <div class="card__head">
              <div>
                <h3 class="card__title">生成说明</h3>
                <p class="card__sub">生成后请核对知识点覆盖与答案正确性</p>
              </div>
            </div>
            <ol class="tips-list">
              <li>系统会结合班级薄弱知识点，按难度配比生成分层练习。</li>
              <li>生成结果包含<strong>教学目标大纲</strong>与<strong>练习题目</strong>，可直接编辑。</li>
              <li>题目需<strong>先保存草稿</strong>再发布，未保存的修改不会被采纳。</li>
              <li>发布后题目进入题库并同步到学生端学习路径。</li>
            </ol>
            <div class="tips-stat">
              <div>
                <span class="tips-stat__value">{{ exercises.length }}</span>
                <span class="tips-stat__label">当前题目</span>
              </div>
              <div>
                <span class="tips-stat__value">{{ outlineItems.length }}</span>
                <span class="tips-stat__label">大纲小节</span>
              </div>
              <div>
                <span class="tips-stat__value">{{ draftStatusLabel }}</span>
                <span class="tips-stat__label">草稿状态</span>
              </div>
            </div>
          </section>
        </div>

        <section v-if="generating" class="card card--pad generating-card">
          <el-progress :percentage="progress" :stroke-width="8" striped striped-flow :show-text="false" />
          <p class="generating-card__text">正在检索知识库并生成分层练习，通常需要 10-30 秒，请勿关闭页面…</p>
          <el-skeleton animated :rows="5" />
        </section>

        <template v-if="editorVisible && !generating">
          <section class="card card--pad editor-card">
            <div class="card__head">
              <div class="editor-title">
                <el-input v-model="form.title" class="editor-title__input" placeholder="备课标题" />
                <el-tag :type="draftStatusType" size="small" effect="light">{{ draftStatusLabel }}</el-tag>
                <el-tag v-if="dirty" type="warning" size="small" effect="plain">有未保存修改</el-tag>
              </div>
            </div>
            <div class="outline-list">
              <article v-for="(section, index) in outlineItems" :key="index" class="outline-item">
                <div class="outline-item__head">
                  <span class="outline-item__badge">{{ index + 1 }}</span>
                  <el-input v-model="section.title" size="small" placeholder="小节标题，如：二叉树的遍历方式" />
                  <el-button text type="danger" size="small" @click="removeSection(index)">
                    <el-icon><Delete /></el-icon>
                  </el-button>
                </div>
                <el-input
                  v-model="section.pointsText"
                  type="textarea"
                  :rows="2"
                  size="small"
                  placeholder="每行一个要点，例如：前序遍历：根 → 左 → 右"
                />
              </article>
              <el-button class="outline-add" text type="primary" @click="addSection">
                <el-icon><Plus /></el-icon>
                添加小节
              </el-button>
            </div>
          </section>

          <section class="card card--pad editor-card">
            <div class="card__head">
              <div>
                <h3 class="card__title">练习题目（{{ exercises.length }}）</h3>
                <p class="card__sub">可调整顺序、替换或从题库补充；删除即从发布范围剔除</p>
              </div>
              <el-button plain type="primary" size="small" @click="openPicker('add')">
                <el-icon><Plus /></el-icon>
                从题库添加
              </el-button>
            </div>

            <div v-if="!exercises.length" class="editor-empty">
              <EmptyState compact title="还没有题目" description="请生成备课材料，或从题库添加题目。" />
            </div>

            <article v-for="(ex, index) in exercises" :key="ex.clientId" class="exercise-item">
              <div class="exercise-item__head">
                <span class="exercise-item__index">Q{{ index + 1 }}</span>
                <el-select v-model="ex.type" size="small" class="exercise-item__type">
                  <el-option
                    v-for="(label, value) in EXERCISE_TYPE_LABEL"
                    :key="value"
                    :label="label"
                    :value="value"
                  />
                </el-select>
                <el-select v-model="ex.level" size="small" class="exercise-item__level">
                  <el-option label="基础" value="BASIC" />
                  <el-option label="进阶" value="ADVANCED" />
                  <el-option label="拓展" value="EXTENDED" />
                </el-select>
                <el-tag size="small" effect="plain" type="info">{{ difficultyLabel(ex.difficulty) }}</el-tag>
                <el-tag v-if="ex.duplicated" size="small" type="danger" effect="plain">疑似重复</el-tag>
                <div class="exercise-item__ops">
                  <el-button text size="small" :disabled="index === 0" @click="moveExercise(index, -1)">
                    <el-icon><ArrowUp /></el-icon>
                  </el-button>
                  <el-button text size="small" :disabled="index === exercises.length - 1" @click="moveExercise(index, 1)">
                    <el-icon><ArrowDown /></el-icon>
                  </el-button>
                  <el-button text size="small" type="primary" @click="openPicker('replace', index)">换题</el-button>
                  <el-button text size="small" type="danger" @click="removeExercise(index)">
                    <el-icon><Delete /></el-icon>
                  </el-button>
                </div>
              </div>
              <div class="exercise-item__body">
                <el-input v-model="ex.stem" type="textarea" :rows="2" size="small" placeholder="题干" />
                <el-input
                  v-if="hasOptions(ex.type)"
                  v-model="ex.optionsText"
                  type="textarea"
                  :rows="3"
                  size="small"
                  placeholder="每行一个选项，如：A. 前序遍历"
                />
                <div class="exercise-item__answer">
                  <el-input v-model="ex.answer" size="small" placeholder="参考答案，如 B 或 前序遍历" />
                  <el-slider v-model="ex.difficulty" :min="0" :max="1" :step="0.05" class="exercise-item__slider" />
                  <span class="muted">难度 {{ Number(ex.difficulty).toFixed(2) }}</span>
                </div>
              </div>
            </article>
          </section>

          <div class="prep-actions">
            <span class="prep-actions__hint">
              {{ dirty ? '有未保存修改，发布前请先保存草稿' : '所有修改已保存' }}
            </span>
            <el-button :disabled="saving || publishing" @click="resetEditor">放弃编辑</el-button>
            <el-button type="primary" plain :loading="saving" @click="saveDraft">保存草稿</el-button>
            <el-button type="primary" :loading="publishing" :disabled="!draftId" @click="publish">
              发布为练习
            </el-button>
          </div>
        </template>

        <section v-else-if="!generating" class="card card--pad empty-editor">
          <EmptyState
            title="准备开始一次备课"
            description="设置左侧参数并点击「生成备课材料」，或从草稿箱继续编辑已有草稿。"
          />
          <el-button text type="primary" @click="tab = 'drafts'">前往草稿箱</el-button>
        </section>
      </el-tab-pane>

      <el-tab-pane label="草稿箱" name="drafts">
        <section class="card drafts-card">
          <div class="drafts-card__toolbar">
            <div>
              <h3 class="card__title">备课草稿</h3>
              <p class="card__sub">未发布的草稿仅在教师端可见</p>
            </div>
            <el-button :loading="draftsLoading" @click="loadDrafts">
              <el-icon><Refresh /></el-icon>
              刷新
            </el-button>
          </div>
          <el-table v-loading="draftsLoading" :data="drafts" stripe class="data-table">
            <el-table-column label="标题" min-width="220">
              <template #default="{ row }">
                <span class="draft-title">{{ row.title }}</span>
              </template>
            </el-table-column>
            <el-table-column label="知识点" min-width="140">
              <template #default="{ row }">
                <span class="muted">{{ row.kpName || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="题目数" width="90">
              <template #default="{ row }">{{ row.count ?? '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="draftStatusMeta(row.status).type" size="small" effect="plain">
                  {{ draftStatusMeta(row.status).label }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="更新时间" width="150">
              <template #default="{ row }">
                <span class="muted">{{ formatDate(row.updatedAt || row.createdAt, true) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="140" align="right">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="openDraft(row)">编辑</el-button>
                <el-button text type="danger" size="small" @click="removeDraft(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState compact title="草稿箱为空" description="生成备课材料后点击保存，即可在这里继续编辑。" />
            </template>
          </el-table>
        </section>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="pickerVisible" :title="pickerMode === 'replace' ? '更换题目' : '从题库添加题目'" width="680px">
      <div class="picker-toolbar">
        <el-input
          v-model="pickerKeyword"
          placeholder="搜索题干关键词"
          clearable
          class="picker-toolbar__search"
          @keyup.enter="loadPicker"
          @clear="loadPicker"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button :loading="pickerLoading" @click="loadPicker">搜索</el-button>
      </div>
      <div v-loading="pickerLoading" class="picker-list">
        <EmptyState v-if="!pickerLoading && !pickerList.length" compact title="没有可用题目" description="换一个知识点或关键词试试。" />
        <div
          v-for="item in pickerList"
          :key="item.id"
          class="picker-item"
          :class="{ 'is-active': isPicked(item) }"
          @click="pickRow(item)"
        >
          <el-checkbox
            v-if="pickerMode === 'add'"
            :model-value="pickerIds.includes(item.id)"
            @click.stop
            @change="(checked) => togglePick(item, checked)"
          />
          <el-radio
            v-else
            :model-value="pickerIds[0] === item.id"
            :value="item.id"
            @click.stop
            @change="pickerIds = [item.id]"
          />
          <div class="picker-item__body">
            <div class="picker-item__head">
              <span class="chip">{{ exerciseTypeLabel(item.type) }}</span>
              <span class="chip">{{ difficultyLabel(item.difficulty) }}</span>
              <span class="chip">{{ item.kpName || '未关联知识点' }}</span>
            </div>
            <p class="picker-item__stem">{{ item.stem }}</p>
          </div>
        </div>
      </div>
      <template #footer>
        <span class="picker-footer__count">已选 {{ pickerIds.length }} 题</span>
        <el-button @click="pickerVisible = false">取消</el-button>
        <el-button type="primary" :disabled="!pickerIds.length" :loading="pickerApplying" @click="applyPicker">
          确定
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  deletePrepDraft,
  fetchPrepDraft,
  fetchPrepDrafts,
  fetchTeacherClasses,
  fetchTeacherExercises,
  generatePrep,
  publishPrepDraft,
  updatePrepDraft
} from '@/api/teacher'
import { fetchKnowledgePoints } from '@/api/meta'
import {
  difficultyLabel,
  exerciseTypeLabel,
  EXERCISE_TYPE_LABEL,
  formatDate,
  toList
} from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const DRAFT_STATUS_META = {
  DRAFT: { label: '草稿', type: 'info' },
  PENDING_REVIEW: { label: '待审核', type: 'warning' },
  REVIEWED: { label: '已审核', type: 'primary' },
  PUBLISHED: { label: '已发布', type: 'success' },
  REJECTED: { label: '已驳回', type: 'danger' }
}

const tab = ref('workbench')
const classes = ref([])
const knowledgePoints = ref([])
const form = reactive({
  classId: null,
  kpId: null,
  count: 10,
  types: ['SINGLE', 'FILL'],
  style: '讲义+分层练习',
  title: ''
})
const ratio = reactive({ basic: 50, advanced: 30, extended: 20 })
const ratioRows = [
  { key: 'basic', label: '基础' },
  { key: 'advanced', label: '进阶' },
  { key: 'extended', label: '拓展' }
]
const ratioTotal = computed(() => Number(ratio.basic) + Number(ratio.advanced) + Number(ratio.extended))

const generating = ref(false)
const progress = ref(0)
let progressTimer = null

const editorVisible = ref(false)
const draftId = ref(null)
const draftStatus = ref('DRAFT')
const dirty = ref(false)
const initializing = ref(false)
const outlineItems = ref([])
const exercises = ref([])
const saving = ref(false)
const publishing = ref(false)

const drafts = ref([])
const draftsLoading = ref(false)

const pickerVisible = ref(false)
const pickerMode = ref('add')
const pickerIndex = ref(-1)
const pickerKeyword = ref('')
const pickerLoading = ref(false)
const pickerApplying = ref(false)
const pickerList = ref([])
const pickerIds = ref([])

const draftStatusLabel = computed(() => (draftId.value ? draftStatusMeta(draftStatus.value).label : '未保存'))
const draftStatusType = computed(() => (draftId.value ? draftStatusMeta(draftStatus.value).type : 'info'))

function draftStatusMeta(status) {
  return DRAFT_STATUS_META[status] || { label: status || '草稿', type: 'info' }
}

function hasOptions(type) {
  return type === 'SINGLE' || type === 'MULTIPLE'
}

function optionsToText(options) {
  return (Array.isArray(options) ? options : [])
    .map((opt) => {
      if (typeof opt === 'string') return opt
      const key = opt.key || opt.optionKey || opt.label || ''
      const content = opt.content || opt.text || opt.value || ''
      return key && content ? `${key}. ${content}` : String(content || key || '')
    })
    .filter(Boolean)
    .join('\n')
}

function textToOptions(text) {
  return String(text || '')
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean)
}

function normalizeExercise(item, index = 0) {
  return {
    clientId: item.clientId || item.id || `tmp-${Date.now()}-${index}`,
    sourceId: item.id ?? item.exerciseId,
    type: item.type || 'SINGLE',
    stem: item.stem || '',
    optionsText: optionsToText(item.options),
    answer: item.answer ?? item.answerText ?? '',
    difficulty: Number(item.difficulty ?? 0.5),
    level: item.level || 'BASIC',
    kpId: item.kpId ?? form.kpId,
    duplicated: Boolean(item.duplicated)
  }
}

function applyDraft(data) {
  initializing.value = true
  draftId.value = data.draftId ?? data.id ?? null
  draftStatus.value = String(data.status || 'DRAFT').toUpperCase()
  form.title = data.title || '未命名备课方案'
  if (data.kpId) form.kpId = data.kpId
  outlineItems.value = toList(data.outline).map((section) => ({
    title: section.title || section.name || '',
    pointsText: Array.isArray(section.points) ? section.points.join('\n') : String(section.points || '')
  }))
  exercises.value = toList(data.exercises).map((item, index) => normalizeExercise(item, index))
  editorVisible.value = true
  dirty.value = false
  nextTick(() => {
    initializing.value = false
  })
}

function addSection() {
  outlineItems.value.push({ title: '', pointsText: '' })
}

function removeSection(index) {
  outlineItems.value.splice(index, 1)
}

function moveExercise(index, delta) {
  const target = index + delta
  if (target < 0 || target >= exercises.value.length) return
  const list = exercises.value
  ;[list[index], list[target]] = [list[target], list[index]]
}

function removeExercise(index) {
  exercises.value.splice(index, 1)
}

function resetRatio() {
  ratio.basic = 50
  ratio.advanced = 30
  ratio.extended = 20
}

function serializeOutline() {
  return outlineItems.value.map((section, index) => ({
    section: index + 1,
    title: section.title,
    points: String(section.pointsText || '')
      .split(/\n+/)
      .map((line) => line.trim())
      .filter(Boolean)
  }))
}

function serializeExercises() {
  return exercises.value.map((item) => ({
    clientId: item.clientId,
    type: item.type,
    stem: item.stem,
    options: hasOptions(item.type) ? textToOptions(item.optionsText) : [],
    answer: item.answer,
    difficulty: Number(item.difficulty) || 0.5,
    level: item.level,
    kpId: item.kpId ?? form.kpId
  }))
}

async function generate() {
  if (!form.classId) {
    ElMessage.warning('请选择班级')
    return
  }
  if (!form.kpId) {
    ElMessage.warning('请选择知识点')
    return
  }
  if (ratioTotal.value !== 100) {
    ElMessage.warning('难度配比之和需为 100%')
    return
  }

  generating.value = true
  progress.value = 6
  progressTimer = setInterval(() => {
    progress.value = Math.min(92, progress.value + 3 + Math.random() * 4)
  }, 700)

  try {
    const data = await generatePrep({
      classId: form.classId,
      kpId: form.kpId,
      count: form.count,
      distribution: {
        BASIC: Number(ratio.basic),
        ADVANCED: Number(ratio.advanced),
        EXTENDED: Number(ratio.extended)
      },
      types: form.types,
      style: form.style
    })
    progress.value = 100
    applyDraft(data || {})
    if (data?.degraded) {
      ElMessage.warning('生成结果已降级：题库或模型资源不足，已使用模板化内容，请重点核对')
    } else {
      ElMessage.success(`生成成功${data?.discarded ? `，自动剔除 ${data.discarded} 道重复题` : ''}`)
    }
    if (!form.title) form.title = `${knowledgePoints.value.find((kp) => kp.id === form.kpId)?.name || '知识点'} · 分层练习`
    loadDrafts()
  } catch {
    /* 拦截器提示 */
  } finally {
    clearInterval(progressTimer)
    progressTimer = null
    generating.value = false
    setTimeout(() => {
      progress.value = 0
    }, 500)
  }
}

async function saveDraft() {
  if (!draftId.value) {
    ElMessage.warning('请先生成备课材料')
    return
  }
  if (!form.title.trim()) {
    ElMessage.warning('请填写备课标题')
    return
  }
  saving.value = true
  try {
    await updatePrepDraft(draftId.value, {
      title: form.title.trim(),
      outline: serializeOutline(),
      exercises: serializeExercises()
    })
    dirty.value = false
    ElMessage.success('草稿已保存')
    loadDrafts()
  } catch {
    /* 拦截器提示 */
  } finally {
    saving.value = false
  }
}

async function publish() {
  if (!draftId.value) {
    ElMessage.warning('请先生成备课材料')
    return
  }
  if (dirty.value) {
    ElMessage.warning('存在未保存修改，请先保存草稿再发布')
    return
  }
  if (!exercises.value.length) {
    ElMessage.warning('至少保留一道题目才能发布')
    return
  }
  try {
    await ElMessageBox.confirm(
      `发布后将把 ${exercises.value.length} 道题目写入题库并同步到学生端学习路径，确认发布？`,
      '发布备考内容',
      { type: 'warning', confirmButtonText: '确认发布', cancelButtonText: '再检查一下' }
    )
  } catch {
    return
  }
  publishing.value = true
  try {
    await publishPrepDraft(
      draftId.value,
      exercises.value.map((item) => item.clientId)
    )
    draftStatus.value = 'PUBLISHED'
    ElMessage.success('发布成功，题目已同步至题库')
    loadDrafts()
  } catch (error) {
    if (Number(error?.code) === 40030) {
      ElMessage.warning('存在未审核题目，请逐题确认答案后再发布')
    } else {
      /* 拦截器提示 */
    }
  } finally {
    publishing.value = false
  }
}

async function resetEditor() {
  try {
    await ElMessageBox.confirm('放弃当前编辑内容？未保存的修改将丢失。', '放弃编辑', {
      type: 'warning',
      confirmButtonText: '放弃',
      cancelButtonText: '继续编辑'
    })
  } catch {
    return
  }
  draftId.value = null
  editorVisible.value = false
  outlineItems.value = []
  exercises.value = []
  form.title = ''
  draftStatus.value = 'DRAFT'
  dirty.value = false
}

async function loadDrafts() {
  draftsLoading.value = true
  try {
    const data = await fetchPrepDrafts({ page: 1, size: 50 })
    drafts.value = toList(data).map((item) => ({
      id: item.draftId ?? item.id,
      title: item.title || '未命名备课方案',
      kpName: item.kpName || item.knowledgePointName || '',
      count: item.exerciseCount ?? item.count ?? (Array.isArray(item.exercises) ? item.exercises.length : null),
      status: String(item.status || 'DRAFT').toUpperCase(),
      updatedAt: item.updatedAt || item.updateTime || item.createdAt
    }))
  } catch {
    drafts.value = []
  } finally {
    draftsLoading.value = false
  }
}

async function openDraft(row) {
  try {
    const detail = await fetchPrepDraft(row.id)
    applyDraft(detail || row)
    tab.value = 'workbench'
  } catch {
    /* 拦截器提示 */
  }
}

async function removeDraft(row) {
  try {
    await ElMessageBox.confirm(`确认删除草稿「${row.title}」？该操作不可恢复。`, '删除草稿', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deletePrepDraft(row.id)
    ElMessage.success('已删除草稿')
    if (draftId.value === row.id) {
      draftId.value = null
      editorVisible.value = false
    }
    loadDrafts()
  } catch {
    /* 拦截器提示 */
  }
}

function openPicker(mode, index = -1) {
  pickerMode.value = mode
  pickerIndex.value = index
  pickerKeyword.value = ''
  pickerIds.value = []
  pickerVisible.value = true
  loadPicker()
}

async function loadPicker() {
  pickerLoading.value = true
  try {
    const data = await fetchTeacherExercises({
      kpId: form.kpId || undefined,
      keyword: pickerKeyword.value.trim() || undefined,
      page: 1,
      size: 20
    })
    pickerList.value = toList(data).map((item, index) => ({
      id: item.id ?? index,
      type: item.type || 'SINGLE',
      stem: item.stem || '',
      options: item.options,
      answer: item.answer,
      difficulty: item.difficulty,
      kpId: item.kpId ?? form.kpId,
      kpName: item.kpName || item.knowledgePointName
    }))
  } catch {
    pickerList.value = []
  } finally {
    pickerLoading.value = false
  }
}

function isPicked(item) {
  return pickerIds.value.includes(item.id)
}

function pickRow(item) {
  if (pickerMode.value === 'replace') pickerIds.value = [item.id]
}

function togglePick(item, checked) {
  if (checked) {
    if (!pickerIds.value.includes(item.id)) pickerIds.value.push(item.id)
  } else {
    pickerIds.value = pickerIds.value.filter((id) => id !== item.id)
  }
}

function bankToExercise(item) {
  return {
    clientId: `local-${item.id}-${Date.now()}`,
    sourceId: item.id,
    type: item.type,
    stem: item.stem,
    optionsText: optionsToText(item.options),
    answer: item.answer ?? '',
    difficulty: Number(item.difficulty ?? 0.5),
    level: 'BASIC',
    kpId: item.kpId ?? form.kpId,
    duplicated: false
  }
}

function applyPicker() {
  const picked = pickerList.value.filter((item) => pickerIds.value.includes(item.id))
  if (!picked.length) return
  pickerApplying.value = true
  try {
    if (pickerMode.value === 'replace' && pickerIndex.value >= 0) {
      exercises.value.splice(pickerIndex.value, 1, bankToExercise(picked[0]))
      ElMessage.success('已更换题目')
    } else {
      picked.forEach((item) => exercises.value.push(bankToExercise(item)))
      ElMessage.success(`已添加 ${picked.length} 道题目`)
    }
    pickerVisible.value = false
  } finally {
    pickerApplying.value = false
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

function loadClasses() {
  fetchTeacherClasses()
    .then((data) => {
      classes.value = toList(data)
        .map((item) => ({ id: item.classId ?? item.id, name: item.className || item.name || '未命名班级' }))
        .filter((item) => item.id !== undefined)
      if (classes.value.length) form.classId = classes.value[0].id
    })
    .catch(() => {
      classes.value = []
    })
}

watch(
  [outlineItems, exercises, form],
  () => {
    if (!initializing.value && editorVisible.value) dirty.value = true
  },
  { deep: true }
)

onMounted(() => {
  loadClasses()
  loadKnowledgePoints()
  loadDrafts()
})

onBeforeUnmount(() => {
  clearInterval(progressTimer)
})
</script>

<style scoped>
.prep-tabs :deep(.el-tabs__header) {
  margin-bottom: 16px;
}
.prep-grid {
  grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr);
  align-items: start;
}
.prep-grid .card {
  margin-bottom: 16px;
}
.gen-form :deep(.el-form-item) {
  margin-bottom: 14px;
}
.gen-form__row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.full {
  width: 100%;
}
.ratio {
  width: 100%;
}
.ratio__row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.ratio__label {
  width: 30px;
  font-size: 12px;
  color: var(--muted);
  flex: none;
}
.ratio__slider {
  flex: 1;
}
.ratio__value {
  width: 42px;
  text-align: right;
  font-size: 12px;
  font-weight: 600;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}
.ratio__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 2px;
}
.ratio__sum {
  font-size: 11.5px;
  font-weight: 600;
}
.ratio__sum.is-ok {
  color: var(--success);
}
.ratio__sum.is-bad {
  color: var(--danger);
}
.tips-list {
  margin: 0 0 16px;
  padding-left: 18px;
  display: grid;
  gap: 8px;
  font-size: 12px;
  line-height: 1.75;
  color: var(--muted);
}
.tips-list strong {
  color: var(--ink-2);
}
.tips-stat {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  padding-top: 14px;
  border-top: 1px dashed var(--line);
}
.tips-stat > div {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.tips-stat__value {
  font-size: 18px;
  font-weight: 700;
  color: var(--ink);
  line-height: 1.2;
}
.tips-stat__label {
  font-size: 11px;
  color: var(--muted-2);
}
.generating-card {
  margin-bottom: 16px;
}
.generating-card__text {
  margin: 10px 0 14px;
  font-size: 12px;
  color: var(--muted);
}
.editor-card {
  margin-bottom: 16px;
}
.editor-title {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  width: 100%;
}
.editor-title__input {
  max-width: 420px;
}
.editor-title__input :deep(input) {
  font-size: 15px;
  font-weight: 650;
}
.outline-list {
  display: grid;
  gap: 10px;
}
.outline-item {
  padding: 11px 12px;
  border: 1px solid #edf1f7;
  border-radius: 10px;
  background: #fbfcfe;
  display: grid;
  gap: 8px;
}
.outline-item__head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.outline-item__badge {
  flex: none;
  width: 20px;
  height: 20px;
  border-radius: 6px;
  display: grid;
  place-items: center;
  font-size: 10.5px;
  font-weight: 700;
  color: var(--brand);
  background: var(--brand-soft);
}
.outline-add {
  justify-self: start;
}
.editor-empty {
  padding: 20px 0;
}
.exercise-item {
  border: 1px solid #edf1f7;
  border-radius: 11px;
  margin-bottom: 10px;
  overflow: hidden;
}
.exercise-item:last-child {
  margin-bottom: 0;
}
.exercise-item__head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 11px;
  background: #f8fafd;
  border-bottom: 1px solid #eef2f8;
  flex-wrap: wrap;
}
.exercise-item__index {
  font-size: 11px;
  font-weight: 700;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}
.exercise-item__type {
  width: 92px;
}
.exercise-item__level {
  width: 84px;
}
.exercise-item__ops {
  margin-left: auto;
  display: flex;
  align-items: center;
}
.exercise-item__body {
  padding: 10px 11px;
  display: grid;
  gap: 8px;
}
.exercise-item__answer {
  display: flex;
  align-items: center;
  gap: 12px;
}
.exercise-item__answer :deep(.el-input) {
  max-width: 320px;
}
.exercise-item__slider {
  flex: 1;
  max-width: 160px;
}
.prep-actions {
  position: sticky;
  bottom: 12px;
  z-index: 5;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  padding: 11px 14px;
  background: rgba(255, 255, 255, 0.94);
  border: 1px solid var(--line);
  border-radius: 12px;
  box-shadow: var(--shadow-md);
  backdrop-filter: blur(8px);
  margin-bottom: 4px;
}
.prep-actions__hint {
  margin-right: auto;
  font-size: 11.5px;
  color: var(--muted-2);
}
.empty-editor {
  text-align: center;
  padding: 34px 20px;
  margin-bottom: 16px;
}
.drafts-card {
  padding: 0;
  overflow: hidden;
}
.drafts-card__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 16px;
  border-bottom: 1px solid var(--line);
}
.draft-title {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink);
}
.picker-toolbar {
  display: flex;
  gap: 9px;
  margin-bottom: 10px;
}
.picker-toolbar__search {
  flex: 1;
}
.picker-list {
  max-height: 380px;
  overflow-y: auto;
  display: grid;
  gap: 7px;
}
.picker-item {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  padding: 10px 11px;
  border: 1px solid #eef2f8;
  border-radius: 9px;
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease;
}
.picker-item:hover {
  border-color: #c9d9f7;
  background: #fbfdff;
}
.picker-item.is-active {
  border-color: var(--brand);
  background: #f5f9ff;
}
.picker-item__body {
  min-width: 0;
  flex: 1;
}
.picker-item__head {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
  margin-bottom: 4px;
}
.picker-item__stem {
  font-size: 12px;
  line-height: 1.65;
  color: var(--ink-2);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.picker-footer__count {
  float: left;
  font-size: 11.5px;
  color: var(--muted-2);
  line-height: 32px;
}
@media (max-width: 1100px) {
  .prep-grid {
    grid-template-columns: 1fr;
  }
}
@media (max-width: 640px) {
  .prep-actions {
    flex-wrap: wrap;
  }
  .prep-actions__hint {
    width: 100%;
    margin-right: 0;
  }
  .exercise-item__answer {
    flex-wrap: wrap;
  }
}
</style>