<template>
  <div class="page admin-reports">
    <PageHeader title="报表导出" subtitle="导出作答、掌握度与预警数据，用于教学复盘与归档">
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
    </PageHeader>

    <section class="stat-grid">
      <StatCard label="累计作答" :value="formatNumber(overview.answers)" suffix="次" icon="EditPen" tone="brand" />
      <StatCard label="覆盖学生" :value="formatNumber(overview.students)" suffix="人" icon="User" tone="success" />
      <StatCard label="知识点" :value="formatNumber(overview.knowledgePoints)" suffix="个" icon="Collection" tone="purple" />
      <StatCard label="AI 答疑" :value="formatNumber(overview.qaCount)" suffix="次" icon="ChatDotRound" tone="warning" />
    </section>

    <section class="card filter-card">
      <div class="filter-card__head">
        <div>
          <h3 class="card__title">导出范围</h3>
          <p class="card__sub">不选择班级时导出全量数据；时间范围对作答与预警生效</p>
        </div>
        <el-tag effect="plain" round size="small">CSV · UTF-8</el-tag>
      </div>
      <div class="filter-row">
        <el-select v-model="classId" placeholder="全部班级" clearable style="width: 220px">
          <el-option
            v-for="item in classes"
            :key="item.id"
            :label="item.name"
            :value="item.id"
          />
        </el-select>
        <el-date-picker
          v-model="range"
          type="daterange"
          value-format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          style="width: 270px"
        />
        <span class="muted filter-row__hint">
          当前范围：{{ scopeText }}
        </span>
      </div>
    </section>

    <div class="export-grid">
      <article v-for="item in datasets" :key="item.type" class="card export-card">
        <div class="export-card__head">
          <span class="export-card__icon" :style="{ background: item.bg, color: item.color }">
            <el-icon :size="18"><component :is="item.icon" /></el-icon>
          </span>
          <div class="export-card__title">
            <h3>{{ item.label }}</h3>
            <p>{{ item.desc }}</p>
          </div>
        </div>
        <ul class="export-card__fields">
          <li v-for="field in item.fields" :key="field">
            <span class="export-card__dot" :style="{ background: item.color }"></span>
            {{ field }}
          </li>
        </ul>
        <el-button
          type="primary"
          plain
          class="export-card__button"
          :loading="exporting === item.type"
          @click="runExport(item)"
        >
          <el-icon><Download /></el-icon>
          导出 {{ item.label }}
        </el-button>
      </article>
    </div>

    <section class="card tip-card">
      <div class="tip-card__head">
        <span class="tip-card__icon"><el-icon><InfoFilled /></el-icon></span>
        <div>
          <h3 class="card__title">导出说明</h3>
          <p class="card__sub">请在导出前确认数据已完成 ETL，避免统计口径不一致</p>
        </div>
      </div>
      <div class="tip-list">
        <div class="tip-item">
          <strong>编码与格式</strong>
          <p>文件为 UTF-8 编码的 CSV，可直接用 Excel 或 WPS 打开；若出现乱码请选择「数据 → 从文本导入」并指定 UTF-8。</p>
        </div>
        <div class="tip-item">
          <strong>数据时效</strong>
          <p>掌握度为最近一次 ETL 计算的结果，作答明细为实时数据，两者可能存在数分钟差异。</p>
        </div>
        <div class="tip-item">
          <strong>隐私合规</strong>
          <p>导出文件包含学生姓名与学号，仅限教学管理用途，请勿上传至公共网盘或对外分享。</p>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { exportAdminData, fetchAdminClasses, fetchOverview } from '@/api/admin'
import {
  downloadBlob,
  fileFromDisposition,
  formatNumber,
  toList
} from '@/utils/format'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'

const loading = ref(false)
const exporting = ref('')
const classId = ref('')
const range = ref([])
const classes = ref([])
const overview = ref({
  answers: 0,
  students: 0,
  knowledgePoints: 0,
  qaCount: 0
})

const datasets = [
  {
    type: 'answers',
    label: '作答明细',
    desc: '逐题记录学生的作答行为与判定结果，适合分析题目质量',
    icon: 'EditPen',
    color: '#e26925',
    bg: '#fff0dd',
    fields: ['学号 / 姓名 / 班级', '题目编号 / 题干摘要', '学生答案 / 正确答案', '是否正确 / 作答时长', '作答时间']
  },
  {
    type: 'mastery',
    label: '掌握度快照',
    desc: '学生 × 知识点的最新掌握度、状态与练习次数',
    icon: 'DataAnalysis',
    color: '#268c72',
    bg: '#e7f5ef',
    fields: ['学号 / 姓名 / 班级', '知识点名称 / 编号', '掌握度分值 / 状态', '作答次数 / 正确率', '最近练习时间']
  },
  {
    type: 'warnings',
    label: '预警记录',
    desc: '预警学生、触发原因与教师的跟进处理情况',
    icon: 'Warning',
    color: '#d99420',
    bg: '#fff2d6',
    fields: ['学号 / 姓名 / 班级', '预警级别 / 触发原因', '关联知识点', '处理状态 / 备注', '触发时间']
  }
]

const scopeText = computed(() => {
  const className = classes.value.find((item) => item.id === classId.value)?.name
  const [from, to] = Array.isArray(range.value) ? range.value : []
  const timeText = from && to ? `${from} 至 ${to}` : '全部时间'
  return `${className || '全部班级'} · ${timeText}`
})

function normalizeClass(item, index) {
  return {
    id: item.id ?? item.classId ?? item.classNo ?? index,
    name: item.name || item.className || item.classNo || item.code || '未命名班级'
  }
}

async function loadClasses() {
  try {
    const data = await fetchAdminClasses({ page: 1, size: 200 })
    classes.value = toList(data).map(normalizeClass)
  } catch {
    classes.value = []
  }
}

async function loadOverview() {
  try {
    const data = await fetchOverview()
    overview.value = {
      answers: data?.answers ?? 0,
      students: data?.students ?? 0,
      knowledgePoints: data?.knowledgePoints ?? 0,
      qaCount: data?.qaCount ?? 0
    }
  } catch {
    /* 拦截器提示 */
  }
}

async function load() {
  loading.value = true
  await Promise.allSettled([loadClasses(), loadOverview()])
  loading.value = false
}

async function runExport(item) {
  exporting.value = item.type
  const [from, to] = Array.isArray(range.value) ? range.value : []
  try {
    const response = await exportAdminData(item.type, {
      classId: classId.value || undefined,
      from: from || undefined,
      to: to || undefined
    })
    const filename = fileFromDisposition(
      response.headers,
      `${item.type}-${new Date().toISOString().slice(0, 10)}.csv`
    )
    downloadBlob(response.data, filename)
    ElMessage.success(`${item.label}已开始下载`)
  } catch {
    /* 拦截器提示 */
  } finally {
    exporting.value = ''
  }
}

onMounted(load)
</script>

<style scoped>
.stat-grid {
  margin-bottom: 14px;
}
.filter-card {
  padding: 15px 17px;
  margin-bottom: 14px;
}
.filter-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 11px;
}
.filter-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.filter-row__hint {
  font-size: 13px;
}
.export-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 14px;
}
.export-card {
  padding: 17px 18px;
  display: flex;
  flex-direction: column;
}
.export-card__head {
  display: flex;
  gap: 11px;
  margin-bottom: 11px;
}
.export-card__icon {
  flex: none;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: grid;
  place-items: center;
}
.export-card__title h3 {
  margin: 0;
  font-size: 13.5px;
  color: var(--ink);
}
.export-card__title p {
  margin: 3px 0 0;
  font-size: 13px;
  color: var(--muted);
  line-height: 1.6;
}
.export-card__fields {
  margin: 0 0 14px;
  padding: 10px 12px;
  list-style: none;
  display: grid;
  gap: 6px;
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 9px;
  flex: 1;
}
.export-card__fields li {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  color: #55627a;
}
.export-card__dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  flex: none;
}
.export-card__button {
  width: 100%;
}
.tip-card {
  padding: 16px 18px;
}
.tip-card__head {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  margin-bottom: 12px;
}
.tip-card__icon {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  color: var(--brand);
  background: var(--brand-soft);
  flex: none;
}
.tip-list {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}
.tip-item strong {
  display: block;
  font-size: 13px;
  color: var(--ink);
  margin-bottom: 4px;
}
.tip-item p {
  margin: 0;
  font-size: 13px;
  color: var(--muted);
  line-height: 1.7;
}
@media (max-width: 1024px) {
  .export-grid,
  .tip-list {
    grid-template-columns: 1fr;
  }
}
</style>