#requires -Version 5.1
<#
.SYNOPSIS
    个人博客 · 输入边界测试（JUnit + MockMvc，一行命令执行）。

.DESCRIPTION
    运行 EdgeCaseMockMvcTest，覆盖空值语义、不可见/控制字符、Unicode 编码、
    超长截断、注入字符、JSON/HTTP 特殊输入六类边界用例。
    测试在 MockMvc 切片中完成，不依赖 MySQL / Redis / Docker。

.PARAMETER OnlyId
    只执行指定编号的用例，例如 N1、C7、U4、L2、S6、J8。

.PARAMETER LogPath
    同时把 Maven 输出写入指定日志文件。

.PARAMETER Offline
    离线模式运行 Maven（-o），要求依赖已缓存到本地仓库。

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\src\test\java\csulzc\My_Personal_Blogger\edge_test\run-edge-mockmvc-tests.ps1

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\src\test\java\csulzc\My_Personal_Blogger\edge_test\run-edge-mockmvc-tests.ps1 -OnlyId C7

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\src\test\java\csulzc\My_Personal_Blogger\edge_test\run-edge-mockmvc-tests.ps1 -LogPath .\logs\edge-mockmvc-20261229.log
#>
param(
    [string]$OnlyId = '',

    [string]$LogPath = '',

    [switch]$Offline
)

$ErrorActionPreference = 'Continue'

try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch { }

# ==================== 路径与配置 ====================

$script:RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..\..\..\..\..')).Path
$script:TestClass = 'EdgeCaseMockMvcTest'
$script:ReportDir = Join-Path $script:RepoRoot 'target\surefire-reports'
$script:ReportXml = Join-Path $script:ReportDir "TEST-csulzc.My_Personal_Blogger.edge_test.$($script:TestClass).xml"
$script:ExitCode = 0

# 日志文件：相对路径按当前工作目录解析；目录不存在时自动创建
$requestedLogPath = $LogPath
$script:LogFile = ''
if (-not [string]::IsNullOrWhiteSpace($requestedLogPath)) {
    $script:LogFile = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($requestedLogPath)
    $logDirectory = Split-Path -Parent $script:LogFile
    if (-not [string]::IsNullOrWhiteSpace($logDirectory) -and
        -not (Test-Path -LiteralPath $logDirectory)) {
        New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null
    }
}

# ==================== 参数解析 ====================

$testPattern = $script:TestClass
$modeLabel = '全部用例'

if (-not [string]::IsNullOrWhiteSpace($OnlyId)) {
    $normalizedId = $OnlyId.Trim().ToUpperInvariant()
    $idCounts = @{ N = 5; C = 8; U = 6; L = 5; S = 6; J = 8 }

    if ($normalizedId -notmatch '^([NCULSJ])(\d{1,2})$') {
        Write-Host ("[错误] 无效的用例编号：{0}（示例：N1、C7、U4、L2、S6、J8）" -f $OnlyId) -ForegroundColor Red
        exit 2
    }

    $prefix = $Matches[1]
    $number = [int]$Matches[2]
    if ($number -lt 1 -or $number -gt $idCounts[$prefix]) {
        Write-Host ("[错误] 用例编号超出范围：{0}（{1}1-{1}{2}）" -f $normalizedId, $prefix, $idCounts[$prefix]) -ForegroundColor Red
        exit 2
    }

    $testPattern = "$($script:TestClass)#test${normalizedId}_*"
    $modeLabel = "单用例 $normalizedId"
}

# ==================== 定位 Maven ====================

$mvnCommand = $null
if ($env:OS -eq 'Windows_NT') {
    $wrapper = Join-Path $script:RepoRoot 'mvnw.cmd'
} else {
    $wrapper = Join-Path $script:RepoRoot 'mvnw'
}

if (Test-Path -LiteralPath $wrapper) {
    $mvnCommand = $wrapper
} else {
    $mvnOnPath = Get-Command 'mvn' -ErrorAction SilentlyContinue
    if ($null -ne $mvnOnPath) {
        $mvnCommand = $mvnOnPath.Source
    }
}

if ($null -eq $mvnCommand) {
    Write-Host '[错误] 找不到 Maven Wrapper（mvnw / mvnw.cmd），也未在 PATH 中找到 mvn。' -ForegroundColor Red
    exit 2
}

# ==================== 执行测试 ====================

$mvnArgs = @(
    '-B',
    '-ntp',
    "-Dtest=$testPattern",
    'test'
)
if ($Offline) {
    $mvnArgs = @('-o') + $mvnArgs
}

Write-Host ''
Write-Host '============================================================' -ForegroundColor Cyan
Write-Host ' 个人博客 · 输入边界测试（JUnit + MockMvc）' -ForegroundColor Cyan
Write-Host (" 测试类：{0}" -f $script:TestClass) -ForegroundColor Cyan
Write-Host (" 执行范围：{0}" -f $modeLabel) -ForegroundColor Cyan
if (-not [string]::IsNullOrWhiteSpace($script:LogFile)) {
    Write-Host (" 日志文件：{0}" -f $script:LogFile) -ForegroundColor DarkGray
}
Write-Host (" 工程根目录：{0}" -f $script:RepoRoot) -ForegroundColor DarkGray
Write-Host (" 执行命令：{0} {1}" -f $mvnCommand, ($mvnArgs -join ' ')) -ForegroundColor DarkGray
Write-Host '------------------------------------------------------------' -ForegroundColor Cyan
Write-Host ''

Push-Location $script:RepoRoot
try {
    if (-not [string]::IsNullOrWhiteSpace($script:LogFile)) {
        & $mvnCommand @mvnArgs 2>&1 | Tee-Object -FilePath $script:LogFile
    } else {
        & $mvnCommand @mvnArgs
    }
    $script:ExitCode = $LASTEXITCODE
} catch {
    Write-Host ("[错误] 执行 Maven 失败：{0}" -f $_.Exception.Message) -ForegroundColor Red
    $script:ExitCode = 2
} finally {
    Pop-Location
}

if ($null -eq $script:ExitCode) {
    $script:ExitCode = 1
}

# ==================== 输出测试报告摘要 ====================

Write-Host ''
Write-Host '==================== 测试汇总 ====================' -ForegroundColor Magenta

if (Test-Path -LiteralPath $script:ReportXml) {
    try {
        $raw = Get-Content -LiteralPath $script:ReportXml -Raw
        $suiteTag = [regex]::Match($raw, '<testsuite\b[^>]*>').Value
        if ([string]::IsNullOrWhiteSpace($suiteTag)) {
            throw '未找到 testsuite 节点'
        }

        $tests = 0
        $failures = 0
        $errors = 0
        $skipped = 0

        if ($suiteTag -match 'tests="(\d+)"') { $tests = [int]$Matches[1] }
        if ($suiteTag -match 'failures="(\d+)"') { $failures = [int]$Matches[1] }
        if ($suiteTag -match 'errors="(\d+)"') { $errors = [int]$Matches[1] }
        if ($suiteTag -match 'skipped="(\d+)"') { $skipped = [int]$Matches[1] }

        Write-Host ("测试总数：{0}；通过：{1}；失败：{2}；错误：{3}；跳过：{4}" -f `
                $tests, ($tests - $failures - $errors - $skipped), $failures, $errors, $skipped)

        if ($script:ExitCode -eq 0 -and $failures -eq 0 -and $errors -eq 0) {
            Write-Host '全部用例通过。' -ForegroundColor Green
        } else {
            Write-Host '存在失败用例，请查看 Maven 输出或 surefire 报告。' -ForegroundColor Red
        }
    } catch {
        Write-Host ("读取 surefire 报告失败：{0}" -f $_.Exception.Message) -ForegroundColor Yellow
    }
} else {
    Write-Host ("未找到 surefire 报告：{0}" -f $script:ReportXml) -ForegroundColor Yellow
}

if ($script:ExitCode -ne 0) {
    Write-Host ("测试执行失败，退出码：{0}" -f $script:ExitCode) -ForegroundColor Red
} else {
    Write-Host ("报告文件：{0}" -f $script:ReportXml) -ForegroundColor DarkGray
}

exit $script:ExitCode
