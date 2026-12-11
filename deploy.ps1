<#
.SYNOPSIS
    一条命令完成：打包 -> 上传 -> 重启 -> 验证

.DESCRIPTION
    mall-cloud 多模块项目的手工部署脚本（CI/CD 的手工版）。
    用法：
        .\deploy.ps1 -Module mall-ai -HostIP <server-ip>
        .\deploy.ps1 -Module mall-gateway -HostIP <server-ip> -NoBuild      # 跳过打包，只上传现有 jar
        .\deploy.ps1 -Module mall-product -HostIP <server-ip> -SkipRestart   # 只上传，不重启

.NOTES
    服务器上 sudo 需要密码，所以重启命令用 ssh -t 分配终端，会提示输入一次密码。
#>
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('mall-product', 'mall-order', 'mall-gateway', 'mall-ai')]
    [string]$Module,

    [Parameter(Mandatory = $true)]
    [string]$HostIP,

    [string]$User = 'deploy',
    [string]$RemoteJarDir = '/opt/app/jars',

    [switch]$NoBuild,        # 跳过 mvn package
    [switch]$SkipRestart,    # 只上传不重启

    [int]$ReadySeconds = 30  # 重启后等待多少秒再检查
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

function Write-Step($msg) { Write-Host "==> $msg" -ForegroundColor Cyan }
function Write-Ok($msg)   { Write-Host "    $msg" -ForegroundColor Green }
function Write-Bad($msg)  { Write-Host "    $msg" -ForegroundColor Red }

Write-Step "模块: $Module    目标: ${User}@${HostIP}"

# ---------- 1. 打包 ----------
if (-not $NoBuild) {
    Write-Step "Maven 打包中（首次可能 1-3 分钟）"
    Push-Location $root
    try {
        & mvn -pl $Module -am clean package -DskipTests -q
        if ($LASTEXITCODE -ne 0) { Write-Bad "打包失败，中止"; exit 1 }
    }
    finally { Pop-Location }
    Write-Ok "打包完成"
}
else {
    Write-Ok "跳过打包（-NoBuild）"
}

# ---------- 2. 找 jar ----------
$targetDir = Join-Path $root "$Module\target"
if (-not (Test-Path $targetDir)) { Write-Bad "目录不存在: $targetDir"; exit 1 }

$jar = Get-ChildItem -Path $targetDir -Filter '*.jar' |
       Where-Object { $_.Name -notlike '*.original' } |
       Sort-Object LastWriteTime -Descending |
       Select-Object -First 1

if (-not $jar) { Write-Bad "没找到 jar，先跑一次打包"; exit 1 }

$sizeMb = [math]::Round($jar.Length / 1MB, 1)
$ageMin = [math]::Round(((Get-Date) - $jar.LastWriteTime).TotalMinutes, 0)
Write-Ok ("产物: {0}  {1} MB  生成于 {2} 分钟前" -f $jar.Name, $sizeMb, $ageMin)

# ---------- 3. 上传 ----------
Write-Step "上传到 ${HostIP}:$RemoteJarDir"
& scp $jar.FullName "${User}@${HostIP}:$RemoteJarDir/"
if ($LASTEXITCODE -ne 0) { Write-Bad "上传失败"; exit 1 }
Write-Ok "上传完成"

if ($SkipRestart) {
    Write-Step "跳过重启（-SkipRestart）"
    exit 0
}

# ---------- 4. 重启 + 验证 ----------
Write-Step "重启 $Module 并等待 ${ReadySeconds}s"
# -t 分配伪终端，让服务器上的 sudo 能提示输入密码
& ssh -t "${User}@${HostIP}" "sudo systemctl restart $Module"

if ($LASTEXITCODE -ne 0) { Write-Bad "重启命令失败"; exit 1 }

Start-Sleep -Seconds $ReadySeconds

Write-Step "状态检查"
$status = & ssh "${User}@${HostIP}" "systemctl is-active $Module"
Write-Host "    is-active: $status"

$logTail = & ssh "${User}@${HostIP}" "tail -n 6 /opt/app/jars/$Module.log 2>/dev/null"
if ($logTail) {
    Write-Host "    日志尾部:" -ForegroundColor DarkGray
    $logTail | ForEach-Object { Write-Host "      $_" -ForegroundColor DarkGray }
}

if ($status -eq 'active') { Write-Ok "✅ $Module 部署成功" }
else { Write-Bad "❌ $Module 未激活，检查日志: ssh ${User}@${HostIP} 'tail -50 /opt/app/jars/$Module.log'" }
