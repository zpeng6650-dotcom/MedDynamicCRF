<#
.SYNOPSIS
    MedDynamicCRF 一键停止前后端服务脚本
.PARAMETER StopMongo
    传入 -StopMongo 时一并优雅关闭本机 mongod 进程（默认保留 MongoDB 运行）
#>
param(
    [switch]$StopMongo
)

$PidFile = Join-Path $PSScriptRoot ".run-pids.json"
$MongoshExe = if ($env:MONGOSH_EXE) { $env:MONGOSH_EXE } else { (Get-Command mongosh -ErrorAction SilentlyContinue).Source }

function Stop-ProcessByPort {
    param([int]$Port, [string]$Label)
    $conns = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    if ($conns) {
        $pids = $conns | Select-Object -ExpandProperty OwningProcess -Unique
        foreach ($p in $pids) {
            try {
                Stop-Process -Id $p -Force -ErrorAction Stop
                Write-Host "  已停止 $Label 占用端口 $Port 的进程 (PID=$p)" -ForegroundColor Green
            } catch {
                Write-Host "  停止进程 PID=$p 失败: $($_.Exception.Message)" -ForegroundColor Yellow
            }
        }
    } else {
        Write-Host "  $Label 端口 $Port 当前无监听进程。" -ForegroundColor DarkGray
    }
}

Write-Host "正在停止 MedDynamicCRF 前后端服务..." -ForegroundColor Cyan
Stop-ProcessByPort -Port 8080 -Label "后端 Spring Boot"
Stop-ProcessByPort -Port 5173 -Label "前端 Vite"

if (Test-Path $PidFile) {
    try {
        $data = Get-Content $PidFile -Raw | ConvertFrom-Json
        foreach ($key in @("backendPid", "frontendPid")) {
            $id = $data.$key
            if ($id) {
                Stop-Process -Id $id -Force -ErrorAction SilentlyContinue
            }
        }
    } catch {}
    Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
}

if ($StopMongo) {
    Write-Host "正在优雅关闭 MongoDB..." -ForegroundColor Yellow
    if ($MongoshExe -and (Test-Path $MongoshExe)) {
        & $MongoshExe "mongodb://127.0.0.1:27017/admin" --quiet --eval "db.shutdownServer()" 2>$null
    }
    Stop-Process -Name "mongod" -ErrorAction SilentlyContinue
    Write-Host "MongoDB 已停止。" -ForegroundColor Green
} else {
    Write-Host "提示：MongoDB 保持后台运行（如需一并关闭请执行 .\scripts\stop-all.ps1 -StopMongo）。" -ForegroundColor DarkGray
}
