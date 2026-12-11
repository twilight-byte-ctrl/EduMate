# 在 VS Code 中本地运行（开发指南）

> 目标：在 Windows + VS Code 里既能一键调试后端，又能热更新前端；同时保留"单 jar 演示"的交付形态。
> 仓库已内置 `.vscode/`（extensions / settings / launch / tasks），按本文配置一次即可长期使用。

## 1. 环境准备

| 依赖 | 版本要求 | 本机现状 |
|---|---|---|
| JDK | 17 及以上 | `D:\jdk`（23.0.2） |
| Node.js | 18 及以上（建议 20/22） | `E:\Program Files\nodejs`（22.23.4） |
| Maven | 不必单独安装 | 仓库内置 `.tools/apache-maven-3.9.9`，本地仓库 `.tools/m2` |
| VS Code | 最新稳定版 | — |

> 如果 JDK 不在 `D:\jdk`，只需改 `.vscode/settings.json` 里的 `java.jdt.ls.java.home` 与 `java.configuration.runtimes` 两处路径。

## 2. 打开项目并安装扩展

1. VS Code → 文件 → 打开文件夹 → 选择 `E:\deepseekworkplace\软件开发实训\智学伴教育智能系统`（**仓库根目录**，不是 `backend`）。
2. 首次打开右下角会提示安装推荐扩展（来自 `.vscode/extensions.json`），点"安装"即可：
   - `vscjava.vscode-java-pack`（Java 语言支持、调试、Maven 集成）
   - `vmware.vscode-spring-boot` + `vscjava.vscode-spring-boot-dashboard`（Spring Boot 面板与配置提示）
   - `Vue.volar`（Vue 3 单文件组件）、`esbenp.prettier-vscode`
3. 等待状态栏出现 "Building workspace" 结束（首次会解析后端依赖，之后从 `.tools/m2` 读取，不再联网）。
4. 确认左侧"Java 项目"或"Maven"面板中出现 `edumate-server`。

## 3. 启动后端（两种方式，任选）

**方式 A：F5 调试（推荐，断点生效）**

左侧"运行和调试"面板 → 选择 **后端：启动 EduMate（8080）** → 按 F5。

- 工作目录 `cwd` 是仓库根，数据落到 `./data/edumate.mv.db`
- 首次启动自动建表 + 播种演示数据（约 1 秒）
- 另有两个配置：`18080 + 独立数据目录`（避免和 8080 演示库冲突）、`mysql profile`（连本机 MySQL）

**方式 B：Spring Boot Dashboard**

左侧 Spring Boot 图标 → 找到 `edumate-server` → 点"运行"（▶）。等价于 `mvn spring-boot:run`，适合只想跑起来、不改代码的场景。

**方式 C：终端直接跑 jar**

```powershell
java -jar backend\target\edumate-server.jar
```

## 4. 启动前端

```powershell
cd frontend
npm run dev
```

打开 <http://localhost:5173>。`frontend/vite.config.js` 已把 `/api` 代理到 `http://127.0.0.1:8080`，因此**后端必须先启动**。

调试前端：先在"运行和调试"里启动 **前端：调试 5173（需先 npm run dev）**，或在浏览器 F12 用 Vue Devtools。想一条命令同时起后端和浏览器调试，用复合配置 **全栈：后端 8080 + 前端调试**。

## 5. 常用任务（Ctrl+Shift+P → Tasks: Run Task）

| 任务 | 作用 |
|---|---|
| 后端：编译 | `mvn -DskipTests compile`，改完 Java 快速查编译错误 |
| 后端：单元测试 | 跑 12 项测试（`MasteryMathTest`、`MetaParseTest`、`AuthPermissionTest`） |
| 后端：打包 jar（含内嵌前端） | 产出 `backend/target/edumate-server.jar` |
| 前端：开发服务器（5173） | 等价 `npm run dev` |
| 前端：构建并同步到后端静态目录 | build 后把 `dist` 覆盖到 `backend/src/main/resources/static` |
| 测试：接口冒烟 | 对 8080 跑 35 项用例，需后端已启动 |
| 运行：直接启动 jar | 用打包产物启动 |

`Ctrl+Shift+B` 默认执行"后端：打包 jar"。

## 6. 改完前端后如何进 jar

```powershell
# 任务：前端：构建并同步到后端静态目录
# 然后停掉占用 jar 的 java 进程，执行 任务：后端：打包 jar
```

注意：打包前必须停掉正在运行的 jar，否则 Maven 报 `Unable to rename ... edumate-server.jar`。

## 7. 数据与环境变量

| 变量 | 默认 | 说明 |
|---|---|---|
| `APP_DATA_DIR` | `./data` | H2 数据目录；在 launch.json 中按配置覆盖 |
| `DEEPSEEK_API_KEY` | 空 | 留空时答疑/备课走本地检索降级，响应 `degraded=true` |
| `DEEPSEEK_BASE_URL` | `https://api.deepseek.com` | OpenAI 兼容服务地址 |
| `DEEPSEEK_MODEL` | `deepseek-chat` | 模型名 |
| `SERVER_PORT` | 8080 | 或启动参数 `--server.port=18080` |
| `APP_DEMO_SEED_ON_START` | true | 空库时是否播种演示数据 |
| `H2_CONSOLE` | false | 设为 true 后可访问 `/h2-console` |

**配置大模型（推荐用脚本，写用户级环境变量，F5 直接生效）**：

```powershell
.\scripts\set-llm-env.ps1 -ApiKey sk-xxxxxxxx      # 写入；-Show 查看，-Clear 清除
.\scripts\check-llm.ps1                            # 验证：打印 llm 段 + 真发一次 ping
```

注意：环境变量在进程启动时读取，设置后必须**重启后端**；若 VS Code 是在设置之前打开的，需要重启 VS Code 才能让 F5 子进程继承。

也可以只在 launch.json 里临时加变量（不要提交真实 Key）：

```json
"env": { "DEEPSEEK_API_KEY": "sk-xxxx", "APP_DATA_DIR": "${workspaceFolder}/data" }
```

或写到用户级环境变量后用 F5 启动（F5 默认继承当前系统环境）。

## 8. 常见问题

| 现象 | 原因与处理 |
|---|---|
| 启动报 `Port 8080 was already in use` | 换配置（18080）或结束占用进程：`Get-NetTCPConnection -LocalPort 8080 -State Listen` |
| 报 `The database is read only`，或登录总是提示“用户名或密码错误” | 上次强杀进程导致 H2 以只读方式打开（登录写 `last_login_at` 抛 500，被前端显示成密码错误）；运行 `scripts\reset-db.cmd` 备份并重建演示库后重启（约 1-2 秒重新播种），或改用 8081 MySQL |
| Java 项目一直 "Building workspace" 或不识别依赖 | 命令面板 → `Java: Clean Java Language Server Workspace`，确认 `java.configuration.maven.userSettings` 指向 `.tools/settings.xml` |
| 前端 401/404、请求打到 5173 自身 | 后端未启动或不在 8080；检查 Vite 代理与后端端口一致 |
| 中文乱码 | 已在 launch/tasks 设置 `-Dfile.encoding=UTF-8`；VS Code 文件编码保持 UTF-8，勿用 PowerShell `Set-Content` 写 Java 源码（会加 BOM） |
| `Cannot find module 'vite'` | `cd frontend && npm install`（任务：前端：安装依赖） |
| 运行 `.\scripts\xxx.ps1` 报「无法加载文件……因为在此系统上禁止运行脚本」 | Windows 默认执行策略为 Restricted。改用 `.cmd` 包装（内部带 `-ExecutionPolicy Bypass`）：`.\scripts\set-llm-env.cmd -ApiKey sk-xxx`、`.\scripts\check-llm.cmd`；或命令前加 `powershell -NoProfile -ExecutionPolicy Bypass -File`；或一次性放开：`Set-ExecutionPolicy -Scope CurrentUser RemoteSigned` |

## 9. 最短验证路径

1. 打开项目 → 等 Java 项目加载完成
2. F5 选"后端：启动 EduMate（8080）"，日志出现 `演示数据初始化完成`
3. 浏览器访问 <http://localhost:8080>，用 `admin/admin123` 登录
4. `frontend` 下 `npm run dev`，访问 <http://localhost:5173>，用 `CS2401-01/Student@123` 验证学生端
5. 跑"测试：接口冒烟"，确认 35/35 通过