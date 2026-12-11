<template>
  <div class="page admin-models">
    <PageHeader title="模型与知识库" subtitle="配置答疑模型版本，维护检索增强所需的知识切片">
      <template #tag>
        <el-tag effect="plain" round>
          当前启用：{{ activeVersion || '未配置' }}
        </el-tag>
      </template>
    </PageHeader>

    <el-tabs v-model="tab" class="model-tabs">
      <el-tab-pane label="模型版本" name="models">
        <section class="card">
          <div class="card-toolbar">
            <div>
              <h3 class="card__title">模型版本</h3>
              <p class="card__sub">同一时间仅一个版本处于启用状态，切换后对新请求立即生效</p>
            </div>
            <el-button type="primary" @click="openModelDialog()">
              <el-icon><Plus /></el-icon>
              新增版本
            </el-button>
          </div>

          <el-table v-loading="modelsLoading" :data="models" stripe>
            <el-table-column label="版本" min-width="150">
              <template #default="{ row }">
                <div class="version-cell">
                  <span class="version-cell__name">{{ row.version }}</span>
                  <el-tag v-if="row.active" type="success" size="small" effect="light">启用中</el-tag>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="服务商 / 模型" min-width="180">
              <template #default="{ row }">
                <div class="model-cell">
                  <span>{{ row.provider || '—' }}</span>
                  <small class="muted">{{ row.model || '—' }}</small>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="接入地址" min-width="200">
              <template #default="{ row }">
                <span class="mono muted">{{ row.baseUrl || '默认地址' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <el-tag :type="row.active ? 'success' : 'info'" size="small" effect="light">
                  {{ row.active ? '启用中' : '未启用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="创建时间" width="165">
              <template #default="{ row }">
                <span class="muted">{{ formatDate(row.createdAt, true) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="说明" min-width="180">
              <template #default="{ row }">
                <span class="muted clamp-2">{{ row.description || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="130" align="right">
              <template #default="{ row }">
                <el-button
                  v-if="!row.active"
                  text
                  type="primary"
                  size="small"
                  :loading="activating === row.version"
                  @click="activate(row)"
                >
                  启用
                </el-button>
                <span v-else class="muted">当前版本</span>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState
                compact
                title="暂无模型版本"
                description="新增一个模型版本后即可启用，供 AI 答疑与备课生成使用。"
              />
            </template>
          </el-table>
        </section>

        <section class="card guide-card">
          <div class="guide-card__head">
            <span class="guide-card__icon"><el-icon><InfoFilled /></el-icon></span>
            <div>
              <h3 class="card__title">配置提示</h3>
              <p class="card__sub">密钥仅保存在服务端，前端不会回显完整 Key</p>
            </div>
          </div>
          <ul class="guide-list">
            <li>切换版本属于即时生效操作，建议在低峰期进行，并先在测试环境验证回答质量。</li>
            <li>若模型调用持续失败，答疑会自动降级为知识库摘要模式，不影响学生继续提问。</li>
            <li>知识库切片质量直接影响引用准确率，建议每个切片控制在 300–800 字。</li>
          </ul>
        </section>
      </el-tab-pane>

      <el-tab-pane label="知识库" name="knowledge">
        <section class="card">
          <div class="card-toolbar">
            <div class="toolbar-left">
              <el-select
                v-model="kbCourseId"
                placeholder="全部课程"
                clearable
                style="width: 210px"
                @change="loadKnowledge"
              >
                <el-option
                  v-for="course in courses"
                  :key="course.id"
                  :label="course.name"
                  :value="course.id"
                />
              </el-select>
              <el-input
                v-model="kbKeyword"
                placeholder="搜索标题或内容"
                clearable
                style="width: 220px"
              >
                <template #prefix><el-icon><Search /></el-icon></template>
              </el-input>
            </div>
            <el-button type="primary" @click="openKbDialog()">
              <el-icon><Plus /></el-icon>
              新增切片
            </el-button>
          </div>

          <el-table v-loading="kbLoading" :data="filteredKnowledge" stripe>
            <el-table-column label="标题" min-width="200">
              <template #default="{ row }">
                <div class="kb-title">
                  <span>{{ row.title }}</span>
                  <el-tag v-if="row.courseName" size="small" effect="plain">{{ row.courseName }}</el-tag>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="内容摘要" min-width="300">
              <template #default="{ row }">
                <span class="muted clamp-2">{{ plainText(row.content, 120) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="字数" width="90" align="right">
              <template #default="{ row }">
                <span class="muted">{{ (row.content || '').length }}</span>
              </template>
            </el-table-column>
            <el-table-column label="更新时间" width="165">
              <template #default="{ row }">
                <span class="muted">{{ formatDate(row.updatedAt || row.createdAt, true) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="130" align="right">
              <template #default="{ row }">
                <el-button text type="primary" size="small" @click="openKbDialog(row)">编辑</el-button>
                <el-button text type="danger" size="small" @click="removeKnowledge(row)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState compact title="知识库为空" description="添加课程相关的知识切片后，答疑可引用原文回答。" />
            </template>
          </el-table>
          <p v-if="kbAssumption" class="assumption-note">
            说明：知识库编辑接口 <code>PUT /admin/knowledge-base/{id}</code> 在契约中未明确定义，当前按 REST 约定实现，若后端未提供会提示保存失败。
          </p>
        </section>
      </el-tab-pane>
    </el-tabs>

    <el-dialog
      v-model="modelDialogVisible"
      :title="modelForm.version && editingModel ? '编辑模型版本' : '新增模型版本'"
      width="520px"
      destroy-on-close
    >
      <el-form ref="modelFormRef" :model="modelForm" :rules="modelRules" label-width="96px">
        <el-form-item label="版本号" prop="version">
          <el-input v-model="modelForm.version" placeholder="如 deepseek-chat-v1" :disabled="!!editingModel" />
        </el-form-item>
        <el-form-item label="服务商" prop="provider">
          <el-select v-model="modelForm.provider" placeholder="请选择" style="width: 100%">
            <el-option label="DeepSeek" value="deepseek" />
            <el-option label="OpenAI" value="openai" />
            <el-option label="Azure OpenAI" value="azure" />
            <el-option label="Ollama 本地" value="ollama" />
            <el-option label="自定义兼容接口" value="custom" />
          </el-select>
        </el-form-item>
        <el-form-item label="模型名称" prop="model">
          <el-input v-model="modelForm.model" placeholder="如 deepseek-chat" />
        </el-form-item>
        <el-form-item label="接入地址">
          <el-input v-model="modelForm.baseUrl" placeholder="留空使用服务商默认地址" />
        </el-form-item>
        <el-form-item label="API Key">
          <el-input
            v-model="modelForm.apiKey"
            type="password"
            show-password
            placeholder="仅提交到服务端，不回显"
          />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="modelForm.description" type="textarea" :rows="2" maxlength="120" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="modelDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="modelSaving" @click="submitModel">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="kbDialogVisible"
      :title="editingKb ? '编辑知识切片' : '新增知识切片'"
      width="600px"
      destroy-on-close
    >
      <el-form ref="kbFormRef" :model="kbForm" :rules="kbRules" label-width="86px">
        <el-form-item label="所属课程" prop="courseId">
          <el-select v-model="kbForm.courseId" placeholder="请选择课程" style="width: 100%">
            <el-option
              v-for="course in courses"
              :key="course.id"
              :label="course.name"
              :value="course.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="标题" prop="title">
          <el-input v-model="kbForm.title" maxlength="80" show-word-limit placeholder="如 二叉树的前序遍历" />
        </el-form-item>
        <el-form-item label="内容" prop="content">
          <el-input
            v-model="kbForm.content"
            type="textarea"
            :rows="10"
            maxlength="5000"
            show-word-limit
            placeholder="支持 Markdown；建议包含定义、示例与常见误区"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="kbDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="kbSaving" @click="submitKb">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  activateModelVersion,
  createKnowledgeBase,
  createModelVersion,
  deleteKnowledgeBase,
  fetchAdminCourses,
  fetchKnowledgeBase,
  fetchModelVersions,
  updateKnowledgeBase
} from '@/api/admin'
import { formatDate, toList } from '@/utils/format'
import { plainText } from '@/utils/markdown'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const tab = ref('models')

const models = ref([])
const modelsLoading = ref(false)
const activating = ref('')
const activeVersion = computed(() => models.value.find((item) => item.active)?.version || '')

const courses = ref([])
const knowledge = ref([])
const kbLoading = ref(false)
const kbCourseId = ref('')
const kbKeyword = ref('')

const filteredKnowledge = computed(() => {
  const keyword = kbKeyword.value.trim().toLowerCase()
  if (!keyword) return knowledge.value
  return knowledge.value.filter(
    (item) =>
      String(item.title || '').toLowerCase().includes(keyword) ||
      String(item.content || '').toLowerCase().includes(keyword)
  )
})

const kbAssumption = ref(true)

const modelDialogVisible = ref(false)
const modelSaving = ref(false)
const editingModel = ref(null)
const modelFormRef = ref(null)
const modelForm = reactive({
  version: '',
  provider: 'deepseek',
  model: '',
  baseUrl: '',
  apiKey: '',
  description: ''
})
const modelRules = {
  version: [{ required: true, message: '请输入版本号', trigger: 'blur' }],
  provider: [{ required: true, message: '请选择服务商', trigger: 'change' }],
  model: [{ required: true, message: '请输入模型名称', trigger: 'blur' }]
}

const kbDialogVisible = ref(false)
const kbSaving = ref(false)
const editingKb = ref(null)
const kbFormRef = ref(null)
const kbForm = reactive({ courseId: '', title: '', content: '' })
const kbRules = {
  courseId: [{ required: true, message: '请选择课程', trigger: 'change' }],
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
  content: [
    { required: true, message: '请输入内容', trigger: 'blur' },
    { min: 20, message: '内容至少 20 个字符', trigger: 'blur' }
  ]
}

function normalizeModel(item, index) {
  const version = item.version || item.id || item.name || `v${index + 1}`
  const status = String(item.status || '').toUpperCase()
  return {
    version: String(version),
    provider: item.provider || item.vendor || '',
    model: item.model || item.modelName || item.name || '',
    baseUrl: item.baseUrl || item.endpoint || item.apiBase || '',
    active: Boolean(item.active ?? item.isActive ?? item.enabled ?? status === 'ACTIVE'),
    createdAt: item.createdAt || item.createdTime || item.created_at || '',
    description: item.description || item.remark || ''
  }
}

async function loadModels() {
  modelsLoading.value = true
  try {
    const data = await fetchModelVersions({ page: 1, size: 50 })
    models.value = toList(data).map(normalizeModel)
  } catch {
    models.value = []
  } finally {
    modelsLoading.value = false
  }
}

async function loadCourses() {
  try {
    const data = await fetchAdminCourses({ page: 1, size: 200 })
    courses.value = toList(data).map((item) => ({
      id: item.id ?? item.courseId,
      name: item.name || item.title || item.code || '未命名课程'
    }))
  } catch {
    courses.value = []
  }
}

async function loadKnowledge() {
  kbLoading.value = true
  try {
    const data = await fetchKnowledgeBase({
      page: 1,
      size: 100,
      courseId: kbCourseId.value || undefined
    })
    knowledge.value = toList(data).map((item) => ({
      id: item.id ?? item.knowledgeId,
      title: item.title || item.name || '未命名切片',
      content: item.content || item.body || '',
      courseId: item.courseId ?? item.course?.id ?? '',
      courseName: item.courseName || item.course?.name || '',
      createdAt: item.createdAt || item.createdTime || '',
      updatedAt: item.updatedAt || item.updatedTime || ''
    }))
  } catch {
    knowledge.value = []
  } finally {
    kbLoading.value = false
  }
}

function openModelDialog() {
  editingModel.value = null
  Object.assign(modelForm, {
    version: '',
    provider: 'deepseek',
    model: '',
    baseUrl: '',
    apiKey: '',
    description: ''
  })
  modelDialogVisible.value = true
}

async function submitModel() {
  if (!modelFormRef.value) return
  try {
    await modelFormRef.value.validate()
  } catch {
    return
  }
  modelSaving.value = true
  try {
    await createModelVersion({
      version: modelForm.version.trim(),
      provider: modelForm.provider,
      model: modelForm.model.trim(),
      baseUrl: modelForm.baseUrl.trim() || undefined,
      apiKey: modelForm.apiKey.trim() || undefined,
      description: modelForm.description.trim() || undefined
    })
    ElMessage.success('模型版本已创建')
    modelDialogVisible.value = false
    loadModels()
  } catch {
    /* 拦截器提示 */
  } finally {
    modelSaving.value = false
  }
}

async function activate(row) {
  try {
    await ElMessageBox.confirm(
      `启用 ${row.version} 后，所有新的答疑与备课请求将使用该版本，是否继续？`,
      '启用模型版本',
      { type: 'warning', confirmButtonText: '启用', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  activating.value = row.version
  try {
    await activateModelVersion(row.version)
    ElMessage.success(`已启用 ${row.version}`)
    loadModels()
  } catch {
    /* 拦截器提示 */
  } finally {
    activating.value = ''
  }
}

function openKbDialog(row) {
  editingKb.value = row || null
  Object.assign(kbForm, {
    courseId: row?.courseId || kbCourseId.value || '',
    title: row?.title || '',
    content: row?.content || ''
  })
  kbDialogVisible.value = true
}

async function submitKb() {
  if (!kbFormRef.value) return
  try {
    await kbFormRef.value.validate()
  } catch {
    return
  }
  kbSaving.value = true
  const payload = {
    courseId: kbForm.courseId,
    title: kbForm.title.trim(),
    content: kbForm.content.trim()
  }
  try {
    if (editingKb.value) {
      await updateKnowledgeBase(editingKb.value.id, payload)
      ElMessage.success('知识切片已更新')
    } else {
      await createKnowledgeBase(payload)
      ElMessage.success('知识切片已创建')
    }
    kbDialogVisible.value = false
    loadKnowledge()
  } catch {
    /* 拦截器提示 */
  } finally {
    kbSaving.value = false
  }
}

async function removeKnowledge(row) {
  try {
    await ElMessageBox.confirm(`确定删除知识切片「${row.title}」吗？删除后将不再被答疑引用。`, '删除确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteKnowledgeBase(row.id)
    ElMessage.success('已删除')
    loadKnowledge()
  } catch {
    /* 拦截器提示 */
  }
}

watch(tab, (value) => {
  if (value === 'knowledge' && !knowledge.value.length) loadKnowledge()
})

onMounted(() => {
  loadModels()
  loadCourses()
})
</script>

<style scoped>
.model-tabs :deep(.el-tabs__header) {
  margin-bottom: 14px;
}
.card-toolbar {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.toolbar-left {
  display: flex;
  gap: 9px;
  flex-wrap: wrap;
}
.version-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}
.version-cell__name {
  font-weight: 600;
  color: var(--ink);
}
.model-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 12.5px;
}
.mono {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 11.5px;
}
.kb-title {
  display: flex;
  align-items: center;
  gap: 7px;
  font-weight: 500;
  color: var(--ink);
}
.clamp-2 {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  line-height: 1.6;
}
.guide-card {
  margin-top: 14px;
  padding: 15px 18px;
}
.guide-card__head {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  margin-bottom: 9px;
}
.guide-card__icon {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  color: var(--brand);
  background: var(--brand-soft);
  flex: none;
}
.guide-list {
  margin: 0;
  padding-left: 18px;
  display: grid;
  gap: 6px;
  font-size: 12px;
  color: var(--muted);
  line-height: 1.7;
}
.assumption-note {
  margin: 10px 0 0;
  font-size: 11px;
  color: var(--muted-2);
}
</style>