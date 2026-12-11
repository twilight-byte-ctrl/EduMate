<#
.SYNOPSIS
    备份并重置 H2 演示数据库，下次启动后端时自动按固定种子重新播种。

.DESCRIPTION
    用于数据库文件被标记为只读（异常退出后 H2 报
    "The database is read only"）、或希望回到干净演示数据的场景。
    脚本会先把现有库移到 .run\db-backup-<时间戳>\，再删除库文件；
    种子固定（20260901），重建后的数据与交付演示一致（300 学生 / 17997 条作答）。

.PARAMETER DataDir
    数据目录，默认仓库根目录下的 data（与 VS Code 启动配置 APP_DATA_DIR 一致）。

.PARAMETER NoBackup
    不备份，直接删除库文件。

.EXAMPLE
    pwsh scripts\reset-db.ps1
#>
[CmdletBinding()]
param(
    [string]$DataDir = '',
    [switch]$NoBackup
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($DataDir)) { $DataDir = Join-Path $root 'data' }
$DataDir = [System.IO.Path]::GetFullPath($DataDir)

Write-Host "数据目录：$DataDir"

if (Test-Path (Join-Path $DataDir 'edumate.mv.db')) {
    $running = $false
    try {
        $null = Invoke-RestMethod 'http://127.0.0.1:8080/api/health' -TimeoutSec 2
        $running = $true
    } catch { }
    if (-not $running) {
        try {
            $null = Invoke-RestMethod 'http://127.0.0.1:8081/api/health' -TimeoutSec 2
            $running = $true
        } catch { }
    }
    if ($running) {
        throw '检测到后端仍在运行，请先停止（VS Code 里按 Shift+F5）再执行本脚本。'
    }
}

$files = @(Get-ChildItem -Path $DataDir -Filter 'edumate.*.db' -File -ErrorAction SilentlyContinue)
if ($files.Count -eq 0) {
    Write-Host '未发现数据库文件，直接启动后端即可自动播种。' -ForegroundColor Green
    return
}

if (-not $NoBackup) {
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    $backupDir = Join-Path (Join-Path $root '.run') "db-backup-$stamp"
    New-Item -ItemType Directory -Force -Path $backupDir | Out-Null
    foreach ($f in $files) {
        Move-Item $f.FullName (Join-Path $backupDir $f.Name) -Force
        Write-Host "已备份：$(Join-Path $backupDir $f.Name)"
    }
} else {
    foreach ($f in $files) { Remove-Item $f.FullName -Force }
    Write-Host '已删除数据库文件（未备份）。'
}

Write-Host ''
Write-Host '完成。下一步：在 VS Code 里 F5 启动「后端：启动 EduMate（8080）」，' -ForegroundColor Green
Write-Host '日志出现「演示数据初始化完成」后即可用演示账号登录（约 1-2 秒播种）。' -ForegroundColor Green
