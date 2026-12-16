<template>
  <div class="page qa-page">
    <PageHeader title="智能答疑" subtitle="结合课程资料，通过提示、讲解或追问帮你理清思路">
      <template #tag>
        <el-tag v-if="courseName" effect="plain" type="success" round>{{ courseName }}</el-tag>
      </template>
      <el-button @click="newChat">
        <el-icon><Plus /></el-icon>
        新对话
      </el-button>
    </PageHeader>

    <div class="qa-layout">
      <aside class="qa-history">
        <div class="qa-history__head">
          <span>历史提问</span>
          <el-button text size="small" :loading="historyLoading" @click="loadHistory">
            <el-icon><Refresh /></el-icon>
          </el-button>
        </div>
        <div v-loading="historyLoading" class="qa-history__list">
          <button
            v-for="item in historyList"
            :key="item.id"
            type="button"
            class="qa-history__item"
            :class="{ 'is-active': activeHistoryId === item.id }"
            @click="openHistory(item)"
          >
            <span class="qa-history__q">{{ item.question }}</span>
            <span class="qa-history__meta">
              <span>{{ modeMeta(item.mode).label }}</span>
              <span>{{ fromNow(item.createdAt) }}</span>
            </span>
          </button>
          <div v-if="!historyLoading && !historyList.length" class="qa-history__empty">
            暂无历史提问
          </div>
        </div>
        <p class="qa-history__tip">
          <el-icon><Lock /></el-icon>
          提问记录仅你本人与任课教师可见
        </p>
      </aside>

      <section class="qa-main">
        <header class="qa-main__top">
          <div class="qa-main__modes">
            <button
              v-for="item in modes"
              :key="item.key"
              type="button"
              class="mode-btn"
              :class="{ 'is-active': mode === item.key }"
              :disabled="streaming"
              :title="item.desc"
              @click="mode = item.key"
            >
              <el-icon><component :is="item.icon" /></el-icon>
              {{ item.label }}
            </button>
          </div>
          <span class="qa-main__mode-desc">{{ modeMeta(mode).desc }}</span>
          <span v-if="exerciseId" class="qa-main__exercise">
            题目 #{{ exerciseId }}
            <el-icon class="qa-main__exercise-close" @click="clearExercise"><Close /></el-icon>
          </span>
        </header>

        <div ref="scrollEl" class="qa-messages">
          <div v-if="showFallbackTip" class="qa-alert">
            <el-icon><WarningFilled /></el-icon>
            <div>
              <strong>当前为知识库摘要模式</strong>
              <p>连续多次未能连接智能答疑服务，回答可能来自本地知识库摘要，完整度有限。请稍后重试或联系管理员。</p>
            </div>
            <el-button text size="small" @click="showFallbackTip = false">知道了</el-button>
          </div>

          <div v-if="!messages.length" class="qa-welcome">
            <div class="qa-welcome__icon">
              <el-icon :size="30"><ChatDotRound /></el-icon>
            </div>
            <h2>有什么想弄明白的？</h2>
            <p>我会结合课程知识库给出可溯源的讲解，你可以选择「提示」先自己试试。</p>
            <div class="qa-welcome__examples">
              <button v-for="q in examples" :key="q" type="button" @click="sendExample(q)">
                {{ q }}
              </button>
            </div>
          </div>

          <template v-for="msg in messages" :key="msg.id">
            <div class="msg" :class="`msg--${msg.role}`">
              <div class="msg__avatar" :class="`msg__avatar--${msg.role}`">
                <template v-if="msg.role === 'assistant'">AI</template>
                <template v-else>{{ userInitial }}</template>
              </div>
              <div class="msg__body">
                <div class="msg__meta">
                  <span>{{ msg.role === 'assistant' ? '智学伴 AI' : '我' }}</span>
                  <span v-if="msg.mode && msg.role === 'assistant'" class="msg__mode">{{ modeMeta(msg.mode).label }}</span>
                  <span v-if="msg.degraded" class="chip chip--warning">知识库摘要</span>
                  <span v-if="msg.scope === 'OUT_OF_SCOPE'" class="chip chip--danger">超出课程知识库</span>
                  <span v-if="msg.stopped" class="chip">已停止</span>
                  <span v-if="msg.latencyMs" class="msg__latency">{{ msg.latencyMs }} ms</span>
                </div>

                <div v-if="msg.role === 'user'" class="msg__bubble msg__bubble--user">{{ msg.content }}</div>

                <div v-else class="msg__bubble msg__bubble--ai">
                  <div v-if="msg.error" class="msg__error">
                    <el-icon><CircleCloseFilled /></el-icon>
                    {{ msg.error }}
                  </div>
                  <template v-else>
                    <div v-if="msg.content" class="prose msg__content" v-html="renderMarkdown(msg.content)"></div>
                    <div v-else class="msg__typing">
                      <i></i><i></i><i></i>
                      <span>正在检索知识库…</span>
                    </div>
                    <span v-if="msg.streaming" class="msg__caret"></span>

                    <details v-if="msg.citations?.length" class="citations">
                      <summary>
                        <el-icon><Document /></el-icon>
                        引用来源 {{ msg.citations.length }} 条
                        <el-icon class="citations__arrow"><ArrowDown /></el-icon>
                      </summary>
                      <ol class="citations__list">
                        <li v-for="(cite, index) in msg.citations" :key="index">
                          <span class="citations__title">{{ cite.title || `片段 ${index + 1}` }}</span>
                          <span v-if="cite.score !== undefined" class="citations__score">相关度 {{ Number(cite.score).toFixed(2) }}</span>
                          <p>{{ cite.snippet }}</p>
                        </li>
                      </ol>
                    </details>

                    <div v-if="!msg.streaming && !msg.error && msg.suggestions?.length" class="msg__suggest">
                      <span>可以接着问：</span>
                      <button v-for="s in msg.suggestions" :key="s" type="button" @click="sendExample(s)">
                        {{ s }}
                      </button>
                    </div>

                    <div v-if="!msg.streaming && !msg.error" class="msg__feedback">
                      <span>{{ msg.feedback ? '感谢反馈' : '这个回答有帮助吗？' }}</span>
                      <el-button
                        text
                        size="small"
                        :type="msg.feedback === true ? 'primary' : ''"
                        :disabled="!msg.remoteId || msg.feedback !== null && msg.feedback !== undefined"
                        @click="feedback(msg, true)"
                      >
                        <el-icon><Star /></el-icon>
                        有帮助
                      </el-button>
                      <el-button
                        text
                        size="small"
                        :type="msg.feedback === false ? 'danger' : ''"
                        :disabled="!msg.remoteId || msg.feedback !== null && msg.feedback !== undefined"
                        @click="feedback(msg, false)"
                      >
                        不准确
                      </el-button>
                    </div>
                  </template>
                </div>
              </div>
            </div>
          </template>
        </div>

        <footer class="qa-composer">
          <div v-if="exerciseId" class="qa-composer__attachment">
            <el-icon><Paperclip /></el-icon>
            正在针对题目 #{{ exerciseId }} 提问
            <el-button text size="small" @click="clearExercise">移除</el-button>
          </div>
          <div class="qa-composer__box">
            <el-input
              v-model="input"
              type="textarea"
              :rows="2"
              resize="none"
              maxlength="500"
              :placeholder="placeholder"
              :disabled="streaming"
              @keydown.enter.exact.prevent="send"
            />
            <div class="qa-composer__bar">
              <span class="qa-composer__hint">Enter 发送 · Shift + Enter 换行 · {{ input.length }}/500</span>
              <div class="qa-composer__actions">
                <el-button v-if="streaming" type="danger" plain size="small" @click="stop">
                  <el-icon><VideoPause /></el-icon>
                  停止生成
                </el-button>
                <el-button type="primary" size="small" :loading="false" :disabled="!input.trim() || streaming" @click="send">
                  <el-icon><Promotion /></el-icon>
                  发送
                </el-button>
              </div>
            </div>
          </div>
        </footer>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { askQa, fetchQaHistory, sendQaFeedback, streamQa } from '@/api/student'
import { currentName } from '@/store'
import { useCourse } from '@/composables/useCourse'
import { fromNow, initials, toList } from '@/utils/format'
import { renderMarkdown } from '@/utils/markdown'
import PageHeader from '@/components/PageHeader.vue'

const route = useRoute()
const { courseId, course } = useCourse()
const courseName = computed(() => course.value?.courseName || '')

const modes = [
  { key: 'HINT', label: '提示', desc: '先给思路，不直接给答案，适合自己先尝试', icon: 'Sunny' },
  { key: 'FULL', label: '讲解', desc: '完整解析与知识点串讲，适合复盘订正', icon: 'Reading' },
  { key: 'SOCRATIC', label: '苏格拉底', desc: '以追问引导你逐步推导结论', icon: 'ChatLineRound' }
]

const mode = ref('HINT')
const input = ref('')
const messages = ref([])
const streaming = ref(false)
const scrollEl = ref(null)
const historyList = ref([])
const historyLoading = ref(false)
const activeHistoryId = ref(null)
const failures = ref(0)
const showFallbackTip = ref(false)
const exerciseId = ref(route.query.exerciseId ? Number(route.query.exerciseId) : null)

let msgSeq = 0
let handle = null
let userStopped = false
let typing = null // { msg, buffer, timer }
let pendingBuffer = ''
let activeMsg = null

const examples = [
  '二叉树的层序遍历为什么需要队列？',
  '快速排序最坏时间复杂度是多少，怎么避免？',
  '数据库事务的隔离级别分别解决了什么问题？'
]

const placeholder = computed(() =>
  mode.value === 'HINT'
    ? '描述你卡住的地方，我来给思路提示…'
    : mode.value === 'SOCRATIC'
      ? '说说你的思路，我用追问陪你推导…'
      : '把题目或困惑发给我，我来完整讲解…'
)
const userInitial = computed(() => initials(currentName()))
const modeMeta = (key) => modes.find((m) => m.key === key) || modes[0]

function nextId() {
  msgSeq += 1
  return `m${Date.now()}_${msgSeq}`
}

function scrollToBottom() {
  nextTick(() => {
    if (scrollEl.value) scrollEl.value.scrollTop = scrollEl.value.scrollHeight
  })
}

function createAssistant() {
  return {
    id: nextId(),
    role: 'assistant',
    content: '',
    citations: [],
    degraded: false,
    streaming: true,
    stopped: false,
    error: '',
    feedback: null,
    remoteId: null,
    mode: mode.value,
    latencyMs: 0,
    scope: '',
    suggestions: []
  }
}

function startTyping(msg) {
  if (!typing || typing.msg !== msg) typing = { msg, timer: null }
  if (typing.timer) clearInterval(typing.timer)
  typing.timer = setInterval(() => {
    if (!pendingBuffer) return
    const chunk = pendingBuffer.slice(0, 2)
    pendingBuffer = pendingBuffer.slice(chunk.length)
    msg.content += chunk
    scrollToBottom()
  }, 20)
}

function enqueue(text) {
  if (!text) return
  pendingBuffer += text
  if (!typing) typing = { msg: activeMsg, timer: null }
  if (typing && !typing.timer) startTyping(typing.msg)
}

function flushTyping() {
  if (typing?.timer) clearInterval(typing.timer)
  if (typing?.msg && pendingBuffer) {
    typing.msg.content += pendingBuffer
    pendingBuffer = ''
  }
  typing = null
}

function finishAssistant(msg) {
  flushTyping()
  msg.streaming = false
  scrollToBottom()
}

async function runStream(question, assistant) {
  const payload = { question, mode: mode.value }
  if (exerciseId.value) payload.exerciseId = exerciseId.value
  if (courseId.value) payload.courseId = courseId.value
  startTyping(assistant)
  handle = streamQa(payload, {
    onMeta: (meta) => {
      if (meta?.model) assistant.model = meta.model
      if (meta?.degraded) assistant.degraded = true
      if (meta?.scope) assistant.scope = meta.scope
    },
    onDelta: (text) => enqueue(text),
    onDone: (done) => {
      if (done) {
        assistant.citations = toList(done.citations)
        assistant.degraded = Boolean(done.degraded) || assistant.degraded
        assistant.remoteId = done.id ?? null
        assistant.latencyMs = done.latencyMs || 0
        if (done.scope) assistant.scope = done.scope
        if (Array.isArray(done.suggestions)) assistant.suggestions = done.suggestions
        if (done.answer && !assistant.content) enqueue(done.answer)
      }
    }
  })
  await handle.promise
  finishAssistant(assistant)
  return true
}

async function runFallback(question, assistant) {
  const data = await askQa({
    question,
    mode: mode.value,
    ...(exerciseId.value ? { exerciseId: exerciseId.value } : {}),
    ...(courseId.value ? { courseId: courseId.value } : {})
  })
  assistant.content = data?.answer || ''
  assistant.citations = toList(data?.citations)
  assistant.degraded = Boolean(data?.degraded)
  assistant.remoteId = data?.id ?? null
  assistant.latencyMs = data?.latencyMs || 0
  assistant.scope = data?.scope || ''
  if (Array.isArray(data?.suggestions)) assistant.suggestions = data.suggestions
  finishAssistant(assistant)
}

async function send() {
  const question = input.value.trim()
  if (!question || streaming.value) return
  activeHistoryId.value = null
  messages.value.push({ id: nextId(), role: 'user', content: question })
  input.value = ''
  const assistant = createAssistant()
  activeMsg = assistant
  messages.value.push(assistant)
  streaming.value = true
  userStopped = false
  scrollToBottom()

  try {
    await runStream(question, assistant)
    failures.value = 0
  } catch {
    if (userStopped) {
      finishAssistant(assistant)
      assistant.stopped = true
      return
    }
    try {
      await runFallback(question, assistant)
      failures.value = 0
    } catch {
      failures.value += 1
      flushTyping()
      assistant.streaming = false
      assistant.error =
        failures.value >= 3
          ? '当前为知识库摘要模式：答疑服务连续不可用，请稍后重试。'
          : '答疑服务暂时不可用，请稍后重试。'
      if (failures.value >= 3) showFallbackTip.value = true
      scrollToBottom()
    }
  } finally {
    streaming.value = false
    handle = null
    activeMsg = null
  }
}

function sendExample(text) {
  input.value = text
  send()
}

function stop() {
  userStopped = true
  if (activeMsg) {
    flushTyping()
    activeMsg.streaming = false
    activeMsg.stopped = true
  }
  try {
    handle?.abort()
  } catch {
    /* 忽略中断异常 */
  }
  streaming.value = false
}

async function feedback(msg, helpful) {
  if (!msg.remoteId || msg.feedback !== null) return
  try {
    await sendQaFeedback(msg.remoteId, helpful)
    msg.feedback = helpful
    ElMessage.success('感谢你的反馈')
  } catch {
    /* 拦截器提示 */
  }
}

function newChat() {
  if (streaming.value) stop()
  messages.value = []
  activeHistoryId.value = null
  showFallbackTip.value = false
  input.value = ''
}

async function loadHistory() {
  historyLoading.value = true
  try {
    const data = await fetchQaHistory({ page: 1, size: 20 })
    historyList.value = toList(data).map((item) => ({
      id: item.id ?? item.qaId,
      question: item.question || item.title || '历史提问',
      mode: item.mode || 'FULL',
      createdAt: item.createdAt || item.time || '',
      answer: item.answer || item.content || '',
      citations: toList(item.citations)
    }))
  } catch {
    historyList.value = []
  } finally {
    historyLoading.value = false
  }
}

function openHistory(item) {
  if (streaming.value) return
  activeHistoryId.value = item.id
  messages.value = [
    { id: nextId(), role: 'user', content: item.question },
    {
      id: nextId(),
      role: 'assistant',
      content: item.answer || '该历史记录暂无回答内容',
      citations: item.citations || [],
      degraded: false,
      streaming: false,
      stopped: false,
      error: '',
      feedback: null,
      remoteId: item.id,
      mode: item.mode,
      latencyMs: 0
    }
  ]
  scrollToBottom()
}

function clearExercise() {
  exerciseId.value = null
}

onMounted(async () => {
  await loadHistory()
  if (route.query.question) {
    input.value = String(route.query.question).slice(0, 500)
  }
})

onBeforeUnmount(() => {
  if (typing?.timer) clearInterval(typing.timer)
  handle?.abort()
})
</script>

<style scoped>
.qa-page {
  display: flex;
  flex-direction: column;
}
.qa-layout {
  flex: none;
  display: grid;
  grid-template-columns: 264px minmax(0, 1fr);
  gap: 14px;
  min-height: 0;
  height: max(510px, calc(100dvh - var(--header-h) - 134px));
}
.qa-history {
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 14px;
  overflow: hidden;
  min-height: 0;
}
.qa-history__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 13px 14px 10px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-2);
  border-bottom: 1px solid var(--bg);
}
.qa-history__list {
  flex: 1;
  overflow-y: auto;
  padding: 8px;
  min-height: 0;
}
.qa-history__item {
  display: grid;
  gap: 4px;
  width: 100%;
  padding: 9px 10px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease;
}
.qa-history__item:hover {
  background: var(--brand-50);
}
.qa-history__item.is-active {
  background: var(--brand-50);
  border-color: var(--brand-200);
}
.qa-history__q {
  font-size: 13px;
  color: var(--ink-2);
  line-height: 1.55;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.qa-history__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  color: var(--muted-2);
}
.qa-history__empty {
  padding: 28px 10px;
  text-align: center;
  font-size: 13px;
  color: var(--muted-2);
}
.qa-history__tip {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 10px 14px;
  border-top: 1px solid var(--bg);
  font-size: 13px;
  color: var(--muted-2);
}

.qa-main {
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 14px;
  overflow: hidden;
}
.qa-main__top {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 11px 16px;
  border-bottom: 1px solid var(--bg);
  flex-wrap: wrap;
}
.qa-main__modes {
  display: flex;
  gap: 4px;
  padding: 3px;
  border-radius: 9px;
  background: var(--bg);
}
.mode-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 5px 11px;
  border: none;
  border-radius: 7px;
  background: transparent;
  font-size: 13px;
  color: var(--muted);
  cursor: pointer;
  transition: all 0.15s ease;
}
.mode-btn:hover:not(:disabled) {
  color: var(--brand);
}
.mode-btn.is-active {
  color: var(--brand-700);
  background: #fff;
  font-weight: 600;
  box-shadow: 0 1px 4px rgba(88, 54, 23, 0.12);
}
.mode-btn:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
.qa-main__mode-desc {
  font-size: 13px;
  color: var(--muted-2);
}
.qa-main__exercise {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-left: auto;
  padding: 3px 9px;
  border-radius: 20px;
  font-size: 13px;
  color: var(--brand-700);
  background: var(--brand-50);
}
.qa-main__exercise-close {
  cursor: pointer;
  font-size: 13px;
}

.qa-messages {
  flex: 1;
  overflow-y: auto;
  padding: 18px 20px 8px;
  min-height: 0;
  scroll-behavior: smooth;
}
.qa-alert {
  display: flex;
  gap: 9px;
  align-items: flex-start;
  padding: 11px 13px;
  margin-bottom: 14px;
  border-radius: 9px;
  background: #fffaeb;
  border: 1px solid #fdeccb;
  color: #7a4a0d;
  font-size: 13px;
  line-height: 1.65;
}
.qa-alert strong {
  display: block;
  font-size: 13px;
}
.qa-alert .el-button {
  margin-left: auto;
  flex: none;
}

.qa-welcome {
  max-width: 560px;
  margin: 6vh auto 0;
  text-align: center;
}
.qa-welcome__icon {
  width: 56px;
  height: 56px;
  margin: 0 auto 14px;
  display: grid;
  place-items: center;
  border-radius: 16px;
  color: #fff;
  background: linear-gradient(135deg, #ed8936, var(--brand));
  box-shadow: 0 14px 30px -16px rgba(225, 94, 23, 0.8);
}
.qa-welcome h2 {
  font-size: 19px;
  font-weight: 700;
  color: var(--ink);
}
.qa-welcome p {
  margin-top: 5px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--muted);
}
.qa-welcome__examples {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 8px;
  margin-top: 18px;
}
.qa-welcome__examples button {
  padding: 7px 12px;
  border: 1px solid var(--line);
  border-radius: 20px;
  background: #fff;
  font-size: 13px;
  color: var(--ink-2);
  cursor: pointer;
  transition: all 0.15s ease;
}
.qa-welcome__examples button:hover {
  border-color: var(--brand-200);
  color: var(--brand);
  background: var(--brand-50);
}

.msg {
  display: flex;
  gap: 10px;
  margin-bottom: 18px;
  animation: msg-in 0.25s ease;
}
@keyframes msg-in {
  from {
    opacity: 0;
    transform: translateY(6px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}
.msg--user {
  flex-direction: row-reverse;
}
.msg__avatar {
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  font-size: 13px;
  font-weight: 700;
  color: #fff;
  margin-top: 2px;
}
.msg__avatar--assistant {
  background: linear-gradient(135deg, var(--purple), var(--brand));
}
.msg__avatar--user {
  background: var(--brand-200);
  color: var(--ink-2);
}
.msg__body {
  max-width: min(720px, 86%);
  min-width: 0;
}
.msg--user .msg__body {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
}
.msg__meta {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-bottom: 4px;
  font-size: 13px;
  color: var(--muted-2);
}
.msg__mode {
  padding: 0 6px;
  border-radius: 4px;
  background: var(--bg);
  color: var(--muted);
}
.msg__latency {
  color: var(--line-strong);
}
.msg__bubble {
  font-size: 13px;
  line-height: 1.8;
  border-radius: 12px;
  padding: 10px 14px;
  word-break: break-word;
}
.msg__bubble--user {
  background: var(--brand);
  color: #fff;
  border-top-right-radius: 4px;
  white-space: pre-wrap;
}
.msg__bubble--ai {
  background: var(--surface-2);
  border: 1px solid var(--bg);
  border-top-left-radius: 4px;
  color: var(--ink-2);
}
.msg__content :deep(p:first-child) {
  margin-top: 0;
}
.msg__content :deep(p:last-child) {
  margin-bottom: 0;
}
.msg__caret {
  display: inline-block;
  width: 6px;
  height: 13px;
  margin-left: 2px;
  vertical-align: -2px;
  background: var(--brand);
  animation: caret 0.9s steps(2) infinite;
}
@keyframes caret {
  50% {
    opacity: 0;
  }
}
.msg__typing {
  display: flex;
  align-items: center;
  gap: 3px;
  color: var(--muted-2);
  font-size: 13px;
}
.msg__typing i {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: var(--line-strong);
  animation: typing 1.2s infinite ease-in-out;
}
.msg__typing i:nth-child(2) {
  animation-delay: 0.15s;
}
.msg__typing i:nth-child(3) {
  animation-delay: 0.3s;
}
.msg__typing span {
  margin-left: 5px;
}
@keyframes typing {
  0%,
  60%,
  100% {
    opacity: 0.3;
    transform: translateY(0);
  }
  30% {
    opacity: 1;
    transform: translateY(-2px);
  }
}
.msg__error {
  display: flex;
  align-items: center;
  gap: 5px;
  color: #b42318;
  font-size: 13px;
}
.msg__feedback {
  display: flex;
  align-items: center;
  gap: 2px;
  margin-top: 8px;
  padding-top: 7px;
  border-top: 1px dashed var(--line);
  font-size: 13px;
  color: var(--muted-2);
}
.msg__feedback span {
  margin-right: 4px;
}
.msg__feedback .el-button {
  padding: 2px 5px;
  font-size: 13px;
}

.msg__suggest {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 9px;
  font-size: 13px;
  color: var(--muted-2);
}
.msg__suggest button {
  padding: 3px 9px;
  border-radius: 20px;
  border: 1px solid #d8e2f5;
  background: var(--brand-50);
  color: var(--brand-700);
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s ease;
}
.msg__suggest button:hover {
  border-color: var(--brand);
  background: var(--brand-50);
}

.citations {
  margin-top: 9px;
  border-top: 1px dashed var(--line);
  padding-top: 7px;
}
.citations summary {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  color: var(--brand);
  cursor: pointer;
  list-style: none;
  user-select: none;
}
.citations summary::-webkit-details-marker {
  display: none;
}
.citations__arrow {
  transition: transform 0.2s ease;
}
.citations[open] .citations__arrow {
  transform: rotate(180deg);
}
.citations__list {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
  display: grid;
  gap: 7px;
}
.citations__list li {
  padding: 8px 10px;
  border-radius: 8px;
  background: #fff;
  border: 1px solid var(--bg);
  font-size: 13px;
  color: var(--muted);
}
.citations__title {
  font-weight: 600;
  color: var(--ink-2);
}
.citations__score {
  margin-left: 7px;
  font-size: 13px;
  color: var(--muted-2);
}
.citations__list p {
  margin-top: 3px;
  line-height: 1.65;
}

.qa-composer {
  border-top: 1px solid var(--bg);
  padding: 10px 14px 12px;
  background: #fff;
}
.qa-composer__attachment {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 7px;
  padding: 3px 8px;
  border-radius: 6px;
  font-size: 13px;
  color: var(--brand-700);
  background: var(--brand-50);
}
.qa-composer__attachment .el-button {
  padding: 0;
  margin-left: 2px;
}
.qa-composer__box {
  border: 1px solid #e2e8f3;
  border-radius: 11px;
  padding: 8px 10px 6px;
  background: var(--surface-2);
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}
.qa-composer__box:focus-within {
  border-color: var(--brand);
  box-shadow: 0 0 0 3px rgba(225, 94, 23, 0.08);
  background: #fff;
}
.qa-composer__box :deep(.el-textarea__inner) {
  box-shadow: none;
  background: transparent;
  padding: 2px 0;
  font-size: 13px;
  line-height: 1.7;
}
.qa-composer__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 4px;
}
.qa-composer__hint {
  font-size: 10px;
  color: var(--muted-2);
}
.qa-composer__actions {
  display: flex;
  gap: 7px;
}

@media (max-width: 1024px) {
  .qa-layout {
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: auto minmax(0, 1fr);
    height: calc(100vh - 64px - 24px - 76px);
  }
  .qa-history {
    max-height: 128px;
  }
  .qa-history__tip {
    display: none;
  }
  .qa-history__list {
    display: flex;
    gap: 6px;
    overflow-x: auto;
  }
  .qa-history__item {
    flex: none;
    width: 190px;
  }
}
@media (max-width: 640px) {
  .qa-messages {
    padding: 14px 12px 6px;
  }
  .msg__body {
    max-width: 92%;
  }
  .qa-main__mode-desc {
    display: none;
  }
  .qa-main__exercise {
    margin-left: 0;
  }
}
</style>
