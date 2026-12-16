<template>
  <div class="page mistakes">
    <PageHeader title="错题本" subtitle="按课程、知识点与错因复盘，重练后系统会更新掌握度">
      <template #tag>
        <el-tag v-if="course?.courseName" type="success" effect="plain" round>{{ course.courseName }}</el-tag>
        <el-tag effect="plain" round>{{ total }} 道错题</el-tag>
      </template>
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
    </PageHeader>

    <section class="card filters">
      <el-select v-model="filters.kpId" placeholder="全部知识点" clearable filterable style="width: 190px" @change="reload">
        <el-option v-for="kp in knowledgePoints" :key="kp.id" :label="kp.name" :value="kp.id" />
      </el-select>
      <el-select v-model="filters.errorTag" placeholder="全部错因" clearable style="width: 170px" @change="reload">
        <el-option v-for="tag in errorTagOptions" :key="tag" :label="tag" :value="tag" />
      </el-select>
      <el-select v-model="filters.minCount" placeholder="错误次数" clearable style="width: 140px" @change="reload">
        <el-option label="≥ 1 次" :value="1" />
        <el-option label="≥ 2 次" :value="2" />
        <el-option label="≥ 3 次" :value="3" />
      </el-select>
      <div class="filters__spacer"></div>
      <el-button @click="reset">重置</el-button>
    </section>

    <div v-if="!loading && !items.length" class="card card--pad">
      <EmptyState title="错题本还是空的" description="继续保持！答错的题目会自动收录到这里，方便针对性重练。" />
    </div>

    <div v-loading="loading" class="mistake-list">
      <article v-for="item in items" :key="item.id" class="mistake-card">
        <header class="mistake-card__head">
          <div class="mistake-card__title-row">
            <span class="mistake-card__title">{{ item.title || '练习题目' }}</span>
            <span class="chip chip--brand">{{ item.kpName || '未关联知识点' }}</span>
            <span v-if="item.errorTag" class="chip chip--danger">{{ item.errorTag }}</span>
            <span v-if="item.wrongCount > 1" class="chip chip--warning">错 {{ item.wrongCount }} 次</span>
          </div>
          <span class="mistake-card__time">{{ item.lastAt || '' }}</span>
        </header>

        <p class="mistake-card__stem">{{ item.stem }}</p>

        <div v-if="expandedId === item.id" class="mistake-card__detail">
          <div class="mistake-card__answer">
            <span>正确答案</span>
            <strong>{{ displayAnswer(item.correctAnswer) }}</strong>
          </div>
          <div class="prose" v-html="renderMarkdown(item.solution || '暂无解析')"></div>
        </div>

        <footer class="mistake-card__foot">
          <el-button text size="small" type="primary" @click="toggle(item.id)">
            {{ expandedId === item.id ? '收起解析' : '展开解析' }}
            <el-icon class="el-icon--right">
              <ArrowUp v-if="expandedId === item.id" />
              <ArrowDown v-else />
            </el-icon>
          </el-button>
          <div class="mistake-card__actions">
            <el-button size="small" @click="toggle(item.id)">查看解析</el-button>
            <el-button size="small" type="primary" @click="replay(item.id)">一键重练</el-button>
          </div>
        </footer>
      </article>
    </div>

    <div v-if="total > 0" class="pagination-bar">
      <span class="muted">共 {{ total }} 道错题</span>
      <el-pagination
        v-model:current-page="page"
        :page-size="pageSize"
        :total="total"
        layout="prev, pager, next"
        background
        @current-change="load"
      />
    </div>

    <ExerciseDialog v-model="dialogVisible" :exercise-id="activeId" @answered="onAnswered" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { fetchMistakes } from '@/api/student'
import { fetchKnowledgePoints } from '@/api/meta'
import { toList, toTotal } from '@/utils/format'
import { renderMarkdown } from '@/utils/markdown'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useCourse } from '@/composables/useCourse'
import ExerciseDialog from './ExerciseDialog.vue'

const { courseId, course } = useCourse()

const loading = ref(false)
const items = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const knowledgePoints = ref([])
const dialogVisible = ref(false)
const activeId = ref(null)
const expandedId = ref(null)

const filters = ref({
  kpId: '',
  errorTag: '',
  minCount: ''
})

const errorTagOptions = computed(() => {
  const set = new Set()
  items.value.forEach((item) => {
    if (item.errorTag) set.add(item.errorTag)
  })
  return [...set]
})

function displayAnswer(value) {
  if (value === undefined || value === null || value === '') return '—'
  return Array.isArray(value) ? value.join('、') : String(value)
}

async function load() {
  loading.value = true
  try {
    const data = await fetchMistakes({
      page: page.value,
      size: pageSize,
      courseId: courseId.value || undefined,
      kpId: filters.value.kpId || undefined,
      errorTag: filters.value.errorTag || undefined,
      minCount: filters.value.minCount || undefined
    })
    let list = toList(data).map((item) => ({
      id: item.exerciseId ?? item.id,
      title: item.title || item.exerciseTitle || '练习题目',
      stem: item.stem || item.question || '题目内容暂不可用，重练时可查看完整题干。',
      kpName: item.kpName || item.knowledgePoint || '',
      errorTag: item.errorTag || item.tag || '',
      wrongCount: item.wrongCount ?? item.attempts ?? item.count ?? 1,
      lastAt: item.lastAt || item.wrongAt || item.time || '',
      correctAnswer: item.correctAnswer ?? item.answer,
      solution: item.solution || item.analysis || ''
    }))
    if (filters.value.minCount) {
      list = list.filter((item) => Number(item.wrongCount) >= Number(filters.value.minCount))
    }
    items.value = list
    total.value = toTotal(data, list.length)
  } catch {
    items.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function loadKnowledgePoints() {
  try {
    const data = await fetchKnowledgePoints(courseId.value || undefined)
    knowledgePoints.value = toList(data).map((kp) => ({
      id: kp.kpId ?? kp.id,
      name: kp.name || kp.kpName
    }))
  } catch {
    knowledgePoints.value = []
  }
}

/** 切换课程后重置筛选并重新加载错题 */
watch(courseId, async () => {
  filters.value = { kpId: '', errorTag: '', minCount: '' }
  expandedId.value = null
  page.value = 1
  await Promise.all([load(), loadKnowledgePoints()])
})

function reload() {
  page.value = 1
  load()
}

function reset() {
  filters.value = { kpId: '', errorTag: '', minCount: '' }
  expandedId.value = null
  reload()
}

function toggle(id) {
  expandedId.value = expandedId.value === id ? null : id
}

function replay(id) {
  activeId.value = id
  dialogVisible.value = true
}

function onAnswered() {
  load()
}

onMounted(async () => {
  await Promise.all([load(), loadKnowledgePoints()])
})
</script>

<style scoped>
.filters__spacer {
  flex: 1;
}
.mistake-list {
  display: grid;
  gap: 12px;
  min-height: 120px;
}
.mistake-card {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 13px;
  padding: 15px 18px 12px;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}
.mistake-card:hover {
  border-color: #d5e1f5;
  box-shadow: 0 10px 26px -24px rgba(88, 54, 23, 0.5);
}
.mistake-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}
.mistake-card__title-row {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
  min-width: 0;
}
.mistake-card__title {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ink);
}
.mistake-card__time {
  flex: none;
  font-size: 13px;
  color: var(--muted-2);
}
.mistake-card__stem {
  margin-top: 7px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.mistake-card__detail {
  margin-top: 12px;
  padding: 12px 14px;
  border-radius: 9px;
  background: var(--surface-2);
  border: 1px dashed #e2e9f5;
}
.mistake-card__answer {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 8px;
  font-size: 13px;
  color: var(--muted);
}
.mistake-card__answer strong {
  font-size: 13px;
  color: var(--success);
  font-weight: 650;
}
.mistake-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 10px;
  padding-top: 9px;
  border-top: 1px dashed var(--bg);
}
.mistake-card__foot > .el-button {
  padding-left: 0;
}
.mistake-card__actions {
  display: flex;
  gap: 8px;
}
.pagination-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 16px;
  padding: 12px 16px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 11px;
}
@media (max-width: 640px) {
  .mistake-card__head {
    flex-direction: column;
    gap: 4px;
  }
  .mistake-card__foot {
    flex-direction: column;
    align-items: flex-start;
  }
  .pagination-bar {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>