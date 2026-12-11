import { ref } from 'vue'
import { toList, toTotal } from '@/utils/format'

/**
 * 通用分页列表逻辑：加载、总数、页码、loading、关键词。
 * normalize 用于把后端字段适配成视图字段。
 */
export function usePagedList({
  request,
  normalize = (item) => item,
  pageSize = 10,
  immediate = false
}) {
  const rows = ref([])
  const total = ref(0)
  const page = ref(1)
  const loading = ref(false)
  const keyword = ref('')
  const size = pageSize

  async function load(overrides = {}) {
    if (overrides.page) page.value = overrides.page
    if (overrides.keyword !== undefined) keyword.value = overrides.keyword
    const params = { page: page.value, size, keyword: keyword.value || undefined }
    Object.assign(params, overrides)

    loading.value = true
    try {
      const data = await request(params)
      rows.value = toList(data).map(normalize)
      total.value = toTotal(data, rows.value.length)
    } catch {
      rows.value = []
      total.value = 0
    } finally {
      loading.value = false
    }
  }

  function reload() {
    return load()
  }

  if (immediate) load()

  return { rows, total, page, pageSize: size, loading, keyword, load, reload }
}