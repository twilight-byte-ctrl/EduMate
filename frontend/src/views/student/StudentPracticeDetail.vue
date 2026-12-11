<template>
  <div class="page practice-detail">
    <PageHeader title="题目作答" subtitle="作答提交后可查看解析、掌握度变化与相似题推荐">
      <el-button @click="$router.replace('/student/practice')">
        <el-icon><Back /></el-icon>
        返回练习中心
      </el-button>
    </PageHeader>

    <section class="card card--pad detail-card">
      <div class="detail-card__hint">
        <el-icon><InfoFilled /></el-icon>
        题目将在弹窗中打开；若未自动弹出，请点击下方按钮。
      </div>
      <el-button type="primary" @click="dialogVisible = true">打开题目 #{{ exerciseId }}</el-button>
    </section>

    <ExerciseDialog
      v-model="dialogVisible"
      :exercise-id="exerciseId"
      @answered="onAnswered"
      @closed="backToList"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import ExerciseDialog from './ExerciseDialog.vue'

const route = useRoute()
const router = useRouter()

const exerciseId = computed(() => Number(route.params.id))
const dialogVisible = ref(false)

function backToList() {
  router.replace('/student/practice')
}

onMounted(() => {
  if (!exerciseId.value) {
    ElMessage.warning('题目编号无效')
    router.replace('/student/practice')
    return
  }
  dialogVisible.value = true
})
</script>

<style scoped>
.detail-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.detail-card__hint {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--muted);
}
@media (max-width: 640px) {
  .detail-card {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>