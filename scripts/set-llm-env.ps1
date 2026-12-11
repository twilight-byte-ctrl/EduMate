# 配置大模型（DeepSeek / 任意 OpenAI 兼容服务）的环境变量
# 用法：
#   .\scripts\set-llm-env.ps1 -ApiKey sk-xxxxxxxx                    # 写入“用户”级环境变量（永久，重开终端生效）
#   .\scripts\set-llm-env.ps1 -ApiKey sk-xxxx -BaseUrl https://api.moonshot.cn/v1 -Model moonshot-v1-8k
#   .\scripts\set-llm-env.ps1 -Scope Process -ApiKey sk-xxxx          # 只对当前终端生效
#   .\scripts\set-llm-env.ps1 -Show                                   # 查看当前配置（Key 打码）
#   .\scripts\set-llm-env.ps1 -Clear                                  # 清除
param(
    [string]$ApiKey = '',
    [string]$BaseUrl = 'https://api.deepseek.com',
    [string]$Model = 'deepseek-chat',
    [ValidateSet('User', 'Process')][string]$Scope = 'User',
    [switch]$Show,
    [switch]$Clear
)

$ErrorActionPreference = 'Stop'

function Get-Masked([string]$key) {
    if ([string]::IsNullOrWhiteSpace($key)) { return '(未设置)' }
    $k = $key.Trim()
    if ($k.Length -le 8) { return '****' }
    return $k.Substring(0, 3) + '****' + $k.Substring($k.Length - 4)
}

function Show-Config {
    $scope = if ($Script:Scope -eq 'Process') { 'Process' } else { 'User' }
    $key = [Environment]::GetEnvironmentVariable('DEEPSEEK_API_KEY', $scope)
    $base = [Environment]::GetEnvironmentVariable('DEEPSEEK_BASE_URL', $scope)
    $model = [Environment]::GetEnvironmentVariable('DEEPSEEK_MODEL', $scope)
    $enabled = [Environment]::GetEnvironmentVariable('LLM_ENABLED', $scope)
    Write-Host "作用域      : $scope"
    Write-Host "LLM_ENABLED : $(if ($enabled) { $enabled } else { '(默认 true)' })"
    Write-Host "DEEPSEEK_API_KEY  : $(Get-Masked $key)"
    Write-Host "DEEPSEEK_BASE_URL : $(if ($base) { $base } else { '(默认 https://api.deepseek.com)' })"
    Write-Host "DEEPSEEK_MODEL    : $(if ($model) { $model } else { '(默认 deepseek-chat)' })"
}

if ($Show -or (-not $ApiKey -and -not $Clear)) {
    Show-Config
    if (-not $Show) {
        Write-Host ''
        Write-Host '提示：带 -ApiKey 参数即可写入配置，例如：'
        Write-Host '  .\scripts\set-llm-env.ps1 -ApiKey sk-xxxxxxxx'
    }
    return
}

if ($Clear) {
    foreach ($name in 'DEEPSEEK_API_KEY', 'DEEPSEEK_BASE_URL', 'DEEPSEEK_MODEL', 'LLM_ENABLED') {
        [Environment]::SetEnvironmentVariable($name, $null, $Scope)
    }
    Write-Host "已清除 $Scope 级的大模型环境变量。"
    Show-Config
    return
}

[Environment]::SetEnvironmentVariable('DEEPSEEK_API_KEY', $ApiKey.Trim(), $Scope)
[Environment]::SetEnvironmentVariable('DEEPSEEK_BASE_URL', $BaseUrl.Trim(), $Scope)
[Environment]::SetEnvironmentVariable('DEEPSEEK_MODEL', $Model.Trim(), $Scope)
[Environment]::SetEnvironmentVariable('LLM_ENABLED', 'true', $Scope)

Write-Host "已写入 $Scope 级环境变量："
Show-Config
Write-Host ''
Write-Host '下一步：'
Write-Host '  1) 若后端正在运行，先 Stop（Shift+F5）再 F5 重启，让它读到新的环境变量；'
Write-Host '  2) 若 VS Code 是在设置前打开的，请重启 VS Code（否则子进程继承不到新变量）；'
Write-Host '  3) 验证：.\scripts\check-llm.cmd（系统允许执行 ps1 时也可用 .\scripts\check-llm.ps1）'