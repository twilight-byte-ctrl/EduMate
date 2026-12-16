const ACTION_META = {
  LOGIN: { label: '登录', type: 'info' },
  LOGOUT: { label: '登出', type: 'info' },
  CREATE_USER: { label: '创建用户', type: 'success' },
  UPDATE_USER: { label: '更新用户', type: 'primary' },
  RESET_PASSWORD: { label: '重置密码', type: 'warning' },
  IMPORT: { label: '数据导入', type: 'primary' },
  EXPORT: { label: '数据导出', type: 'info' },
  ETL_RUN: { label: '运行 ETL', type: 'warning' },
  MODEL_ACTIVATE: { label: '切换模型', type: 'warning' },
  CREATE_COURSE: { label: '创建课程', type: 'success' },
  UPDATE_COURSE: { label: '更新课程', type: 'primary' },
  DELETE_COURSE: { label: '删除课程', type: 'danger' }
}

export function actionMeta(action) {
  return ACTION_META[action] || { label: action || '未知操作', type: 'info' }
}
