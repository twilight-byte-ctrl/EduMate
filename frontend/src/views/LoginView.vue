<template>
  <main class="login">
    <div class="campus" aria-hidden="true"></div>
    <header class="wordmark">
      <img src="/edumate.svg" alt="" width="48" height="46" />
      智学伴 <span>EduMate</span>
    </header>
    <section class="intro">
      <h1>学有所伴，<span>成长有迹<svg viewBox="0 0 230 15" fill="currentColor" aria-hidden="true">
        <path d="M2 11Q105 -7 226 8Q233 12 222 12Q117 4 4 15Q0 14 2 11Z"/>
      </svg></span></h1>
      <p>从每日练习到智能答疑，记录每一次进步。</p>
    </section>
    <section class="login-card" aria-labelledby="welcome">
      <h2 id="welcome">欢迎回来<svg width="27" height="27" viewBox="0 0 28 28" aria-hidden="true">
        <path d="M4 11l3-8m4 12L21 6m-6 16 10-2" fill="none" stroke="#ff9b30" stroke-width="3.5" stroke-linecap="round"/>
      </svg></h2>
      <p class="subtitle">登录智学伴，进入你的专属空间</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" size="large"
        hide-required-asterisk class="login-form" @submit.prevent="submit">
        <el-form-item label="账号" prop="username">
          <el-input v-model="form.username" placeholder="学号 / 工号 / 管理员账号" autocomplete="username" clearable>
            <template #prefix><el-icon><User /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" placeholder="请输入登录密码"
            autocomplete="current-password" show-password>
            <template #prefix><el-icon><Lock /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-button type="primary" class="login-submit" :loading="loading" native-type="submit">
          {{ loading ? '正在登录…' : '登录' }}
          <el-icon v-if="!loading"><Right /></el-icon>
        </el-button>
      </el-form>
      <div class="demo">
        <div class="demo__head">演示账号<span>点击角色填入账号和密码</span></div>
        <div class="demo__list">
          <button v-for="item in demoAccounts" :key="item.username" type="button" class="demo__item"
            :aria-pressed="form.username === item.username && form.password === item.password"
            @click="fillDemo(item)">
            <el-icon :size="21"><component :is="item.icon" /></el-icon>{{ item.role }}
          </button>
        </div>
      </div>
      <p class="help"><el-icon><InfoFilled /></el-icon>忘记密码请联系学校管理员</p>
    </section>
  </main>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { login } from '@/api/auth'
import { roleHome, setAuth } from '@/store'

const router = useRouter()
const route = useRoute()

const formRef = ref(null)
const loading = ref(false)

const form = reactive({
  username: '',
  password: ''
})

const rules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const demoAccounts = [
  { role: '学生', username: 'CS2401-01', password: 'Student@123', icon: 'Reading' },
  { role: '教师', username: 't_li', password: 'Teacher@123', icon: 'DataBoard' },
  { role: '管理员', username: 'admin', password: 'admin123', icon: 'Setting' }
]

function fillDemo(item) {
  form.username = item.username
  form.password = item.password
  formRef.value?.clearValidate()
}

async function submit() {
  if (loading.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    const data = await login({ username: form.username.trim(), password: form.password })
    const token = data?.token
    const user = data?.user
    if (!token || !user) {
      ElMessage.error('登录响应缺少 token 或用户信息')
      return
    }
    setAuth(token, user)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    const target = redirect.startsWith('/') ? redirect : roleHome(user.role)
    router.replace(target)
  } catch {
    /* 错误提示由 axios 拦截器统一处理 */
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login {
  position: relative;
  isolation: isolate;
  min-height: 100vh;
  min-height: 100svh;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  padding: 32px clamp(50px, 9vw, 200px) 32px 6vw;
  background: #ffefd4;
}
.campus {
  position: absolute;
  inset: 0;
  z-index: -1;
  background: url('@/assets/autumn.webp') 19% 60% / cover no-repeat;
}
.wordmark {
  position: absolute;
  top: clamp(22px, 5vh, 64px);
  left: 6vw;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 28px;
  font-weight: 800;
  letter-spacing: 1px;
  color: #402d22;
}
.wordmark span {
  font: 700 23px/1.2 'Trebuchet MS', sans-serif;
  letter-spacing: -.7px;
  color: var(--brand);
}
.intro {
  position: absolute;
  left: 6.4vw;
  top: 19%;
}
.intro h1 {
  font-size: clamp(36px, min(4.05vw, 7.5vh), 82px);
  line-height: 1.3;
  letter-spacing: .015em;
  font-weight: 800;
  color: #402d22;
}
.intro h1 span {
  position: relative;
  color: #ce5015;
}
.intro svg {
  position: absolute;
  bottom: -.22em;
  left: 0;
  width: 100%;
  color: #ffac3c;
}
.intro p {
  margin-top: 1.25em;
  color: #6b4930;
  font-size: clamp(16px, 1.35vw, 24px);
  letter-spacing: .04em;
}
.login-card {
  width: clamp(400px, 32vw, 464px);
  padding: clamp(28px, 4.4vh, 48px) clamp(32px, 3.1vw, 46px) 26px;
  border-radius: 26px;
  border: 1px solid #fffdf5;
  background: rgba(255, 253, 248, .97);
  box-shadow: 0 18px 66px rgba(82, 41, 10, .2), 0 4px 10px rgba(82, 41, 10, .06);
}
.login-card h2 {
  font-size: 31px;
  line-height: 1.35;
  letter-spacing: .04em;
}
.login-card h2 svg {
  vertical-align: top;
  margin: -3px 0 0 5px;
}
.subtitle {
  color: var(--muted);
  margin-top: 6px;
  font-size: 15px;
}
.login-form {
  margin-top: clamp(20px, 3.5vh, 34px);
}
.login-form :deep(.el-form-item) { margin-bottom: 21px; }
.login-form :deep(.el-form-item__label) {
  font-size: 15px;
  font-weight: 600;
  color: var(--ink);
}
.login-form :deep(.el-input__wrapper) {
  min-height: 48px;
  border-radius: 11px;
  font-size: 15px;
}
.login-form :deep(.el-input__icon) {
  font-size: 18px;
  color: var(--muted);
}
.login-submit {
  width: 100%;
  height: 50px;
  margin-top: 5px;
  font-size: 17px;
  font-weight: 650;
  border-radius: 12px;
  background: linear-gradient(100deg, #e96c1e, #db5216);
  border: 0;
  box-shadow: 0 6px 15px #da5b182e;
}
.login-submit:hover { filter: brightness(.94); }
.login-submit .el-icon { margin-left: 10px; font-size: 20px; }
.demo {
  border-top: 1px solid var(--line);
  margin-top: clamp(22px, 3.7vh, 32px);
  padding-top: 19px;
}
.demo__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 12px;
  font-size: 15px;
  font-weight: 600;
}
.demo__head span, .help {
  font-size: 13px;
  font-weight: 400;
  color: var(--muted);
}
.demo__list { display: flex; gap: 10px; }
.demo__item {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 1;
  gap: 6px;
  height: 46px;
  border-radius: 10px;
  background: var(--surface-2);
  color: var(--ink-2);
  font-size: 14px;
  font-weight: 600;
  border: 1px solid var(--line);
  cursor: pointer;
  transition: background .18s, border-color .18s;
}
.demo__item .el-icon { color: var(--brand); }
.demo__item:nth-child(2) .el-icon { color: var(--teal); }
.demo__item:nth-child(3) .el-icon { color: var(--purple); }
.demo__item:hover, .demo__item[aria-pressed=true] {
  background: var(--brand-50);
  border-color: var(--brand);
  color: var(--brand-700);
}
.help {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 6px;
  margin-top: 22px;
}
@media (min-aspect-ratio: 2/1) {
  .campus { background-size: 100% 100%; }
}
@media (max-width: 1100px) {
  .login { padding-right: 5vw; }
  .intro, .wordmark { left: 4.5vw; }
  .intro h1 { font-size: 3.9vw; }
}
@media (max-width: 900px), (max-aspect-ratio: 11/10) {
  .login {
    flex-direction: column;
    justify-content: flex-start;
    padding: 18px 16px 30px;
    background: #fcf4e5;
  }
  .campus {
    height: clamp(275px, 41vh, 440px);
    background-position: 10% 56%;
    background-size: max(100%, 500px) 100%;
    mask-image: linear-gradient(black 68%,transparent 100%);
  }
  .wordmark { position: static; align-self: flex-start; font-size: 22px; gap: 7px; }
  .wordmark img { width: 36px; height: auto; }
  .wordmark span { font-size: 19px; }
  .intro { display: none; }
  .login-card {
    width: min(100%, 410px);
    margin-top: clamp(94px, 19vh, 210px);
    padding: 25px 24px 20px;
    border-radius: 20px;
    box-shadow: 0 10px 36px #63350f1a;
  }
  .login-card h2 { font-size: 26px; }
  .login-form { margin-top: 18px; }
  .demo { margin-top: 22px; }
  .demo__item { gap: 4px; padding: 0; }
  .help { margin-top: 16px; }
}
@media (max-width: 360px) {
  .demo__item { flex-direction: column; height: 60px; }
  .demo__head span { font-size: 12px; }
}
</style>
