# 智学伴 EduMate 接口契约（V1.0）

> 文档编号：EduMate-API-V1.0　基线日期：2026-12-10　维护：后端组
>
> 本文件是前后端并行开发的**唯一契约**。字段一旦冻结，变更须组内评审并在本文档修订记录中登记。

## 1. 通用约定

- 基础路径：`/api`（Spring Boot 单端口同时托管前端 dist，前端 axios baseURL 为 `/api`）
- 编码：UTF-8；请求与响应均为 `application/json`（文件上传为 `multipart/form-data`，CSV 导出为 `text/csv`）
- 鉴权：登录后携带 `Authorization: Bearer <token>`，除 `/auth/login`、`/health` 外均需鉴权
- 时间格式：`yyyy-MM-dd HH:mm:ss`（UTC+8）
- 统一响应包：

```json
{ "code": 0, "message": "ok", "data": {}, "errorCode": null }
```

> 约定：成功时 `code=0`、HTTP 200；失败时 `code` 与 HTTP 状态码一致（400/401/403/404/413/500），`errorCode` 为业务错误码（`E-XXX-NNN`，成功时为 `null`）；
> 前端按 `errorCode` 分支处理，按 `code` 做统一错误提示。

失败时 `code != 0`，HTTP 状态码同步（400/401/403/404/500），`data` 为 `null`：

```json
{ "code": 401, "message": "登录状态已失效，请重新登录", "data": null, "errorCode": "E-AUTH-401" }
```

- 分页响应的 `data`：

```json
{ "items": [], "page": 1, "size": 20, "total": 123 }
```

- 统一错误码段：`400xx` 参数/业务校验，`401xx` 鉴权，`403xx` 权限，`404xx` 资源不存在，`500xx` 服务端。
- 所有写操作记录审计日志（操作人、动作、对象、时间、IP）。

## 2. 认证与账号

| 方法 | 路径 | 说明 | 角色 |
|---|---|---|---|
| POST | `/auth/login` | 登录 | 公开 |
| GET | `/auth/me` | 当前用户信息 | 全部 |
| POST | `/auth/password` | 修改密码 | 全部 |

**POST /auth/login**

```json
{ "username": "2024001", "password": "Student@123", "role": "STUDENT" }
```

`role` 可省略（按账号类型判定）。响应：

```json
{
  "code": 0, "message": "ok",
  "data": {
    "token": "eyJhbGciOi...",
    "expiresIn": 43200,
    "user": {
      "userId": 12, "username": "2024001", "name": "王小明", "role": "STUDENT",
      "studentId": 12, "classId": 1, "className": "计科2401班", "avatarText": "王"
    }
  }
}
```

教师用户返回 `teacherId`、`classIds`；管理员返回 `adminId`。登录失败：`code=401`、`errorCode="E-AUTH-001"`，`message="用户名或密码错误"`；停用账号：`code=403`、`errorCode="E-AUTH-003"`，`message="账号已停用，请联系管理员"`。

**POST /auth/password**：`{ "oldPassword": "...", "newPassword": "..." }` → `data: true`

## 3. 元数据

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/meta/courses` | 课程列表（含班级数、知识点数） |
| GET | `/meta/knowledge-points?courseId=` | 知识点树（含 `prevIds`、`weight`） |
| GET | `/meta/classes` | 班级列表（按角色过滤） |
| GET | `/meta/enums` | 题型、错因标签、预警状态等枚举 |

`/meta/knowledge-points` 单项：

```json
{ "id": 3, "code": "DS-03", "name": "二叉树遍历", "parentId": 2, "prevIds": [1], "weight": 0.9, "level": 2, "exerciseCount": 4 }
```

## 4. 学生端

### 4.1 学习画像 `GET /profile/{studentId}`

```json
{
  "student": { "id": 12, "name": "王小明", "className": "计科2401班", "studentNo": "2024001" },
  "summary": {
    "avgMastery": 0.62, "evaluatedKp": 9, "totalKp": 12,
    "correctRate": 0.71, "totalAnswers": 48, "studyMinutes": 320, "studyDays": 7,
    "weakCount": 3, "rank": 12, "classSize": 50
  },
  "trend": [ { "date": "2026-12-04", "mastery": 0.51, "answers": 6 }, ... ],
  "groups": [
    {
      "kpId": 3, "code": "DS-03", "name": "二叉树遍历", "score": 0.42, "status": "WEAK",
      "attempts": 8, "correct": 3, "accuracy": 0.375, "lastAt": "2026-12-09 20:11:03",
      "errorTags": [ { "tag": "概念不清", "count": 3 }, { "tag": "审题错误", "count": 2 } ]
    }
  ],
  "errorTags": [ { "tag": "概念不清", "count": 6 } ]
}
```

`status`：`WEAK`（<0.4）/ `BASIC`（0.4–0.6）/ `PROFICIENT`（0.6–0.85）/ `MASTERED`（≥0.85）/ `UNASSESSED`（未作答，score 为 null，界面显示“未评估”）。

### 4.2 今日学习路径 `GET /path/today`

```json
{
  "generatedAt": "2026-12-10 08:00:00",
  "tasks": [
    {
      "index": 1, "kpId": 3, "kpName": "二叉树遍历", "score": 0.42,
      "reason": "薄弱知识点，且前驱“树与二叉树”已掌握",
      "exerciseCount": 5, "estimatedMinutes": 15,
      "status": "TODO", "skippedCount": 1, "degraded": false
    }
  ]
}
```

- 最多 3 条，按薄弱度倒序；前驱掌握度 < 0.6 的知识点不得作为任务（除非其前驱已在本路径中）。
- `status`：`TODO` / `DONE` / `SKIPPED`。跳过 3 次及以上 → `degraded=true`，`reason` 追加“已连续跳过 3 次，调整为复习模式”。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/path/tasks/{kpId}/skip` | 跳过任务 → `data: true` |
| GET | `/path/history?days=7` | 近 N 日路径完成情况 |

### 4.3 练习与作答

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/exercises?kpId=&difficulty=&count=&type=&onlyNew=` | 取题（`onlyNew=true` 排除已作答） |
| GET | `/exercises/{id}` | 题目详情（不含答案） |
| POST | `/answers` | 提交作答 |
| GET | `/answers/history?page=&size=` | 作答历史 |
| GET | `/mistakes?page=&size=&kpId=` | 错题本 |

**GET /exercises** → `data.items[]`：

```json
{
  "id": 101, "title": "单选题：中序遍历序列", "type": "SINGLE",
  "stem": "已知二叉树 ... 其中序遍历序列是？", "options": [ {"key":"A","text":"..."} ],
  "difficulty": 0.55, "kpId": 3, "kpName": "二叉树遍历", "answered": false
}
```

`type`：`SINGLE` / `MULTIPLE` / `JUDGE` / `FILL` / `SHORT`。

**POST /answers**

```json
{ "exerciseId": 101, "answer": "B", "durationSec": 42 }
```

响应：

```json
{
  "answerId": 9001, "correct": true, "correctAnswer": "B",
  "solution": "中序遍历的顺序为 左—根—右……",
  "mastery": { "kpId": 3, "before": 0.42, "after": 0.49, "delta": 0.07 },
  "errorTag": null,
  "recommendations": [ { "exerciseId": 104, "title": "…", "reason": "同一知识点、难度相近" } ]
}
```

- 校验：同学生+同题 5 分钟内重复提交 → `errorCode=E-ANS-002`（HTTP 400，重复提交被忽略）；时长 > 10800 秒按无效处理但仍记录，`correct` 照常判定并返回 `warning: "作答时长异常，已标记为无效样本"`。

### 4.4 智能答疑

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/qa/ask` | 非流式问答 |
| POST | `/qa/stream` | SSE 流式问答（`text/event-stream`） |
| GET | `/qa/history?page=&size=` | 我的问答 |
| POST | `/qa/{id}/feedback` | 有用/无用反馈 `{ "helpful": true }` |

请求：`{ "question": "为什么中序遍历要先进左子树？", "exerciseId": 101, "mode": "HINT" }`

`mode`：`HINT`（默认，先给思路）/ `FULL`（完整解答）。

非流式响应：

```json
{
  "id": 501, "mode": "HINT", "degraded": false, "model": "deepseek-chat",
  "answer": "**思路提示**：……", "citations": [ { "title": "数据结构 第6章 树与二叉树", "snippet": "……", "score": 0.82 } ],
  "recommended": [ { "exerciseId": 107, "title": "…", "reason": "同一知识点、难度相近" } ],
  "latencyMs": 1830
}
```

- `degraded=true` 表示模型服务不可用，返回本地知识库+模板兜底答案，前端需提示“当前为本地兜底讲解”。
- SSE 事件：`event: meta`（`{id,model,citations}`）→ 多个 `event: delta`（`{"text":"…"}`）→ `event: done`（`{latencyMs,recommended}`）；异常时 `event: error`。

### 4.5 推荐与报告

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/recommend/exercises?count=10` | 个性化推荐（ItemCF + 兜底） |
| GET | `/recommend/explain?exerciseId=` | 推荐理由明细 |
| GET | `/reports/weekly` | 学习周报（FR-S-05） |
| GET | `/notifications` | 学习提醒（FR-S-06） |
| POST | `/notifications/{id}/read` | 标记已读 |

`/recommend/exercises` → `data`：

```json
{ "strategy": "ITEM_CF", "coldStart": false, "items": [ { "exerciseId": 112, "title": "…", "kpName": "…", "difficulty": 0.5, "score": 0.8731, "reason": "与你做错的“二叉树遍历”题目相似度高" } ] }
```

`strategy`：`ITEM_CF` / `CONTENT_FALLBACK`（冷启动，含知识点 Jaccard + 难度匹配 + 同班热门）。

### 4.6 我的作业

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/student/assignments?status=&page=&size=` | 本人作业列表，`status` 可传 `PENDING/SUBMITTED/GRADED/OVERDUE` |
| GET | `/student/assignments/{id}` | 作业详情：题目 + 本人作答/得分/评语 |
| POST | `/student/assignments/{id}/submit` | 提交作业 `{ "answers": [ {"exerciseId": 86, "answer": "B"}, {"exerciseId": 87, "answer": "1,2"} ] }` |

`GET /student/assignments` → `data`：`{ items:[{id,title,exerciseCount,dueAt,status,rawStatus,score,comment,submittedAt,gradedAt}], total, page, size, summary:{pending,submitted,graded,overdue,total} }`；`status` 为前端展示态（`rawStatus=PENDING` 且已过截止时间时置 `OVERDUE`）。

`GET /student/assignments/{id}` → 追加 `data`：`{ exercises:[{id,type,title,stem,options,difficulty}], answers:[{exerciseId,answer,correct,kpId}] }`（不含参考答案）。

`POST /student/assignments/{id}/submit` → `data`：`{ assignmentId, total, answered, correct, score, status }`；客观题按答案判分，填空/解答题判 `correct` 并留待教师复核给分。错误：`E-ASG-002` 提交内容为空、`E-ASG-003` 已批改不可再交、`E-ASG-004` 无可用于判定的有效作答、`E-ASG-001/005` 作业不存在或不属于该生。

## 5. 教师端

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/teacher/classes` | 我的班级（含学生数、平均掌握度） |
| GET | `/teacher/dashboard?classId=` | 班级学情看板 |
| GET | `/teacher/dashboard/knowledge-points?classId=` | 知识点薄弱榜 |
| GET | `/teacher/dashboard/students?classId=&kpId=` | 学生掌握度下钻 |
| GET | `/teacher/students/{id}` | 学生详情（画像+近 10 次作答） |
| GET | `/teacher/warnings?classId=&status=` | 预警名单 |
| PATCH | `/teacher/warnings/{id}` | 处理预警 `{ "status": "CONTACTED", "note": "备注" }`（状态只有 `PENDING` 未联系 / `CONTACTED` 已联系 / `RESOLVED` 已解除） |
| POST | `/teacher/warnings/{id}/contact` | 给学生发学习提醒并标记已联系 `{ "message": "..." }`，返回 `{success,status,notified}`；学生端消息中心可收到 |
| POST | `/teacher/warnings/{id}/draft-message` | 大模型按预警原因起草提醒消息（无需入参），返回 `{message,degraded,model}`；`degraded=true` 表示模型不可用、已回退模板文案 |
| GET | `/teacher/warnings/export?classId=` | 导出 CSV |
| GET/PUT | `/teacher/warning-rules?classId=` | 查询/保存预警规则 |
| GET | `/teacher/students?classId=&keyword=&page=&size=` | 学生名册（与预警解耦），返回 `{items:[{studentId,studentNo,name,classId,className,avgMastery,answers,openWarnings,lastMessageAt}],total,page,size}` |
| POST | `/teacher/students/{id}/draft-message` | 按学生掌握度、近 7 天作答与薄弱知识点起草一对一消息，返回 `{message,degraded,model}` |
| POST | `/teacher/students/{id}/message` | 给任意学生发消息 `{ "message": "..." }`，写 `notification(type=MESSAGE)`，学生「消息中心」可见 |
| GET | `/teacher/qa-log?classId=&page=` | 答疑记录 |
| POST | `/teacher/prep/generate` | 生成题目（作业 AI 出题） |
| GET | `/teacher/prep/drafts` | 草稿箱 |
| GET | `/teacher/prep/drafts/{id}` | 草稿详情 |
| PUT | `/teacher/prep/drafts/{id}` | 编辑草稿 |
| POST | `/teacher/prep/drafts/{id}/publish` | 审核通过并发布为练习 |
| DELETE | `/teacher/prep/drafts/{id}` | 删除草稿 |
| GET | `/teacher/exercises?courseId=&kpId=&page=` | 题库管理列表 |
| POST/PUT/DELETE | `/teacher/exercises[/{id}]` | 题目增改删 |

**GET /teacher/dashboard** → `data`：

```json
{
  "classId": 1, "className": "计科2401班", "studentCount": 50, "evaluatedCount": 47, "unassessedCount": 3,
  "avgMastery": 0.61, "medianMastery": 0.63, "activeRate": 0.82, "weekAnswers": 412,
  "distribution": [ { "range": "0-0.2", "count": 2 }, { "range": "0.2-0.4", "count": 9 } ],
  "weakKps": [ { "kpId": 3, "name": "二叉树遍历", "mastery": 0.38, "weakRatio": 0.62, "unmastered": 31 } ],
  "trend": [ { "date": "2026-12-04", "avgMastery": 0.58, "answers": 88 } ],
  "dataSufficient": true
}
```

有效样本不足 20% 时 `dataSufficient=false`，前端显示“数据不足”。

**POST /teacher/prep/generate**（作业页「AI 出题」）

```json
{ "classId": 1, "kpId": 3,
  "typeCounts": { "SINGLE": 3, "MULTIPLE": 1, "JUDGE": 0, "FILL": 2 },
  "withOutline": false }
```

- `typeCounts`：**每种题型精确题数**（缺省即 0），总题数上限 12；服务端按题型各发一次模型请求**并行**执行，耗时约等于最慢的一次，而不是所有题目串行生成。
- 传 `typeCounts` 时无需 `count`/`types`；旧参数（`count` + `types` + `distribution` + `style`）仍兼容，按题型平均分配。
- `withOutline`：默认 `false`（只要题目，输出更短）；为 `true` 时额外并发生成教案大纲，失败自动退回本地模板。

响应 `data`：`{ "draftId": 7, "title": "二叉树遍历 · 智能备课（6 题）", "outline": ["…"], "exercises": [ {"type":"SINGLE","level":"BASIC","stem":"…","options":[{"key":"A","text":"…"}],"answer":"B","solution":"…","difficulty":0.32,"reviewed":false,"source":"LLM"} ], "plan": [ {"level":"BASIC","count":2,"generated":2} ], "requested": { "count": 6, "typeCounts": {"SINGLE":3,"MULTIPLE":1,"FILL":2}, "elapsedMs": 11074 }, "degraded": false, "discarded": 0 }`

**PUT /teacher/prep/drafts/{id}**：`{ "outline": [...], "exercises": [...] }`（人工编辑后保存）
**POST /teacher/prep/drafts/{id}/publish**：`{ "exerciseIds": ["tmp-1","tmp-3"], "createAssignment": true, "title": "排序专项（AI 发布）", "dueAt": "2026-12-20 23:59:59" }`

- `exerciseIds` 未选中即视为剔除；未审核题目不得发布 → `code=40030`（`E-PREP-002`）。
- `createAssignment=true` 时**发布即布置**：把选题落库为题库题目（`source=PREP`）并创建 `assignment`，响应 `data`：`{ draftId, publishedCount, exerciseIds, assignmentId }`，其中 `assignmentId` 为 `null` 表示只入库、未布置；`title` 缺省取草稿标题，`dueAt` 缺省为 7 天后。

## 6. 管理端

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/admin/overview` | 平台概览（用户/课程/数据量/模型状态） |
| GET/POST/PUT/DELETE | `/admin/courses[/{id}]` | 课程管理 |
| GET/POST/PUT/DELETE | `/admin/classes[/{id}]` | 班级管理（含教师绑定） |
| GET/POST/PUT | `/admin/users[/{id}]` | 账号管理（停用/重置密码/角色） |
| POST | `/admin/import/{type}` | 导入：`roster` / `answers` / `exercises` / `knowledge-points`，`multipart` 字段 `file` |
| GET | `/admin/import/tasks?page=` | 导入任务列表 |
| GET | `/admin/import/tasks/{id}/errors` | 失败明细 CSV |
| GET | `/admin/data-quality` | 数据质量报告（缺失/重复/异常/有效样本率） |
| POST | `/admin/etl/run` | 触发清洗与特征重算 → `{ taskId, status }` |
| GET | `/admin/export/{type}?classId=&from=&to=` | 导出 `answers` / `mastery` / `warnings` |
| GET | `/admin/audit-logs?page=&action=&userId=&from=&to=` | 审计日志 |
| GET/POST | `/admin/model-versions` | 模型版本列表 / 注册评测结果 |
| POST | `/admin/model-versions/{version}/activate` | 启用生产版本 |
| GET | `/admin/knowledge-base?courseId=` | 知识库切片列表 |
| POST | `/admin/knowledge-base` | 新增切片 `{ courseId, title, content }` |
| DELETE | `/admin/knowledge-base/{id}` | 删除切片 |
| POST | `/admin/demo/generate` | 生成/重置演示行为数据（幂等） |

**POST /admin/import/roster** 响应：

```json
{ "taskId": 18, "total": 50, "success": 47, "failed": 2, "skipped": 1,
  "errors": [ { "row": 12, "message": "学号已存在，已跳过" }, { "row": 31, "message": "班级不存在" } ] }
```

CSV 模板列：`学号,姓名,班级编号,手机号`（XLSX 同名列）。

**GET /admin/overview** → `data`：`{ users, students, teachers, courses, classes, exercises, answers, knowledgePoints, qaCount, activeModel, lastEtlAt, dataQualityScore }`

## 7. 非功能与安全约束

1. 所有列表接口默认分页，`size` 上限 200；导出接口受角色约束并留痕。
2. 学生仅可访问本人 `studentId` 的数据；教师仅可访问绑定班级；越权返回 `40302`。
3. 导出按角色脱敏：手机号中间四位掩码，教师导出不含身份证号。
4. 问答与生成内容标注“AI 生成”，无知识库召回时按模板拒答并转教师答疑。
5. 接口 P95：画像 1.5s、推荐 500ms、看板 3s、答疑首字节 2s（SSE）。


## 7.1 V1.1 增补端点（实现阶段新增，已联调）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/teacher/warnings/generate` | 手动触发预警扫描（body 可选 `{classId}`），返回 `{scanned, created, updated, resolved, skipped}` |
| POST | `/teacher/warnings/{id}/contact` | 发学习提醒并标记「已联系」，写 `notification(type=WARNING)` |
| GET | `/teacher/assignments` | 作业列表（分页），返回 `{id,classId,className,title,exerciseIds,dueAt,submittedCount,studentCount}` |
| POST | `/teacher/assignments` | 布置作业 `{classId,title,exerciseIds[],dueAt?}` → `{id}` |
| PUT | `/teacher/assignments/{id}/submissions/{studentId}/grade` | 批阅给分 `{score,comment}` → `{assignmentId,studentId,status,score,comment}`；`score` 0~100，`E-ASG-006` 学生无提交记录、`E-ASG-007` 分值越界 |
| GET | `/student/assignments` / `POST /student/assignments/{id}/submit` | 学生我的作业与提交（见 4.6） |
| GET | `/recommend/explain?exerciseId=` | 推荐解释（与 `/recommend/explain/{id}` 等价，便于前端 query 调用） |
| GET | `/reports/monthly` | 学生 30 天学习报告 |
| GET | `/reports/student/summary?range=week\|month` | 学生报告摘要（默认 week） |
| PUT | `/admin/classes/{id}` | 编辑班级 `{name,grade,teacherId,courseId}` |
| DELETE | `/admin/classes/{id}` | 删除班级；班级下仍有学生时返回 `E-ADM-002` |
| POST | `/admin/users` | 新建账号 `{username,name,role,password?,studentNo?,classId?,teacherNo?,title?,department?,phone?,email?}` |
| PUT | `/admin/users/{id}` | 编辑账号 / 重置密码（`{resetPassword:true}`） |
| PUT | `/admin/knowledge-base/{id}` | 编辑知识切片 `{title,content,tokens?,source?}` |
| GET | `/meta/knowledge-points?courseId=` | 知识点列表；`courseId` 可省略（省略返回全部 20 个，学生调用时附 `mastery/masteryLevel`） |
| GET | `/health` | 健康检查（公开）；`data.llm` 返回模型状态 `{enabled,configured,model,baseUrl,key}`（Key 打码） |
| GET | `/meta/llm-status` | 模型配置概览（同上 `llm` 结构） |
| GET | `/meta/llm-ping` | 模型连通性自测（教师/管理员）；真发一次对话，返回 `{ok,reply,latencyMs,error}` |

认证口径补充：`/api/meta/**` 为**可选认证**——不带 Token 也能读元数据，带 Token 时会解析当前用户以返回个性化字段（学生掌握度）；`/api/meta/llm-ping` 仍需教师或管理员身份，否则 `E-AUTH-403`。

错误码对照（实现口径）：`E-AUTH-401/403/001/002/003`、`E-PARAM-001/002`、`E-PROF-001`、`E-PATH-002`、`E-EXER-001`、`E-ANS-001/002`、`E-QA-001/002`、`E-REC-001`、`E-DASH-001/002`、`E-PREP-001/002/005`、`E-ETL-001/002/003`、`E-MOD-001/002`、`E-ADM-001/002/003`、`E-SYS-500`。

## 8. 修订记录

| 日期 | 版本 | 章节 | 说明 | 作者 |
|---|---|---|---|---|
| 2026-12-10 | V1.0 | 全部 | 接口契约首次冻结，前后端据此并行开发 | 李世康 |
| 2026-12-10 | V1.1 | 1、6、7 | 基础路径统一为 `/api`；响应体改为 `code`=HTTP 状态 + `errorCode` 业务码；增补教师/管理端 11 个联调端点 | 李世康 |
| 2026-12-11 | V1.2 | 7.1 | 新增模型配置自检端点（`/health` 加 `llm` 段、`/meta/llm-status`、`/meta/llm-ping`）；`/meta/knowledge-points` 的 `courseId` 改为可选；`/api/meta/**` 支持可选认证 | 李世康 |
| 2026-12-16 | V1.3 | 1、4.6、5、7.1 | 明确响应码口径（成功 `code=0`，失败 `code`=HTTP 状态）；新增学生「我的作业」三个端点与教师批阅给分端点；`prep/publish` 增加 `createAssignment/title/dueAt`（发布即布置） | 李世康 |
