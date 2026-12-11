import * as echarts from 'echarts/core'
import { BarChart, LineChart, PieChart, RadarChart, GaugeChart, ScatterChart } from 'echarts/charts'
import {
  GridComponent,
  TooltipComponent,
  LegendComponent,
  TitleComponent,
  MarkLineComponent,
  DataZoomComponent,
  GraphicComponent
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([
  BarChart,
  LineChart,
  PieChart,
  RadarChart,
  GaugeChart,
  ScatterChart,
  GridComponent,
  TooltipComponent,
  LegendComponent,
  TitleComponent,
  MarkLineComponent,
  DataZoomComponent,
  GraphicComponent,
  CanvasRenderer
])

/** 图表统一字体与配色，供各页面复用 */
export const CHART_COLORS = ['#2f6feb', '#12b76a', '#f79009', '#7a5af8', '#06aed4', '#f04438']

export const CHART_TEXT_STYLE = {
  fontFamily: "'Inter', 'PingFang SC', 'Microsoft YaHei', sans-serif",
  color: '#667085'
}

export const AXIS_STYLE = {
  axisLine: { lineStyle: { color: '#e7ecf5' } },
  axisTick: { show: false },
  axisLabel: { color: '#98a2b3', fontSize: 11 },
  splitLine: { lineStyle: { color: '#f0f3f9', type: 'dashed' } }
}

export { echarts }