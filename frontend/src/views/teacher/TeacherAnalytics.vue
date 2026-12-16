<template>
  <div class="page teacher-analytics">
    <PageHeader
      title="班级对比"
      subtitle="比较各班的学习进度，找出共同的薄弱知识点"
    >
      <template #tag>
        <el-tag effect="plain" round>{{ classes.length }} 个班级</el-tag>
      </template>
      <el-button :loading="loading" @click="loadAll">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
    </PageHeader>

    <section class="card compare-card">
      <div class="compare-card__head">
        <div>
          <h3 class="card__title">班级对比</h3>
          <p class="card__sub">同一课程下各班的整体状态；点击行进入该班看板查看学生名单与薄弱知识点明细</p>
        </div>
        <el-tag v-if="!sufficientCount" type="warning" effect="light" size="small">
          部分班级样本不足，指标仅供参考
        </el-tag>
      </div>

      <el-table
        v-loading="loading"
        :data="classRows"
        stripe
        class="compare-table"
        empty-text="暂无班级数据，确认已创建班级并导入学生名册"
        @row-click="openClass"
      >
        <el-table-column label="班级" min-width="180">
          <template #default="{ row }">
            <div class="class-cell">
              <span class="class-cell__name">{{ row.className }}</span>
              <el-tag v-if="!row.dataSufficient" size="small" effect="plain" type="warning">数据不足</el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="学生数" width="100" align="right">
          <template #default="{ row }">
            <span class="muted">{{ row.studentCount ?? '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="平均掌握度" width="150">
          <template #default="{ row }">
            <MasteryBar :score="toRatio(row.avgMastery)" size="sm" />
          </template>
        </el-table-column>
        <el-table-column label="中位数" width="100" align="right">
          <template #default="{ row }">
            <span class="mono">{{ row.medianMastery != null ? pct(toRatio(row.medianMastery)) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="活跃率" width="110" align="right">
          <template #default="{ row }">
            <span class="mono">{{ row.activeRate != null ? pct(toRatio(row.activeRate)) : '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="本周作答" width="110" align="right">
          <template #default="{ row }">
            <span class="mono">{{ formatNumber(row.weekAnswers) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="薄弱知识点" width="120" align="right">
          <template #default="{ row }">
            <span class="mono" :class="{ 'is-warning': (row.weakCount || 0) > 0 }">{{ row.weakCount ?? 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="90" align="right">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="openClass(row)">看板</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState compact title="暂无班级数据" description="确认已创建班级并导入学生名册。" />
        </template>
      </el-table>
    </section>

    <section class="card cross-card">
      <div class="cross-card__head">
        <div>
          <h3 class="card__title">跨班薄弱知识点</h3>
          <p class="card__sub">按各知识点的平均掌握度升序；点击行跳到该知识点最弱的班级，并在看板自动筛选该知识点</p>
        </div>
        <el-tag type="info" effect="plain" size="small">只看已评估学生</el-tag>
      </div>
      <el-table
        v-loading="loading"
        :data="crossKps"
        stripe
        class="cross-table"
        empty-text="暂无足够数据，先让学生完成几次练习"
        @row-click="openWeakest"
      >
        <el-table-column label="知识点" min-width="200">
          <template #default="{ row }">
            <div class="kp-cell">
              <span class="kp-cell__name">{{ row.name }}</span>
              <span class="muted">{{ row.code }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="平均掌握度" width="180">
          <template #default="{ row }">
            <MasteryBar :score="row.mastery" size="sm" />
          </template>
        </el-table-column>
        <el-table-column label="覆盖班级" width="110" align="right">
          <template #default="{ row }">
            <span class="num">{{ row.classCount }}</span>
          </template>
        </el-table-column>
        <el-table-column label="最弱班级" width="170">
          <template #default="{ row }">
            <span class="muted">{{ row.weakestClassName }}</span>
          </template>
        </el-table-column>
        <el-table-column label="最弱掌握度" width="120" align="right">
          <template #default="{ row }">
            <span class="num" :class="{ 'is-warning': row.weakestMastery < 0.4 }">
              {{ pct(row.weakestMastery) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="未掌握人数" width="120" align="right">
          <template #default="{ row }">
            <span class="num" :class="{ 'is-warning': row.unmasteredCount > 0 }">{{ row.unmasteredCount }}</span>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <section v-if="explain" class="card explain-card">
      <h3 class="card__title">口径说明</h3>
      <ul class="explain-list">
        <li><strong>统计范围</strong>{{ explain.scope }}</li>
        <li><strong>掌握度</strong>{{ explain.mastery }}</li>
        <li><strong>活跃</strong>{{ explain.active }}</li>
      </ul>
      <p class="explain-tip">
        本页只做跨班对比；单班的学生名单、掌握度分布、趋势与预警处理请到
        <router-link to="/teacher" class="explain-link">班级看板</router-link>。
      </p>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { fetchDashboard, fetchTeacherClasses } from '@/api/teacher'
import { formatNumber, pct, toList, toRatio } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import MasteryBar from '@/components/MasteryBar.vue'
import PageHeader from '@/components/PageHeader.vue'

const router = useRouter()

const loading = ref(false)
const classes = ref([])
const dashboards = ref([])

const classRows = computed(() =>
  dashboards.value.map((item) => ({
    classId: item.classId,
    className: item.className,
    studentCount: item.studentCount,
    avgMastery: item.avgMastery,
    medianMastery: item.medianMastery,
    activeRate: item.activeRate,
    weekAnswers: item.weekAnswers,
    weakCount: toList(item.weakKps).length,
    dataSufficient: item.dataSufficient !== false
  }))
)

const sufficientCount = computed(() => classRows.value.filter((item) => item.dataSufficient).length)

const explain = computed(() => {
  const source = dashboards.value[0]?.explain
  if (!source || typeof source !== 'object') return null
  return {
    scope: source.scope || '按当前教师负责的班级统计。',
    mastery: source.mastery || '掌握度 = 0.3 × 最近 5 次正确率 + 0.7 × 历史掌握度（递推，0～1），未评估学生不计入分母。',
    active: source.active || '活跃指近 7 天有有效作答的学生。'
  }
})

// 跨班知识点汇总：同一知识点在各班的平均掌握度按已评估人数加权，记录最弱班级
const crossKps = computed(() => {
  const map = new Map()
  dashboards.value.forEach((board) => {
    toList(board.knowledgePoints).forEach((kp) => {
      const evaluated = Number(kp.evaluated ?? 0)
      if (!evaluated) return
      const kpId = kp.kpId ?? kp.id
      const mastery = toRatio(kp.avgMastery ?? kp.mastery ?? kp.avgScore)
      const entry = map.get(kpId) || {
        kpId,
        name: kp.name || kp.kpName || '未命名知识点',
        code: kp.code || '',
        weighted: 0,
        evaluated: 0,
        classCount: 0,
        unmasteredCount: 0,
        weakestClassId: board.classId,
        weakestClassName: board.className,
        weakestMastery: mastery
      }
      entry.weighted += mastery * evaluated
      entry.evaluated += evaluated
      entry.classCount += 1
      entry.unmasteredCount += Number(kp.unmasteredCount ?? 0)
      if (mastery < entry.weakestMastery) {
        entry.weakestMastery = mastery
        entry.weakestClassName = board.className
        entry.weakestClassId = board.classId
      }
      map.set(kpId, entry)
    })
  })
  return [...map.values()]
    .map((entry) => ({
      ...entry,
      mastery: entry.evaluated ? entry.weighted / entry.evaluated : 0
    }))
    .sort((a, b) => a.mastery - b.mastery)
    .slice(0, 10)
})

function openClass(row) {
  if (!row?.classId) return
  router.push({ path: '/teacher', query: { classId: row.classId } })
}

function openWeakest(row) {
  const query = {}
  if (row.weakestClassId) query.classId = row.weakestClassId
  if (row.kpId != null) {
    query.kpId = row.kpId
    query.kpName = row.name
  }
  router.push({ path: '/teacher', query })
}

function normalizeClass(item, index) {
  return {
    classId: item.classId ?? item.id ?? index,
    className: item.className || item.name || '未命名班级'
  }
}

async function loadAll() {
  loading.value = true
  try {
    const data = await fetchTeacherClasses()
    classes.value = toList(data).map(normalizeClass)
    const results = await Promise.allSettled(
      classes.value.map((item) => fetchDashboard(item.classId))
    )
    dashboards.value = results
      .map((result, index) => {
        if (result.status !== 'fulfilled' || !result.value) return null
        const raw = result.value
        return {
          classId: raw.classId ?? classes.value[index]?.classId,
          className: raw.className || classes.value[index]?.className || '未命名班级',
          studentCount: raw.studentCount,
          avgMastery: raw.avgMastery,
          medianMastery: raw.medianMastery,
          activeRate: raw.activeRate,
          weekAnswers: raw.weekAnswers,
          weakKps: raw.weakKps,
          knowledgePoints: raw.knowledgePoints,
          explain: raw.explain,
          dataSufficient: raw.dataSufficient
        }
      })
      .filter(Boolean)
  } catch {
    classes.value = []
    dashboards.value = []
  } finally {
    loading.value = false
  }
}

onMounted(loadAll)
</script>

<style scoped>
.compare-card {
  padding: 0;
  overflow: hidden;
  margin-bottom: 14px;
}
.compare-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 15px 16px;
  border-bottom: 1px solid var(--line);
}
.compare-table :deep(.el-table__row) {
  cursor: pointer;
}
.class-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}
.class-cell__name {
  font-weight: 600;
  color: var(--ink);
}
.mono {
  font-variant-numeric: tabular-nums;
  font-size: 13px;
}
.is-warning {
  color: var(--warning);
  font-weight: 600;
}
.cross-card {
  padding: 0;
  overflow: hidden;
}
.cross-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 15px 16px;
  border-bottom: 1px solid var(--line);
}
.cross-table :deep(.el-table__row) {
  cursor: pointer;
}
.kp-cell {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.kp-cell__name {
  font-weight: 600;
  color: var(--ink);
}
.kp-cell .muted {
  font-size: 13px;
}
.num {
  font-variant-numeric: tabular-nums;
  font-weight: 600;
  color: var(--ink);
}
.explain-card {
  margin-top: 14px;
  padding: 16px 17px;
}
.explain-list {
  margin: 10px 0 0;
  padding-left: 18px;
  display: grid;
  gap: 6px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--muted);
}
.explain-list strong {
  color: var(--ink);
  margin-right: 6px;
}
.explain-tip {
  margin: 12px 0 0;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
  font-size: 13px;
  line-height: 1.7;
  color: var(--muted);
}
.explain-link {
  color: var(--brand);
  text-decoration: none;
  font-weight: 600;
}
.explain-link:hover {
  text-decoration: underline;
}
</style>
