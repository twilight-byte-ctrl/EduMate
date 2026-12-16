<template>
  <div class="page admin-users">
    <PageHeader title="账号管理" subtitle="维护学生、教师与管理员账号，支持角色调整与密码重置">
      <template #tag>
        <el-tag effect="plain" round>共 {{ total }} 个账号</el-tag>
      </template>
      <el-button type="primary" @click="openCreate">
        <el-icon><Plus /></el-icon>
        新建账号
      </el-button>
    </PageHeader>

    <section class="card filter-card">
      <el-form inline class="filter-form" @submit.prevent>
        <el-form-item label="关键词">
          <el-input
            v-model="filters.keyword"
            placeholder="搜索姓名 / 学号 / 账号"
            clearable
            class="filter-input"
            @keyup.enter="reload"
            @clear="reload"
          />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="filters.role" placeholder="全部角色" clearable class="filter-select">
            <el-option label="学生" value="STUDENT" />
            <el-option label="教师" value="TEACHER" />
            <el-option label="管理员" value="ADMIN" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" placeholder="全部状态" clearable class="filter-select">
            <el-option label="正常" value="ACTIVE" />
            <el-option label="已停用" value="DISABLED" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" plain :loading="loading" @click="reload">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>
    </section>

    <section class="card table-card">
      <el-table v-loading="loading" :data="rows" stripe class="data-table">
        <el-table-column label="用户" min-width="210">
          <template #default="{ row }">
            <div class="user-cell">
              <el-avatar :size="30" class="user-cell__avatar">{{ initials(row.name || row.username) }}</el-avatar>
              <div class="user-cell__info">
                <span class="user-cell__name">{{ row.name || '未命名' }}</span>
                <span class="user-cell__account">{{ row.username }}</span>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="角色" width="110">
          <template #default="{ row }">
            <el-tag :type="roleMeta(row.role).type" size="small" effect="light">{{ roleMeta(row.role).label }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="班级 / 学号" min-width="150">
          <template #default="{ row }">
            <span class="muted">{{ row.className || row.studentNo || row.teacherNo || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="手机号" width="140">
          <template #default="{ row }">
            <span class="muted">{{ row.phone || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'" size="small" effect="plain">
              {{ row.status === 'ACTIVE' ? '正常' : '已停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="150">
          <template #default="{ row }">
            <span class="muted">{{ formatDate(row.createdAt, true) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="200" align="right">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button text size="small" @click="resetPassword(row)">重置密码</el-button>
            <el-button
              text
              :type="row.status === 'ACTIVE' ? 'danger' : 'success'"
              size="small"
              :loading="row._statusLoading"
              @click="toggleStatus(row)"
            >
              {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState compact title="没有匹配的账号" description="调整筛选条件，或新建一个账号。" />
        </template>
      </el-table>

      <div class="table-card__footer">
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
    </section>

    <el-dialog v-model="dialogVisible" :title="editingId ? '编辑账号' : '新建账号'" width="540px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <div class="form-row">
          <el-form-item label="登录账号" prop="username">
            <el-input v-model="form.username" :disabled="Boolean(editingId)" placeholder="例如 s202401001" />
          </el-form-item>
          <el-form-item label="姓名" prop="name">
            <el-input v-model="form.name" placeholder="真实姓名" />
          </el-form-item>
        </div>
        <div class="form-row">
          <el-form-item label="角色" prop="role">
            <el-select v-model="form.role" placeholder="选择角色" class="full">
              <el-option label="学生" value="STUDENT" />
              <el-option label="教师" value="TEACHER" />
              <el-option label="管理员" value="ADMIN" />
            </el-select>
          </el-form-item>
          <el-form-item label="手机号">
            <el-input v-model="form.phone" placeholder="选填" />
          </el-form-item>
        </div>
        <el-form-item v-if="!editingId" label="初始密码" prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="6-32 位" />
        </el-form-item>
        <el-form-item v-if="editingId" label="状态">
          <el-switch
            v-model="form.status"
            active-value="ACTIVE"
            inactive-value="DISABLED"
            active-text="正常"
            inactive-text="停用"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createUser,
  fetchUsers,
  resetUserPassword,
  updateUser
} from '@/api/admin'
import { formatDate, initials, toList, toTotal } from '@/utils/format'
import EmptyState from '@/components/EmptyState.vue'
import PageHeader from '@/components/PageHeader.vue'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const loading = ref(false)
const filters = reactive({ keyword: '', role: '', status: '' })

const dialogVisible = ref(false)
const editingId = ref(null)
const saving = ref(false)
const formRef = ref(null)

const form = reactive({
  username: '',
  name: '',
  role: 'STUDENT',
  phone: '',
  password: '',
  status: 'ACTIVE'
})

const rules = {
  username: [{ required: true, message: '请输入登录账号', trigger: 'blur' }],
  name: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度 6-32 位', trigger: 'blur' }
  ]
}

function roleMeta(role) {
  const value = String(role || '').toUpperCase()
  if (value === 'TEACHER') return { label: '教师', type: 'success' }
  if (value === 'ADMIN') return { label: '管理员', type: 'warning' }
  if (value === 'STUDENT') return { label: '学生', type: 'primary' }
  return { label: role || '未知', type: 'info' }
}

function normalizeUser(item) {
  const rawStatus = String(item.status || item.accountStatus || '').toUpperCase()
  return {
    id: item.id ?? item.userId,
    username: item.username || item.account || '',
    name: item.name || item.realName || '',
    role: String(item.role || 'STUDENT').toUpperCase(),
    phone: item.phone || item.mobile || '',
    className: item.className || '',
    studentNo: item.studentNo || item.studentId || '',
    teacherNo: item.teacherNo || '',
    status: rawStatus === 'DISABLED' || item.enabled === false ? 'DISABLED' : 'ACTIVE',
    createdAt: item.createdAt || item.createdTime || ''
  }
}

async function load() {
  loading.value = true
  try {
    const data = await fetchUsers({
      page: page.value,
      size: pageSize,
      keyword: filters.keyword.trim() || undefined,
      role: filters.role || undefined,
      status: filters.status || undefined
    })
    rows.value = toList(data).map(normalizeUser)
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

function resetFilters() {
  filters.keyword = ''
  filters.role = ''
  filters.status = ''
  reload()
}

function openCreate() {
  editingId.value = null
  form.username = ''
  form.name = ''
  form.role = 'STUDENT'
  form.phone = ''
  form.password = ''
  form.status = 'ACTIVE'
  dialogVisible.value = true
}

function openEdit(row) {
  editingId.value = row.id
  form.username = row.username
  form.name = row.name
  form.role = row.role
  form.phone = row.phone
  form.password = ''
  form.status = row.status
  dialogVisible.value = true
}

async function submit() {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    if (editingId.value) {
      await updateUser(editingId.value, {
        name: form.name.trim(),
        role: form.role,
        phone: form.phone.trim(),
        status: form.status
      })
      ElMessage.success('账号已更新')
    } else {
      await createUser({
        username: form.username.trim(),
        name: form.name.trim(),
        role: form.role,
        phone: form.phone.trim(),
        password: form.password
      })
      ElMessage.success('账号已创建')
    }
    dialogVisible.value = false
    load()
  } catch {
    /* 拦截器提示 */
  } finally {
    saving.value = false
  }
}

async function resetPassword(row) {
  try {
    await ElMessageBox.confirm(
      `确认重置「${row.name || row.username}」的密码？重置后需将新密码告知本人。`,
      '重置密码',
      { type: 'warning', confirmButtonText: '重置', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await resetUserPassword(row.id)
    ElMessage.success('密码已重置，请通知用户使用新密码登录')
  } catch {
    /* 拦截器提示 */
  }
}

async function toggleStatus(row) {
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  if (next === 'DISABLED') {
    try {
      await ElMessageBox.confirm(`停用后「${row.name || row.username}」将无法登录，确认停用？`, '停用账号', {
        type: 'warning',
        confirmButtonText: '停用',
        cancelButtonText: '取消'
      })
    } catch {
      return
    }
  }
  row._statusLoading = true
  try {
    await updateUser(row.id, { status: next })
    row.status = next
    ElMessage.success(next === 'ACTIVE' ? '账号已启用' : '账号已停用')
  } catch {
    /* 拦截器提示 */
  } finally {
    row._statusLoading = false
  }
}

onMounted(load)
</script>

<style scoped>
.filter-card {
  padding: 14px 16px 0;
  margin-bottom: 14px;
}
.filter-form :deep(.el-form-item) {
  margin-bottom: 14px;
}
.filter-input {
  width: 220px;
}
.filter-select {
  width: 140px;
}
.table-card {
  padding: 0;
  overflow: hidden;
}
.user-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}
.user-cell__avatar {
  flex: none;
  background: linear-gradient(135deg, var(--brand), var(--brand));
  font-size: 13px;
  font-weight: 650;
}
.user-cell__info {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.user-cell__name {
  font-size: 13px;
  font-weight: 600;
  color: var(--ink);
  line-height: 1.35;
}
.user-cell__account {
  font-size: 13px;
  color: var(--muted);
}
.table-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  border-top: 1px solid var(--line);
}
.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.full {
  width: 100%;
}
@media (max-width: 640px) {
  .form-row {
    grid-template-columns: 1fr;
  }
  .filter-input,
  .filter-select {
    width: 100%;
  }
}
</style>