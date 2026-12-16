<template>
  <div class="stat-card" :class="`stat-card--${tone}`">
    <div class="stat-card__icon">
      <el-icon :size="20"><component :is="icon" /></el-icon>
    </div>
    <div class="stat-card__body">
      <div class="stat-card__label">
        {{ label }}
        <el-tooltip v-if="hint" :content="hint" placement="top">
          <el-icon class="stat-card__hint"><QuestionFilled /></el-icon>
        </el-tooltip>
      </div>
      <div class="stat-card__value">
        {{ displayValue }}<span v-if="suffix" class="stat-card__suffix">{{ suffix }}</span>
      </div>
      <div v-if="sub" class="stat-card__sub">{{ sub }}</div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  label: { type: String, required: true },
  value: { type: [String, Number], default: '—' },
  suffix: { type: String, default: '' },
  sub: { type: String, default: '' },
  hint: { type: String, default: '' },
  icon: { type: String, default: 'DataLine' },
  tone: { type: String, default: 'brand' }
})

const displayValue = computed(() => {
  if (typeof props.value === 'number') return props.value.toLocaleString('zh-CN')
  return props.value ?? '—'
})
</script>

<style scoped>
.stat-card {
  position: relative;
  padding: 16px 19px;
  background: var(--card);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-xs);
  min-width: 0;
  height: 100%;
  --tone: var(--brand);
  --tone-soft: var(--brand-soft);
}
.stat-card__icon {
  position: absolute;
  right: 16px;
  top: 16px;
  width: 42px;
  height: 42px;
  display: grid;
  place-items: center;
  border-radius: 14px;
  color: var(--tone);
  background: var(--tone-soft);
}
.stat-card__label {
  display: flex;
  align-items: center;
  gap: 4px;
  color: var(--ink-2);
  font-size: 15px;
  font-weight: 550;
}
.stat-card__hint {
  color: var(--muted-2);
  font-size: 14px;
  cursor: help;
}
.stat-card__value {
  margin: 4px 0 6px;
  font-size: clamp(26px, 2.05vw, 32px);
  line-height: 1.2;
  font-weight: 700;
  letter-spacing: -.4px;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
.stat-card__suffix {
  margin-left: 4px;
  font-size: 16px;
  font-weight: 500;
  color: var(--muted);
}
.stat-card__sub {
  font-size: 13px;
  color: var(--muted);
  line-height: 1.5;
  overflow-wrap: anywhere;
}
.stat-card--success { --tone: var(--success); --tone-soft: var(--success-soft); }
.stat-card--warning { --tone: var(--warning); --tone-soft: var(--warning-soft); }
.stat-card--danger { --tone: var(--danger); --tone-soft: var(--danger-soft); }
.stat-card--purple { --tone: var(--purple); --tone-soft: var(--purple-soft); }
.stat-card--info { --tone: var(--info); --tone-soft: var(--surface-2); }
@media (max-width: 1240px) {
  .stat-card { padding: 14px; }
  .stat-card__icon { width: 34px; height: 34px; right: 12px; top: 12px; border-radius: 10px; }
}
@media (max-width: 600px) {
  .stat-card { padding: 12px; }
  .stat-card__label { font-size: 14px; }
  .stat-card__value { font-size: 22px; }
  .stat-card__sub { font-size: 12px; }
  .stat-card__icon { display: none; }
}
</style>
