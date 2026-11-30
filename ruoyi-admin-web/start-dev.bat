@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion
cd /d "%~dp0"

echo ============================================
echo   美甲接待系统 - 前端一键启动脚本
echo ============================================
echo.

rem 1. 检测 node
where node >nul 2>nul
if errorlevel 1 (
    echo [错误] 未检测到 Node.js，请先安装 Node.js 20+ 
    echo 下载地址: https://nodejs.org/
    pause
    exit /b 1
)

rem 2. 检测 pnpm，没有则用 corepack 启用
where pnpm >nul 2>nul
if errorlevel 1 (
    echo [提示] 未检测到 pnpm，尝试用 corepack 启用...
    call corepack enable 2>nul
    where pnpm >nul 2>nul
    if errorlevel 1 (
        echo [提示] corepack 不可用，尝试用 npm 安装 pnpm...
        call npm install -g pnpm@10.14.0 2>nul
    )
)

where pnpm >nul 2>nul
if errorlevel 1 (
    echo [错误] pnpm 安装失败，请手动安装: npm install -g pnpm
    pause
    exit /b 1
)

rem 3. 安装依赖（如果 node_modules 不存在）
if not exist "node_modules" (
    echo [提示] 首次运行，正在安装依赖（可能需要几分钟）...
    call pnpm install
    if errorlevel 1 (
        echo [错误] 依赖安装失败
        pause
        exit /b 1
    )
)

rem 4. 启动前端
echo.
echo [启动] 前端开发服务器...
echo [访问] http://localhost:5666
echo [提示] 后端需已启动在 http://localhost:6039
echo.
call pnpm -F @vben/web-antd run dev

pause
