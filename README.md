# 智学伴 EduMate · 教育智能系统

面向高校课程班的教学智能系统：以学生日常作答数据为输入，输出学生画像与个性化学习路径、教师班级看板与预警干预、管理员数据治理与模型运营，形成"练—评—诊—荐—管"闭环。

课程：软件开发实训（综合实践）· 项目编号 EduMate-2026-001 · 版本 V1.0（2026-12-10）

## 快速开始

环境要求：**JDK 17+** 与 **Maven 3.6+**（仓库不含预构建 jar，也无 mvnw）；只用 H2 模式时无需 Node 与 MySQL。

```bash
# 1. 构建（首次会下载依赖，需联网；前端已构建好放在 src/main/resources/static，无需 npm）
cd backend
mvn -DskipTests package

# 2. 启动 H2 版：默认 8080，首次自动建表并播种演示数据（约 1 秒）
java -jar target/edumate-server.jar

# 3. 浏览器打开 http://localhost:8080
```

启动成功的标志：控制台横幅打印 `访问地址：http://localhost:8080`、`数据来源：H2 文件库`，以及 `演示数据初始化完成 ... answers=18000`；也可访问 `http://localhost:8080/api/health` 确认 `status UP, db READY`。

> 用 VS Code 打开的可以直接按 `F5`（配置见 `.vscode/launch.json`；Java 扩展会自动编译到 `target/classes`，改完代码重启即可，无需手动打包）。
> 只想快速自测接口：`node .tools/smoke.mjs http://localhost:8080`（35 项冒烟，需 Node 18+）。

| 角色 | 账号 | 密码 |
|---|---|---|
| 管理员 | `admin` | `admin123` |
| 教师 | `t_li` / `t_wang` / `t_zhang` | `Teacher@123` |
| 学生 | `CS2401-01` 等学号（每班 50 人） | `Student@123` |

> AI 答疑与备课默认走本地知识库降级模式；配置环境变量 `DEEPSEEK_API_KEY` 后自动调用大模型。
> 一键配置与验证：`.\scripts\set-llm-env.ps1 -ApiKey sk-xxxx` → 重启后端 → `.\scripts\check-llm.ps1`。
> 也支持任何 OpenAI 兼容服务（`-BaseUrl`/`-Model`），或配 `LLM_ENABLED=false` 强制降级；详见 [部署说明](docs/部署说明.md)。

## 运行模式：H2（默认）与 MySQL

同一份 jar 支持两种数据库，业务代码与接口完全一致，切换只改 profile。

| 模式 | 启动命令 | 数据位置 | 适用场景 |
|---|---|---|---|
| H2（默认） | `java -jar backend/target/edumate-server.jar`（仓库根目录执行） | `./data/edumate.mv.db` 单文件 | 便携演示、离线、零安装 |
| MySQL 8+ | `powershell -ExecutionPolicy Bypass -File scripts/start-mysql.ps1` | MySQL 的 `edumate` 库 | 正式运行、答辩演示"真实数据库" |

MySQL 模式说明：

- 启动前需保证 MySQL 服务已运行（Windows 上 `net start MySQL96`，需管理员权限）；
- 脚本会自动定位 `mysql.exe`、检测 `edumate` 库（不存在则导入 `sql/edumate_mysql.sql`，29 张表），并创建业务账号 `edumate/edumate`；
- **root 密码不入库**：脚本会提示输入（不回显），也可用环境变量 `MYSQL_ROOT_PASSWORD` 或 `-DbPassword` 提供；`-CheckOnly` 只检查环境不启动；
- MySQL 版默认监听 **8081**，可与 H2 版 8080 同时运行、数据互不影响；
- 手工切换时必须先导入建表脚本再带播种参数，否则是空库：`java -jar ... --spring.profiles.active=mysql --app.demo.seed-on-start=true`（`seed-on-start` 幂等，已有数据会跳过）。

两套库使用同一随机种子（`20260901`）播种，演示数据数值一致，可用于验证 SQL 在 H2 与 MySQL 上的可移植性。

> 安全提示：仓库内所有密码／密钥都是**本地演示默认值**（演示账号 `admin/admin123`、`edumate/edumate`，JWT 使用 `application.yml` 的 dev secret）。生产部署必须用环境变量覆盖 `JWT_SECRET`、`SPRING_DATASOURCE_PASSWORD`、`DEEPSEEK_API_KEY`，并修改演示账号密码。

## 功能一览

| 端 | 功能 |
|---|---|
| 学生端（9 页） | 学习工作台、个人画像、今日路径、练习与判分、错题本、**我的作业（提交/得分/评语）**、AI 答疑（SSE 流式）、周/月报告、消息中心 |
| 教师端（6 页） | 班级看板（掌握度分布/趋势/薄弱知识点）、预警名单与规则（三态：未联系/已联系/已解除）、作业管理（题库选题或 AI 出题 → 发布 → 批阅给分）、题库、学生沟通、班级对比 |
| 管理端（8 页） | 总览、用户管理、课程班级、数据导入（名单/成绩/题库）、数据质量与 ETL、模型版本与知识库、审计日志、报表导出 |

## 技术栈

- 后端：Spring Boot 3.4.5、Spring Security + JWT、JdbcTemplate（轻量 `Sql` 组件）、H2 / MySQL 8、Bean Validation
- 前端：Vue 3、Vite、Element Plus、ECharts、Pinia、Vue Router（hash）
- 算法：掌握度指数滑动平均、ItemCF 余弦相似度、加权推荐排序、前驱拓扑学习路径、规则预警、数据质量 ETL、RAG 答疑
- 工程：Maven、单 jar 内嵌前端、JUnit 5 + MockMvc、Node 冒烟脚本、定时任务

## 仓库结构

```
backend/    Java 源码、schema.sql、seed/content.json、单元与集成测试
frontend/   Vue 3 源码（dist 与 node_modules 为构建产物，不入库）
sql/        MySQL 8 建库建表脚本
docs/       API 契约、设计说明书、测试记录、部署说明、答辩 PPT、阶段文档
scripts/    一键脚本（重置数据库、启动 MySQL 版、配置/校验大模型）
.tools/     冒烟脚本 smoke.mjs、性能抽样 perf.mjs、文档生成脚本（Maven 发行版与离线仓库不入库）
```

## 文档

- [接口契约 V1.1](docs/API.md)
- [设计说明书](docs/设计说明书.docx)（Word 版；Markdown 源见 `docs/设计说明书.md`）
- [测试记录](docs/测试记录.docx)（Word 版）
- [部署说明](docs/部署说明.md)
- [VS Code 本地开发指南](<docs/本地开发（VS Code）.md>)（`.vscode` 已配好调试与任务）
- [项目关闭总结](docs/项目关闭总结.docx) 与个人总结（`docs/个人总结-*.docx`）
- [答辩演示文稿](docs/智学伴教育智能系统_答辩.pptx)（14 页）

## 质量数据

- 单元/集成测试 12 项全通过；接口冒烟 35 项全通过（`node .tools/smoke.mjs`）
- 演示库：300 学生、17998 条作答；核心接口中位数 2.8–28.3 ms
- 29 张表、17 项功能、26 个前端页面/布局组件
- 双数据库模式已验证：H2（8080，零安装演示）与 MySQL 9.6（8081）同一套代码与 SQL，指标逐项一致（见 `docs/测试记录.md` 4.1/4.2）
