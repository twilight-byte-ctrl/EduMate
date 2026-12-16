<template>
  <el-dialog
    v-model="visible"
    :title="task ? `开始练习 · ${task.kpName}` : '开始练习'"
    width="640px"
    align-center
    destroy-on-close
    @closed="reset"
  >
    <div v-loading="loading" class="plan-dialog">
      <template v-if="task">
        <div class="plan-dialog__meta">
          <span class="chip chip--brand">知识点 {{ task.kpName }}</span>
          <span class="chip">{{ task.exerciseCount || 5 }} 道题</span>
          <span class="chip">约 {{ task.estimatedMinutes || 15 }} 分钟</span>
          <span v-if="task.reason" class="plan-dialog__reason">{{ task.reason }}</span>
        </div>

        <EmptyState
          v-if="!loading && !exercises.length"
          compact
          title="暂时没有可练习的题目"
          description="可以到练习中心按知识点筛选，或稍后再试。"
        />

        <div v-else class="plan-dialog__list">
          <button
            v-for="(item, index) in exercises"
            :key="item.id"
            type="button"
            class="plan-dialog__item"
            :class="{ 'is-active': index === selected }"
            @click="selected = index"
          >
            <span class="plan-dialog__idx">{{ String(index + 1).padStart(2, '0') }}</span>
            <span class="plan-dialog__body">
              <span class="plan-dialog__title">{{ item.title || item.stem || '未命名题目' }}</span>
              <span class="plan-dialog__sub">
                {{ exerciseTypeLabel(item.type) }}
                <i></i>
                {{ difficultyLabel(item.difficulty) }}
                <i></i>
                {{ item.kpName || task.kpName }}
              </span>
            </span>
            <el-icon v-if="index === selected" class="plan-dialog__check"><CircleCheckFilled /></el-icon>
          </button>
        </div>
      </template>

      <EmptyState v-else compact title="请先选择一个学习任务" />
    </div>

    <template #footer>
      <div class="plan-dialog__footer">
        <el-button :disabled="!task" @click="practiceByKp">按知识点练习</el-button>
        <el-button type="primary" :disabled="!exercises.length" :loading="starting" @click="start">
          开始作答
          <el-icon class="el-icon--right"><Right /></el-icon>
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { fetchExercises } from '@/api/student'
import { difficultyLabel, exerciseTypeLabel, toList } from '@/utils/format'
import EmptyState from './EmptyState.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  task: { type: Object, default: null }
})
const emit = defineEmits(['update:modelValue'])

const router = useRouter()
const visible = computed({
  get: () => props.modelValue,
  set: (val) => emit('update:modelValue', val)
})

const loading = ref(false)
const starting = ref(false)
const exercises = ref([])
const selected = ref(0)

async function load() {
  if (!props.task) return
  loading.value = true
  exercises.value = []
  selected.value = 0
  try {
    const data = await fetchExercises({
      kpId: props.task.kpId,
      count: props.task.exerciseCount || 5
    })
    exercises.value = toList(data).slice(0, props.task.exerciseCount || 5)
  } catch {
    exercises.value = []
  } finally {
    loading.value = false
  }
}

watch(
  () => [props.modelValue, props.task?.kpId],
  ([open]) => {
    if (open) load()
  }
)

function reset() {
  exercises.value = []
  selected.value = 0
  starting.value = false
}

function start() {
  const item = exercises.value[selected.value]
  if (!item) return
  starting.value = true
  router.push({
    name: 'student-practice-detail',
    params: { id: item.id },
    query: props.task?.kpId ? { kpId: props.task.kpId } : {}
  })
  visible.value = false
  starting.value = false
}

function practiceByKp() {
  if (!props.task) return
  router.push({ name: 'student-practice', query: { kpId: props.task.kpId } })
  visible.value = false
}


</script>

<style scoped>
.plan-dialog {
  min-height: 120px;
}
.plan-dialog__meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding-bottom: 14px;
  border-bottom: 1px dashed var(--line);
}
.plan-dialog__reason {
  font-size: 13px;
  color: var(--muted);
  line-height: 1.6;
  margin-left: 2px;
}
.plan-dialog__list {
  display: grid;
  gap: 8px;
  margin-top: 14px;
}
.plan-dialog__item {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  padding: 11px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fff;
  text-align: left;
  cursor: pointer;
  transition: all 0.16s ease;
}
.plan-dialog__item:hover {
  border-color: var(--brand-200);
  background: var(--brand-50);
}
.plan-dialog__item.is-active {
  border-color: var(--brand);
  background: var(--brand-50);
  box-shadow: 0 0 0 3px rgba(225, 94, 23, 0.08);
}
.plan-dialog__idx {
  flex: none;
  width: 28px;
  height: 28px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  font-size: 13px;
  font-weight: 700;
  color: var(--muted);
  background: var(--bg);
  font-variant-numeric: tabular-nums;
}
.plan-dialog__item.is-active .plan-dialog__idx {
  color: #fff;
  background: var(--brand);
}
.plan-dialog__body {
  flex: 1;
  min-width: 0;
  display: grid;
  gap: 3px;
}
.plan-dialog__title {
  font-size: 13px;
  font-weight: 550;
  color: var(--ink);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.plan-dialog__sub {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--muted);
}
.plan-dialog__sub i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: #c3ccdd;
}
.plan-dialog__check {
  color: var(--brand);
  font-size: 17px;
}
.plan-dialog__footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>