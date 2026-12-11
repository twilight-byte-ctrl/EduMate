<#
.SYNOPSIS
    以 MySQL 模式启动 EduMate（正式运行 / 答辩演示"真实数据库"），默认监听 8081，避免与 H2 版 8080 冲突。

.DESCRIPTION
    1）自动定位 mysql.exe（PATH → 注册表 → 常见安装路径），也可用 -MysqlExe 指定；
    2）提示输入 root 密码并验证连接（密码不写入仓库、不回显、不出现在命令行）；
    3）检查 edumate 库是否存在，不存在则导入 sql/edumate_mysql.sql（27 张表）；
    4）确保业务账号 edumate/edumate 存在并授权；
    5）以 mysql profile 启动 backend/target/edumate-server.jar，并带 --app.demo.seed-on-start=true。

.NOTES
    root 密码来源优先级：-DbPassword 参数 → 环境变量 MYSQL_ROOT_PASSWORD → 交互输入。
    业务账号密码仅供本地演示，生产环境请用 -AppPassword 或环境变量覆盖。
    加 -CheckOnly 只做环境检查（连接 / 建库 / 授权），不启动后端。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\start-mysql.ps1

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\start-mysql.ps1 -CheckOnly
#>
param(
    [int]$Port = 8081,
    [string]$DbHost = '127.0.0.1',
    [int]$DbPort = 3306,
    [string]$DbUser = 'root',
    [string]$DbPassword = $env:MYSQL_ROOT_PASSWORD,
    [string]$AppUser = 'edumate',
    [string]$AppPassword = 'edumate',
    [string]$MysqlExe = '',
    [switch]$CheckOnly
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $root 'backend\target\edumate-server.jar'
$schema = Join-Path $root 'sql\edumate_mysql.sql'

function Write-Step($text) { Write-Host "==> $text" -ForegroundColor Cyan }

function Find-MysqlExe {
    if ($MysqlExe) {
        if (Test-Path $MysqlExe) { return $MysqlExe }
        throw "指定的 mysql.exe 不存在：$MysqlExe"
    }
    $cmd = Get-Command mysql.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }

    $candidates = @()
    foreach ($key in @('HKLM:\SOFTWARE\MySQL AB', 'HKLM:\SOFTWARE\WOW6432Node\MySQL AB')) {
        if (Test-Path $key) {
            foreach ($sub in Get-ChildItem $key -ErrorAction SilentlyContinue) {
                $loc = (Get-ItemProperty $sub.PSPath -ErrorAction SilentlyContinue).Location
                if ($loc) { $candidates += (Join-Path $loc 'bin\mysql.exe') }
            }
        }
    }
    foreach ($pattern in @(
            'C:\Program Files\MySQL\*\bin\mysql.exe',
            'C:\Program Files (x86)\MySQL\*\bin\mysql.exe',
            'C:\Program Files\MariaDB*\bin\mysql.exe',
            'D:\Program Files\MySQL\*\bin\mysql.exe')) {
        $candidates += (Get-ChildItem $pattern -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName })
    }
    foreach ($c in $candidates) { if ($c -and (Test-Path $c)) { return $c } }
    throw "未找到 mysql.exe。请安装 MySQL 客户端，或用 -MysqlExe 指定完整路径（例如 -MysqlExe 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'）。"
}

# 调用 mysql 客户端：输出与错误都写临时文件，避免 PowerShell 把原生命令的 stderr 当作终止错误
function Invoke-MysqlCli {
    param([string[]]$CliArgs, [string]$InputFile = '')

    $outFile = [IO.Path]::GetTempFileName()
    $errFile = [IO.Path]::GetTempFileName()
    $prev = $env:MYSQL_PWD
    $env:MYSQL_PWD = $DbPassword
    $savedEap = $ErrorActionPreference
    # 交给 cmd 做 I/O 重定向：PowerShell 5.1 会把原生命令的 stderr 变成错误记录，
    # 即使 2> 到文件也会冒到控制台甚至中断脚本；cmd 的字节级重定向没有这个问题。
    $ErrorActionPreference = 'Continue'
    try {
        $quoted = ($CliArgs | ForEach-Object { '"' + $_ + '"' }) -join ' '
        $redirectIn = if ($InputFile) { ' < "' + $InputFile + '"' } else { '' }
        $line = '"' + $mysql + '" ' + $quoted + $redirectIn + ' > "' + $outFile + '" 2> "' + $errFile + '"'
        $null = cmd /c $line
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $savedEap
        if ($null -eq $prev) { Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue } else { $env:MYSQL_PWD = $prev }
    }

    $result = [pscustomobject]@{
        Output   = [string](Get-Content $outFile -Raw -ErrorAction SilentlyContinue)
        Error    = [string](Get-Content $errFile -Raw -ErrorAction SilentlyContinue)
        ExitCode = $code
    }
    Remove-Item $outFile, $errFile -ErrorAction SilentlyContinue
    return $result
}

if (-not (Test-Path $jar)) {
    throw "未找到 $jar，请先执行：mvn -f backend/pom.xml -DskipTests package"
}
if (-not (Test-Path $schema)) {
    throw "未找到建表脚本 $schema"
}

$mysql = Find-MysqlExe
Write-Step "mysql 客户端：$mysql"

if (-not $PSBoundParameters.ContainsKey('DbPassword') -and -not $DbPassword) {
    Write-Host "请输入 MySQL root 密码（$DbUser@$DbHost，输入不回显；若 root 无密码直接回车）：" -ForegroundColor Yellow
    $secure = Read-Host -AsSecureString
    $DbPassword = [System.Management.Automation.PSCredential]::new('root', $secure).GetNetworkCredential().Password
}

Write-Step "检查 MySQL 连接 $DbHost`:$DbPort"
$open = $false
try {
    $probe = New-Object System.Net.Sockets.TcpClient
    $probe.Connect($DbHost, $DbPort)
    $open = $probe.Connected
    $probe.Close()
} catch { $open = $false }

if (-not $open) {
    Write-Host "MySQL 未启动或端口不可达。请用管理员身份执行：" -ForegroundColor Yellow
    Write-Host "  net start MySQL96      # 或 services.msc 中启动 MySQL 服务" -ForegroundColor Yellow
    exit 1
}

$mysqlArgs = @("--host=$DbHost", "--port=$DbPort", "--user=$DbUser", '--default-character-set=utf8mb4', '--connect-timeout=8')

$r = Invoke-MysqlCli -CliArgs ($mysqlArgs + @('-N', '-B', '-e', 'SELECT VERSION()'))
if ($r.ExitCode -ne 0) {
    Write-Host $r.Error.Trim() -ForegroundColor Red
    throw "无法连接 MySQL（$DbUser@$DbHost`:$DbPort）。请检查 root 密码是否正确、MySQL 服务是否已启动。"
}
Write-Host "  MySQL 版本：$($r.Output.Trim())"

Write-Step '检查 edumate 库'
$dbExists = Invoke-MysqlCli -CliArgs ($mysqlArgs + @('-N', '-B', '-e', "SELECT SCHEMA_NAME FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='edumate'"))
if (-not $dbExists.Output.Trim()) {
    Write-Step "导入建表脚本 $schema"
    $imp = Invoke-MysqlCli -CliArgs $mysqlArgs -InputFile $schema
    if ($imp.ExitCode -ne 0) {
        Write-Host $imp.Error.Trim() -ForegroundColor Red
        throw "导入失败，mysql 退出码 $($imp.ExitCode)"
    }
    Write-Host '  导入完成'
} else {
    Write-Host '  已存在，跳过导入'
}

Write-Step "确保业务账号 $AppUser 可用"
$grantSql = "CREATE USER IF NOT EXISTS '$AppUser'@'%' IDENTIFIED BY '$AppPassword'; GRANT ALL PRIVILEGES ON edumate.* TO '$AppUser'@'%'; FLUSH PRIVILEGES;"
$grant = Invoke-MysqlCli -CliArgs ($mysqlArgs + @('-e', $grantSql))
if ($grant.ExitCode -ne 0) {
    Write-Host $grant.Error.Trim() -ForegroundColor Red
    throw "创建/授权业务账号 $AppUser 失败"
}
Write-Host '  账号就绪'

if ($CheckOnly) {
    Write-Step '检查完成（-CheckOnly 未启动后端）'
    exit 0
}

$jdbc = "jdbc:mysql://${DbHost}:${DbPort}/edumate?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false"

Write-Step "启动 EduMate（mysql profile，端口 $Port）"
Write-Host "  JDBC  : $jdbc"
Write-Host "  账号  : $AppUser"
Write-Host "  地址  : http://localhost:$Port"
Write-Host "  停止  : Ctrl + C" -ForegroundColor DarkGray

& java -jar $jar `
    --spring.profiles.active=mysql `
    --server.port=$Port `
    "--spring.datasource.url=$jdbc" `
    "--spring.datasource.username=$AppUser" `
    "--spring.datasource.password=$AppPassword" `
    --app.demo.seed-on-start=true