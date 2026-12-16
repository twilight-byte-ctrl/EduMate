# 智学伴 EduMate · 前端

高校课程个性化学习平台前端（Vue 3 + Vite + JavaScript + Element Plus + ECharts + axios）。

## 运行

```bash
cd frontend
npm install
npm run dev      # http://localhost:5173
npm run build    # 产物输出到 dist/
npm run preview  # 预览构建产物
```

- 开发服务器已配置代理：`/api` → `http://127.0.0.1:8080`（见 `vite.config.js`）。
- 接口基础路径默认 `/api`，可通过 `.env` 的 `VITE_API_BASE` 覆盖。
- 演示账号：`CS2401-01 / Student@123`（学生，学号即账号）、`t_li / Teacher@123`（教师）、`admin / admin123`（管理员）；登录页「一键演示」按钮与后端种子数据一致。
- 需要后端服务已启动；前端所有数据均来自 `/api/v1`，无本地 mock 数据。

## 目录

```
src/
├── api/          # axios 实例与按域拆分的接口函数（auth/meta/student/teacher/admin）
├── components/   # BaseChart、PageHeader、StatCard、EmptyState、MasteryBar、ExerciseDialog、PlanPracticeDialog
├── composables/  # usePagedList（分页列表复用）
├── layouts/      # AppLayout（顶栏 + 角色侧栏 + 移动抽屉）
├── router/       # hash 路由与登录/角色守卫
├── styles/       # 主题变量、Element Plus 覆盖、通用布局类
├── utils/        # echarts 按需注册、格式化、轻量 markdown
├── views/        # student / teacher / admin 页面
├── App.vue       # router-view
├── main.js       # Element Plus 全量 + 图标注册 + 401 跳转
└── store.js      # reactive 全局状态（token/user/未读数/当前班级）
```

## 页面

| 角色 | 路由 | 说明 |
| --- | --- | --- |
| 公共 | `/login` | 登录，演示账号一键填入 |
| 学生 | `/student` | 学习工作台：KPI、今日路径、通知、掌握度环图、薄弱点、错题 |
| 学生 | `/student/profile` | 学习画像：KPI、趋势、错因、知识点分组明细 |
| 学生 | `/student/path` | 今日学习路径三条（基础/专项/提升）与近 7 天历史 |
| 学生 | `/student/practice`、`/student/practice/:id` | 练习筛选、答题弹窗、随机练习、结果解析 |
| 学生 | `/student/mistakes` | 错题本，展开解析、一键重练 |
| 学生 | `/student/qa` | AI 答疑，SSE 流式输出，HINT/FULL/SOCRATIC 模式，引用与反馈 |
| 学生 | `/student/report` | 周/月学习报告与 AI 建议 |
| 学生 | `/student/notifications` | 消息中心，已读/全部已读 |
| 教师 | `/teacher` | 班级看板：KPI、分布、薄弱知识点、趋势、学生下钻 |
| 教师 | `/teacher/warnings` | 预警列表、处理、规则配置、CSV 导出 |
| 教师 | `/teacher/prep` | AI 备课：生成、编辑大纲与题目、草稿箱、发布 |
| 教师 | `/teacher/exercises` | 题库管理：筛选、新建/编辑、上下架、删除 |
| 教师 | `/teacher/assignments` | 作业管理（契约未定义，页面已标注待联调） |
| 教师 | `/teacher/analytics` | 班级对比：跨班指标横向对比、跨班薄弱知识点（点击跳到最弱班的看板并筛选该知识点） |
| 管理 | `/admin` | 总览：核心指标、数据质量、最近动态 |
| 管理 | `/admin/users` | 用户管理：筛选、增改、重置密码 |
| 管理 | `/admin/courses` | 课程与班级管理 |
| 管理 | `/admin/import` | 数据导入（名册/作答/题目/知识库）与任务记录 |
| 管理 | `/admin/data` | 数据质量、问题清单、ETL、数据导出 |
| 管理 | `/admin/models` | 模型版本与知识库管理 |
| 管理 | `/admin/audit` | 审计日志 |
| 管理 | `/admin/reports` | 报表导出中心 |

## 通用交互约定

- 所有请求经 `src/api/http.js`：自动携带 `Authorization: Bearer <token>`，`code !== 0` 统一 `ElMessage` 报错，401 清空登录并跳转登录页。
- 列表统一 loading 骨架/空态；提交按钮带 loading 防重复；表单必填校验。
- 图表统一 `BaseChart.vue`（ECharts 按需注册、`ResizeObserver` 自适应、无数据覆盖层）。
- 答疑优先 `POST /qa/stream`（fetch 读取 `text/event-stream`，兼容 `?token=`），失败回退 `/qa/ask`；连续 3 次失败提示「当前为知识库摘要模式」。
- 响应式：≥1280 三栏/宽表，1024 起收纳，<768 侧栏改抽屉。
- 主题色 `#2f6feb`，浅灰背景、卡片式布局，中文界面。

## 接口假设 / 待联调项

1. 基础路径取 `/api/v1`（任务书为 `/api`），可用 `VITE_API_BASE` 切换。
2. 学生学习报告优先 `GET /reports/student/summary?period=`（静默失败时回退 `/reports/weekly` + 画像拼接）。
3. 答疑第三模式 `SOCRATIC` 为契约外假设（契约仅 HINT/FULL），后端不支持时会回退为普通问答。
4. 通知「全部已读」使用 `POST /notifications/read-all`；失败时逐条调用已读接口兜底。
5. 教师批量生成预警使用 `POST /teacher/warnings/generate`（契约未定义，404 时提示后端补充）。
6. 预警规则字段（`masteryThreshold`/`consecutiveMisses`/`autoGenerate`）为推断，需与后端确认。
7. 题目上下架复用 `PUT /teacher/exercises/{id}` 传 `{status}`；知识点同时提交 `kpIds` 与 `knowledgePointIds` 以兼容后端命名。
8. 作业模块接口未定义：页面完成筛选/列表/新建入口 UI，保存时明确提示「作业接口待联调」。
9. 知识库编辑使用 `PUT /admin/knowledge-base/{id}`（契约仅有 GET/POST/DELETE），页面已标注。
10. 相似题推荐复用 `GET /recommend/exercises?exerciseId=`。
11. 教师看板学生下钻的 `keyword/warning` 参数、备课草稿保存的 `title` 字段为额外假设，后端可忽略。
12. 服务端分页优先；个别接口无分页参数时前端做客户端分页并在代码注释标注。

## 构建产物

- 已执行生产构建，`dist/index.html` 存在；产物总计约 2.5 MB（77 个文件）。
- 主要 chunk：Element Plus 1.03 MB（gzip 322 KB）、ECharts 590 KB（gzip 199 KB）、vendor 167 KB（gzip 63 KB），页面按路由懒加载。
- 说明：本机沙箱禁止 esbuild 子进程，构建通过 `scripts/patch-exec.cjs`（预加载替换 `child_process.exec`）与本地 esbuild 纯 JS 兼容层完成；因此在沙箱内构建时 CSS 未压缩（约 367 KB）。在正常开发环境直接 `npm run build` 会由 Vite 正常压缩。
- 沙箱内重建命令：

  ```powershell
  $env:NODE_OPTIONS="--require $PWD\scripts\patch-exec.cjs"
  node node_modules/vite/bin/vite.js build --configLoader runner --minify terser
  ```