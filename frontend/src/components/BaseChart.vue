<template>
  <div class="base-chart" :style="{ height: normalizedHeight }">
    <div ref="chartEl" class="base-chart__canvas"></div>
    <div v-if="!hasData" class="base-chart__empty">
      <div class="base-chart__empty-icon">📈</div>
      <p>{{ emptyText }}</p>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { echarts } from '@/utils/echarts'

const props = defineProps({
  option: { type: Object, default: () => ({}) },
  height: { type: [Number, String], default: 300 },
  emptyText: { type: String, default: '暂无数据' },
  empty: { type: Boolean, default: false }
})

const chartEl = ref(null)
let chart = null
let observer = null

const normalizedHeight = computed(() =>
  typeof props.height === 'number' ? `${props.height}px` : props.height
)

const hasData = computed(() => {
  if (props.empty) return false
  const series = props.option?.series
  if (!Array.isArray(series) || !series.length) return true
  return series.some((item) => {
    if (Array.isArray(item.data)) return item.data.length > 0
    return item.data !== undefined && item.data !== null
  })
})

function render() {
  if (!chartEl.value) return
  if (!chart) chart = echarts.init(chartEl.value)
  chart.setOption(props.option || {}, true)
}

function resize() {
  if (chart) chart.resize()
}

onMounted(async () => {
  await nextTick()
  render()
  observer = new ResizeObserver(() => resize())
  observer.observe(chartEl.value)
  window.addEventListener('resize', resize)
})

watch(
  () => props.option,
  async () => {
    await nextTick()
    render()
  },
  { deep: true }
)

watch(hasData, async (visible) => {
  if (!visible) return
  await nextTick()
  render()
  resize()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', resize)
  if (observer) observer.disconnect()
  observer = null
  if (chart) chart.dispose()
  chart = null
})
</script>

<style scoped>
.base-chart {
  position: relative;
  width: 100%;
}
.base-chart__canvas {
  width: 100%;
  height: 100%;
}
.base-chart__empty {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  color: var(--muted-2);
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.4), #fff);
  border-radius: 12px;
}
.base-chart__empty-icon {
  font-size: 28px;
  opacity: 0.75;
}
.base-chart__empty p {
  font-size: 13px;
}
</style>