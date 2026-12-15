#requires -Version 5.1
<#
.SYNOPSIS
    个人博客 · 用户输入边界测试（Docker 容器环境，一行命令执行）。

.DESCRIPTION
    针对用户、文章、评论、标签、收藏夹、通知、文件等接口的用户输入，
    按常见输入边界（必填缺失、长度上下界、格式、枚举、路径参数、分页参数）组织用例：
      - 阶段 A：无状态认证/校验用例（不创建任何账号）；
      - 阶段 B：按 Happy Path 创建 1 个可登录虚拟账户，覆盖认证态用户接口；
      - 阶段 C：复用该账户覆盖其他业务接口的输入边界（仅校验失败，不产生数据）；
      - 结束时立即通过删除接口移除该虚拟账户。
    脚本输出每个用例的编号、接口、测试输入（含边界试探方式）、
    预期输出值 + HTTP 状态码、实际输出值 + HTTP 状态码、PASS/FAIL。

    运行环境由 deploy/docker-compose.edgetest.yml 提供：
      MySQL + Redis + 后端应用（宿主机 127.0.0.1:18080）。

.PARAMETER Action
    Run   = 启动容器栈 + 执行测试 + 清理容器栈（默认）
    Up    = 只启动容器栈并等待健康
    Test  = 只执行测试（要求栈已启动，或通过 -BaseUrl 指定地址）
    Down  = 停止并删除容器栈（含数据卷）
    Status= 查看容器栈与健康状态

.PARAMETER Port
    宿主机端口，默认 18080，与 compose 文件中的端口映射一致。

.PARAMETER BaseUrl
    直接指定被测服务地址（例如 http://127.0.0.1:18080）；指定后不再启动容器。

.PARAMETER StartupTimeoutSeconds
    等待 /actuator/health 通过的最长秒数，默认 600。

.PARAMETER SkipBuild
    启动时跳过镜像构建（复用已有 blog-backend:edgetest 镜像）。

.PARAMETER KeepStack
    Run 结束后保留容器栈，便于排查；数据卷不会被删除。

.PARAMETER OnlyId
    只执行阶段 A 中指定编号的无状态用例（调试用，例如 TC-A01）。

.PARAMETER LogPath
    同时把脚本日志写入指定文件（控制台仍正常输出，每行带时间戳）。
    相对路径按当前工作目录解析，父目录不存在时自动创建。

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\src\test\java\csulzc\My_Personal_Blogger\edge_test\run-edge-tests.ps1

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\src\test\java\csulzc\My_Personal_Blogger\edge_test\run-edge-tests.ps1 -LogPath .\logs\edge-20261210.log

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\src\test\java\csulzc\My_Personal_Blogger\edge_test\run-edge-tests.ps1 -SkipBuild -KeepStack

.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File .\src\test\java\csulzc\My_Personal_Blogger\edge_test\run-edge-tests.ps1 -Action Down
#>
param(
    [ValidateSet('Run', 'Up', 'Test', 'Down', 'Status')]
    [string]$Action = 'Run',

    [int]$Port = 18080,

    [string]$BaseUrl = '',

    [int]$StartupTimeoutSeconds = 600,

    [switch]$SkipBuild,

    [switch]$KeepStack,

    [string]$OnlyId = '',

    [string]$LogPath = ''
)

$ErrorActionPreference = 'Stop'

try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch { }

try { Add-Type -AssemblyName System.Net.Http -ErrorAction Stop } catch { }

# ==================== 路径与全局状态 ====================

$script:RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..\..\..\..\..')).Path
$script:ComposeFile = Join-Path $script:RepoRoot 'deploy\docker-compose.edgetest.yml'
$script:ProjectName = 'personal-blogger-edgetest'

if ([string]::IsNullOrWhiteSpace($BaseUrl)) {
    $script:BaseUrl = "http://127.0.0.1:$Port"
} else {
    $script:BaseUrl = $BaseUrl.TrimEnd('/')
}

# 日志文件：相对路径按当前工作目录解析；目录不存在时自动创建
# 注意：脚本顶层作用域与 script: 作用域相同，先保存参数值，避免赋值时覆盖 $LogPath 参数
$requestedLogPath = $LogPath
$script:LogPath = ''
if (-not [string]::IsNullOrWhiteSpace($requestedLogPath)) {
    $script:LogPath = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($requestedLogPath)
    $logDirectory = Split-Path -Parent $script:LogPath
    if (-not [string]::IsNullOrWhiteSpace($logDirectory) -and
        -not (Test-Path -LiteralPath $logDirectory)) {
        New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null
    }
}

$script:HttpClient = $null
$script:Results = New-Object System.Collections.ArrayList
$script:ExitCode = 0

# 测试上下文：阶段 B 创建虚拟账户后填充
$script:Ctx = @{
    Username     = $null
    Email        = $null
    Password     = $null
    UserId       = $null
    PublicId     = $null
    AccessToken  = $null
    RefreshToken = $null
    Deleted      = $false
}

# ==================== 通用工具 ====================

function Write-Log {
    param(
        [Parameter(Position = 0, ValueFromPipeline = $true)]
        [AllowEmptyString()]
        [object]$Message = '',
        [System.ConsoleColor]$ForegroundColor
    )

    $text = [string]$Message
    if ($PSBoundParameters.ContainsKey('ForegroundColor')) {
        Write-Host $text -ForegroundColor $ForegroundColor
    } else {
        Write-Host $text
    }

    if (-not [string]::IsNullOrWhiteSpace($script:LogPath)) {
        $line = "{0} {1}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $text
        try {
            Add-Content -LiteralPath $script:LogPath -Value $line -Encoding UTF8
        } catch {
            Write-Warning "写入日志文件失败，后续仅输出到控制台：$($_.Exception.Message)"
            $script:LogPath = ''
        }
    }
}

function Write-LogWarning {
    param(
        [Parameter(Position = 0)]
        [string]$Message
    )

    Write-Warning $Message
    if (-not [string]::IsNullOrWhiteSpace($script:LogPath)) {
        $line = "{0} [WARN] {1}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Message
        try {
            Add-Content -LiteralPath $script:LogPath -Value $line -Encoding UTF8
        } catch {
            Write-Warning "写入日志文件失败，后续仅输出到控制台：$($_.Exception.Message)"
            $script:LogPath = ''
        }
    }
}

function Get-HttpClient {
    if ($null -eq $script:HttpClient) {
        $handler = New-Object System.Net.Http.HttpClientHandler
        $handler.AllowAutoRedirect = $false
        $client = New-Object System.Net.Http.HttpClient($handler)
        $client.Timeout = [TimeSpan]::FromSeconds(30)
        $script:HttpClient = $client
    }
    return $script:HttpClient
}

function Invoke-Api {
    param(
        [string]$Method = 'GET',
        [string]$Path,
        $Body = $null,
        [string]$RawBody = $null,
        [string]$ContentType = 'application/json',
        [hashtable]$Headers = @{},
        [switch]$NoBody
    )

    $uri = $script:BaseUrl + $Path
    $request = New-Object System.Net.Http.HttpRequestMessage
    $request.Method = New-Object System.Net.Http.HttpMethod($Method)
    $request.RequestUri = [System.Uri]$uri

    foreach ($key in $Headers.Keys) {
        [void]$request.Headers.TryAddWithoutValidation([string]$key, [string]$Headers[$key])
    }

    if (-not $NoBody) {
        $payload = $null
        # 注意：[string] 类型参数会把 $null 转成空字符串，
        # 因此这里必须用 IsNullOrEmpty 判断，避免 GET 请求被附加空 Content。
        if (-not [string]::IsNullOrEmpty($RawBody)) {
            $payload = $RawBody
        } elseif ($null -ne $Body) {
            if ($Body -is [string]) {
                $payload = $Body
            } else {
                $payload = ($Body | ConvertTo-Json -Depth 10 -Compress)
            }
        }
        if (-not [string]::IsNullOrEmpty($payload)) {
            $encoding = New-Object System.Text.UTF8Encoding($false)
            $request.Content = New-Object System.Net.Http.StringContent($payload, $encoding, $ContentType)
        }
    }

    $response = $null
    try {
        $response = (Get-HttpClient).SendAsync($request).GetAwaiter().GetResult()
        $text = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
        $status = [int]$response.StatusCode

        $json = $null
        if (-not [string]::IsNullOrWhiteSpace($text)) {
            try { $json = $text | ConvertFrom-Json } catch { $json = $null }
        }

        $code = $null
        $message = $null
        if ($null -ne $json) {
            $props = $json.PSObject.Properties.Name
            if ($props -contains 'code') { $code = $json.code }
            if ($props -contains 'message') { $message = $json.message }
        }

        return [pscustomobject]@{
            StatusCode = $status
            Text       = $text
            Json       = $json
            Code       = $code
            Message    = $message
        }
    } catch {
        throw "请求失败 [$Method $uri]：$($_.Exception.Message)"
    } finally {
        if ($null -ne $response) { $response.Dispose() }
        $request.Dispose()
    }
}

function Format-Value {
    param([string]$Value, [int]$MaxLength = 28)
    if ($null -eq $Value) { return 'null' }
    if ($Value.Length -le $MaxLength) { return $Value }
    return $Value.Substring(0, $MaxLength) + "...(共$($Value.Length)字符)"
}

function Get-DataSummary {
    param($Response)
    if ($null -eq $Response.Json) { return $null }
    if ($Response.Json.PSObject.Properties.Name -notcontains 'data') { return $null }
    $data = $Response.Json.data
    if ($null -eq $data) { return 'null' }
    $text = $data | ConvertTo-Json -Depth 6 -Compress
    if ([string]::IsNullOrWhiteSpace($text)) { return $null }
    $text = [regex]::Replace(
        $text,
        '("(accessToken|refreshToken|password|passwordHash|oldPassword|newPassword)"\s*:\s*")[^"]*(")',
        '$1***$2')
    if ($text.Length -gt 160) { $text = $text.Substring(0, 160) + '...' }
    return $text
}

function Run-Case {
    param([hashtable]$Case)

    if (-not $Case.ContainsKey('Method')) { $Case['Method'] = 'GET' }
    if (-not $Case.ContainsKey('Auth')) { $Case['Auth'] = 'none' }
    if (-not $Case.ContainsKey('Headers')) { $Case['Headers'] = @{} }
    if (-not $Case.ContainsKey('ContentType')) { $Case['ContentType'] = 'application/json' }
    if (-not $Case.ContainsKey('ExpectMsg')) { $Case['ExpectMsg'] = '' }
    if (-not $Case.ContainsKey('NoBody')) { $Case['NoBody'] = $false }

    $headers = @{}
    foreach ($key in $Case.Headers.Keys) { $headers[$key] = $Case.Headers[$key] }
    if ($Case.Auth -eq 'user') {
        $headers['Authorization'] = "Bearer $($script:Ctx.AccessToken)"
    }

    $stopwatch = [System.Diagnostics.Stopwatch]::StartNew()
    $response = Invoke-Api `
        -Method $Case.Method `
        -Path $Case.Path `
        -Body $Case.Body `
        -RawBody $Case.RawBody `
        -ContentType $Case.ContentType `
        -Headers $headers `
        -NoBody:$Case.NoBody
    $stopwatch.Stop()

    if ($null -ne $Case.After) { & $Case.After $response }

    $expected = "HTTP $($Case.ExpectStatus)"
    if ($null -ne $Case.ExpectCode) { $expected += " | code=$($Case.ExpectCode)" }
    if (-not [string]::IsNullOrWhiteSpace([string]$Case.ExpectMsg)) {
        $expected += " | message含「$($Case.ExpectMsg)」"
    }

    $actual = "HTTP $($response.StatusCode)"
    if ($null -ne $response.Code) { $actual += " | code=$($response.Code)" } else { $actual += " | code=-" }
    if ([string]::IsNullOrWhiteSpace([string]$response.Message)) {
        $actual += " | message=-"
    } else {
        $actual += " | message=$($response.Message)"
    }
    if ($response.StatusCode -ge 200 -and $response.StatusCode -lt 300) {
        $dataSummary = Get-DataSummary -Response $response
        if (-not [string]::IsNullOrWhiteSpace($dataSummary)) { $actual += " | data=$dataSummary" }
    }

    $pass = $true
    if ($response.StatusCode -ne [int]$Case.ExpectStatus) { $pass = $false }
    if ($null -ne $Case.ExpectCode) {
        if ($null -eq $response.Code -or [int64]$response.Code -ne [int64]$Case.ExpectCode) {
            $pass = $false
        }
    }
    if (-not [string]::IsNullOrWhiteSpace([string]$Case.ExpectMsg)) {
        if ($null -eq $response.Message -or
            -not ([string]$response.Message).Contains([string]$Case.ExpectMsg)) {
            $pass = $false
        }
    }

    if ($pass -and $null -ne $Case.Check) {
        $checkResult = & $Case.Check $response
        if ($checkResult -is [bool]) {
            $pass = $checkResult
        } elseif (-not [string]::IsNullOrWhiteSpace([string]$checkResult)) {
            $actual += " | 校验=$checkResult"
        }
    }

    $result = [pscustomobject]@{
        Id         = $Case.Id
        Phase      = $Case.Phase
        Api        = $Case.Api
        Input      = $Case.Input
        Expected   = $expected
        Actual     = $actual
        Pass       = $pass
        DurationMs = [int]$stopwatch.ElapsedMilliseconds
    }
    [void]$script:Results.Add($result)

    Write-Log ''
    Write-Log ("[{0}] {1}" -f $result.Id, $result.Api) -ForegroundColor Cyan
    Write-Log ("  测试输入（边界试探）：{0}" -f $result.Input)
    Write-Log ("  预期：{0}" -f $result.Expected)
    Write-Log ("  实际：{0}（耗时 {1} ms）" -f $result.Actual, $result.DurationMs)
    if ($result.Pass) {
        Write-Log '  结果：PASS' -ForegroundColor Green
    } else {
        Write-Log '  结果：FAIL' -ForegroundColor Red
    }
}

function Run-StatelessCase {
    param([hashtable]$Case)
    if (-not [string]::IsNullOrWhiteSpace($OnlyId) -and $Case.Id -ne $OnlyId) { return }
    Run-Case -Case $Case
}

# ==================== Docker Compose 编排 ====================

function Assert-DockerReady {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        throw '未找到 docker 命令，请先安装 Docker Desktop 并确保 docker compose 可用。'
    }
    # PowerShell 5.1 下原生命令的 stderr 在 ErrorActionPreference=Stop 时可能被当成
    # 终止性错误，这里临时降级为 Continue，仅以退出码判断 Docker 是否可用。
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & docker info > $null 2>$null
        $dockerExit = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($dockerExit -ne 0) {
        throw 'Docker 守护进程不可用，请先启动 Docker Desktop。'
    }
    if (-not (Test-Path $script:ComposeFile)) {
        throw "未找到边界测试编排文件：$($script:ComposeFile)"
    }
}

function Invoke-Compose {
    param([string[]]$Arguments)
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        Push-Location $script:RepoRoot
        try {
            & docker compose --project-name $script:ProjectName -f $script:ComposeFile @Arguments
            $exit = $LASTEXITCODE
        } finally {
            Pop-Location
        }
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($exit -ne 0) {
        throw "docker compose $($Arguments -join ' ') 执行失败（exit=$exit）"
    }
}

function Invoke-ComposeCapture {
    param([string[]]$Arguments)
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        Push-Location $script:RepoRoot
        try {
            $output = & docker compose --project-name $script:ProjectName -f $script:ComposeFile @Arguments 2>&1
            return ($output | Out-String)
        } finally {
            Pop-Location
        }
    } finally {
        $ErrorActionPreference = $previous
    }
}

function Wait-BlogReady {
    param([int]$TimeoutSeconds = 600)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    $lastState = ''
    $warned = $false
    while ((Get-Date) -lt $deadline) {
        try {
            $health = Invoke-Api -Method GET -Path '/actuator/health'
            if ($health.StatusCode -eq 200) { return $true }
            if ($health.StatusCode -eq 503) {
                # 应用已经可以处理 HTTP 请求，仅部分非关键健康指标为 DOWN（例如未部署 ES）。
                # MySQL/Redis 已通过 compose 健康检查，继续执行测试；只提示一次。
                if (-not $warned) {
                    Write-LogWarning "健康端点返回 503（$($health.Text)），但应用已可访问，继续执行测试。"
                    $warned = $true
                }
                return $true
            }
            $lastState = "HTTP $($health.StatusCode) $($health.Text)"
        } catch {
            $lastState = $_.Exception.Message
        }
        Start-Sleep -Seconds 5
    }
    throw "等待应用就绪超时（${TimeoutSeconds}s）。最后状态：$lastState（可用 -Action Up -KeepStack 保留容器并查看 docker compose logs blog）"
}

function Start-Stack {
    Assert-DockerReady
    Write-Log '启动边界测试容器栈（首次构建镜像可能耗时较长）...' -ForegroundColor Yellow
    if ($SkipBuild) {
        Invoke-Compose -Arguments @('up', '-d', '--no-build')
    } else {
        Invoke-Compose -Arguments @('up', '-d', '--build')
    }
    Write-Log '等待应用健康检查通过...' -ForegroundColor Yellow
    [void](Wait-BlogReady -TimeoutSeconds $StartupTimeoutSeconds)
    Write-Log "应用已就绪：$($script:BaseUrl)" -ForegroundColor Green
}

function Stop-Stack {
    if (-not (Test-Path $script:ComposeFile)) { return }
    Write-Log '停止并删除边界测试容器栈（含数据卷）...' -ForegroundColor Yellow
    try {
        Invoke-Compose -Arguments @('down', '-v', '--remove-orphans')
    } catch {
        Write-LogWarning "清理容器失败：$($_.Exception.Message)"
    }
}

function Remove-VirtualAccountDirectly {
    if ($null -eq $script:Ctx.UserId) { return }
    Write-Log '  兜底清理：直接删除数据库中的虚拟账户...' -ForegroundColor Yellow
    $sql = "DELETE FROM users WHERE id = $($script:Ctx.UserId) AND username = '$($script:Ctx.Username)';"
    try {
        $output = Invoke-ComposeCapture -Arguments @(
            'exec', '-T', 'mysql',
            'mysql', '-uroot', '-pedgetest_root_pwd',
            'csulzc_blogdb_edgetest', '-e', $sql
        )
        Write-Log ('  ' + ($output | Out-String).Trim()) -ForegroundColor DarkGray
    } catch {
        Write-LogWarning "兜底清理失败：$($_.Exception.Message)"
    }
}

# ==================== 阶段 A：无状态边界用例 ====================

function Invoke-StatelessPhase {
    Write-Log ''
    Write-Log '==================== 阶段 A：无状态输入边界 ====================' -ForegroundColor Magenta

    $validEmail = 'edge_probe@example.com'
    $strongPassword = 'Ab1!abcd'
    $password20 = 'Ab1!' + ('x' * 16)
    $password21 = 'Ab1!' + ('x' * 17)
    $username20 = 'a' * 20
    $username21 = 'a' * 21
    $displayName51 = '名' * 51
    $email65 = ('a' * 65) + '@example.com'
    $email300 = ('a' * 300) + '@example.com'
    $longUsername = 'u' * 1000
    $longPassword = 'P' * 128
    $longToken = 'a' * 5000
    $longCode = '9' * 1000
    $keyword1001 = 'k' * 1001

    # ---------- POST /api/users/register ----------
    Run-StatelessCase @{
        Id = 'TC-A01'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = '{}（必填字段全部缺失，下界缺失）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'; Body = @{}
    }
    Run-StatelessCase @{
        Id = 'TC-A02'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = 'username=""（NotBlank 下界：空字符串）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = ''; email = $validEmail; password = $strongPassword }
    }
    Run-StatelessCase @{
        Id = 'TC-A03'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "username='ab'（长度下界-1：2 字符）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'ab'; email = $validEmail; password = $strongPassword }
    }
    Run-StatelessCase @{
        Id = 'TC-A04'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "username=21个'a'（长度上界+1：21 字符）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = $username21; email = $validEmail; password = $strongPassword }
    }
    Run-StatelessCase @{
        Id = 'TC-A05'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "username='user-name'（合法字符集外：连字符）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'user-name'; email = $validEmail; password = $strongPassword }
    }
    Run-StatelessCase @{
        Id = 'TC-A06'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "username='用户abc'（合法字符集外：非 ASCII）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = '用户abc'; email = $validEmail; password = $strongPassword }
    }
    Run-StatelessCase @{
        Id = 'TC-A07'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "email='abc'（缺少 @ 与域名，格式下界）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = 'abc'; password = $strongPassword }
    }
    Run-StatelessCase @{
        Id = 'TC-A08'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "email='a@b'（缺少合法域名后缀）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = 'a@b'; password = $strongPassword }
    }
    Run-StatelessCase @{
        Id = 'TC-A09'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = 'email=65字符本地部分（@Email 本地上限 64 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $email65; password = $strongPassword }
    }
    Run-StatelessCase @{
        Id = 'TC-A10'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "password='Ab1!x'（DTO 长度下界 6 的下界-1：5 字符）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $validEmail; password = 'Ab1!x' }
    }
    Run-StatelessCase @{
        Id = 'TC-A11'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = 'password=21字符强密码（DTO 长度上界 20 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $validEmail; password = $password21 }
    }
    Run-StatelessCase @{
        Id = 'TC-A12'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "password='Ab1!abc'（DTO 通过、服务端最小长度 8 的下界-1：7 字符）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '密码长度至少为8个字符'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $validEmail; password = 'Ab1!abc' }
    }
    Run-StatelessCase @{
        Id = 'TC-A13'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "password='abcdefgh'（复杂度边界：缺大写字母）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '密码必须包含至少一个大写字母'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $validEmail; password = 'abcdefgh' }
    }
    Run-StatelessCase @{
        Id = 'TC-A14'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "password='Abcdefgh'（复杂度边界：缺数字）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '密码必须包含至少一个数字'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $validEmail; password = 'Abcdefgh' }
    }
    Run-StatelessCase @{
        Id = 'TC-A15'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "password='Abcdefg1'（复杂度边界：缺特殊字符）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '密码必须包含至少一个特殊字符'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $validEmail; password = 'Abcdefg1' }
    }
    Run-StatelessCase @{
        Id = 'TC-A16'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "password='Admin@123'（弱口令黑名单：包含 admin）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '密码过于简单'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $validEmail; password = 'Admin@123' }
    }
    Run-StatelessCase @{
        Id = 'TC-A17'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = 'displayName=51个字符（长度上界 50 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $validEmail; password = $strongPassword; displayName = $displayName51 }
        Check = { param($r) ($null -ne $r.Json -and $null -ne $r.Json.data -and [string]$r.Json.data.displayName -eq '显示名称不能超过50个字符') }
    }
    Run-StatelessCase @{
        Id = 'TC-A18'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "role='SUPER_ADMIN' + username 3 字符（角色越权上界；同时探测用户名下界合法）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '注册接口不允许创建超级管理员'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'abc'; email = $validEmail; password = $strongPassword; role = 'SUPER_ADMIN' }
    }
    Run-StatelessCase @{
        Id = 'TC-A19'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "role='SUPER_ADMIN' + username 20 字符（角色越权上界；同时探测用户名上界合法）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '注册接口不允许创建超级管理员'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = $username20; email = $validEmail; password = $strongPassword; role = 'SUPER_ADMIN' }
    }
    Run-StatelessCase @{
        Id = 'TC-A20'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = "role='ROOT'（枚举非法值：枚举下界/越界）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '请求体格式错误'
        Method = 'POST'; Path = '/api/users/register'
        Body = @{ username = 'edge_probe'; email = $validEmail; password = $strongPassword; role = 'ROOT' }
    }
    Run-StatelessCase @{
        Id = 'TC-A21'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = '{"username":（JSON 截断，格式非法）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '请求体格式错误'
        Method = 'POST'; Path = '/api/users/register'; RawBody = '{"username":'
    }
    Run-StatelessCase @{
        Id = 'TC-A22'; Phase = 'A'; Api = 'POST /api/users/register'
        Input = '空请求体（@RequestBody 缺失，下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '请求体格式错误'
        Method = 'POST'; Path = '/api/users/register'; NoBody = $true
    }

    # ---------- POST /api/users/login ----------
    Run-StatelessCase @{
        Id = 'TC-A23'; Phase = 'A'; Api = 'POST /api/users/login'
        Input = '{}（账号与密码均缺失，下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/login'; Body = @{}
    }
    Run-StatelessCase @{
        Id = 'TC-A24'; Phase = 'A'; Api = 'POST /api/users/login'
        Input = 'username=""（NotBlank 下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/login'
        Body = @{ username = ''; password = 'Abc123!x' }
    }
    Run-StatelessCase @{
        Id = 'TC-A25'; Phase = 'A'; Api = 'POST /api/users/login'
        Input = 'password=""（NotBlank 下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/login'
        Body = @{ username = 'no_such_edge_user'; password = '' }
    }
    Run-StatelessCase @{
        Id = 'TC-A26'; Phase = 'A'; Api = 'POST /api/users/login'
        Input = '用户名不存在 + 合法密码（账号存在性下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户名或密码错误'
        Method = 'POST'; Path = '/api/users/login'
        Body = @{ username = 'no_such_edge_user'; password = 'Abc123!x' }
    }
    Run-StatelessCase @{
        Id = 'TC-A27'; Phase = 'A'; Api = 'POST /api/users/login'
        Input = 'username=1000 字符（无最大长度约束的上界探测）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户名或密码错误'
        Method = 'POST'; Path = '/api/users/login'
        Body = @{ username = $longUsername; password = 'Abc123!x' }
    }
    Run-StatelessCase @{
        Id = 'TC-A28'; Phase = 'A'; Api = 'POST /api/users/login'
        Input = "username='or 1=1 --'（注入型特殊字符）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户名或密码错误'
        Method = 'POST'; Path = '/api/users/login'
        Body = @{ username = 'or 1=1 --'; password = 'Abc123!x' }
    }
    Run-StatelessCase @{
        Id = 'TC-A29'; Phase = 'A'; Api = 'POST /api/users/login'
        Input = 'password=128 字符（无最大长度约束的上界探测）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户名或密码错误'
        Method = 'POST'; Path = '/api/users/login'
        Body = @{ username = 'no_such_edge_user'; password = $longPassword }
    }
    Run-StatelessCase @{
        Id = 'TC-A30'; Phase = 'A'; Api = 'POST /api/users/login'
        Input = "rememberMe='yes'（布尔字段非法字符串）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '请求体格式错误'
        Method = 'POST'; Path = '/api/users/login'
        Body = @{ username = 'no_such_edge_user'; password = 'Abc123!x'; rememberMe = 'yes' }
    }
    Run-StatelessCase @{
        Id = 'TC-A31'; Phase = 'A'; Api = 'POST /api/users/login'
        Input = '{"username": "u", "password":（JSON 截断）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '请求体格式错误'
        Method = 'POST'; Path = '/api/users/login'; RawBody = '{"username": "u", "password":'
    }

    # ---------- POST /api/users/refresh ----------
    Run-StatelessCase @{
        Id = 'TC-A32'; Phase = 'A'; Api = 'POST /api/users/refresh'
        Input = 'refreshToken=""（必填参数空串，下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '无效的刷新令牌'
        Method = 'POST'; Path = '/api/users/refresh?refreshToken='; NoBody = $true
    }
    Run-StatelessCase @{
        Id = 'TC-A33'; Phase = 'A'; Api = 'POST /api/users/refresh'
        Input = "refreshToken='abc'（非 JWT 结构）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '无效的刷新令牌'
        Method = 'POST'; Path = '/api/users/refresh?refreshToken=abc'; NoBody = $true
    }
    Run-StatelessCase @{
        Id = 'TC-A34'; Phase = 'A'; Api = 'POST /api/users/refresh'
        Input = 'refreshToken=5000 字符（长度上界探测）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '无效的刷新令牌'
        Method = 'POST'; Path = "/api/users/refresh?refreshToken=$longToken"; NoBody = $true
    }

    # ---------- POST /api/users/logout ----------
    # 登出接口未在 SecurityConfig 中 permitAll，未认证请求会在过滤器链被拒绝（403），
    # 因此这里验证的是「认证态下界」，不假设响应体结构。
    Run-StatelessCase @{
        Id = 'TC-A35'; Phase = 'A'; Api = 'POST /api/users/logout'
        Input = '无 Authorization、无 refreshToken（认证态下界）'
        ExpectStatus = 403
        Method = 'POST'; Path = '/api/users/logout'; NoBody = $true
    }
    Run-StatelessCase @{
        Id = 'TC-A36'; Phase = 'A'; Api = 'POST /api/users/logout'
        Input = 'Authorization="Bearer abc"（非法 Bearer Token）'
        ExpectStatus = 403
        Method = 'POST'; Path = '/api/users/logout'; NoBody = $true
        Headers = @{ Authorization = 'Bearer abc' }
    }
    Run-StatelessCase @{
        Id = 'TC-A37'; Phase = 'A'; Api = 'POST /api/users/logout'
        Input = 'Authorization="abc"（缺少 Bearer 前缀）'
        ExpectStatus = 403
        Method = 'POST'; Path = '/api/users/logout'; NoBody = $true
        Headers = @{ Authorization = 'abc' }
    }
    Run-StatelessCase @{
        Id = 'TC-A38'; Phase = 'A'; Api = 'POST /api/users/logout'
        Input = "refreshToken='abc'（非法刷新令牌，但无 accessToken）"
        ExpectStatus = 403
        Method = 'POST'; Path = '/api/users/logout?refreshToken=abc'; NoBody = $true
    }

    # ---------- POST /api/users/forgot-password/send-code ----------
    Run-StatelessCase @{
        Id = 'TC-A39'; Phase = 'A'; Api = 'POST /api/users/forgot-password/send-code'
        Input = '{}（用户名与邮箱均缺失）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/forgot-password/send-code'; Body = @{}
    }
    Run-StatelessCase @{
        Id = 'TC-A40'; Phase = 'A'; Api = 'POST /api/users/forgot-password/send-code'
        Input = 'username=""（NotBlank 下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/forgot-password/send-code'
        Body = @{ username = ''; email = 'edge@example.com' }
    }
    Run-StatelessCase @{
        Id = 'TC-A41'; Phase = 'A'; Api = 'POST /api/users/forgot-password/send-code'
        Input = "email='bad'（邮箱格式下界）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/forgot-password/send-code'
        Body = @{ username = 'no_such_edge_user'; email = 'bad' }
    }
    Run-StatelessCase @{
        Id = 'TC-A42'; Phase = 'A'; Api = 'POST /api/users/forgot-password/send-code'
        Input = 'email=300 字符本地部分（@Email 上界探测）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/forgot-password/send-code'
        Body = @{ username = 'no_such_edge_user'; email = $email300 }
    }
    Run-StatelessCase @{
        Id = 'TC-A43'; Phase = 'A'; Api = 'POST /api/users/forgot-password/send-code'
        Input = '用户名不存在 + 合法邮箱（账号存在性下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户名或邮箱不正确'
        Method = 'POST'; Path = '/api/users/forgot-password/send-code'
        Body = @{ username = 'no_such_edge_user'; email = 'edge@example.com' }
    }
    Run-StatelessCase @{
        Id = 'TC-A44'; Phase = 'A'; Api = 'POST /api/users/forgot-password/send-code'
        Input = 'email=""（NotBlank 下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/forgot-password/send-code'
        Body = @{ username = 'no_such_edge_user'; email = '' }
    }
    Run-StatelessCase @{
        Id = 'TC-A45'; Phase = 'A'; Api = 'POST /api/users/forgot-password/send-code'
        Input = '{（JSON 截断）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '请求体格式错误'
        Method = 'POST'; Path = '/api/users/forgot-password/send-code'; RawBody = '{'
    }

    # ---------- POST /api/users/forgot-password ----------
    Run-StatelessCase @{
        Id = 'TC-A46'; Phase = 'A'; Api = 'POST /api/users/forgot-password'
        Input = '{}（用户名、验证码、新密码均缺失）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/forgot-password'; Body = @{}
    }
    Run-StatelessCase @{
        Id = 'TC-A47'; Phase = 'A'; Api = 'POST /api/users/forgot-password'
        Input = "newPassword='Ab1!abc'（DTO 下界 8 的下界-1：7 字符）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/forgot-password'
        Body = @{ username = 'no_such_edge_user'; code = '000000'; newPassword = 'Ab1!abc' }
    }
    Run-StatelessCase @{
        Id = 'TC-A48'; Phase = 'A'; Api = 'POST /api/users/forgot-password'
        Input = 'newPassword=21 字符（DTO 上界 20 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/forgot-password'
        Body = @{ username = 'no_such_edge_user'; code = '000000'; newPassword = $password21 }
    }
    Run-StatelessCase @{
        Id = 'TC-A49'; Phase = 'A'; Api = 'POST /api/users/forgot-password'
        Input = 'code=""（NotBlank 下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/users/forgot-password'
        Body = @{ username = 'no_such_edge_user'; code = ''; newPassword = 'Strong#2026X' }
    }
    Run-StatelessCase @{
        Id = 'TC-A50'; Phase = 'A'; Api = 'POST /api/users/forgot-password'
        Input = "code='000000'（错误验证码，验证码校验边界）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '验证码错误或已过期'
        Method = 'POST'; Path = '/api/users/forgot-password'
        Body = @{ username = 'no_such_edge_user'; code = '000000'; newPassword = 'Strong#2026X' }
    }
    Run-StatelessCase @{
        Id = 'TC-A51'; Phase = 'A'; Api = 'POST /api/users/forgot-password'
        Input = "newPassword='abcdefgh'（服务端复杂度：缺大写字母）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '密码必须包含至少一个大写字母'
        Method = 'POST'; Path = '/api/users/forgot-password'
        Body = @{ username = 'no_such_edge_user'; code = '000000'; newPassword = 'abcdefgh' }
    }
    Run-StatelessCase @{
        Id = 'TC-A52'; Phase = 'A'; Api = 'POST /api/users/forgot-password'
        Input = 'code=1000 字符（验证码长度上界探测）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '验证码错误或已过期'
        Method = 'POST'; Path = '/api/users/forgot-password'
        Body = @{ username = 'no_such_edge_user'; code = $longCode; newPassword = 'Strong#2026X' }
    }

    # ---------- 用户查询：路径/查询参数边界 ----------
    Run-StatelessCase @{
        Id = 'TC-A53'; Phase = 'A'; Api = 'GET /api/users/{userId}'
        Input = 'userId=0（@Positive 下界：0）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户ID无效'
        Path = '/api/users/0'
    }
    Run-StatelessCase @{
        Id = 'TC-A54'; Phase = 'A'; Api = 'GET /api/users/{userId}'
        Input = 'userId=-1（@Positive 下界-1：负数）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户ID无效'
        Path = '/api/users/-1'
    }
    Run-StatelessCase @{
        Id = 'TC-A55'; Phase = 'A'; Api = 'GET /api/users/{userId}'
        Input = "userId='abc'（类型非法，非 Long）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = "参数 'userId'"
        Path = '/api/users/abc'
    }
    Run-StatelessCase @{
        Id = 'TC-A56'; Phase = 'A'; Api = 'GET /api/users/{userId}'
        Input = 'userId=9223372036854775808（Long 上界+1，溢出）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = "参数 'userId'"
        Path = '/api/users/9223372036854775808'
    }
    Run-StatelessCase @{
        Id = 'TC-A57'; Phase = 'A'; Api = 'GET /api/users/{userId}'
        Input = 'userId=999999999（不存在的合法 ID）'
        ExpectStatus = 404; ExpectCode = 404; ExpectMsg = '用户不存在'
        Path = '/api/users/999999999'
    }
    Run-StatelessCase @{
        Id = 'TC-A58'; Phase = 'A'; Api = 'GET /api/users/username/{username}'
        Input = "username='no_such_edge_user'（不存在的用户名）"
        ExpectStatus = 404; ExpectCode = 404; ExpectMsg = '用户不存在'
        Path = '/api/users/username/no_such_edge_user'
    }
    Run-StatelessCase @{
        Id = 'TC-A59'; Phase = 'A'; Api = 'GET /api/users/public/{publicId}/profile'
        Input = 'publicId=32 字符随机值（不存在的公开标识）'
        ExpectStatus = 404; ExpectCode = 404; ExpectMsg = '用户不存在'
        Path = '/api/users/public/edgepublicid0000000000000000000/profile'
    }
    Run-StatelessCase @{
        Id = 'TC-A60'; Phase = 'A'; Api = 'GET /api/users/search'
        Input = 'keyword=""（NotBlank 下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '搜索关键词不能为空'
        Path = '/api/users/search?keyword='
    }
    Run-StatelessCase @{
        Id = 'TC-A61'; Phase = 'A'; Api = 'GET /api/users/search'
        Input = 'page=-1（分页下界-1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '页码不能为负数'
        Path = '/api/users/search?keyword=admin&page=-1'
    }
    Run-StatelessCase @{
        Id = 'TC-A62'; Phase = 'A'; Api = 'GET /api/users/search'
        Input = 'size=0（每页数量下界 1 的下界-1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '每页大小必须在1-100之间'
        Path = '/api/users/search?keyword=admin&size=0'
    }
    Run-StatelessCase @{
        Id = 'TC-A63'; Phase = 'A'; Api = 'GET /api/users/search'
        Input = 'size=101（每页数量上界 100 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '每页大小必须在1-100之间'
        Path = '/api/users/search?keyword=admin&size=101'
    }
    Run-StatelessCase @{
        Id = 'TC-A64'; Phase = 'A'; Api = 'GET /api/users/search'
        Input = "page='abc'（整数参数类型非法）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = "参数 'page'"
        Path = '/api/users/search?keyword=admin&page=abc'
    }
    Run-StatelessCase @{
        Id = 'TC-A65'; Phase = 'A'; Api = 'GET /api/users/search'
        Input = 'keyword=1001 字符（无最大长度约束的上界探测）'
        ExpectStatus = 200; ExpectCode = 200
        Path = "/api/users/search?keyword=$keyword1001"
    }
    Run-StatelessCase @{
        Id = 'TC-A66'; Phase = 'A'; Api = 'GET /api/users/me'
        Input = '无 Token（未认证下界）'
        ExpectStatus = 403; ExpectCode = 403; ExpectMsg = '请先登录'
        Path = '/api/users/me'
    }
    Run-StatelessCase @{
        Id = 'TC-A67'; Phase = 'A'; Api = 'GET /api/users'
        Input = '无 Token（管理员接口权限下界）'
        ExpectStatus = 403
        Path = '/api/users'
    }
    Run-StatelessCase @{
        Id = 'TC-A68'; Phase = 'A'; Api = 'GET /api/users/stats/active'
        Input = '无 Token（管理员接口权限下界）'
        ExpectStatus = 403
        Path = '/api/users/stats/active'
    }
    Run-StatelessCase @{
        Id = 'TC-A69'; Phase = 'A'; Api = 'GET /api/users/stats/recently-active'
        Input = 'limit=0（数量下界 1 的下界-1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '限制数量必须在1-50之间'
        Path = '/api/users/stats/recently-active?limit=0'
    }
    Run-StatelessCase @{
        Id = 'TC-A70'; Phase = 'A'; Api = 'GET /api/users/stats/recently-active'
        Input = 'limit=51（数量上界 50 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '限制数量必须在1-50之间'
        Path = '/api/users/stats/recently-active?limit=51'
    }
    Run-StatelessCase @{
        Id = 'TC-A71'; Phase = 'A'; Api = 'GET /api/users/stats/recently-active'
        Input = "limit='abc'（整数参数类型非法）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = "参数 'limit'"
        Path = '/api/users/stats/recently-active?limit=abc'
    }
    Run-StatelessCase @{
        Id = 'TC-A72'; Phase = 'A'; Api = 'GET /api/users/search'
        Input = 'size=-1（每页数量下界 1 的下界-2：负数）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '每页大小必须在1-100之间'
        Path = '/api/users/search?keyword=admin&size=-1'
    }

    # ---------- 其他公开接口的输入边界（文章/标签查询） ----------
    Run-StatelessCase @{
        Id = 'TC-A73'; Phase = 'A'; Api = 'GET /api/articles'
        Input = 'page=-1（分页下界-1）'
        ExpectStatus = 400; ExpectCode = 400
        Path = '/api/articles?page=-1'
    }
    Run-StatelessCase @{
        Id = 'TC-A74'; Phase = 'A'; Api = 'GET /api/articles'
        Input = 'size=0（每页数量下界 1 的下界-1）'
        ExpectStatus = 400; ExpectCode = 400
        Path = '/api/articles?size=0'
    }
    Run-StatelessCase @{
        Id = 'TC-A75'; Phase = 'A'; Api = 'GET /api/articles'
        Input = 'size=101（每页数量上界 100 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400
        Path = '/api/articles?size=101'
    }
    Run-StatelessCase @{
        Id = 'TC-A76'; Phase = 'A'; Api = 'GET /api/articles'
        Input = 'sortBy=bad$field（排序字段合法字符集外）'
        ExpectStatus = 400; ExpectCode = 400
        Path = '/api/articles?sortBy=bad%24field'
    }
    Run-StatelessCase @{
        Id = 'TC-A77'; Phase = 'A'; Api = 'GET /api/articles'
        Input = 'sortDirection=up（排序方向枚举外）'
        ExpectStatus = 400; ExpectCode = 400
        Path = '/api/articles?sortDirection=up'
    }
    Run-StatelessCase @{
        Id = 'TC-A78'; Phase = 'A'; Api = 'GET /api/articles/{articleId}'
        Input = 'articleId=0（@Positive 下界：0）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '文章ID无效'
        Path = '/api/articles/0'
    }
    Run-StatelessCase @{
        Id = 'TC-A79'; Phase = 'A'; Api = 'GET /api/articles/{articleId}'
        Input = "articleId='abc'（类型非法，非 Long）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = "参数 'articleId'"
        Path = '/api/articles/abc'
    }
    Run-StatelessCase @{
        Id = 'TC-A80'; Phase = 'A'; Api = 'GET /api/articles/{articleId}'
        Input = 'articleId=999999999（不存在的合法 ID）'
        ExpectStatus = 404; ExpectCode = 404; ExpectMsg = '文章不存在'
        Path = '/api/articles/999999999'
    }
    Run-StatelessCase @{
        Id = 'TC-A81'; Phase = 'A'; Api = 'GET /api/articles/search'
        Input = 'keyword=""（NotBlank 下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '搜索关键词不能为空'
        Path = '/api/articles/search?keyword='
    }
    Run-StatelessCase @{
        Id = 'TC-A82'; Phase = 'A'; Api = 'GET /api/articles/search'
        Input = 'keyword=101 字符（长度上界 100 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '搜索关键词长度不能超过100个字符'
        Path = '/api/articles/search?keyword=' + ('k' * 101)
    }
    Run-StatelessCase @{
        Id = 'TC-A83'; Phase = 'A'; Api = 'GET /api/tags/{tagId}'
        Input = 'tagId=0（@Positive 下界：0）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '标签ID无效'
        Path = '/api/tags/0'
    }
    Run-StatelessCase @{
        Id = 'TC-A84'; Phase = 'A'; Api = 'GET /api/tags/{tagId}'
        Input = "tagId='abc'（类型非法，非 Long）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = "参数 'tagId'"
        Path = '/api/tags/abc'
    }
    Run-StatelessCase @{
        Id = 'TC-A85'; Phase = 'A'; Api = 'GET /api/tags/{tagId}'
        Input = 'tagId=999999999（不存在的合法 ID）'
        ExpectStatus = 404; ExpectCode = 404; ExpectMsg = '标签不存在'
        Path = '/api/tags/999999999'
    }
}

# ==================== 阶段 C：其他业务接口输入边界（认证态、仅校验失败） ====================

function Invoke-CrossModulePhase {
    Write-Log ''
    Write-Log '==================== 阶段 C：其他业务输入边界（不产生数据） ====================' -ForegroundColor Magenta
    Write-Log '使用阶段 B 的有效管理员 Token，仅覆盖必填/长度/枚举/路径边界；所有用例在校验或业务前置检查处失败，不会写入数据。' -ForegroundColor DarkGray

    Run-Case @{
        Id = 'TC-C01'; Phase = 'C'; Api = 'POST /api/articles'
        Input = 'title=4 字符（最小长度 5 的下界-1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/articles'; Auth = 'user'
        Body = @{ title = 'abc' + 'd'; content = ('c' * 20) }
    }

    Run-Case @{
        Id = 'TC-C02'; Phase = 'C'; Api = 'POST /api/articles'
        Input = 'title=101 字符（最大长度 100 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/articles'; Auth = 'user'
        Body = @{ title = ('t' * 101); content = ('c' * 20) }
    }

    Run-Case @{
        Id = 'TC-C03'; Phase = 'C'; Api = 'POST /api/articles'
        Input = 'content=19 字符（最小长度 20 的下界-1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/articles'; Auth = 'user'
        Body = @{ title = 'title-ok'; content = ('c' * 19) }
    }

    Run-Case @{
        Id = 'TC-C04'; Phase = 'C'; Api = 'POST /api/articles'
        Input = 'summary=201 字符（最大长度 200 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/articles'; Auth = 'user'
        Body = @{ title = 'title-ok'; content = ('c' * 20); summary = ('s' * 201) }
    }

    Run-Case @{
        Id = 'TC-C05'; Phase = 'C'; Api = 'POST /api/articles'
        Input = "status='PUBLISHEDX'（文章状态枚举越界）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '请求体格式错误'
        Method = 'POST'; Path = '/api/articles'; Auth = 'user'
        Body = @{ title = 'title-ok'; content = ('c' * 20); status = 'PUBLISHEDX' }
    }

    Run-Case @{
        Id = 'TC-C06'; Phase = 'C'; Api = 'POST /api/comments/article/{articleId}'
        Input = 'articleId=0（@Positive 下界：0）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '文章ID无效'
        Method = 'POST'; Path = '/api/comments/article/0'; Auth = 'user'
        Body = @{ content = 'ok' }
    }

    Run-Case @{
        Id = 'TC-C07'; Phase = 'C'; Api = 'POST /api/comments/article/{articleId}'
        Input = 'content=""（NotBlank 下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/comments/article/1'; Auth = 'user'
        Body = @{ content = '' }
    }

    Run-Case @{
        Id = 'TC-C08'; Phase = 'C'; Api = 'POST /api/tags'
        Input = 'name=""（NotBlank 下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/tags'; Auth = 'user'
        Body = @{ name = '' }
    }

    Run-Case @{
        Id = 'TC-C09'; Phase = 'C'; Api = 'POST /api/tags'
        Input = 'name=31 字符（最大长度 30 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/tags'; Auth = 'user'
        Body = @{ name = ('t' * 31) }
    }

    Run-Case @{
        Id = 'TC-C10'; Phase = 'C'; Api = 'PUT /api/tags/{tagId}'
        Input = 'tagId=0（@Positive 下界：0）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '标签ID无效'
        Method = 'PUT'; Path = '/api/tags/0'; Auth = 'user'
        Body = @{ name = 'x' }
    }

    Run-Case @{
        Id = 'TC-C11'; Phase = 'C'; Api = 'POST /api/categories'
        Input = "name='a'（最小长度 2 的下界-1：1 字符）"
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/categories'; Auth = 'user'
        Body = @{ name = 'a' }
    }

    Run-Case @{
        Id = 'TC-C12'; Phase = 'C'; Api = 'POST /api/categories'
        Input = 'name=21 字符（最大长度 20 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/categories'; Auth = 'user'
        Body = @{ name = ('n' * 21) }
    }

    Run-Case @{
        Id = 'TC-C13'; Phase = 'C'; Api = 'GET /api/categories'
        Input = 'page=-1（管理员已登录，分页下界-1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '页码不能为负数'
        Path = '/api/categories?page=-1'; Auth = 'user'
    }

    Run-Case @{
        Id = 'TC-C14'; Phase = 'C'; Api = 'POST /api/notifications/read-batch'
        Input = '{}（ids 缺失，空集合下界）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = 'ids 不能为空'
        Method = 'POST'; Path = '/api/notifications/read-batch'; Auth = 'user'
        Body = @{}
    }

    Run-Case @{
        Id = 'TC-C15'; Phase = 'C'; Api = 'POST /api/notifications/{id}/read'
        Input = 'id=0（@Positive 下界：0）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '通知ID无效'
        Method = 'POST'; Path = '/api/notifications/0/read'; Auth = 'user'; NoBody = $true
    }

    Run-Case @{
        Id = 'TC-C16'; Phase = 'C'; Api = 'POST /api/files/upload-base64'
        Input = '{}（base64Data 与 fileName 均缺失）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
        Method = 'POST'; Path = '/api/files/upload-base64'; Auth = 'user'
        Body = @{}
    }

    Run-Case @{
        Id = 'TC-C17'; Phase = 'C'; Api = 'GET /api/comments/article/{articleId}'
        Input = 'articleId=0（@Positive 下界：0）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '文章ID无效'
        Path = '/api/comments/article/0'; Auth = 'user'
    }

    Run-Case @{
        Id = 'TC-C18'; Phase = 'C'; Api = 'GET /api/comments/article/{articleId}'
        Input = 'size=101（每页数量上界 100 的上界+1）'
        ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '每页大小必须在1-100之间'
        Path = '/api/comments/article/1?size=101'; Auth = 'user'
    }
}

# ==================== 阶段 B：Happy Path 虚拟账户 ====================

function Invoke-HappyPathPhase {
    Write-Log ''
    Write-Log '==================== 阶段 B：Happy Path 虚拟账户 ====================' -ForegroundColor Magenta
    Write-Log '按 Happy Path 创建 1 个可登录虚拟账户（ADMIN，便于覆盖管理端接口并在结束时自删除）...' -ForegroundColor Yellow

    $stamp = Get-Date -Format 'MMddHHmmss'
    $random = Get-Random -Minimum 100 -Maximum 999
    $script:Ctx.Username = "edge_$stamp$random"
    $script:Ctx.Email = "$($script:Ctx.Username)@example.com"
    $script:Ctx.Password = 'Edge#Test2026'
    $script:Ctx.Deleted = $false

    Write-Log ("  虚拟账户：username={0} / email={1}" -f $script:Ctx.Username, $script:Ctx.Email) -ForegroundColor DarkGray

    try {
        Run-Case @{
            Id = 'TC-B01'; Phase = 'B'; Api = 'POST /api/users/register'
            Input = '合法用户名/邮箱/强密码/role=ADMIN（Happy Path 基准）'
            ExpectStatus = 200; ExpectCode = 200; ExpectMsg = '注册成功'
            Method = 'POST'; Path = '/api/users/register'
            Body = @{
                username    = $script:Ctx.Username
                email       = $script:Ctx.Email
                password    = $script:Ctx.Password
                displayName = '边界测试虚拟账户'
                role        = 'ADMIN'
            }
            After = {
                param($r)
                if ($null -ne $r.Json -and $null -ne $r.Json.data) {
                    $script:Ctx.UserId = [int64]$r.Json.data.id
                    $script:Ctx.PublicId = [string]$r.Json.data.publicId
                }
            }
        }

        if ($null -eq $script:Ctx.UserId) {
            throw '虚拟账户创建失败，无法继续阶段 B 测试。'
        }

        Run-Case @{
            Id = 'TC-B02'; Phase = 'B'; Api = 'POST /api/users/login'
            Input = '已注册用户名 + 正确密码（登录 Happy Path）'
            ExpectStatus = 200; ExpectCode = 200; ExpectMsg = '登录成功'
            Method = 'POST'; Path = '/api/users/login'
            Body = @{ username = $script:Ctx.Username; password = $script:Ctx.Password; rememberMe = $false }
            After = {
                param($r)
                if ($null -ne $r.Json -and $null -ne $r.Json.data) {
                    $script:Ctx.AccessToken = [string]$r.Json.data.accessToken
                    $script:Ctx.RefreshToken = [string]$r.Json.data.refreshToken
                }
            }
        }

        Run-Case @{
            Id = 'TC-B03'; Phase = 'B'; Api = 'POST /api/users/login'
            Input = '已注册邮箱 + 正确密码（登录标识上界：邮箱）'
            ExpectStatus = 200; ExpectCode = 200; ExpectMsg = '登录成功'
            Method = 'POST'; Path = '/api/users/login'
            Body = @{ username = $script:Ctx.Email; password = $script:Ctx.Password; rememberMe = $false }
        }

        Run-Case @{
            Id = 'TC-B04'; Phase = 'B'; Api = 'POST /api/users/login'
            Input = 'rememberMe=true（布尔上界：签发 168h 长效 token）'
            ExpectStatus = 200; ExpectCode = 200; ExpectMsg = '登录成功'
            Method = 'POST'; Path = '/api/users/login'
            Body = @{ username = $script:Ctx.Username; password = $script:Ctx.Password; rememberMe = $true }
            Check = {
                param($r)
                ($null -ne $r.Json -and $null -ne $r.Json.data -and [int64]$r.Json.data.expiresIn -eq 604800000)
            }
        }

        Run-Case @{
            Id = 'TC-B05'; Phase = 'B'; Api = 'GET /api/users/me'
            Input = '有效 Token（认证态身份下界）'
            ExpectStatus = 200; ExpectCode = 200
            Path = '/api/users/me'; Auth = 'user'
            Check = { param($r) ($null -ne $r.Json -and $null -ne $r.Json.data -and $r.Json.data.username -eq $script:Ctx.Username) }
        }

        Run-Case @{
            Id = 'TC-B06'; Phase = 'B'; Api = 'GET /api/users/{userId}'
            Input = '管理员 Token + 自身合法 ID（ID 上界有效值）'
            ExpectStatus = 200; ExpectCode = 200
            Path = "/api/users/$($script:Ctx.UserId)"; Auth = 'user'
        }

        Run-Case @{
            Id = 'TC-B07'; Phase = 'B'; Api = 'GET /api/users/username/{username}'
            Input = '已注册用户名（用户名路径参数有效值）'
            ExpectStatus = 200; ExpectCode = 200
            Path = "/api/users/username/$($script:Ctx.Username)"
        }

        Run-Case @{
            Id = 'TC-B08'; Phase = 'B'; Api = 'GET /api/users'
            Input = 'page=-1（管理员已登录，分页下界-1）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '页码不能为负数'
            Path = '/api/users?page=-1'; Auth = 'user'
        }

        Run-Case @{
            Id = 'TC-B09'; Phase = 'B'; Api = 'GET /api/users'
            Input = 'size=101（管理员已登录，每页上界+1）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '每页大小必须在1-100之间'
            Path = '/api/users?size=101'; Auth = 'user'
        }

        Run-Case @{
            Id = 'TC-B10'; Phase = 'B'; Api = 'GET /api/users'
            Input = "size='abc'（管理员已登录，整数参数类型非法）"
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = "参数 'size'"
            Path = '/api/users?size=abc'; Auth = 'user'
        }

        Run-Case @{
            Id = 'TC-B11'; Phase = 'B'; Api = 'GET /api/users/stats/recently-active'
            Input = 'limit=0（管理员已登录，数量下界-1）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '限制数量必须在1-50之间'
            Path = '/api/users/stats/recently-active?limit=0'; Auth = 'user'
        }

        Run-Case @{
            Id = 'TC-B12'; Phase = 'B'; Api = 'GET /api/users/stats/recently-active'
            Input = 'limit=51（管理员已登录，数量上界+1）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '限制数量必须在1-50之间'
            Path = '/api/users/stats/recently-active?limit=51'; Auth = 'user'
        }

        Run-Case @{
            Id = 'TC-B13'; Phase = 'B'; Api = 'GET /api/users/stats/recently-active'
            Input = 'limit=50（管理员已登录，数量上界有效值）'
            ExpectStatus = 200; ExpectCode = 200
            Path = '/api/users/stats/recently-active?limit=50'; Auth = 'user'
        }

        Run-Case @{
            Id = 'TC-B14'; Phase = 'B'; Api = 'PUT /api/users/me'
            Input = 'displayName=51 字符（长度上界+1）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
            Method = 'PUT'; Path = '/api/users/me'; Auth = 'user'
            Body = @{ displayName = ('名' * 51) }
            Check = { param($r) ($null -ne $r.Json -and $null -ne $r.Json.data -and [string]$r.Json.data.displayName -eq '显示名称不能超过50个字符') }
        }

        Run-Case @{
            Id = 'TC-B15'; Phase = 'B'; Api = 'PUT /api/users/me'
            Input = 'bio=201 字符（长度上界 200 的上界+1）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
            Method = 'PUT'; Path = '/api/users/me'; Auth = 'user'
            Body = @{ bio = ('b' * 201) }
            Check = { param($r) ($null -ne $r.Json -and $null -ne $r.Json.data -and [string]$r.Json.data.bio -eq '个人简介不能超过200个字符') }
        }

        Run-Case @{
            Id = 'TC-B16'; Phase = 'B'; Api = 'PUT /api/users/me'
            Input = 'displayName=50 字符（长度上界有效值）'
            ExpectStatus = 200; ExpectCode = 200; ExpectMsg = '更新成功'
            Method = 'PUT'; Path = '/api/users/me'; Auth = 'user'
            Body = @{ displayName = ('名' * 50) }
        }

        Run-Case @{
            Id = 'TC-B17'; Phase = 'B'; Api = 'POST /api/users/me/change-password'
            Input = "newPassword='Ab1!abc'（DTO 通过、服务端最小长度 8 的下界-1）"
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '密码长度至少为8个字符'
            Method = 'POST'; Path = '/api/users/me/change-password'; Auth = 'user'
            Body = @{ oldPassword = $script:Ctx.Password; newPassword = 'Ab1!abc' }
        }

        Run-Case @{
            Id = 'TC-B18'; Phase = 'B'; Api = 'POST /api/users/me/change-password'
            Input = 'oldPassword=""（NotBlank 下界）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '参数验证失败'
            Method = 'POST'; Path = '/api/users/me/change-password'; Auth = 'user'
            Body = @{ oldPassword = ''; newPassword = 'Strong#2026X' }
            Check = { param($r) ($null -ne $r.Json -and $null -ne $r.Json.data -and [string]$r.Json.data.oldPassword -eq '原密码不能为空') }
        }

        Run-Case @{
            Id = 'TC-B19'; Phase = 'B'; Api = 'POST /api/users/me/change-password'
            Input = 'oldPassword 错误 + 合法新密码（旧密码校验边界）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '原密码错误'
            Method = 'POST'; Path = '/api/users/me/change-password'; Auth = 'user'
            Body = @{ oldPassword = 'Wrong#9999'; newPassword = 'Strong#2026X' }
        }

        Run-Case @{
            Id = 'TC-B20'; Phase = 'B'; Api = 'POST /api/users/me/change-password'
            Input = '新密码与原密码相同（相等边界）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '新密码不能与原密码相同'
            Method = 'POST'; Path = '/api/users/me/change-password'; Auth = 'user'
            Body = @{ oldPassword = $script:Ctx.Password; newPassword = $script:Ctx.Password }
        }

        Run-Case @{
            Id = 'TC-B21'; Phase = 'B'; Api = 'POST /api/users/{userId}/change-password'
            Input = 'userId=0（@Positive 下界：0）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户ID无效'
            Method = 'POST'; Path = '/api/users/0/change-password'; Auth = 'user'
            Body = @{ oldPassword = $script:Ctx.Password; newPassword = 'Strong#2026X' }
        }

        Run-Case @{
            Id = 'TC-B22'; Phase = 'B'; Api = 'DELETE /api/users/{userId}'
            Input = "softDelete='maybe'（布尔参数非法值）"
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = "参数 'softDelete'"
            Method = 'DELETE'; Path = "/api/users/$($script:Ctx.UserId)?softDelete=maybe"; Auth = 'user'; NoBody = $true
        }

        Run-Case @{
            Id = 'TC-B23'; Phase = 'B'; Api = 'POST /api/users/register'
            Input = '重复用户名（唯一性上界：已存在账号）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户名已存在'
            Method = 'POST'; Path = '/api/users/register'
            Body = @{ username = $script:Ctx.Username; email = "dup_$stamp@example.com"; password = $script:Ctx.Password }
        }

        Run-Case @{
            Id = 'TC-B24'; Phase = 'B'; Api = 'POST /api/users/register'
            Input = '重复邮箱（唯一性上界：已存在邮箱）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '邮箱已被注册'
            Method = 'POST'; Path = '/api/users/register'
            Body = @{ username = "x_$stamp"; email = $script:Ctx.Email; password = $script:Ctx.Password }
        }

        Run-Case @{
            Id = 'TC-B25'; Phase = 'B'; Api = 'POST /api/users/refresh'
            Input = '有效 refreshToken（刷新令牌有效值）'
            ExpectStatus = 200; ExpectCode = 200; ExpectMsg = 'Token刷新成功'
            Method = 'POST'; Path = "/api/users/refresh?refreshToken=$($script:Ctx.RefreshToken)"; NoBody = $true
        }

        Run-Case @{
            Id = 'TC-B26'; Phase = 'B'; Api = 'POST /api/users/logout'
            Input = '有效 accessToken + refreshToken（登出 Happy Path）'
            ExpectStatus = 200; ExpectCode = 200; ExpectMsg = '登出成功'
            Method = 'POST'; Path = "/api/users/logout?refreshToken=$($script:Ctx.RefreshToken)"
            Headers = @{ Authorization = "Bearer $($script:Ctx.AccessToken)" }; NoBody = $true
        }

        Run-Case @{
            Id = 'TC-B27'; Phase = 'B'; Api = 'GET /api/users/me'
            Input = '登出后复用旧 accessToken（黑名单边界）'
            ExpectStatus = 403; ExpectCode = 403; ExpectMsg = '请先登录'
            Path = '/api/users/me'; Auth = 'user'
        }

        Run-Case @{
            Id = 'TC-B28'; Phase = 'B'; Api = 'POST /api/users/refresh'
            Input = '登出后复用旧 refreshToken（黑名单边界）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '刷新令牌已失效'
            Method = 'POST'; Path = "/api/users/refresh?refreshToken=$($script:Ctx.RefreshToken)"; NoBody = $true
        }

        Run-Case @{
            Id = 'TC-B29'; Phase = 'B'; Api = 'POST /api/users/login'
            Input = '重新登录（确认密码未被异常修改，登录有效值）'
            ExpectStatus = 200; ExpectCode = 200; ExpectMsg = '登录成功'
            Method = 'POST'; Path = '/api/users/login'
            Body = @{ username = $script:Ctx.Username; password = $script:Ctx.Password; rememberMe = $false }
            After = {
                param($r)
                if ($null -ne $r.Json -and $null -ne $r.Json.data) {
                    $script:Ctx.AccessToken = [string]$r.Json.data.accessToken
                    $script:Ctx.RefreshToken = [string]$r.Json.data.refreshToken
                }
            }
        }

        Invoke-CrossModulePhase

        Run-Case @{
            Id = 'TC-B30'; Phase = 'B'; Api = 'DELETE /api/users/{userId}'
            Input = 'softDelete=false（测试结束立即硬删除虚拟账户）'
            ExpectStatus = 200; ExpectCode = 200; ExpectMsg = '用户已删除'
            Method = 'DELETE'; Path = "/api/users/$($script:Ctx.UserId)?softDelete=false"; Auth = 'user'; NoBody = $true
            After = {
                param($r)
                if ($r.StatusCode -eq 200) { $script:Ctx.Deleted = $true }
            }
        }

        if (-not $script:Ctx.Deleted) {
            Remove-VirtualAccountDirectly
        } else {
            Write-Log ("  清理确认：虚拟账户 id={0} 已通过删除接口移除。" -f $script:Ctx.UserId) -ForegroundColor Green
        }

        Run-Case @{
            Id = 'TC-B31'; Phase = 'B'; Api = 'POST /api/users/login'
            Input = '已删除账户再次登录（删除后账号不存在）'
            ExpectStatus = 400; ExpectCode = 400; ExpectMsg = '用户名或密码错误'
            Method = 'POST'; Path = '/api/users/login'
            Body = @{ username = $script:Ctx.Username; password = $script:Ctx.Password }
        }
    } finally {
        if (-not $script:Ctx.Deleted -and $null -ne $script:Ctx.UserId) {
            Remove-VirtualAccountDirectly
        }
    }
}

# ==================== 主流程 ====================

function Print-Banner {
    Write-Log ''
    Write-Log '============================================================' -ForegroundColor Magenta
    Write-Log ' 个人博客 · 用户输入边界测试（Docker 容器环境）' -ForegroundColor Magenta
    Write-Log (" 目标地址：{0}" -f $script:BaseUrl) -ForegroundColor Magenta
    Write-Log ' 阶段 A：无状态认证/校验；阶段 B：Happy Path 虚拟账户（测试后立即删除）' -ForegroundColor Magenta
    Write-Log '============================================================' -ForegroundColor Magenta
    if (-not [string]::IsNullOrWhiteSpace($script:LogPath)) {
        Write-Log (" 日志文件：{0}" -f $script:LogPath) -ForegroundColor DarkGray
    }
}

function Invoke-TestSuite {
    Print-Banner
    Write-Log '等待应用就绪...' -ForegroundColor Yellow
    [void](Wait-BlogReady -TimeoutSeconds $StartupTimeoutSeconds)

    Invoke-StatelessPhase

    if (-not [string]::IsNullOrWhiteSpace($OnlyId)) {
        Write-Log ''
        Write-Log ("仅执行了阶段 A 用例 {0}，跳过阶段 B。" -f $OnlyId) -ForegroundColor Yellow
    } else {
        Invoke-HappyPathPhase
    }

    $failed = @($script:Results | Where-Object { -not $_.Pass })
    Write-Log ''
    Write-Log '==================== 测试汇总 ====================' -ForegroundColor Magenta
    Write-Log ("用例总数：{0}；通过：{1}；失败：{2}" -f `
            $script:Results.Count, ($script:Results.Count - $failed.Count), $failed.Count)
    if ($failed.Count -gt 0) {
        Write-Log '失败用例：' -ForegroundColor Red
        foreach ($item in $failed) {
            Write-Log ("  - {0} {1}" -f $item.Id, $item.Api) -ForegroundColor Red
        }
        $script:ExitCode = 1
    } else {
        Write-Log '全部用例通过。' -ForegroundColor Green
        $script:ExitCode = 0
    }
}

try {
    switch ($Action) {
        'Up' {
            Start-Stack
        }
        'Down' {
            Stop-Stack
        }
        'Status' {
            Assert-DockerReady
            Write-Log (Invoke-ComposeCapture -Arguments @('ps'))
            try {
                $health = Invoke-Api -Method GET -Path '/actuator/health'
                Write-Log ("健康检查：HTTP {0} {1}" -f $health.StatusCode, $health.Text)
            } catch {
                Write-Log ("健康检查不可达：{0}" -f $_.Exception.Message) -ForegroundColor Yellow
            }
        }
        'Test' {
            Invoke-TestSuite
        }
        'Run' {
            Start-Stack
            Invoke-TestSuite
        }
    }
} catch {
    Write-Log ''
    Write-Log ("执行失败：{0}" -f $_.Exception.Message) -ForegroundColor Red
    $script:ExitCode = 2
} finally {
    if ($Action -eq 'Run' -and -not $KeepStack) {
        Stop-Stack
    } elseif ($Action -eq 'Run' -and $KeepStack) {
        Write-Log ''
        Write-Log '已保留容器栈（-KeepStack）。排查完成后可执行 -Action Down 清理。' -ForegroundColor Yellow
    }
    if ($null -ne $script:HttpClient) { $script:HttpClient.Dispose() }
}

exit $script:ExitCode
