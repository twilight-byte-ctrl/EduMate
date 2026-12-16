<template>
  <div class="page practice">
    <PageHeader title="练习中心" subtitle="按课程、知识点与难度筛选题目，提交后即时判分并给出解析">
      <template #tag>
        <el-tag v-if="course?.courseName" type="success" effect="plain" round>{{ course.courseName }}</el-tag>
        <el-tag effect="plain" round>{{ filtered.length }} 道可选题目</el-tag>
      </template>
      <el-button type="primary" @click="openRandom" :disabled="!filtered.length">
        <el-icon><RefreshRight /></el-icon>
        随机一题
      </el-button>
    </PageHeader>

    <section class="card filters">
      <el-select v-model="filters.kpId" placeholder="全部知识点" clearable filterable style="width: 190px" @change="fetchList">
        <el-option v-for="kp in knowledgePoints" :key="kp.id" :label="kp.name" :value="kp.id" />
      </el-select>
      <el-select v-model="filters.difficulty" placeholder="全部难度" clearable style="width: 132px" @change="fetchList">
        <el-option label="简单" value="EASY" />
        <el-option label="中等" value="MEDIUM" />
        <el-option label="困难" value="HARD" />
      </el-select>
      <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 132px">
        <el-option label="未作答" value="new" />
        <el-option label="已作答" value="done" />
      </el-select>
      <el-input v-model="keyword" placeholder="搜索题干关键词" clearable style="width: 220px">
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <div class="filters__spacer"></div>
      <el-button @click="resetFilters">重置</el-button>
    </section>

    <div v-loading="loading" class="exercise-list">
      <template v-if="!loading && !pageItems.length">
        <EmptyState
          title="没有找到符合条件的题目"
          description="试试切换知识点、降低难度，或重置筛选条件。"
        >
          <el-button type="primary" @click="resetFilters">重置筛选</el-button>
        </EmptyState>
      </template>

      <article
        v-for="item in pageItems"
        :key="item.id"
        class="exercise-card"
        :class="{ 'exercise-card--answered': isAnswered(item) }"
        tabindex="0"
        role="button"
        @keydown.enter="open(item.id)"
        @click="open(item.id)"
      >
        <header class="exercise-card__head">
          <span class="chip chip--brand">{{ item.kpName || '未关联知识点' }}</span>
          <span class="chip">{{ exerciseTypeLabel(item.type) }}</span>
          <span class="chip" :class="`chip--${difficultyType(item.difficulty)}`">{{ difficultyLabel(item.difficulty) }}</span>
          <el-tag v-if="isAnswered(item)" size="small" type="success" effect="plain" round class="exercise-card__done">已作答</el-tag>
        </header>
        <h3 class="exercise-card__title">{{ item.title || '未命名题目' }}</h3>
        <p class="exercise-card__stem">{{ item.stem }}</p>
        <footer class="exercise-card__foot">
          <span class="exercise-card__id">#{{ item.id }}</span>
          <span class="exercise-card__go">
            去作答
            <el-icon><Right /></el-icon>
          </span>
        </footer>
      </article>
    </div>

    <div v-if="filtered.length" class="pagination-bar">
      <span class="muted">共 {{ filtered.length }} 道题，第 {{ page }} / {{ totalPages }} 页</span>
      <el-pagination
        v-model:current-page="page"
        :page-size="pageSize"
        :total="filtered.length"
        layout="prev, pager, next"
        background
      />
    </div>

    <ExerciseDialog
      v-model="dialogVisible"
      :exercise-id="activeId"
      @answered="onAnswered"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchExercises } from '@/api/student'
import { fetchKnowledgePoints } from '@/api/meta'
import { difficultyLabel, difficultyType, exerciseTypeLabel, toList } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useCourse } from '@/composables/useCourse'
import ExerciseDialog from './ExerciseDialog.vue'

const route = useRoute()
const router = useRouter()
const { courseId, course } = useCourse()

const loading = ref(false)
const exercises = ref([])
const knowledgePoints = ref([])
const keyword = ref('')
const page = ref(1)
const pageSize = 6
const dialogVisible = ref(false)
const activeId = ref(null)
const answeredIds = ref(new Set())

const filters = ref({
  kpId: route.query.kpId ? Number(route.query.kpId) : '',
  difficulty: '',
  status: ''
})

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return exercises.value.filter((item) => {
    if (filters.value.status === 'new' && isAnswered(item)) return false
    if (filters.value.status === 'done' && !isAnswered(item)) return false
    if (!kw) return true
    return `${item.title || ''}${item.stem || ''}${item.kpName || ''}`.toLowerCase().includes(kw)
  })
})

const totalPages = computed(() => Math.max(1, Math.ceil(filtered.value.length / pageSize)))
const pageItems = computed(() => {
  const start = (page.value - 1) * pageSize
  return filtered.value.slice(start, start + pageSize)
})

watch([keyword, () => filters.value.status], () => {
  page.value = 1
})

watch(totalPages, (val) => {
  if (page.value > val) page.value = val
})

function isAnswered(item) {
  return Boolean(item.answered) || answeredIds.value.has(item.id)
}

async function fetchList() {
  loading.value = true
  page.value = 1
  try {
    const data = await fetchExercises({
      size: 60,
      kpId: filters.value.kpId || undefined,
      difficulty: filters.value.difficulty || undefined,
      courseId: courseId.value || undefined
    })
    exercises.value = toList(data).map((item) => ({
      ...item,
      kpName: item.kpName || item.knowledgePoint || ''
    }))
  } catch {
    exercises.value = []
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

function open(id) {
  activeId.value = id
  dialogVisible.value = true
  if (route.query.exerciseId) {
    router.replace({ name: 'student-practice', query: { ...route.query, exerciseId: undefined } })
  }
}

function openRandom() {
  const item = filtered.value[Math.floor(Math.random() * filtered.value.length)]
  if (item) open(item.id)
}

function onAnswered({ exercise }) {
  answeredIds.value = new Set([...answeredIds.value, exercise.id])
}

function resetFilters() {
  filters.value = { kpId: '', difficulty: '', status: '' }
  keyword.value = ''
  page.value = 1
  fetchList()
}

function syncQueryExercise() {
  const raw = route.query.exerciseId
  if (raw !== undefined && raw !== null && raw !== '') {
    activeId.value = Number(raw)
    dialogVisible.value = true
  }
}

onMounted(async () => {
  await Promise.all([fetchList(), loadKnowledgePoints()])
  syncQueryExercise()
})

watch(
  () => route.query.exerciseId,
  () => syncQueryExercise()
)

/** 切换课程后重置知识点筛选并重新拉题 */
watch(courseId, async () => {
  filters.value = { kpId: '', difficulty: '', status: '' }
  keyword.value = ''
  await Promise.all([fetchList(), loadKnowledgePoints()])
})
</script>

<style scoped>
.filters__spacer {
  flex: 1;
}
.exercise-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  min-height: 180px;
}
.exercise-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px 18px 14px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 13px;
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease, border-color 0.18s ease;
}
.exercise-card:hover {
  transform: translateY(-2px);
  border-color: var(--brand-200);
  box-shadow: 0 14px 30px -22px rgba(88, 54, 23, 0.55);
}
.exercise-card--answered {
  background: linear-gradient(180deg, #fbfefc, #fff);
}
.exercise-card__head {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.exercise-card__done {
  margin-left: auto;
}
.exercise-card__title {
  font-size: 16px;
  font-weight: 650;
  color: var(--ink);
  line-height: 1.45;
  display: -webkit-box;
  -webkit-line-clamp: 1;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.exercise-card__stem {
  flex: 1;
  font-size: 15px;
  line-height: 1.7;
  color: var(--muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 42px;
}
.exercise-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 10px;
  border-top: 1px dashed var(--bg);
}
.exercise-card__id {
  font-size: 13px;
  color: var(--muted);
  font-family: 'SFMono-Regular', Consolas, monospace;
}
.exercise-card__go {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 13px;
  font-weight: 550;
  color: var(--brand);
  opacity: 0.85;
}
.exercise-card:hover .exercise-card__go {
  opacity: 1;
}

.pagination-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 18px;
  padding: 12px 16px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 11px;
}

@media (max-width: 1024px) {
  .exercise-list {
    grid-template-columns: minmax(0, 1fr);
  }
}
@media (max-width: 640px) {
  .pagination-bar {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>