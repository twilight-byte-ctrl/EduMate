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
export const CHART_COLORS = ['#e26925', '#268c72', '#d99420', '#8669ab', '#06aed4', '#da5045']

export const CHART_TEXT_STYLE = {
  fontFamily: "'Inter', 'PingFang SC', 'Microsoft YaHei', sans-serif",
  color: '#706357'
}

export const AXIS_STYLE = {
  axisLine: { lineStyle: { color: '#ece4d8' } },
  axisTick: { show: false },
  axisLabel: { color: '#706357', fontSize: 13 },
  splitLine: { lineStyle: { color: '#f3ede4', type: 'dashed' } }
}

export { echarts }