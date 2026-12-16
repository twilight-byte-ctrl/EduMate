<template>
  <header class="page-header" :class="{ 'page-header--campus': campus }">
    <div class="page-header__main">
      <h1 class="page-header__title">
        <slot name="icon" />
        {{ title }}
        <slot name="tag" />
      </h1>
      <p v-if="subtitle" class="page-header__subtitle">{{ subtitle }}</p>
    </div>
    <div v-if="$slots.default" class="page-header__actions">
      <slot />
    </div>
  </header>
</template>

<script setup>
defineProps({
  campus: Boolean,
  title: { type: String, required: true },
  subtitle: { type: String, default: '' }
})
</script>

<style scoped>
.page-header__main {
  min-width: 0;
}
.page-header__title :deep(.el-icon) {
  color: var(--brand);
}
.page-header--campus {
  position: relative;
  isolation: isolate;
  overflow: hidden;
  margin-bottom: 16px;
  padding: 20px clamp(22px, 2.2vw, 36px);
  border-radius: var(--radius-lg);
  border: 1px solid #f1dec0;
  min-height: 138px;
  background: #fff0d0;
  justify-content: center;
  flex-direction: column;
  align-items: flex-start;
  gap: 13px;
}
.page-header--campus::after {
  content: '';
  position: absolute;
  z-index: -1;
  inset: 0 0 0 auto;
  height: 100%;
  max-width: 66%;
  aspect-ratio: 3 / 1;
  background: url('@/assets/library.webp') right center / auto 100% no-repeat;
  mask-image: linear-gradient(to right, transparent 14%, black 36%);
}
.page-header--campus .page-header__title {
  font-size: clamp(26px, 2.2vw, 34px);
  color: #432d1d;
}
.page-header--campus .page-header__subtitle {
  color: #674930;
  font-size: 15px;
}
.page-header--campus .page-header__actions { gap: 12px; }
.page-header--campus :deep(.el-button:not(.el-button--primary)) {
  background: #fffdf7;
  color: #733b16;
  border-color: #e8c9a4;
}
@media (min-width: 1101px) and (max-height: 800px) {
  .page-header--campus { padding-block: 14px; gap: 10px; }
  .page-header--campus::after { mask-image: linear-gradient(to right, transparent, black 28%); }
}
@media (max-width: 820px) {
  .page-header--campus::after { background-position: 75% center; opacity: .72; }
}
@media (max-width: 680px) {
  .page-header--campus { padding: 16px; gap: 10px; }
  .page-header--campus .page-header__title { font-size: 23px; }
  .page-header--campus .page-header__subtitle {
    font-size: 14px;
    max-width: 68%;
  }
  .page-header--campus::after {
    width: 52%;
    background-size: auto 100%;
    background-position: 70% bottom;
    mask-image: linear-gradient(to right, transparent 5%, black 78%);
  }
  .page-header--campus .page-header__actions { flex-wrap: wrap; gap: 6px; }
}
</style>