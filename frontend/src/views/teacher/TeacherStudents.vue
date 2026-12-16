<template>
  <div class="page students">
    <PageHeader title="学生沟通" subtitle="按班级查找学生，结合学习情况发送个性化消息">
      <template #tag>
        <el-select v-model="classId" class="class-select" placeholder="选择班级" @change="onClassChange">
          <el-option v-for="item in classes" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
      </template>
      <el-input
        v-model="keyword"
        class="students__search"
        placeholder="搜学号 / 姓名"
        clearable
        @keyup.enter="reload"
        @clear="reload"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>
    </PageHeader>

    <section class="card card--pad">
      <div class="card__head">
        <div>
          <h3 class="card__title">班级名册</h3>
          <p class="card__sub">
            共 {{ total }} 人；点「发消息」可给学生发一对一消息，学生在「消息中心」收到
          </p>
        </div>
        <el-button :loading="loading" @click="reload">
          <el-icon><Refresh /></el-icon>
          刷新
        </el-button>
      </div>

      <el-table v-loading="loading" :data="rows" class="students__table" empty-text="暂无学生">
        <el-table-column label="学生" min-width="180">
          <template #default="{ row }">
            <div class="student-cell">
              <span class="student-cell__avatar">{{ initials(row.name) }}</span>
              <div>
                <div class="student-cell__name">{{ row.name }}</div>
                <div class="student-cell__no">{{ row.studentNo }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="className" label="班级" min-width="140" />
        <el-table-column label="平均掌握度" width="150">
          <template #default="{ row }">
            <el-progress
              :percentage="Math.round((row.avgMastery || 0) * 100)"
              :stroke-width="8"
              :color="masteryColor(row.avgMastery)"
            />
          </template>
        </el-table-column>
        <el-table-column label="作答" width="90">
          <template #default="{ row }">{{ row.answers }} 题</template>
        </el-table-column>
        <el-table-column label="未解除预警" width="120">
          <template #default="{ row }">
            <el-tag v-if="row.openWarnings" type="warning" effect="light" round>
              {{ row.openWarnings }} 条
            </el-tag>
            <span v-else class="students__muted">无</span>
          </template>
        </el-table-column>
        <el-table-column label="最近沟通" width="150">
          <template #default="{ row }">
            <span v-if="row.lastMessageAt">{{ formatDate(row.lastMessageAt) }}</span>
            <span v-else class="students__muted">未沟通</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="openMessage(row)">发消息</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="students__pager">
        <el-pagination
          v-model:current-page="page"
          :page-size="pageSize"
          :total="total"
          layout="prev, pager, next, total"
          background
          @current-change="load"
        />
      </div>
    </section>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="560px" append-to-body>
      <div v-if="active" class="message-meta">
        <span>{{ active.name }}（{{ active.studentNo }}）</span>
        <span class="students__muted">
          平均掌握度 {{ Math.round((active.avgMastery || 0) * 100) }}% · 作答 {{ active.answers }} 题<template
            v-if="active.openWarnings"
          >
            · 有 {{ active.openWarnings }} 条未解除预警</template
          >
        </span>
      </div>
      <el-form label-position="top" @submit.prevent>
        <el-form-item>
          <template #label>
            <span class="message-label">
              <span>发送给学生的消息</span>
              <el-button text type="primary" size="small" :loading="drafting" @click="generate">
                {{ form.message ? '换一版' : 'AI 帮我写' }}
              </el-button>
            </span>
          </template>
          <el-input
            v-model="form.message"
            type="textarea"
            :rows="6"
            maxlength="300"
            show-word-limit
            placeholder="例如：最近练习的节奏如何？有卡住的地方随时告诉我"
          />
          <div class="students__hint">
            内容会以站内消息的形式发到学生的「消息中心」，不限是否有预警；发送后可在列表「最近沟通」看到时间。
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="sending" @click="submit">
          发送消息
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  draftStudentMessage,
  fetchMessageStudents,
  fetchTeacherClasses,
  sendStudentMessage
} from '@/api/teacher'
import { formatDate, initials, toList, toTotal } from '@/utils/format'
import PageHeader from '@/components/PageHeader.vue'

const classes = ref([])
const classId = ref(null)
const keyword = ref('')
const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 20
const loading = ref(false)

const dialogVisible = ref(false)
const active = ref(null)
const form = reactive({ message: '' })
const drafting = ref(false)
const sending = ref(false)

const dialogTitle = computed(() => (active.value ? `给 ${active.value.name} 发消息` : '发消息'))

function masteryColor(score) {
  if (!score) return '#c0c4cc'
  if (score < 0.5) return '#f56c6c'
  if (score < 0.65) return '#d99420'
  return '#67c23a'
}

async function loadClasses() {
  try {
    const data = await fetchTeacherClasses()
    classes.value = toList(data)
      .map((item) => ({ id: item.classId ?? item.id, name: item.className || item.name || '未命名班级' }))
      .filter((item) => item.id !== undefined && item.id !== null)
    if (classes.value.length) {
      classId.value = classes.value[0].id
      await load()
    }
  } catch {
    classes.value = []
  }
}

async function load() {
  if (!classId.value) return
  loading.value = true
  try {
    const data = await fetchMessageStudents({
      classId: classId.value,
      keyword: keyword.value || undefined,
      page: page.value,
      size: pageSize
    })
    rows.value = toList(data).map((item) => ({
      studentId: item.studentId ?? item.id,
      studentNo: item.studentNo,
      name: item.name,
      classId: item.classId,
      className: item.className,
      avgMastery: item.avgMastery || 0,
      answers: item.answers || 0,
      openWarnings: item.openWarnings || 0,
      lastMessageAt: item.lastMessageAt || ''
    }))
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

function onClassChange() {
  keyword.value = ''
  reload()
}

function openMessage(row) {
  active.value = row
  form.message = ''
  dialogVisible.value = true
  generate()
}

async function generate() {
  if (!active.value) return
  drafting.value = true
  try {
    const data = await draftStudentMessage(active.value.studentId)
    if (data?.message) form.message = data.message
    if (data?.degraded) ElMessage.info('大模型暂时不可用，已填入模板文案，可直接修改后发送')
  } catch {
    /* 拦截器提示 */
  } finally {
    drafting.value = false
  }
}

async function submit() {
  if (!active.value) return
  const text = form.message.trim()
  if (!text) {
    ElMessage.warning('请先填写消息内容')
    return
  }
  sending.value = true
  try {
    await sendStudentMessage(active.value.studentId, text)
    ElMessage.success(`已发送给 ${active.value.name}，学生可在消息中心查看`)
    dialogVisible.value = false
    load()
  } catch {
    /* 拦截器提示 */
  } finally {
    sending.value = false
  }
}

onMounted(loadClasses)
</script>

<style scoped>
.students__search {
  width: 200px;
}
.students__table {
  margin-top: 6px;
}
.students__muted {
  color: var(--muted-2);
  font-size: 13px;
}
.students__pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
.students__hint {
  margin-top: 6px;
  font-size: 13px;
  color: var(--muted-2);
  line-height: 1.6;
}
.student-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}
.student-cell__avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: var(--brand-soft, var(--brand-50));
  color: var(--brand, var(--brand));
  font-weight: 600;
  font-size: 13px;
}
.student-cell__name {
  font-weight: 600;
}
.student-cell__no {
  font-size: 13px;
  color: var(--muted-2);
}
.message-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-bottom: 12px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--surface-2, var(--surface-2));
  font-size: 13px;
}
.message-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
}
</style>
