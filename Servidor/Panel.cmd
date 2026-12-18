@echo off
chcp 65001 >nul
:menu
title HobbyCenter - Panel
cls
echo.
echo   HOBBYCENTER - TU SERVIDOR
echo.
echo   1  Estado                    6  Registro en directo
echo   2  Abrir HobbyCenter         7  Errores recientes
echo   3  Arrancar                  8  Uso en tiempo real
echo   4  Detener                   9  Buzon de correos
echo   5  Hacer copia ahora
echo.
echo   R  Restaurar una copia       C  Configurar correo
echo   K  Cambiar carpeta copias    A  Actualizar
echo   M  Avisos del movil          G  Generar app Android
echo   O  Entrar con Google         I  Acceso por internet
echo                                S  Salir
echo.
choice /c 123456789RCKAMGOIS /n /m "Elige una opcion: "
set "OPCION=%errorlevel%"
cls
if "%OPCION%"=="1" call "%~dp0_orden.cmd" status
if "%OPCION%"=="2" call "%~dp0_orden.cmd" open
if "%OPCION%"=="3" call "%~dp0_orden.cmd" start
if "%OPCION%"=="4" call "%~dp0_orden.cmd" stop
if "%OPCION%"=="5" call "%~dp0_orden.cmd" backup
if "%OPCION%"=="6" call "%~dp0_orden.cmd" logs
if "%OPCION%"=="7" call "%~dp0_orden.cmd" errors
if "%OPCION%"=="8" call "%~dp0_orden.cmd" usage
if "%OPCION%"=="9" call "%~dp0_orden.cmd" mailbox
if "%OPCION%"=="10" call "%~dp0_orden.cmd" restore
if "%OPCION%"=="11" call "%~dp0_orden.cmd" mail
if "%OPCION%"=="12" call "%~dp0_orden.cmd" backup-dir
if "%OPCION%"=="13" call "%~dp0_orden.cmd" update
if "%OPCION%"=="14" call "%~dp0_orden.cmd" push
if "%OPCION%"=="15" call "%~dp0_orden.cmd" app
if "%OPCION%"=="16" call "%~dp0_orden.cmd" google
if "%OPCION%"=="17" call "%~dp0_orden.cmd" public
if "%OPCION%"=="18" exit /b 0
if "%OPCION%"=="0" exit /b 0
echo.
pause
goto menu
