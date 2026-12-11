<template>
  <div class="page assignments">
    <PageHeader title="作业管理" subtitle="按班级布置练习作业，跟踪提交与得分情况">
      <template #tag>
        <el-tag type="warning" effect="plain" round>接口待对接</el-tag>
      </template>
      <template #actions>
        <el-button :loading="loading" @click="loadDrafts">
          <el-icon><Refresh /></el-icon>
          刷新草稿
        </el-button>
      </template>
    </PageHeader>

    <el-alert
      class="pending-alert"
      type="warning"
      show-icon
      :closable="false"
      title="后端尚未提供作业接口，当前为本地草稿方案"
      description="本页已按「班级 + 截止时间 + 题库选题」完成布置流程，草稿保存在浏览器本地；待后端提供 /teacher/assignments 系列接口后，可将「保存草稿」替换为真实提交。"
    />

    <el-tabs v-model="activeTab" class="assign-tabs">
      <el-tab-pane label="布置作业" name="create">
        <div class="layout-two">
          <section class="card form-card">
            <h3 class="section-title">基本信息</h3>
            <el-form label-position="top" class="assign-form">
              <el-form-item label="作业标题" required>
                <el-input v-model="form.title" maxlength="60" show-word-limit placeholder="例如：第 4 章 循环结构 课后练习" />
              </el-form-item>
              <div class="form-row">
                <el-form-item label="选择班级" required>
                  <el-select v-model="form.classId" placeholder="请选择班级" filterable class="full">
                    <el-option v-for="item in classes" :key="item.id" :label="item.name" :value="item.id" />
                  </el-select>
                </el-form-item>
                <el-form-item label="截止时间" required>
                  <el-date-picker
                    v-model="form.endTime"
                    type="datetime"
                    placeholder="选择截止时间"
                    value-format="YYYY-MM-DD HH:mm:ss"
                    class="full"
                  />
                </el-form-item>
              </div>
              <el-form-item label="作业说明">
                <el-input
                  v-model="form.description"
                  type="textarea"
                  :rows="3"
                  maxlength="300"
                  show-word-limit
                  placeholder="补充说明，例如完成要求、提交注意事项"
                />
              </el-form-item>
            </el-form>
          </section>

          <section class="card form-card">
            <div class="exercises-head">
              <h3 class="section-title">题目清单</h3>
              <el-button type="primary" plain size="small" @click="openPicker">
                <el-icon><Plus /></el-icon>
                从题库选题
              </el-button>
            </div>

            <div v-if="form.exercises.length" class="selected-list">
              <div v-for="(item, index) in form.exercises" :key="item.id" class="selected-item">
                <span class="selected-item__index">{{ index + 1 }}</span>
                <div class="selected-item__body">
                  <p class="selected-item__stem">{{ item.stem }}</p>
                  <div class="selected-item__meta">
                    <span class="chip chip--brand">{{ exerciseTypeLabel(item.type) }}</span>
                    <span class="chip">{{ difficultyLabel(item.difficulty) }}</span>
                  </div>
                </div>
                <el-button text type="danger" size="small" @click="removeItem(index)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
            </div>
            <EmptyState
              v-else
              compact
              title="还没有选择题目"
              description="从题库中挑选题目，组成本次作业。"
            />

            <div class="form-actions">
              <el-button @click="saveDraft" :loading="saving">
                <el-icon><DocumentAdd /></el-icon>
                保存草稿
              </el-button>
              <el-tooltip content="后端接口待提供，暂不可发布" placement="top">
                <span>
                  <el-button type="primary" disabled>发布作业</el-button>
                </span>
              </el-tooltip>
            </div>
          </section>
        </div>
      </el-tab-pane>

      <el-tab-pane label="作业草稿" name="drafts">
        <section class="card table-card">
          <el-table :data="drafts" stripe class="data-table">
            <el-table-column prop="title" label="作业标题" min-width="240">
              <template #default="{ row }">
                <span class="draft-title">{{ row.title }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="className" label="班级" width="150" />
            <el-table-column label="题目数" width="90">
              <template #default="{ row }">{{ row.exercises.length }}</template>
            </el-table-column>
            <el-table-column label="截止时间" width="180">
              <template #default="{ row }">
                <span class="muted">{{ row.endTime }}</span>
              </template>
            </el-table-column>
            <el-table-column label="创建时间" width="150">
              <template #default="{ row }">
                <span class="muted">{{ formatDate(row.createdAt, true) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="160" align="right">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="viewDraft(row)">查看</el-button>
                <el-button text type="danger" size="small" @click="deleteDraft(row.id)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState compact title="暂无作业草稿" description="在「布置作业」中保存后，草稿会出现在这里。" />
            </template>
          </el-table>
        </section>
      </el-tab-pane>
    </el-tabs>

    <ExercisePickerDialog
      v-model="pickerVisible"
      :excluded-ids="selectedIds"
      @confirm="appendItems"
    />

    <el-dialog v-model="draftVisible" title="作业草稿详情" width="560px">
      <template v-if="currentDraft">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="标题" :span="2">{{ currentDraft.title }}</el-descriptions-item>
          <el-descriptions-item label="班级">{{ currentDraft.className }}</el-descriptions-item>
          <el-descriptions-item label="截止时间">{{ currentDraft.endTime }}</el-descriptions-item>
          <el-descriptions-item label="题目数">{{ currentDraft.exercises.length }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatDate(currentDraft.createdAt, true) }}</el-descriptions-item>
        </el-descriptions>
        <div class="draft-exercises">
          <div v-for="(item, index) in currentDraft.exercises" :key="item.id" class="draft-exercise">
            <span class="draft-exercise__index">{{ index + 1 }}</span>
            <span>{{ item.stem }}</span>
          </div>
        </div>
      </template>
      <template #footer>
        <el-button @click="draftVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchTeacherClasses } from '@/api/teacher'
import { difficultyLabel, exerciseTypeLabel, formatDate, toList } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import ExercisePickerDialog from '@/components/teacher/ExercisePickerDialog.vue'

const STORAGE_KEY = 'edumate.assignmentDrafts'

const activeTab = ref('create')
const classes = ref([])
const loading = ref(false)
const saving = ref(false)
const pickerVisible = ref(false)
const drafts = ref([])
const draftVisible = ref(false)
const currentDraft = ref(null)

const form = reactive({
  title: '',
  classId: null,
  endTime: '',
  description: '',
  exercises: []
})

const selectedIds = computed(() => form.exercises.map((item) => item.id))

function loadClasses() {
  fetchTeacherClasses()
    .then((data) => {
      classes.value = toList(data)
        .map((item) => ({ id: item.id ?? item.classId, name: item.className || item.name }))
        .filter((item) => item.id !== undefined)
    })
    .catch(() => {
      classes.value = []
    })
}

function readDrafts() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    const parsed = raw ? JSON.parse(raw) : []
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

function persist(list) {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(list))
  } catch {
    /* 存储不可用时忽略 */
  }
}

function loadDrafts() {
  loading.value = true
  drafts.value = readDrafts()
  window.setTimeout(() => {
    loading.value = false
  }, 180)
}

function openPicker() {
  pickerVisible.value = true
}

function appendItems(items) {
  const exists = new Set(selectedIds.value)
  items.forEach((item) => {
    if (!exists.has(item.id)) {
      form.exercises.push(item)
      exists.add(item.id)
    }
  })
  if (items.length) ElMessage.success(`已添加 ${items.length} 道题目`)
}

function removeItem(index) {
  form.exercises.splice(index, 1)
}

function validate() {
  if (!form.title.trim()) {
    ElMessage.warning('请填写作业标题')
    return false
  }
  if (!form.classId) {
    ElMessage.warning('请选择班级')
    return false
  }
  if (!form.endTime) {
    ElMessage.warning('请选择截止时间')
    return false
  }
  if (!form.exercises.length) {
    ElMessage.warning('请至少选择一道题目')
    return false
  }
  return true
}

function saveDraft() {
  if (!validate()) return
  saving.value = true
  const className = classes.value.find((item) => item.id === form.classId)?.name || ''
  const draft = {
    id: `draft-${Date.now()}`,
    title: form.title.trim(),
    classId: form.classId,
    className,
    endTime: form.endTime,
    description: form.description.trim(),
    exercises: form.exercises.map((item) => ({ ...item })),
    createdAt: new Date().toISOString()
  }
  const list = [draft, ...readDrafts()]
  persist(list)
  drafts.value = list
  saving.value = false
  ElMessage.success('作业草稿已保存到本地')
  form.title = ''
  form.description = ''
  form.exercises = []
  activeTab.value = 'drafts'
}

function viewDraft(row) {
  currentDraft.value = row
  draftVisible.value = true
}

function deleteDraft(id) {
  const list = readDrafts().filter((item) => item.id !== id)
  persist(list)
  drafts.value = list
  ElMessage.success('草稿已删除')
}

onMounted(() => {
  loadClasses()
  loadDrafts()
})
</script>

<style scoped>
.pending-alert {
  margin-bottom: 14px;
  border-radius: var(--radius);
}
.assign-tabs :deep(.el-tabs__header) {
  margin-bottom: 14px;
}
.layout-two {
  display: grid;
  grid-template-columns: minmax(320px, 0.9fr) minmax(360px, 1.1fr);
  gap: 14px;
  align-items: start;
}
.form-card {
  padding: 18px 20px 14px;
}
.section-title {
  font-size: 14px;
  font-weight: 700;
  color: var(--ink);
  margin-bottom: 14px;
}
.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.full {
  width: 100%;
}
.assign-form :deep(.el-form-item) {
  margin-bottom: 15px;
}
.exercises-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.selected-list {
  display: grid;
  gap: 8px;
  max-height: 380px;
  overflow-y: auto;
  padding-right: 2px;
}
.selected-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fbfcfe;
}
.selected-item__index {
  flex: none;
  width: 20px;
  height: 20px;
  margin-top: 1px;
  border-radius: 6px;
  display: grid;
  place-items: center;
  font-size: 11px;
  font-weight: 700;
  color: #fff;
  background: var(--brand);
}
.selected-item__body {
  flex: 1;
  min-width: 0;
}
.selected-item__stem {
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--ink-2);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.selected-item__meta {
  display: flex;
  gap: 5px;
  margin-top: 6px;
}
.form-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px dashed var(--line);
}
.table-card {
  padding: 0;
  overflow: hidden;
}
.draft-title {
  font-weight: 600;
  color: var(--ink);
}
.draft-exercises {
  margin-top: 12px;
  display: grid;
  gap: 7px;
  max-height: 260px;
  overflow-y: auto;
}
.draft-exercise {
  display: flex;
  gap: 9px;
  font-size: 12.5px;
  color: var(--ink-2);
  line-height: 1.6;
}
.draft-exercise__index {
  flex: none;
  color: var(--brand);
  font-weight: 700;
}
@media (max-width: 1024px) {
  .layout-two {
    grid-template-columns: 1fr;
  }
}
@media (max-width: 640px) {
  .form-row {
    grid-template-columns: 1fr;
  }
}
</style>