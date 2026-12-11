<template>
  <div class="page admin-audit">
    <PageHeader title="操作审计" subtitle="记录关键管理操作，便于追溯数据变更与权限使用">
      <el-button :loading="loading" @click="load(page)">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
    </PageHeader>

    <section class="card filters">
      <el-select v-model="filters.action" placeholder="全部操作" clearable style="width: 180px" @change="load(1)">
        <el-option v-for="item in actionOptions" :key="item.value" :label="item.label" :value="item.value" />
      </el-select>
      <el-input
        v-model="filters.userId"
        placeholder="操作人 ID / 账号"
        clearable
        style="width: 190px"
        @keyup.enter="load(1)"
        @clear="load(1)"
      />
      <el-date-picker
        v-model="filters.range"
        type="daterange"
        value-format="YYYY-MM-DD"
        range-separator="至"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        style="width: 260px"
        @change="load(1)"
      />
      <el-button type="primary" plain @click="load(1)">
        <el-icon><Search /></el-icon>
        查询
      </el-button>
      <el-button text @click="reset">重置</el-button>
    </section>

    <section class="card table-card">
      <div class="table-card__head">
        <div>
          <h3 class="card__title">审计日志</h3>
          <p class="card__sub">共 {{ total }} 条记录，按时间倒序排列</p>
        </div>
        <el-tag effect="plain" round size="small">仅管理员可见</el-tag>
      </div>

      <el-table v-loading="loading" :data="rows" stripe row-key="id" class="audit-table">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="audit-detail">
              <div class="audit-detail__grid">
                <div class="audit-detail__item">
                  <span class="muted">请求标识</span>
                  <strong>{{ row.requestId || '—' }}</strong>
                </div>
                <div class="audit-detail__item">
                  <span class="muted">IP 地址</span>
                  <strong>{{ row.ip || '—' }}</strong>
                </div>
                <div class="audit-detail__item">
                  <span class="muted">客户端</span>
                  <strong class="ellipsis">{{ row.userAgent || '—' }}</strong>
                </div>
                <div class="audit-detail__item">
                  <span class="muted">耗时</span>
                  <strong>{{ row.durationMs ? `${row.durationMs} ms` : '—' }}</strong>
                </div>
              </div>
              <pre v-if="row.detail" class="audit-detail__payload">{{ row.detail }}</pre>
              <p v-else class="muted audit-detail__empty">该操作未记录附加参数。</p>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="时间" width="168">
          <template #default="{ row }">
            <span class="muted">{{ formatDate(row.createdAt, true) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作人" min-width="160">
          <template #default="{ row }">
            <div class="user-cell">
              <span class="user-cell__avatar">{{ initials(row.userName || row.username || 'A') }}</span>
              <div class="user-cell__meta">
                <strong>{{ row.userName || row.username || '系统' }}</strong>
                <small class="muted">{{ row.userId || '—' }}</small>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作类型" width="160">
          <template #default="{ row }">
            <el-tag :type="actionMeta(row.action).type" size="small" effect="light">
              {{ actionMeta(row.action).label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作对象" min-width="180">
          <template #default="{ row }">
            <span class="muted">{{ row.target || row.targetType || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="结果" width="100">
          <template #default="{ row }">
            <el-tag :type="row.success ? 'success' : 'danger'" size="small" effect="plain">
              {{ row.success ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="摘要" min-width="220">
          <template #default="{ row }">
            <span class="muted clamp-1">{{ row.summary || row.message || '—' }}</span>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState compact title="暂无审计记录" description="调整筛选条件后重试，或等待管理操作产生日志。" />
        </template>
      </el-table>

      <div class="table-card__footer">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          background
          @current-change="load"
          @size-change="load(1)"
        />
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { fetchAuditLogs } from '@/api/admin'
import { formatDate, initials, toList, toTotal } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)

const filters = reactive({
  action: '',
  userId: '',
  range: []
})

const actionOptions = [
  { value: 'LOGIN', label: '登录' },
  { value: 'LOGOUT', label: '登出' },
  { value: 'CREATE_USER', label: '创建用户' },
  { value: 'UPDATE_USER', label: '更新用户' },
  { value: 'RESET_PASSWORD', label: '重置密码' },
  { value: 'IMPORT', label: '数据导入' },
  { value: 'EXPORT', label: '数据导出' },
  { value: 'ETL_RUN', label: '运行 ETL' },
  { value: 'MODEL_ACTIVATE', label: '切换模型' },
  { value: 'CREATE_COURSE', label: '创建课程' },
  { value: 'UPDATE_COURSE', label: '更新课程' },
  { value: 'DELETE_COURSE', label: '删除课程' }
]

const ACTION_META = {
  LOGIN: { label: '登录', type: 'info' },
  LOGOUT: { label: '登出', type: 'info' },
  CREATE_USER: { label: '创建用户', type: 'success' },
  UPDATE_USER: { label: '更新用户', type: 'primary' },
  RESET_PASSWORD: { label: '重置密码', type: 'warning' },
  IMPORT: { label: '数据导入', type: 'primary' },
  EXPORT: { label: '数据导出', type: 'info' },
  ETL_RUN: { label: '运行 ETL', type: 'warning' },
  MODEL_ACTIVATE: { label: '切换模型', type: 'warning' },
  CREATE_COURSE: { label: '创建课程', type: 'success' },
  UPDATE_COURSE: { label: '更新课程', type: 'primary' },
  DELETE_COURSE: { label: '删除课程', type: 'danger' }
}

function actionMeta(action) {
  return ACTION_META[action] || { label: action || '未知操作', type: 'info' }
}

function formatDetail(detail) {
  if (!detail) return ''
  if (typeof detail === 'string') {
    try {
      return JSON.stringify(JSON.parse(detail), null, 2)
    } catch {
      return detail
    }
  }
  try {
    return JSON.stringify(detail, null, 2)
  } catch {
    return String(detail)
  }
}

function normalizeLog(item, index) {
  const status = String(item.status || item.result || '').toUpperCase()
  return {
    id: item.id ?? item.logId ?? index,
    action: item.action || item.operation || item.type || '',
    userId: item.userId ?? item.operatorId ?? '',
    userName: item.userName || item.operatorName || item.operator || '',
    username: item.username || '',
    target: item.target || item.targetName || item.object || '',
    targetType: item.targetType || '',
    success: item.success ?? !['FAILED', 'FAIL', 'ERROR'].includes(status),
    summary: item.summary || item.message || item.description || '',
    detail: formatDetail(item.detail ?? item.payload ?? item.params),
    requestId: item.requestId || item.traceId || '',
    ip: item.ip || item.clientIp || '',
    userAgent: item.userAgent || '',
    durationMs: item.durationMs ?? item.cost,
    createdAt: item.createdAt || item.createdTime || item.time || ''
  }
}

async function load(targetPage = page.value) {
  loading.value = true
  page.value = targetPage
  const [from, to] = Array.isArray(filters.range) ? filters.range : []
  try {
    const data = await fetchAuditLogs({
      page: targetPage,
      size: size.value,
      action: filters.action || undefined,
      userId: filters.userId.trim() || undefined,
      from: from || undefined,
      to: to || undefined
    })
    rows.value = toList(data).map(normalizeLog)
    total.value = toTotal(data, rows.value.length)
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function reset() {
  filters.action = ''
  filters.userId = ''
  filters.range = []
  load(1)
}

onMounted(() => load(1))
</script>

<style scoped>
.filters {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 12px 14px;
  margin-bottom: 14px;
}
.table-card {
  padding: 0;
  overflow: hidden;
}
.table-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 15px 16px;
  border-bottom: 1px solid var(--line);
}
.table-card__footer {
  display: flex;
  justify-content: flex-end;
  padding: 12px 16px;
  border-top: 1px solid var(--line);
}
.user-cell {
  display: flex;
  align-items: center;
  gap: 9px;
}
.user-cell__avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--brand-soft);
  color: var(--brand);
  display: grid;
  place-items: center;
  font-size: 11px;
  font-weight: 600;
  flex: none;
}
.user-cell__meta {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.user-cell__meta strong {
  font-size: 12.5px;
  color: var(--ink);
}
.user-cell__meta small {
  font-size: 10.5px;
}
.clamp-1 {
  display: -webkit-box;
  -webkit-line-clamp: 1;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.audit-detail {
  padding: 4px 18px 10px 48px;
}
.audit-detail__grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 10px;
}
.audit-detail__item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 11.5px;
}
.audit-detail__item strong {
  color: var(--ink);
  font-weight: 500;
}
.audit-detail__payload {
  margin: 0;
  padding: 10px 12px;
  background: #f7f9fc;
  border: 1px solid var(--line);
  border-radius: 8px;
  font-size: 11px;
  line-height: 1.6;
  color: #44506a;
  max-height: 240px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
.audit-detail__empty {
  margin: 0;
  font-size: 11.5px;
}
.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
@media (max-width: 1024px) {
  .audit-detail__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>