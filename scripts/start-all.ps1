<#
.SYNOPSIS
    MedDynamicCRF 一键启动脚本（MongoDB 8.0.34 + Spring Boot 后端 8080 + Vue 3 前端 5173）
.DESCRIPTION
    适用于 Windows PowerShell 5.1，自动检测并拉起本机绿色版 MongoDB、后端与前端开发服务器。
#>
param(
    [switch]$SkipFrontendInstall
)

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent $PSScriptRoot
$BackendDir  = Join-Path $ProjectRoot "backend"
$FrontendDir = Join-Path $ProjectRoot "frontend"
$PidFile     = Join-Path $PSScriptRoot ".run-pids.json"

$MongodExe   = if ($env:MONGOD_EXE) { $env:MONGOD_EXE } else { (Get-Command mongod -ErrorAction SilentlyContinue).Source }
$MongodCfg   = if ($env:MONGOD_CFG) { $env:MONGOD_CFG } else { "" }
$MongoshExe  = if ($env:MONGOSH_EXE) { $env:MONGOSH_EXE } else { (Get-Command mongosh -ErrorAction SilentlyContinue).Source }
$JavaHomeDir = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { "" }
$MvnCmd      = if ($env:MVN_CMD) { $env:MVN_CMD } else { "mvn" }

function Test-PortOpen {
    param([string]$TargetHost, [int]$Port)
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect($TargetHost, $Port, $null, $null)
        $ok = $async.AsyncWaitHandle.WaitOne(500, $false)
        if ($ok -and $client.Connected) {
            $client.EndConnect($async)
            return $true
        }
        return $false
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

Write-Host "============================================================" -ForegroundColor Cyan
Write-Host "  MedDynamicCRF 医疗临床动态表单与 AI 辅助分析系统 一键启动" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan

# 1. 检测并启动本机绿色版 MongoDB 8.0.34
Write-Host "`n[1/3] 检查本机 MongoDB (127.0.0.1:27017)..." -ForegroundColor Yellow
if (Test-PortOpen -TargetHost "127.0.0.1" -Port 27017) {
    Write-Host "  MongoDB 已在 27017 端口运行。" -ForegroundColor Green
} else {
    if (-not $MongodExe -or -not (Test-Path $MongodExe)) {
        throw "未找到 MongoDB 可执行文件，请将其加入 PATH 或设置环境变量 MONGOD_EXE（示例：C:\MongoDB\bin\mongod.exe）"
    }
    Write-Host "  正在后台启动 MongoDB 8.0.34..." -ForegroundColor Yellow
    if ($MongodCfg -and (Test-Path $MongodCfg)) { Start-Process -FilePath $MongodExe -ArgumentList "--config `"$MongodCfg`"" -WindowStyle Hidden } else { Start-Process -FilePath $MongodExe -WindowStyle Hidden }
    $ready = $false
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Milliseconds 500
        if (Test-PortOpen -TargetHost "127.0.0.1" -Port 27017) {
            $ready = $true
            break
        }
    }
    if (-not $ready) {
        throw "MongoDB 启动超时，请检查 MongoDB 日志文件"
    }
    Write-Host "  MongoDB 启动成功！" -ForegroundColor Green
}

if ($MongoshExe -and (Test-Path $MongoshExe)) {
    $ping = & $MongoshExe "mongodb://127.0.0.1:27017/med_dynamic_crf" --quiet --eval "db.runCommand({ ping: 1 }).ok"
    Write-Host "  MongoDB Ping 校验结果: ok=$ping (数据库: med_dynamic_crf)" -ForegroundColor Green
}

$pids = @{ backendPid = $null; frontendPid = $null }

# 2. 启动后端 Spring Boot (8080)
Write-Host "`n[2/3] 检查并启动后端服务 (http://127.0.0.1:8080)..." -ForegroundColor Yellow
if (Test-PortOpen -TargetHost "127.0.0.1" -Port 8080) {
    Write-Host "  8080 端口已有服务运行，跳过重复启动。" -ForegroundColor Green
} else {
    $backendCmd = if ($JavaHomeDir) { "`$env:JAVA_HOME='$JavaHomeDir'; Set-Location '$BackendDir'; & '$MvnCmd' spring-boot:run" } else { "Set-Location '$BackendDir'; & '$MvnCmd' spring-boot:run" }
    $backendProc = Start-Process -FilePath "powershell.exe" -ArgumentList "-NoExit", "-Command", $backendCmd -PassThru
    $pids.backendPid = $backendProc.Id
    Write-Host "  后端启动窗口已打开 (PID=$($backendProc.Id))，等待 8080 就绪..." -ForegroundColor Yellow
}

# 3. 启动前端 Vite + Vue 3 (5173)
Write-Host "`n[3/3] 检查并启动前端服务 (http://localhost:5173)..." -ForegroundColor Yellow
$nodeModules = Join-Path $FrontendDir "node_modules"
if ((-not $SkipFrontendInstall) -and (-not (Test-Path $nodeModules))) {
    Write-Host "  首次运行，正在安装前端 npm 依赖..." -ForegroundColor Yellow
    Push-Location $FrontendDir
    npm install
    Pop-Location
}
if (Test-PortOpen -TargetHost "127.0.0.1" -Port 5173) {
    Write-Host "  5173 端口已有服务运行，跳过重复启动。" -ForegroundColor Green
} else {
    $frontendCmd = "Set-Location '$FrontendDir'; npm run dev"
    $frontendProc = Start-Process -FilePath "powershell.exe" -ArgumentList "-NoExit", "-Command", $frontendCmd -PassThru
    $pids.frontendPid = $frontendProc.Id
    Write-Host "  前端启动窗口已打开 (PID=$($frontendProc.Id))..." -ForegroundColor Yellow
}

$pids | ConvertTo-Json | Set-Content -Path $PidFile -Encoding UTF8

# 等待服务就绪提示
$backendReady = $false
for ($i = 0; $i -lt 60; $i++) {
    if (Test-PortOpen -TargetHost "127.0.0.1" -Port 8080) {
        $backendReady = $true
        break
    }
    Start-Sleep -Seconds 1
}

Write-Host "`n============================================================" -ForegroundColor Green
if ($backendReady) {
    Write-Host "  后端 API 已就绪: http://127.0.0.1:8080/api/templates" -ForegroundColor Green
} else {
    Write-Host "  后端仍在编译启动中，请观察后端终端窗口日志。" -ForegroundColor Yellow
}
Write-Host "  前端访问地址:    http://localhost:5173" -ForegroundColor Green
Write-Host "  停止服务脚本:    .\scripts\stop-all.ps1" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Green
