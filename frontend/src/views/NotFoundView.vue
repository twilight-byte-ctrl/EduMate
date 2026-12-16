<template>
  <div class="not-found">
    <div class="not-found__card">
      <p class="not-found__code">404</p>
      <h1>页面走丢了</h1>
      <p class="not-found__desc">你访问的页面不存在，或者已经被移动到其他位置。</p>
      <div class="not-found__actions">
        <el-button type="primary" @click="goHome">
          <el-icon><HomeFilled /></el-icon>
          返回工作台
        </el-button>
        <el-button @click="$router.back()">返回上一页</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'
import { currentRole, roleHome } from '@/store'

const router = useRouter()

function goHome() {
  router.replace(currentRole() ? roleHome(currentRole()) : '/login')
}
</script>

<style scoped>
.not-found {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 24px;
  background:
    radial-gradient(60% 50% at 50% 0%, var(--brand-100), transparent 70%),
    var(--bg);
}
.not-found__card {
  width: 100%;
  max-width: 460px;
  padding: 42px 36px 36px;
  text-align: center;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 20px;
  box-shadow: var(--shadow);
}
.not-found__code {
  font-size: 72px;
  line-height: 1;
  font-weight: 800;
  letter-spacing: -3px;
  background: linear-gradient(135deg, #ed8936, var(--brand));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.not-found h1 {
  margin-top: 10px;
  font-size: 20px;
  font-weight: 700;
}
.not-found__desc {
  margin-top: 8px;
  font-size: 13px;
  color: var(--muted);
}
.not-found__actions {
  margin-top: 22px;
  display: flex;
  justify-content: center;
  gap: 10px;
}
</style>