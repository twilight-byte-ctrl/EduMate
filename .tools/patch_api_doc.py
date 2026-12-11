# -*- coding: utf-8 -*-
import io, re, sys

path = "docs/API.md"
s = io.open(path, encoding="utf-8").read()

def rep(old, new):
    global s
    assert old in s, old[:60]
    s = s.replace(old, new, 1)

rep("- 基础路径：`/api/v1`", "- 基础路径：`/api`（Spring Boot 单端口同时托管前端 dist，前端 axios baseURL 为 `/api`）")

rep("""```json
{ "code": 0, "message": "ok", "data": {} }
```""", """```json
{ "code": 200, "message": "ok", "data": {}, "errorCode": null }
```

> 约定：`code` 与 HTTP 状态码一致（200/400/401/403/404/500），`errorCode` 为业务错误码（`E-XXX-NNN`，成功时为 `null`）；
> 前端按 `errorCode` 分支处理，按 `code` 做统一错误提示。""")

rep("""```json
{ "code": 40101, "message": "登录状态已失效，请重新登录", "data": null }
```""", """```json
{ "code": 401, "message": "登录状态已失效，请重新登录", "data": null, "errorCode": "E-AUTH-401" }
```""")

rep("""- 校验：同学生+同题 5 分钟内重复提交 → `code=40010`（重复提交被忽略）；""",
    """- 校验：同学生+同题 5 分钟内重复提交 → `errorCode=E-ANS-002`（HTTP 400，重复提交被忽略）；""")

extra = """
## 7.1 V1.1 增补端点（实现阶段新增，已联调）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/teacher/warnings/generate` | 手动触发预警扫描（body 可选 `{classId}`），返回 `{created, skipped}` |
| GET | `/teacher/assignments` | 作业列表（分页），返回 `{id,classId,className,title,exerciseIds,dueAt,submittedCount,studentCount}` |
| POST | `/teacher/assignments` | 布置作业 `{classId,title,exerciseIds[],dueAt?}` → `{id}` |
| GET | `/recommend/explain?exerciseId=` | 推荐解释（与 `/recommend/explain/{id}` 等价，便于前端 query 调用） |
| GET | `/reports/monthly` | 学生 30 天学习报告 |
| GET | `/reports/student/summary?range=week\\|month` | 学生报告摘要（默认 week） |
| PUT | `/admin/classes/{id}` | 编辑班级 `{name,grade,teacherId,courseId}` |
| DELETE | `/admin/classes/{id}` | 删除班级；班级下仍有学生时返回 `E-ADM-002` |
| POST | `/admin/users` | 新建账号 `{username,name,role,password?,studentNo?,classId?,teacherNo?,title?,department?,phone?,email?}` |
| PUT | `/admin/users/{id}` | 编辑账号 / 重置密码（`{resetPassword:true}`） |
| PUT | `/admin/knowledge-base/{id}` | 编辑知识切片 `{title,content,tokens?,source?}` |

错误码对照（实现口径）：`E-AUTH-401/403/001/002/003`、`E-PARAM-001/002`、`E-PROF-001`、`E-PATH-002`、`E-EXER-001`、`E-ANS-001/002`、`E-QA-001/002`、`E-REC-001`、`E-DASH-001/002`、`E-PREP-001/002/005`、`E-ETL-001/002/003`、`E-MOD-001/002`、`E-ADM-001/002/003`、`E-SYS-500`。

"""
rep("## 8. 修订记录", extra + "## 8. 修订记录")

rep("| 2026-12-10 | V1.0 | 全部 | 接口契约首次冻结，前后端据此并行开发 | 李世康 |",
    "| 2026-12-10 | V1.0 | 全部 | 接口契约首次冻结，前后端据此并行开发 | 李世康 |\n| 2026-12-10 | V1.1 | 1、6、7 | 基础路径统一为 `/api`；响应体改为 `code`=HTTP 状态 + `errorCode` 业务码；增补教师/管理端 11 个联调端点 | 李世康 |")

io.open(path, "w", encoding="utf-8", newline="\n").write(s)
print("ok", len(s))