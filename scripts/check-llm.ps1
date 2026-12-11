# 验证大模型配置是否生效：读 /api/health 的 llm 段，并调用 /api/meta/llm-ping 真发一次请求
# 用法：
#   .\scripts\check-llm.ps1                          # 默认检查 http://127.0.0.1:8080，admin/admin123
#   .\scripts\check-llm.ps1 -BaseUrl http://127.0.0.1:8081
#   .\scripts\check-llm.ps1 -Username t_li -Password Teacher@123
param(
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [string]$Username = 'admin',
    [string]$Password = 'admin123'
)

$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')

function Test-Health([string]$addr) {
    try { return Invoke-RestMethod "$addr/api/health" -TimeoutSec 5 } catch { return $null }
}

Write-Host "== 健康检查 $BaseUrl/api/health =="
$health = Test-Health $BaseUrl
if (-not $health) {
    # 默认端口没起，自动探测常用端口，避免“后端其实在 8081”这种误判
    foreach ($port in 8080, 8081, 18080, 18082) {
        $candidate = "http://127.0.0.1:$port"
        if ($candidate -eq $BaseUrl) { continue }
        $probe = Test-Health $candidate
        if ($probe) {
            Write-Host "  $BaseUrl 无响应，自动改用 $candidate" -ForegroundColor Yellow
            $BaseUrl = $candidate
            $health = $probe
            break
        }
    }
}
if (-not $health) {
    Write-Host "后端未启动或无法访问（已尝试 8080 / 8081 / 18080 / 18082）。" -ForegroundColor Red
    Write-Host '请先在 VS Code 里 F5 启动后端，或用参数指定端口：.\scripts\check-llm.cmd -BaseUrl http://127.0.0.1:8081'
    exit 1
}
$llm = $health.data.llm
Write-Host ("服务 {0} / 数据库 {1}" -f $health.data.status, $health.data.db)
Write-Host ("模型开关 enabled={0}  已配置 configured={1}  model={2}" -f $llm.enabled, $llm.configured, $llm.model)
Write-Host ("接口地址 baseUrl={0}  Key={1}" -f $llm.baseUrl, $(if ($llm.key) { $llm.key } else { '(未设置)' }))

if (-not $llm.configured) {
    Write-Host ''
    Write-Host '未检测到 API Key，问答/备课会走本地降级回答。' -ForegroundColor Yellow
    Write-Host '请先执行：.\scripts\set-llm-env.ps1 -ApiKey sk-xxxxxxxx 然后重启后端。'
    exit 2
}

Write-Host ''
Write-Host "== 连通性自测 $BaseUrl/api/meta/llm-ping =="
$body = @{ username = $Username; password = $Password } | ConvertTo-Json
$login = Invoke-RestMethod "$BaseUrl/api/auth/login" -Method Post -ContentType 'application/json; charset=utf-8' -Body $body
$headers = @{ Authorization = "Bearer $($login.data.token)" }
$ping = Invoke-RestMethod "$BaseUrl/api/meta/llm-ping" -Headers $headers -TimeoutSec 60

if ($ping.data.ok) {
    Write-Host ("调用成功：耗时 {0} ms，回复「{1}」" -f $ping.data.latencyMs, $ping.data.reply) -ForegroundColor Green
} else {
    Write-Host ("调用失败：{0}" -f $ping.data.error) -ForegroundColor Red
    Write-Host '常见原因：Key 错误/过期（401）、余额不足（402）、模型名不存在（404）、服务地址填错。'
    exit 3
}