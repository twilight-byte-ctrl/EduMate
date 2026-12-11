<template>
  <div class="login">
    <section class="login__brand">
      <div class="login__grid-bg" aria-hidden="true"></div>
      <div class="login__glow login__glow--a" aria-hidden="true"></div>
      <div class="login__glow login__glow--b" aria-hidden="true"></div>

      <header class="brand-row">
        <div class="brand-row__mark">
          <svg viewBox="0 0 32 32" fill="none" aria-hidden="true">
            <path d="M16 5l11 5.4-11 5.4L5 10.4 16 5z" fill="#fff" />
            <path d="M9 15.2v4.9c0 2.2 3.1 4 7 4s7-1.8 7-4v-4.9l-7 3.4-7-3.4z" fill="#fff" opacity=".84" />
          </svg>
        </div>
        <div class="brand-row__text">
          <strong>智学伴 EduMate</strong>
          <span>高校课程个性化学习平台</span>
        </div>
      </header>

      <div class="brand-main">
        <p class="brand-main__eyebrow">ADAPTIVE LEARNING · 因材施教</p>
        <h1 class="brand-main__title">
          让每一次练习<br />
          都更懂<span class="accent">你</span>
        </h1>
        <p class="brand-main__desc">
          以知识点掌握度为核心，串联学习画像、个性化路径、智能答疑与学业预警，
          为每一位学生与教师提供可解释的学习决策。
        </p>

        <ul class="capabilities">
          <li v-for="item in capabilities" :key="item.title" class="capability">
            <span class="capability__icon">
              <el-icon :size="17"><component :is="item.icon" /></el-icon>
            </span>
            <span class="capability__body">
              <strong>{{ item.title }}</strong>
              <span>{{ item.desc }}</span>
            </span>
          </li>
        </ul>
      </div>

      <!-- 装饰性产品预览 -->
      <div class="preview" aria-hidden="true">
        <div class="preview__card preview__card--chart">
          <div class="preview__head">
            <span>本周掌握度</span>
            <span class="preview__up">+6.2%</span>
          </div>
          <div class="preview__value">62<span>%</span></div>
          <div class="preview__bars">
            <i v-for="(h, i) in [42, 58, 50, 72, 64, 86, 78]" :key="i" :style="{ height: `${h}%` }"></i>
          </div>
        </div>
        <div class="preview__card preview__card--chat">
          <div class="preview__avatar">AI</div>
          <div>
            <p class="preview__question">为什么中序遍历要先进左子树？</p>
            <p class="preview__answer">先明确“中序”的定义：左—根—右，因此……</p>
            <div class="preview__typing"><i></i><i></i><i></i></div>
          </div>
        </div>
      </div>

      <footer class="brand-footer">
        <span>EduMate V1.0</span>
        <span class="brand-footer__dot"></span>
        <span>学习画像 / 路径规划 / 智能答疑 / 教学决策</span>
      </footer>
    </section>

    <section class="login__panel">
      <div class="login-card">
        <div class="login-card__brand">
          <div class="login-card__mark">
            <svg viewBox="0 0 32 32" fill="none" aria-hidden="true">
              <path d="M16 5l11 5.4-11 5.4L5 10.4 16 5z" fill="#fff" />
              <path d="M9 15.2v4.9c0 2.2 3.1 4 7 4s7-1.8 7-4v-4.9l-7 3.4-7-3.4z" fill="#fff" opacity=".84" />
            </svg>
          </div>
          <span>智学伴 EduMate</span>
        </div>

        <h2 class="login-card__title">欢迎回来</h2>
        <p class="login-card__subtitle">登录你的账号，继续今天的学习计划</p>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          size="large"
          class="login-form"
          @submit.prevent="submit"
        >
          <el-form-item label="账号" prop="username">
            <el-input
              v-model="form.username"
              placeholder="学号 / 工号 / 管理员账号"
              autocomplete="username"
              clearable
              @keyup.enter="submit"
            >
              <template #prefix>
                <el-icon><User /></el-icon>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              placeholder="请输入登录密码"
              autocomplete="current-password"
              show-password
              @keyup.enter="submit"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>

          <el-button
            type="primary"
            size="large"
            class="login-submit"
            :loading="loading"
            native-type="submit"
            @click="submit"
          >
            {{ loading ? '正在登录…' : '登录' }}
          </el-button>
        </el-form>

        <div class="demo">
          <div class="demo__head">
            <span>演示账号</span>
            <span class="demo__hint">点击即可填入</span>
          </div>
          <div class="demo__list">
            <button
              v-for="item in demoAccounts"
              :key="item.username"
              type="button"
              class="demo__item"
              @click="fillDemo(item)"
            >
              <span class="demo__role" :class="`demo__role--${item.tone}`">{{ item.role }}</span>
              <span class="demo__account">
                <strong>{{ item.username }}</strong>
                <span>{{ item.password }}</span>
              </span>
              <el-icon class="demo__fill"><Right /></el-icon>
            </button>
          </div>
        </div>

        <p class="login-card__tip">
          <el-icon><InfoFilled /></el-icon>
          账号由学校统一开通，忘记密码请联系管理员重置
        </p>
      </div>

      <p class="login__copyright">© 2026 智学伴 EduMate · 教育智能系统</p>
    </section>
  </div>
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

const capabilities = [
  {
    icon: 'DataLine',
    title: '精准学习画像',
    desc: '知识点级掌握度与错因标签，薄弱环节一目了然'
  },
  {
    icon: 'Guide',
    title: '个性化学习路径',
    desc: '按前驱依赖与掌握度自动编排，三条路径因材施教'
  },
  {
    icon: 'ChatDotRound',
    title: 'AI 智能答疑',
    desc: '提示 / 讲解 / 苏格拉底模式，引用知识库并可溯源'
  }
]

// 一键演示账号：必须与后端种子数据一致（DemoDataService 第 93/108/109 行）
// 学生账号即学号（每班 50 人，CS2401-01 ~ CS2401-50 等），教师 t_li / t_wang / t_zhang
const demoAccounts = [
  { role: '学生', username: 'CS2401-01', password: 'Student@123', tone: 'brand' },
  { role: '教师', username: 't_li', password: 'Teacher@123', tone: 'success' },
  { role: '管理员', username: 'admin', password: 'admin123', tone: 'purple' }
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
    ElMessage.success(`欢迎回来，${user.name || user.username}`)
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
  min-height: 100vh;
  display: grid;
  grid-template-columns: minmax(0, 1.08fr) minmax(440px, 0.92fr);
  background: #f6f8fd;
}

/* ================= 左侧品牌区 ================= */
.login__brand {
  position: relative;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  padding: 38px 56px 30px;
  color: #fff;
  background:
    radial-gradient(90% 80% at 100% 0%, rgba(84, 146, 255, 0.3), transparent 60%),
    linear-gradient(150deg, #1b3159 0%, #142647 48%, #0e1c36 100%);
}
.login__grid-bg {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(255, 255, 255, 0.045) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255, 255, 255, 0.045) 1px, transparent 1px);
  background-size: 44px 44px;
  mask-image: radial-gradient(80% 70% at 30% 20%, #000 20%, transparent 78%);
  pointer-events: none;
}
.login__glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(10px);
  pointer-events: none;
}
.login__glow--a {
  width: 360px;
  height: 360px;
  right: -120px;
  top: 8%;
  background: radial-gradient(circle, rgba(63, 125, 255, 0.34), transparent 68%);
}
.login__glow--b {
  width: 300px;
  height: 300px;
  left: -90px;
  bottom: -60px;
  background: radial-gradient(circle, rgba(54, 197, 167, 0.2), transparent 68%);
}

.brand-row {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 12px;
}
.brand-row__mark {
  width: 42px;
  height: 42px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, #5b95ff, #2f6feb);
  box-shadow: 0 8px 22px -8px rgba(47, 111, 235, 0.9);
}
.brand-row__mark svg {
  width: 25px;
  height: 25px;
}
.brand-row__text strong {
  display: block;
  font-size: 17px;
  letter-spacing: 0.6px;
}
.brand-row__text span {
  display: block;
  margin-top: 1px;
  font-size: 11px;
  letter-spacing: 1.4px;
  color: rgba(255, 255, 255, 0.5);
}

.brand-main {
  position: relative;
  z-index: 2;
  max-width: 560px;
  margin-top: clamp(28px, 7vh, 86px);
}
.brand-main__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 11px;
  letter-spacing: 2.2px;
  color: #8db6ff;
}
.brand-main__eyebrow::before {
  content: '';
  width: 26px;
  height: 1px;
  background: linear-gradient(90deg, transparent, #6da0ff);
}
.brand-main__title {
  margin-top: 18px;
  font-size: clamp(38px, 4.6vw, 56px);
  line-height: 1.16;
  font-weight: 700;
  letter-spacing: -1px;
}
.brand-main__title .accent {
  position: relative;
  color: #8db6ff;
}
.brand-main__title .accent::after {
  content: '';
  position: absolute;
  left: 0;
  right: -4px;
  bottom: 5px;
  height: 10px;
  border-radius: 4px;
  background: rgba(91, 149, 255, 0.28);
  z-index: -1;
}
.brand-main__desc {
  margin-top: 20px;
  max-width: 500px;
  font-size: 14px;
  line-height: 1.95;
  color: rgba(226, 236, 255, 0.66);
}

.capabilities {
  list-style: none;
  margin-top: 34px;
  display: grid;
  gap: 14px;
  max-width: 500px;
}
.capability {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}
.capability__icon {
  flex: none;
  width: 36px;
  height: 36px;
  display: grid;
  place-items: center;
  border-radius: 10px;
  color: #a8c6ff;
  background: rgba(91, 149, 255, 0.14);
  border: 1px solid rgba(125, 168, 255, 0.2);
}
.capability__body strong {
  display: block;
  font-size: 13.5px;
  font-weight: 600;
  letter-spacing: 0.2px;
}
.capability__body span {
  display: block;
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.6;
  color: rgba(214, 227, 250, 0.55);
}

.preview {
  position: relative;
  z-index: 2;
  display: flex;
  gap: 14px;
  margin-top: auto;
  padding-top: 28px;
  flex-wrap: wrap;
}
.preview__card {
  border-radius: 14px;
  padding: 14px 16px;
  background: rgba(255, 255, 255, 0.07);
  border: 1px solid rgba(255, 255, 255, 0.1);
  backdrop-filter: blur(8px);
  box-shadow: 0 18px 40px -28px rgba(0, 0, 0, 0.8);
}
.preview__card--chart {
  width: 200px;
}
.preview__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 11px;
  color: rgba(230, 240, 255, 0.6);
}
.preview__up {
  color: #5fd6a4;
  font-weight: 600;
}
.preview__value {
  margin-top: 2px;
  font-size: 30px;
  font-weight: 700;
  line-height: 1.15;
  font-variant-numeric: tabular-nums;
}
.preview__value span {
  font-size: 13px;
  color: rgba(255, 255, 255, 0.5);
}
.preview__bars {
  display: flex;
  align-items: flex-end;
  gap: 5px;
  height: 42px;
  margin-top: 8px;
}
.preview__bars i {
  flex: 1;
  border-radius: 3px 3px 1px 1px;
  background: linear-gradient(180deg, #6da0ff, rgba(109, 160, 255, 0.16));
}
.preview__card--chat {
  flex: 1;
  min-width: 240px;
  display: flex;
  gap: 10px;
}
.preview__avatar {
  flex: none;
  width: 28px;
  height: 28px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  font-size: 10.5px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(135deg, #7a5af8, #4e7dff);
}
.preview__question {
  font-size: 12px;
  color: rgba(240, 246, 255, 0.9);
}
.preview__answer {
  margin-top: 4px;
  font-size: 11.5px;
  line-height: 1.6;
  color: rgba(214, 227, 250, 0.55);
}
.preview__typing {
  display: flex;
  gap: 3px;
  margin-top: 8px;
}
.preview__typing i {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: #8db6ff;
  animation: typing 1.2s infinite ease-in-out;
}
.preview__typing i:nth-child(2) {
  animation-delay: 0.15s;
}
.preview__typing i:nth-child(3) {
  animation-delay: 0.3s;
}
@keyframes typing {
  0%,
  60%,
  100% {
    opacity: 0.25;
    transform: translateY(0);
  }
  30% {
    opacity: 1;
    transform: translateY(-3px);
  }
}

.brand-footer {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 26px;
  font-size: 10.5px;
  letter-spacing: 0.4px;
  color: rgba(214, 227, 250, 0.38);
  flex-wrap: wrap;
}
.brand-footer__dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: rgba(214, 227, 250, 0.35);
}

/* ================= 右侧登录区 ================= */
.login__panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 40px 32px 24px;
  position: relative;
}
.login-card {
  width: 100%;
  max-width: 404px;
  background: #fff;
  border: 1px solid #e9edf6;
  border-radius: 20px;
  padding: 30px 32px 26px;
  box-shadow: 0 24px 70px -40px rgba(20, 38, 71, 0.45);
}
.login-card__brand {
  display: none;
  align-items: center;
  gap: 9px;
  margin-bottom: 20px;
  font-weight: 650;
  color: var(--ink);
}
.login-card__mark {
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, #5b95ff, #2f6feb);
}
.login-card__mark svg {
  width: 18px;
  height: 18px;
}
.login-card__title {
  font-size: 24px;
  font-weight: 700;
  letter-spacing: -0.4px;
}
.login-card__subtitle {
  margin-top: 6px;
  font-size: 13px;
  color: var(--muted);
}
.login-form {
  margin-top: 22px;
}
.login-form :deep(.el-form-item) {
  margin-bottom: 18px;
}
.login-form :deep(.el-form-item__label) {
  font-size: 12.5px;
  color: var(--ink-2);
  padding-bottom: 6px;
}
.login-submit {
  width: 100%;
  height: 44px;
  margin-top: 4px;
  font-size: 14.5px;
  font-weight: 600;
  border-radius: 10px;
}

.demo {
  margin-top: 24px;
  border-top: 1px dashed var(--line);
  padding-top: 16px;
}
.demo__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--muted);
  font-weight: 500;
}
.demo__hint {
  font-size: 11px;
  color: var(--muted-2);
  font-weight: 400;
}
.demo__list {
  display: grid;
  gap: 6px;
}
.demo__item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: 9px;
  background: #f8fafd;
  cursor: pointer;
  text-align: left;
  transition: border-color 0.16s ease, background 0.16s ease, transform 0.16s ease;
}
.demo__item:hover {
  background: #f3f7ff;
  border-color: #d8e5ff;
  transform: translateY(-1px);
}
.demo__role {
  flex: none;
  width: 46px;
  height: 22px;
  display: grid;
  place-items: center;
  border-radius: 6px;
  font-size: 11px;
  font-weight: 600;
}
.demo__role--brand {
  color: var(--brand-700);
  background: var(--brand-50);
}
.demo__role--success {
  color: #057a55;
  background: var(--success-soft);
}
.demo__role--purple {
  color: #5925dc;
  background: var(--purple-soft);
}
.demo__account {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.demo__account strong {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--ink-2);
  font-family: 'SFMono-Regular', Consolas, monospace;
}
.demo__account span {
  font-size: 11.5px;
  color: var(--muted-2);
  font-family: 'SFMono-Regular', Consolas, monospace;
}
.demo__fill {
  color: var(--muted-2);
  font-size: 13px;
}
.demo__item:hover .demo__fill {
  color: var(--brand);
}

.login-card__tip {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 18px;
  font-size: 11.5px;
  color: var(--muted-2);
  line-height: 1.6;
}
.login-card__tip .el-icon {
  flex: none;
}
.login__copyright {
  margin-top: 20px;
  font-size: 11px;
  color: #a6b0c3;
  text-align: center;
}

/* ================= 响应式 ================= */
@media (max-width: 1180px) {
  .login__brand {
    padding: 34px 40px 26px;
  }
  .preview__card--chart {
    width: 172px;
  }
}
@media (max-width: 960px) {
  .login {
    grid-template-columns: minmax(0, 1fr);
  }
  .login__brand {
    display: none;
  }
  .login__panel {
    min-height: 100vh;
    padding: 28px 18px;
    background:
      radial-gradient(80% 55% at 50% 0%, #e6efff, transparent 70%),
      #f6f8fd;
  }
  .login-card {
    max-width: 420px;
    padding: 26px 24px 22px;
  }
  .login-card__brand {
    display: flex;
  }
}
@media (max-width: 420px) {
  .login-card {
    padding: 22px 18px 18px;
    border-radius: 16px;
  }
  .login-card__title {
    font-size: 21px;
  }
  .demo__account {
    flex-direction: column;
    gap: 0;
  }
}
</style>