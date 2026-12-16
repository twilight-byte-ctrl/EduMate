<template>
  <div class="page notifications">
    <PageHeader title="消息中心" subtitle="作业提醒、学业预警与系统通知">
      <template #tag>
        <el-tag v-if="unreadCount" type="danger" effect="plain" round>{{ unreadCount }} 条未读</el-tag>
        <el-tag v-else effect="plain" round>全部已读</el-tag>
      </template>
      <el-button :disabled="!unreadCount" :loading="markingAll" @click="markAll">
        <el-icon><Select /></el-icon>
        全部已读
      </el-button>
      <el-button :loading="loading" @click="load">
        <el-icon><Refresh /></el-icon>
        刷新
      </el-button>
    </PageHeader>

    <section class="card notifications-card">
      <div class="notifications-toolbar">
        <el-radio-group v-model="tab" size="small">
          <el-radio-button value="all">全部消息</el-radio-button>
          <el-radio-button value="unread">仅看未读</el-radio-button>
        </el-radio-group>
        <span class="muted">共 {{ total }} 条</span>
      </div>

      <div v-loading="loading" class="notifications-list">
        <div v-if="!loading && !filtered.length" class="notifications-empty">
          <EmptyState
            :title="tab === 'unread' ? '没有未读消息' : '暂无消息'"
            description="新的学习提醒与系统通知会出现在这里。"
          />
        </div>

        <article
          v-for="item in filtered"
          :key="item.id"
          class="notification-item"
          :class="{ 'is-unread': !item.read }"
          @click="open(item)"
        >
          <span class="notification-item__dot"></span>
          <div class="notification-item__body">
            <div class="notification-item__head">
              <span class="notification-item__title">{{ item.title }}</span>
              <span v-if="!item.read" class="chip chip--brand">未读</span>
              <span class="notification-item__time">{{ item.time }}</span>
            </div>
            <p class="notification-item__content">{{ item.content }}</p>
          </div>
          <el-button v-if="!item.read" text size="small" @click.stop="markRead(item)">标为已读</el-button>
        </article>
      </div>
    </section>

    <div v-if="total > pageSize" class="pagination-bar">
      <span class="muted">第 {{ page }} 页</span>
      <el-pagination
        v-model:current-page="page"
        :page-size="pageSize"
        :total="total"
        layout="prev, pager, next"
        background
        @current-change="load"
      />
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fetchNotifications, readAllNotifications, readNotification } from '@/api/student'
import { setUnreadCount } from '@/store'
import { toList, toTotal } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const router = useRouter()
const loading = ref(false)
const markingAll = ref(false)
const tab = ref('all')
const items = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 10

const unreadCount = computed(() => items.value.filter((i) => !i.read).length)
const filtered = computed(() => (tab.value === 'unread' ? items.value.filter((i) => !i.read) : items.value))

function normalize(item) {
  return {
    id: item.id ?? item.notificationId,
    title: item.title || '通知',
    content: item.content || item.summary || '',
    read: Boolean(item.read ?? item.isRead ?? item.status === 'READ'),
    time: item.time || item.createdAt || '',
    link: item.link || item.url || ''
  }
}

async function load() {
  loading.value = true
  try {
    const data = await fetchNotifications({ page: page.value, size: pageSize })
    items.value = toList(data).map(normalize)
    total.value = toTotal(data, items.value.length)
    setUnreadCount(items.value.filter((i) => !i.read).length)
  } catch {
    items.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function markRead(item) {
  if (item.read) return
  try {
    await readNotification(item.id)
    item.read = true
    setUnreadCount(unreadCount.value)
    ElMessage.success('已标为已读')
  } catch {
    /* 拦截器提示 */
  }
}

async function markAll() {
  markingAll.value = true
  try {
    await readAllNotifications()
    items.value.forEach((item) => {
      item.read = true
    })
    setUnreadCount(0)
    ElMessage.success('已全部标为已读')
  } catch {
    const unread = items.value.filter((i) => !i.read)
    const results = await Promise.allSettled(unread.map((item) => readNotification(item.id)))
    const success = results.filter((r) => r.status === 'fulfilled').length
    items.value.forEach((item) => {
      item.read = true
    })
    setUnreadCount(0)
    ElMessage.success(`已标记 ${success} 条消息为已读`)
  } finally {
    markingAll.value = false
  }
}

function open(item) {
  if (!item.read) markRead(item)
  if (item.link && item.link.startsWith('/')) router.push(item.link)
}

onMounted(load)
</script>

<style scoped>
.notifications-card {
  padding: 0;
  overflow: hidden;
}
.notifications-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 13px 18px;
  border-bottom: 1px solid var(--line);
}
.notifications-list {
  min-height: 160px;
}
.notification-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 18px;
  border-bottom: 1px solid var(--bg);
  cursor: pointer;
  transition: background 0.15s ease;
}
.notification-item:last-child {
  border-bottom: none;
}
.notification-item:hover {
  background: var(--surface-2);
}
.notification-item.is-unread {
  background: var(--surface-2);
}
.notification-item__dot {
  flex: none;
  width: 7px;
  height: 7px;
  margin-top: 7px;
  border-radius: 50%;
  background: #d5dce8;
}
.notification-item.is-unread .notification-item__dot {
  background: var(--brand);
  box-shadow: 0 0 0 3px rgba(225, 94, 23, 0.12);
}
.notification-item__body {
  flex: 1;
  min-width: 0;
}
.notification-item__head {
  display: flex;
  align-items: center;
  gap: 7px;
}
.notification-item__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
}
.notification-item__time {
  margin-left: auto;
  font-size: 13px;
  color: var(--muted-2);
}
.notification-item__content {
  margin-top: 4px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--muted);
}
.notifications-empty {
  padding: 30px 0;
}
.pagination-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 14px;
  padding: 12px 16px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 11px;
}
@media (max-width: 640px) {
  .notification-item {
    flex-wrap: wrap;
  }
  .notification-item__time {
    margin-left: 0;
    width: 100%;
  }
}
</style>