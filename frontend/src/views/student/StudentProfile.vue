<template>
  <div class="page profile">
    <PageHeader
      title="学习画像"
      subtitle="以知识点为粒度，持续追踪你的掌握度变化与薄弱环节"
    >
      <template #tag>
        <el-tag v-if="student?.className" effect="plain" round>{{ student.className }}</el-tag>
      </template>
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
      <el-button type="primary" @click="$router.push('/student/practice')">去练习</el-button>
    </PageHeader>

    <div class="stat-grid">
      <StatCard label="平均掌握度" :value="percentNumber(summary.avgMastery)" suffix="%" icon="TrendCharts" tone="brand" :sub="`已评估 ${summary.evaluatedKp || 0} / ${summary.totalKp || 0}`" />
      <StatCard label="答题正确率" :value="percentNumber(summary.correctRate)" suffix="%" icon="Aim" tone="success" :sub="`累计作答 ${summary.totalAnswers || 0} 次`" />
      <StatCard label="累计学习时长" :value="formatMinutes(summary.studyMinutes)" suffix="" icon="Timer" tone="purple" :sub="`学习 ${summary.studyDays || 0} 天`" />
      <StatCard label="薄弱知识点" :value="summary.weakCount ?? groups.filter((g) => g.status === 'WEAK').length" suffix="个" icon="Warning" tone="danger" :sub="`班级排名 ${summary.rank || '—'} / ${summary.classSize || '—'}`" />
    </div>

    <div class="grid grid-2-1">
      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">近 14 天掌握度与正确率趋势</h3>
            <p class="card__sub">掌握度按每日答题结果滚动更新</p>
          </div>
          <div class="legend">
            <span class="legend__item"><i style="background: #2f6feb"></i>掌握度</span>
            <span class="legend__item"><i style="background: #22b07d"></i>正确率</span>
            <span class="legend__item"><i style="background: #dbe4f3"></i>作答量</span>
          </div>
        </div>
        <BaseChart v-if="trend.length" :option="trendOption" :height="288" />
        <EmptyState v-else compact title="暂无趋势数据" description="完成几次练习后即可生成趋势曲线。" />
      </section>

      <section class="card card--pad" v-loading="loading">
        <div class="card__head">
          <div>
            <h3 class="card__title">高频错因</h3>
            <p class="card__sub">来自最近答错题目的自动归类</p>
          </div>
        </div>
        <div v-if="errorTags.length" class="tag-cloud">
          <span
            v-for="tag in errorTags"
            :key="tag.tag"
            class="tag-cloud__item"
            :style="{ fontSize: `${12 + Math.min(tag.count, 6)}px` }"
          >
            {{ tag.tag }}
            <b>{{ tag.count }}</b>
          </span>
        </div>
        <EmptyState v-else compact title="暂无错因数据" description="答错题目后系统会自动打上错因标签。" />
        <div class="profile-note">
          <el-icon><InfoFilled /></el-icon>
          掌握度综合正确率、题目难度与遗忘曲线计算，≥85% 视为已掌握。
        </div>
      </section>
    </div>

    <section class="card card--pad knowledge" v-loading="loading">
      <div class="card__head">
        <div>
          <h3 class="card__title">知识点掌握明细</h3>
          <p class="card__sub">按状态分组，薄弱项优先补强</p>
        </div>
        <div class="filters">
          <el-input v-model="keyword" placeholder="搜索知识点" clearable style="width: 180px">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select v-model="statusFilter" style="width: 132px">
            <el-option label="全部状态" value="ALL" />
            <el-option label="薄弱" value="WEAK" />
            <el-option label="学习中" value="BASIC" />
            <el-option label="已掌握" value="MASTERED" />
            <el-option label="未评估" value="UNASSESSED" />
          </el-select>
        </div>
      </div>

      <EmptyState
        v-if="!loading && !filteredGroups.length"
        title="没有匹配的知识点"
        description="尝试调整筛选条件或搜索关键词。"
      />

      <div v-for="section in sections" :key="section.key" class="k-section">
        <div class="k-section__head">
          <span class="k-section__dot" :style="{ background: section.meta.color }"></span>
          <span class="k-section__title">{{ section.meta.label }}</span>
          <span class="k-section__count">{{ section.items.length }} 个知识点</span>
        </div>
        <div class="k-list">
          <div v-for="kp in section.items" :key="kp.kpId" class="k-row">
            <div class="k-row__main">
              <div class="k-row__title">
                <span v-if="kp.code" class="k-row__code">{{ kp.code }}</span>
                <span class="k-row__name">{{ kp.name }}</span>
                <el-tag size="small" :type="section.meta.type" effect="light" round>{{ section.meta.label }}</el-tag>
              </div>
              <p v-if="kp.prerequisiteName" class="k-row__prereq">
                <el-icon><Connection /></el-icon>
                前驱知识点：{{ kp.prerequisiteName }}
                <span v-if="kp.prerequisiteScore !== undefined && kp.prerequisiteScore !== null" class="muted">
                  当前掌握 {{ percentNumber(kp.prerequisiteScore) }}%
                </span>
              </p>
              <div class="k-row__tags" v-if="kp.errorTags?.length">
                <span v-for="tag in kp.errorTags" :key="tag.tag || tag" class="chip chip--danger">
                  {{ tag.tag || tag }}{{ tag.count ? ` ×${tag.count}` : '' }}
                </span>
              </div>
            </div>
            <div class="k-row__mastery">
              <MasteryBar :score="kp.score" />
              <span class="k-row__score" :style="{ color: masteryColor(kp.score) }">{{ percentNumber(kp.score) }}%</span>
            </div>
            <div class="k-row__stats">
              <span>作答 {{ kp.attempts || 0 }}</span>
              <span>正确率 {{ percentNumber(kp.accuracy) }}%</span>
              <span>{{ kp.lastAt || '暂无记录' }}</span>
            </div>
            <el-button size="small" text type="primary" @click="practice(kp)">练习</el-button>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { currentStudentId } from '@/store'
import { fetchProfile } from '@/api/student'
import {
  formatMinutes,
  kpStatusMeta,
  masteryColor,
  percentNumber,
  toList
} from '@/utils/format'
import BaseChart from '@/components/BaseChart.vue'
import EmptyState from '@/components/EmptyState.vue'
import MasteryBar from '@/components/MasteryBar.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'

const router = useRouter()
const loading = ref(true)
const profile = ref(null)
const keyword = ref('')
const statusFilter = ref('ALL')

const student = computed(() => profile.value?.student || {})
const summary = computed(() => profile.value?.summary || {})
const groups = computed(() =>
  toList(profile.value?.groups).map((g) => ({
    ...g,
    name: g.name || g.kpName || '未命名知识点',
    errorTags: g.errorTags || []
  }))
)
const trend = computed(() => toList(profile.value?.trend))
const errorTags = computed(() => toList(profile.value?.errorTags).slice(0, 12))

const filteredGroups = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return groups.value.filter((g) => {
    const matchStatus = statusFilter.value === 'ALL' || g.status === statusFilter.value
    const matchKw = !kw || g.name.toLowerCase().includes(kw) || (g.code || '').toLowerCase().includes(kw)
    return matchStatus && matchKw
  })
})

const ORDER = ['WEAK', 'BASIC', 'MASTERED', 'PROFICIENT', 'UNASSESSED']
const sections = computed(() => {
  const buckets = new Map()
  filteredGroups.value.forEach((g) => {
    const key = g.status || 'UNASSESSED'
    if (!buckets.has(key)) buckets.set(key, [])
    buckets.get(key).push(g)
  })
  return ORDER.filter((key) => buckets.has(key)).map((key) => ({
    key,
    meta: kpStatusMeta(key),
    items: buckets.get(key)
  }))
})

const trendOption = computed(() => {
  const dates = trend.value.map((t) => String(t.date || '').slice(5))
  const mastery = trend.value.map((t) => Math.round(Number(t.mastery || 0) * 1000) / 10)
  const answers = trend.value.map((t) => Number(t.answers || 0))
  const accuracyAvailable = trend.value.some((t) => t.accuracy !== undefined && t.accuracy !== null)
  const series = [
    {
      name: '掌握度',
      type: 'line',
      smooth: true,
      symbol: 'circle',
      symbolSize: 5,
      data: mastery,
      lineStyle: { width: 2.5, color: '#2f6feb' },
      itemStyle: { color: '#2f6feb' },
      areaStyle: {
        color: {
          type: 'linear',
          x: 0,
          y: 0,
          x2: 0,
          y2: 1,
          colorStops: [
            { offset: 0, color: 'rgba(47,111,235,0.18)' },
            { offset: 1, color: 'rgba(47,111,235,0.01)' }
          ]
        }
      }
    },
    {
      name: '作答量',
      type: 'bar',
      yAxisIndex: 1,
      barWidth: 9,
      data: answers,
      itemStyle: { color: '#dbe4f3', borderRadius: [3, 3, 0, 0] }
    }
  ]
  if (accuracyAvailable) {
    series.splice(1, 0, {
      name: '正确率',
      type: 'line',
      smooth: true,
      symbol: 'none',
      data: trend.value.map((t) => Math.round(Number(t.accuracy || 0) * 1000) / 10),
      lineStyle: { width: 1.8, color: '#22b07d', type: 'dashed' },
      itemStyle: { color: '#22b07d' }
    })
  }
  return {
    grid: { left: 44, right: 44, top: 18, bottom: 26 },
    tooltip: { trigger: 'axis' },
    xAxis: {
      type: 'category',
      data: dates,
      boundaryGap: true,
      axisLine: { lineStyle: { color: '#e6ebf4' } },
      axisLabel: { color: '#8a94a6', fontSize: 10.5 }
    },
    yAxis: [
      {
        type: 'value',
        min: 0,
        max: 100,
        axisLabel: { formatter: '{value}%', color: '#8a94a6', fontSize: 10.5 },
        splitLine: { lineStyle: { color: '#eff3f9' } }
      },
      {
        type: 'value',
        minInterval: 1,
        axisLabel: { color: '#a8b2c4', fontSize: 10.5 },
        splitLine: { show: false }
      }
    ],
    series
  }
})

async function load() {
  loading.value = true
  try {
    profile.value = await fetchProfile(currentStudentId())
  } catch {
    profile.value = profile.value || null
  } finally {
    loading.value = false
  }
}

function practice(kp) {
  router.push({ name: 'student-practice', query: { kpId: kp.kpId } })
}

onMounted(load)
</script>

<style scoped>
.legend {
  display: flex;
  gap: 12px;
  font-size: 11.5px;
  color: var(--muted);
}
.legend__item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.legend__item i {
  width: 8px;
  height: 8px;
  border-radius: 2px;
}
.tag-cloud {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 4px 0 16px;
}
.tag-cloud__item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 8px;
  color: #b42318;
  background: #fef3f2;
  border: 1px solid #fee4e2;
  line-height: 1.3;
}
.tag-cloud__item b {
  font-size: 11px;
  color: #d92d20;
}
.profile-note {
  display: flex;
  gap: 6px;
  margin-top: 10px;
  padding-top: 12px;
  border-top: 1px dashed var(--line);
  font-size: 11.5px;
  line-height: 1.65;
  color: var(--muted-2);
}
.profile-note .el-icon {
  flex: none;
  margin-top: 2px;
}

.k-section + .k-section {
  margin-top: 18px;
}
.k-section__head {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 6px 2px 10px;
  border-bottom: 1px solid var(--line);
}
.k-section__dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}
.k-section__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.k-section__count {
  font-size: 11.5px;
  color: var(--muted-2);
}
.k-list {
  display: grid;
}
.k-row {
  display: grid;
  grid-template-columns: minmax(0, 2.4fr) minmax(140px, 1fr) minmax(150px, 1fr) 48px;
  align-items: center;
  gap: 16px;
  padding: 11px 2px;
  border-bottom: 1px solid #f1f4f9;
}
.k-row:last-child {
  border-bottom: none;
}
.k-row__title {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
}
.k-row__code {
  flex: none;
  padding: 1px 5px;
  border-radius: 4px;
  font-size: 10px;
  color: var(--brand-700);
  background: var(--brand-50);
  font-family: 'SFMono-Regular', Consolas, monospace;
}
.k-row__name {
  font-size: 13px;
  font-weight: 550;
  color: var(--ink-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.k-row__prereq {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 4px;
  font-size: 11px;
  color: var(--muted-2);
  flex-wrap: wrap;
}
.k-row__tags {
  display: flex;
  gap: 5px;
  margin-top: 5px;
  flex-wrap: wrap;
}
.k-row__mastery {
  display: flex;
  align-items: center;
  gap: 9px;
}
.k-row__score {
  flex: none;
  width: 40px;
  text-align: right;
  font-size: 12px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.k-row__stats {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 11px;
  color: var(--muted-2);
}
.k-row__stats span:last-child {
  color: #b0b9c8;
}

@media (max-width: 1024px) {
  .k-row {
    grid-template-columns: minmax(0, 1fr) minmax(150px, 0.9fr) 44px;
  }
  .k-row__stats {
    display: none;
  }
}
@media (max-width: 640px) {
  .k-row {
    grid-template-columns: minmax(0, 1fr) 44px;
    gap: 10px;
  }
  .k-row__mastery {
    grid-column: 1 / -1;
    order: 3;
  }
  .knowledge .filters {
    width: 100%;
  }
  .knowledge .filters :deep(.el-input),
  .knowledge .filters :deep(.el-select) {
    flex: 1;
    width: auto !important;
  }
}
</style>