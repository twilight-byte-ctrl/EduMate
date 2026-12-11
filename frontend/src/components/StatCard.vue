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
  display: flex;
  align-items: flex-start;
  gap: 14px;
  padding: 18px 20px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-xs);
  overflow: hidden;
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}
.stat-card::after {
  content: '';
  position: absolute;
  top: -40px;
  right: -30px;
  width: 110px;
  height: 110px;
  border-radius: 50%;
  background: var(--tone-soft);
  opacity: 0.65;
}
.stat-card:hover {
  transform: translateY(-2px);
  box-shadow: var(--shadow-sm);
}
.stat-card__icon {
  flex: none;
  width: 42px;
  height: 42px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 12px;
  color: var(--tone);
  background: var(--tone-soft);
  position: relative;
  z-index: 1;
}
.stat-card__body {
  min-width: 0;
  position: relative;
  z-index: 1;
}
.stat-card__label {
  display: flex;
  align-items: center;
  gap: 4px;
  color: var(--muted);
  font-size: 12.5px;
  line-height: 1.4;
}
.stat-card__hint {
  color: var(--muted-2);
  font-size: 13px;
  cursor: help;
}
.stat-card__value {
  margin-top: 4px;
  font-size: 26px;
  line-height: 1.2;
  font-weight: 700;
  letter-spacing: -0.4px;
  color: var(--ink);
  font-variant-numeric: tabular-nums;
}
.stat-card__suffix {
  margin-left: 3px;
  font-size: 13px;
  font-weight: 500;
  color: var(--muted-2);
}
.stat-card__sub {
  margin-top: 3px;
  font-size: 12px;
  color: var(--muted-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.stat-card--brand {
  --tone: #2f6feb;
  --tone-soft: #eaf1ff;
}
.stat-card--success {
  --tone: #12b76a;
  --tone-soft: #e8f8f0;
}
.stat-card--warning {
  --tone: #f79009;
  --tone-soft: #fff4e5;
}
.stat-card--danger {
  --tone: #f04438;
  --tone-soft: #feeceb;
}
.stat-card--purple {
  --tone: #7a5af8;
  --tone-soft: #f1edff;
}
.stat-card--info {
  --tone: #667085;
  --tone-soft: #f2f4f8;
}
@media (max-width: 768px) {
  .stat-card {
    padding: 16px;
  }
  .stat-card__value {
    font-size: 23px;
  }
}
</style>