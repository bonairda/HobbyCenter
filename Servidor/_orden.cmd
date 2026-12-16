@echo off
rem Ejecuta una orden de infra/deploy/home-server.sh. Lo usan los demas accesos de esta carpeta.
chcp 65001 >nul
title HobbyCenter - %~1
cd /d "%~dp0.."
set "GITBASH=%ProgramFiles%\Git\bin\bash.exe"
if not exist "%GITBASH%" (
  echo Falta Git para Windows: https://git-scm.com/download/win
  pause
  exit /b 1
)
"%GITBASH%" infra/deploy/home-server.sh %*
