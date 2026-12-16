<template>
  <div class="mastery" :class="`mastery--${size}`">
    <div class="mastery__track">
      <div
        class="mastery__fill"
        :style="{ width: `${width}%`, background: color }"
      ></div>
    </div>
    <span class="mastery__value" :style="{ color: score == null ? 'var(--muted-2)' : color }">
      {{ score == null ? '未评估' : `${Math.round(Number(score) * 100)}%` }}
    </span>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { masteryColor } from '@/utils/format'

const props = defineProps({
  score: { type: [Number, String], default: null },
  size: { type: String, default: 'md' }
})

const width = computed(() => {
  if (props.score === null || props.score === undefined) return 0
  return Math.min(100, Math.max(0, Number(props.score) * 100))
})
const color = computed(() => masteryColor(props.score))
</script>

<style scoped>
.mastery {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.mastery__track {
  flex: 1;
  min-width: 40px;
  height: 7px;
  border-radius: 999px;
  background: var(--line);
  overflow: hidden;
}
.mastery--sm .mastery__track {
  height: 5px;
}
.mastery__fill {
  height: 100%;
  border-radius: 999px;
  transition: width 0.5s ease;
}
.mastery__value {
  flex: none;
  font-size: 12.5px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  min-width: 38px;
  text-align: right;
}
.mastery--sm .mastery__value {
  font-size: 11.5px;
  min-width: 34px;
}
</style>