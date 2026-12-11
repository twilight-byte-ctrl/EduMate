<template>
  <header class="page-header">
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
</style>