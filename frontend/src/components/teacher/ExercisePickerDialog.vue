<template>
  <el-dialog
    :model-value="modelValue"
    title="从题库选题"
    width="680px"
    :close-on-click-modal="false"
    class="picker-dialog"
    @update:model-value="close"
  >
    <div class="picker-toolbar">
      <el-input
        v-model="keyword"
        placeholder="搜索题干关键词"
        clearable
        class="picker-toolbar__search"
        @keyup.enter="reload"
        @clear="reload"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>
      <el-select v-model="type" placeholder="全部题型" clearable class="picker-toolbar__type" @change="reload">
        <el-option
          v-for="(label, value) in EXERCISE_TYPE_LABEL"
          :key="value"
          :label="label"
          :value="value"
        />
      </el-select>
      <el-button :loading="loading" @click="reload">搜索</el-button>
    </div>

    <div v-loading="loading" class="picker-list">
      <div
        v-for="item in rows"
        :key="item.id"
        class="picker-item"
        :class="{ 'picker-item--disabled': isExcluded(item.id) }"
        @click="toggle(item)"
      >
        <el-checkbox
          :model-value="isChecked(item.id)"
          :disabled="isExcluded(item.id)"
          @click.stop
          @change="toggle(item)"
        />
        <div class="picker-item__body">
          <p class="picker-item__stem">{{ item.stem }}</p>
          <div class="picker-item__meta">
            <span class="chip chip--brand">{{ exerciseTypeLabel(item.type) }}</span>
            <span class="chip">{{ difficultyLabel(item.difficulty) }}</span>
            <span v-if="item.kpName" class="chip">{{ item.kpName }}</span>
            <span v-if="isExcluded(item.id)" class="picker-item__excluded">已在清单中</span>
          </div>
        </div>
      </div>
      <EmptyState v-if="!loading && !rows.length" compact title="没有找到题目" description="换个关键词试试。" />
    </div>

    <div class="picker-footer">
      <span class="muted">已选 {{ selected.length }} 道</span>
      <el-pagination
        v-model:current-page="page"
        :page-size="pageSize"
        :total="total"
        layout="prev, pager, next"
        background
        small
        @current-change="load"
      />
    </div>

    <template #footer>
      <el-button @click="close(false)">取消</el-button>
      <el-button type="primary" :disabled="!selected.length" @click="confirm">添加所选</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, watch } from 'vue'
import { fetchTeacherExercises } from '@/api/teacher'
import {
  difficultyLabel,
  exerciseTypeLabel,
  EXERCISE_TYPE_LABEL,
  toList,
  toTotal
} from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  excludedIds: { type: Array, default: () => [] }
})
const emit = defineEmits(['update:modelValue', 'confirm'])

const keyword = ref('')
const type = ref('')
const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 8
const loading = ref(false)
const selected = ref([])

function normalize(item) {
  return {
    id: item.id ?? item.exerciseId,
    stem: item.stem || '',
    type: item.type || 'SINGLE',
    difficulty: Number(item.difficulty ?? 0.5),
    kpName: item.kpName || item.knowledgePointName || ''
  }
}

async function load() {
  loading.value = true
  try {
    const data = await fetchTeacherExercises({
      page: page.value,
      size: pageSize,
      keyword: keyword.value.trim() || undefined,
      type: type.value || undefined
    })
    rows.value = toList(data).map(normalize)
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

function isExcluded(id) {
  return props.excludedIds.includes(id)
}

function isChecked(id) {
  return selected.value.some((item) => item.id === id)
}

function toggle(item) {
  if (isExcluded(item.id)) return
  const index = selected.value.findIndex((row) => row.id === item.id)
  if (index >= 0) selected.value.splice(index, 1)
  else selected.value.push({ ...item })
}

function close(value) {
  if (value === false) selected.value = []
  emit('update:modelValue', false)
}

function confirm() {
  emit('confirm', selected.value.map((item) => ({ ...item })))
  selected.value = []
  emit('update:modelValue', false)
}

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      selected.value = []
      page.value = 1
      load()
    }
  }
)

defineExpose({ load })
</script>

<style scoped>
.picker-toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}
.picker-toolbar__search {
  flex: 1;
}
.picker-toolbar__type {
  width: 132px;
}
.picker-list {
  min-height: 280px;
  max-height: 46vh;
  overflow-y: auto;
  display: grid;
  gap: 8px;
  padding-right: 2px;
}
.picker-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  cursor: pointer;
  transition: border-color 0.18s ease, background 0.18s ease;
}
.picker-item:hover {
  border-color: var(--brand-line);
  background: var(--brand-soft);
}
.picker-item--disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.picker-item__body {
  flex: 1;
  min-width: 0;
}
.picker-item__stem {
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--ink-2);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.picker-item__meta {
  display: flex;
  gap: 5px;
  margin-top: 6px;
  flex-wrap: wrap;
}
.picker-item__excluded {
  font-size: 11px;
  color: var(--warning);
}
.picker-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 12px;
}
</style>