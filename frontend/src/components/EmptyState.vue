<template>
  <div class="empty-state" :class="{ 'empty-state--compact': compact }">
    <div class="empty-state__icon" aria-hidden="true">{{ icon }}</div>
    <h3 class="empty-state__title">{{ title }}</h3>
    <p v-if="description" class="empty-state__desc">{{ description }}</p>
    <div v-if="$slots.default" class="empty-state__actions">
      <slot />
    </div>
  </div>
</template>

<script setup>
defineProps({
  title: { type: String, default: '暂无数据' },
  description: { type: String, default: '' },
  icon: { type: String, default: '🗂️' },
  compact: { type: Boolean, default: false }
})
</script>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 46px 20px;
  color: var(--muted);
}
.empty-state--compact {
  padding: 24px 12px;
}
.empty-state__icon {
  width: 58px;
  height: 58px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 26px;
  border-radius: 18px;
  background: linear-gradient(135deg, var(--brand-50), var(--brand-50));
  border: 1px solid var(--brand-200);
  margin-bottom: 12px;
}
.empty-state__title {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--ink-2);
}
.empty-state__desc {
  margin-top: 5px;
  font-size: 13px;
  color: var(--muted-2);
  max-width: 420px;
  line-height: 1.6;
}
.empty-state__actions {
  margin-top: 14px;
  display: flex;
  gap: 10px;
}
</style>