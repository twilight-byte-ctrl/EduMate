<template>
  <el-dialog
    v-model="visible"
    width="760px"
    align-center
    destroy-on-close
    class="exercise-dialog"
    :close-on-click-modal="false"
    @closed="onClosed"
  >
    <template #header>
      <div class="ex-head">
        <span class="ex-head__title">{{ result ? '作答结果' : '题目作答' }}</span>
        <span v-if="exercise" class="ex-head__meta">
          <el-tag size="small" effect="plain">{{ exerciseTypeLabel(exercise.type) }}</el-tag>
          <el-tag size="small" :type="difficultyType(exercise.difficulty)" effect="light">
            {{ difficultyLabel(exercise.difficulty) }}
          </el-tag>
          <span class="ex-head__timer">
            <el-icon><Timer /></el-icon>
            {{ formatDuration(elapsed) }}
          </span>
        </span>
      </div>
    </template>

    <div v-loading="loading" class="ex-body">
      <template v-if="exercise">
        <div class="ex-stem">
          <span v-if="exercise.kpName" class="chip chip--brand">{{ exercise.kpName }}</span>
          <h2 class="ex-stem__title">{{ exercise.title || '请作答' }}</h2>
          <p class="ex-stem__text">{{ exercise.stem }}</p>
        </div>

        <!-- 作答区 -->
        <div v-if="!result" class="ex-answer">
          <template v-if="exercise.type === 'SINGLE' || exercise.type === 'JUDGE'">
            <el-radio-group v-model="answer" class="ex-options">
              <label
                v-for="option in normalizedOptions"
                :key="option.key"
                class="ex-option"
                :class="{ 'is-selected': answer === option.key }"
              >
                <el-radio :value="option.key" class="ex-option__radio">
                  <span class="ex-option__key">{{ option.key }}</span>
                  <span class="ex-option__text">{{ option.text }}</span>
                </el-radio>
              </label>
            </el-radio-group>
          </template>

          <template v-else-if="exercise.type === 'MULTIPLE'">
            <el-checkbox-group v-model="answer" class="ex-options">
              <label
                v-for="option in normalizedOptions"
                :key="option.key"
                class="ex-option"
                :class="{ 'is-selected': selectedKeys.includes(option.key) }"
              >
                <el-checkbox :value="option.key" class="ex-option__radio">
                  <span class="ex-option__key">{{ option.key }}</span>
                  <span class="ex-option__text">{{ option.text }}</span>
                </el-checkbox>
              </label>
            </el-checkbox-group>
            <p class="ex-hint-text">多选题，请选择所有正确选项</p>
          </template>

          <template v-else>
            <el-input
              v-model="answer"
              type="textarea"
              :rows="4"
              maxlength="1000"
              show-word-limit
              :placeholder="exercise.type === 'FILL' ? '请输入答案' : '请输入你的作答，尽可能完整'"
            />
          </template>

          <div v-if="showHint" class="ex-hint">
            <div class="ex-hint__head">
              <el-icon><MagicStick /></el-icon>
              AI 提示
              <el-button text size="small" @click="showHint = false">收起</el-button>
            </div>
            <p v-if="hintLoading" class="ex-hint__loading">正在生成提示…</p>
            <p v-else class="ex-hint__text">{{ hintText }}</p>
          </div>

          <div class="ex-actions">
            <el-button :loading="hintLoading" :disabled="hintLoading" @click="askHint">
              <el-icon><Sunny /></el-icon>
              不会，求提示
            </el-button>
            <el-button @click="askAi">
              <el-icon><ChatDotRound /></el-icon>
              向 AI 提问
            </el-button>
            <el-button type="primary" :loading="submitting" @click="submit">提交答案</el-button>
          </div>
        </div>

        <!-- 结果区 -->
        <div v-else class="ex-result">
          <div class="ex-result__banner" :class="result.correct ? 'is-correct' : 'is-wrong'">
            <el-icon :size="22"><CircleCheckFilled v-if="result.correct" /><CircleCloseFilled v-else /></el-icon>
            <div>
              <strong>{{ result.correct ? '回答正确' : '回答错误' }}</strong>
              <p v-if="result.correct">继续保持，这道题的知识点掌握度已更新。</p>
              <p v-else>
                正确答案：<b>{{ displayCorrectAnswer }}</b>
                <span v-if="result.errorTag" class="ex-result__tag">错因：{{ result.errorTag }}</span>
              </p>
            </div>
          </div>

          <div class="ex-result__grid">
            <div class="ex-result__block">
              <h4>解析</h4>
              <div class="prose" v-html="renderMarkdown(result.solution || '暂无解析')"></div>
            </div>
            <aside class="ex-result__side">
              <div v-if="result.mastery" class="ex-mastery">
                <span class="ex-mastery__label">
                  {{ exercise.kpName || result.mastery.kpName || '知识点' }}掌握度
                </span>
                <div class="ex-mastery__values">
                  <span>{{ percentNumber(result.mastery.before) }}%</span>
                  <el-icon><Right /></el-icon>
                  <strong :class="{ 'is-up': Number(result.mastery.after) >= Number(result.mastery.before) }">
                    {{ percentNumber(result.mastery.after) }}%
                  </strong>
                </div>
                <MasteryBar :score="result.mastery.after" size="sm" />
                <span class="ex-mastery__delta">
                  {{ Number(result.mastery.after) >= Number(result.mastery.before) ? '+' : '' }}{{ percentNumber(result.mastery.delta) }}%
                </span>
              </div>

              <div v-if="result.warning" class="ex-warning">
                <el-icon><WarningFilled /></el-icon>
                <p>系统检测到连续未掌握，已为教师生成学业预警。</p>
              </div>

              <div v-if="result.recommendations?.length" class="ex-reco">
                <h4>相似题推荐</h4>
                <button
                  v-for="item in result.recommendations.slice(0, 4)"
                  :key="item.exerciseId"
                  type="button"
                  class="ex-reco__item"
                  @click="switchExercise(item.exerciseId)"
                >
                  <span class="ex-reco__title">{{ item.title }}</span>
                  <span class="ex-reco__reason">{{ item.reason }}</span>
                </button>
              </div>
            </aside>
          </div>

          <div class="ex-actions ex-actions--result">
            <el-button @click="close">完成</el-button>
            <el-button type="primary" @click="switchExercise(exercise.id)">
              再练一次
            </el-button>
          </div>
        </div>
      </template>

      <EmptyState v-else-if="!loading" title="题目加载失败" description="题目不存在或已下架，请返回列表重试。" />
    </div>
  </el-dialog>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { askQa, fetchExercise, submitAnswer } from '@/api/student'
import {
  difficultyLabel,
  difficultyType,
  exerciseTypeLabel,
  formatDuration,
  percentNumber
} from '@/utils/format'
import { renderMarkdown } from '@/utils/markdown'
import EmptyState from '@/components/EmptyState.vue'
import MasteryBar from '@/components/MasteryBar.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  exercise: { type: Object, default: null },
  exerciseId: { type: [Number, String], default: null }
})
const emit = defineEmits(['update:modelValue', 'answered', 'closed'])

const router = useRouter()
const visible = computed({
  get: () => props.modelValue,
  set: (val) => emit('update:modelValue', val)
})

const loading = ref(false)
const submitting = ref(false)
const current = ref(null)
const answer = ref('')
const result = ref(null)
const elapsed = ref(0)
const hintLoading = ref(false)
const hintText = ref('')
const showHint = ref(false)

let timer = null
let startedAt = 0

const exercise = computed(() => current.value || props.exercise)

const selectedKeys = computed(() => (Array.isArray(answer.value) ? answer.value : []))

const normalizedOptions = computed(() => {
  const raw = exercise.value?.options || []
  if (raw.length) {
    return raw.map((opt, index) => {
      if (typeof opt === 'string') return { key: String.fromCharCode(65 + index), text: opt }
      const key = opt.key || opt.optionKey || opt.value || String.fromCharCode(65 + index)
      return { key: String(key), text: opt.text ?? opt.content ?? opt.label ?? '' }
    })
  }
  if (exercise.value?.type === 'JUDGE') {
    return [
      { key: 'A', text: '正确' },
      { key: 'B', text: '错误' }
    ]
  }
  return []
})

const displayCorrectAnswer = computed(() => {
  const value = result.value?.correctAnswer
  if (value === undefined || value === null || value === '') return '—'
  return Array.isArray(value) ? value.join('、') : String(value)
})

function startTimer() {
  stopTimer()
  startedAt = Date.now()
  elapsed.value = 0
  timer = setInterval(() => {
    elapsed.value = Math.floor((Date.now() - startedAt) / 1000)
  }, 1000)
}
function stopTimer() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
}

function resetState() {
  // 多选题的 v-model 必须是数组，单选/判断/填空是字符串；若类型不匹配，el-checkbox-group 会静默不响应点击。
  answer.value = exercise.value?.type === 'MULTIPLE' ? [] : ''
  result.value = null
  hintText.value = ''
  showHint.value = false
  hintLoading.value = false
  elapsed.value = 0
}

async function openExercise(id) {
  loading.value = true
  try {
    current.value = await fetchExercise(id)
    resetState()
    startTimer()
  } catch {
    current.value = null
    resetState()
  } finally {
    loading.value = false
  }
}

watch(
  () => props.modelValue,
  async (open) => {
    if (!open) {
      stopTimer()
      return
    }
    if (props.exercise?.id) {
      current.value = props.exercise
      resetState()
      startTimer()
      return
    }
    if (props.exerciseId) {
      await openExercise(props.exerciseId)
    }
  }
)

function buildAnswer() {
  if (exercise.value?.type === 'MULTIPLE') return Array.isArray(answer.value) ? answer.value : []
  return typeof answer.value === 'string' ? answer.value.trim() : answer.value
}

function validateAnswer() {
  const value = buildAnswer()
  if (exercise.value?.type === 'MULTIPLE') {
    if (!value.length) {
      ElMessage.warning('请至少选择一个选项')
      return false
    }
    return true
  }
  if (value === '' || value === null || value === undefined) {
    ElMessage.warning('请先作答后再提交')
    return false
  }
  return true
}

async function submit() {
  if (submitting.value || !exercise.value) return
  if (!validateAnswer()) return
  submitting.value = true
  try {
    const data = await submitAnswer({
      exerciseId: exercise.value.id,
      answer: buildAnswer(),
      durationSec: Math.max(1, Math.floor((Date.now() - startedAt) / 1000))
    })
    stopTimer()
    result.value = {
      ...data,
      correct: Boolean(data?.correct),
      recommendations: data?.recommendations || []
    }
    emit('answered', { exercise: exercise.value, result: result.value })
    if (data?.correct) ElMessage.success('回答正确，掌握度已更新')
    else ElMessage.warning('回答错误，已加入错题本')
  } catch {
    /* 错误提示由拦截器统一处理 */
  } finally {
    submitting.value = false
  }
}

function localHint() {
  const kp = exercise.value?.kpName || '该知识点'
  const type = exercise.value?.type
  if (type === 'MULTIPLE') return `本题为多选题，考查「${kp}」。建议逐项判断每个选项是否符合定义，注意“至少”“全部”等限定词，不要遗漏正确选项。`
  if (type === 'JUDGE') return `本题为判断题，考查「${kp}」。建议先回忆相关定义与边界条件，再判断表述是否绝对化。`
  if (type === 'FILL') return `本题为填空题，考查「${kp}」。建议根据题干关键词回忆术语的准确写法，注意专有名词与单位。`
  return `本题考查「${kp}」。建议先圈出题干中的关键词，回忆对应的定义与典型例题，再逐项排除明显错误的选项。`
}

async function askHint() {
  showHint.value = true
  if (hintText.value || hintLoading.value) return
  hintLoading.value = true
  try {
    const data = await askQa({
      question: `我在做这道题：「${exercise.value.stem}」。请给我一个不直接透露答案的思路提示，引导我自己想出解法。`,
      exerciseId: exercise.value.id,
      mode: 'HINT'
    })
    hintText.value = data?.answer || localHint()
  } catch {
    hintText.value = localHint()
  } finally {
    hintLoading.value = false
  }
}

function askAi() {
  const id = exercise.value?.id
  visible.value = false
  router.push({ name: 'student-qa', query: { exerciseId: id, question: exercise.value?.stem || '' } })
}

function switchExercise(id) {
  if (!id) return
  openExercise(id)
}

function close() {
  visible.value = false
}

function onClosed() {
  stopTimer()
  current.value = null
  resetState()
  emit('closed')
}

onBeforeUnmount(stopTimer)
</script>

<style scoped>
.exercise-dialog :deep(.el-dialog__body) {
  padding-top: 6px;
}
.ex-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding-right: 26px;
}
.ex-head__title {
  font-size: 16px;
  font-weight: 650;
  color: var(--ink);
}
.ex-head__meta {
  display: flex;
  align-items: center;
  gap: 7px;
}
.ex-head__timer {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 13px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}
.ex-body {
  min-height: 220px;
}
.ex-stem {
  padding: 4px 0 14px;
  border-bottom: 1px dashed var(--line);
}
.ex-stem__title {
  margin-top: 8px;
  font-size: 18px;
  font-weight: 650;
  line-height: 1.5;
  color: var(--ink);
}
.ex-stem__text {
  margin-top: 6px;
  font-size: 16px;
  line-height: 1.85;
  color: var(--ink-2);
  white-space: pre-wrap;
}
.ex-options {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  overflow-wrap: anywhere;
  gap: 8px;
  margin-top: 16px;
}
.ex-options :deep(.el-radio),
.ex-options :deep(.el-checkbox) {
  height: auto;
  width: 100%;
  margin-right: 0;
}
.ex-options :deep(.el-radio__label),
.ex-options :deep(.el-checkbox__label) {
  min-width: 0;
  white-space: normal;
}
.ex-option {
  display: block;
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 11px 13px;
  cursor: pointer;
  transition: all 0.15s ease;
  background: #fff;
}
.ex-option:hover {
  border-color: var(--brand-200);
  background: var(--brand-50);
}
.ex-option.is-selected {
  border-color: var(--brand);
  background: var(--brand-50);
  box-shadow: 0 0 0 3px rgba(225, 94, 23, 0.07);
}
.ex-option__key {
  display: inline-grid;
  place-items: center;
  width: 20px;
  height: 20px;
  margin-right: 8px;
  border-radius: 6px;
  font-size: 13px;
  font-weight: 700;
  color: var(--brand);
  background: var(--brand-50);
  vertical-align: middle;
}
.ex-option__text {
  font-size: 15px;
  line-height: 1.6;
  color: var(--ink-2);
  vertical-align: middle;
}
.ex-hint-text {
  margin-top: 8px;
  font-size: 13px;
  color: var(--muted-2);
}
.ex-answer :deep(.el-textarea__inner) {
  margin-top: 16px;
}
.ex-hint {
  margin-top: 14px;
  padding: 11px 13px;
  border-radius: 9px;
  background: #fffaeb;
  border: 1px solid #fdeccb;
}
.ex-hint__head {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  font-weight: 600;
  color: #b54708;
}
.ex-hint__head .el-button {
  margin-left: auto;
}
.ex-hint__text,
.ex-hint__loading {
  margin-top: 5px;
  font-size: 13px;
  line-height: 1.75;
  color: #7a4a0d;
  white-space: pre-wrap;
}
.ex-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 18px;
}
.ex-actions--result {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px dashed var(--line);
}

.ex-result__banner {
  display: flex;
  gap: 10px;
  padding: 13px 14px;
  border-radius: 10px;
  margin-top: 14px;
}
.ex-result__banner.is-correct {
  color: var(--success);
  background: #ecfdf3;
  border: 1px solid #d1fadf;
}
.ex-result__banner.is-wrong {
  color: #b42318;
  background: #fef3f2;
  border: 1px solid #fee4e2;
}
.ex-result__banner .el-icon {
  margin-top: 2px;
}
.ex-result__banner strong {
  font-size: 14px;
  font-weight: 650;
}
.ex-result__banner p {
  margin-top: 3px;
  font-size: 13px;
  line-height: 1.65;
  opacity: 0.9;
}
.ex-result__tag {
  display: inline-block;
  margin-left: 8px;
  padding: 1px 6px;
  border-radius: 4px;
  background: rgba(180, 35, 24, 0.08);
}
.ex-result__grid {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(220px, 1fr);
  gap: 18px;
  margin-top: 16px;
}
.ex-result__block h4,
.ex-reco h4 {
  font-size: 13px;
  font-weight: 650;
  color: var(--ink);
  margin-bottom: 6px;
}
.ex-result__side {
  display: grid;
  gap: 12px;
  align-content: start;
}
.ex-mastery {
  padding: 11px 12px;
  border-radius: 9px;
  background: var(--surface-2);
  border: 1px solid var(--bg);
}
.ex-mastery__label {
  font-size: 13px;
  color: var(--muted);
}
.ex-mastery__values {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 3px 0 6px;
  font-size: 13px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}
.ex-mastery__values strong {
  font-size: 15px;
  color: #b42318;
}
.ex-mastery__values strong.is-up {
  color: var(--success);
}
.ex-mastery__delta {
  display: inline-block;
  margin-top: 5px;
  font-size: 13px;
  color: var(--muted-2);
}
.ex-warning {
  display: flex;
  gap: 6px;
  padding: 9px 11px;
  border-radius: 8px;
  background: var(--warning-soft);
  color: #b54708;
  font-size: 13px;
  line-height: 1.6;
}
.ex-warning .el-icon {
  flex: none;
  margin-top: 2px;
}
.ex-reco__item {
  display: block;
  width: 100%;
  text-align: left;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: #fff;
  cursor: pointer;
  margin-bottom: 6px;
  transition: all 0.15s ease;
}
.ex-reco__item:hover {
  border-color: var(--brand-200);
  background: var(--brand-50);
}
.ex-reco__title {
  display: block;
  font-size: 13px;
  font-weight: 550;
  color: var(--ink-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ex-reco__reason {
  display: block;
  margin-top: 2px;
  font-size: 13px;
  color: var(--muted-2);
}

@media (max-width: 720px) {
  .ex-head, .ex-head__meta { flex-wrap: wrap; }
  .ex-result__grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .ex-actions {
    flex-wrap: wrap;
  }
  .ex-actions .el-button {
    flex: 1;
  }
}
</style>
