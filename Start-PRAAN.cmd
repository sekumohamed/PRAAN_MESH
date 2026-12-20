@echo off
setlocal
cd /d "%~dp0"
set "runtime="
where java >nul 2>&1 && set "runtime=java"
if not defined runtime if exist "%JAVA_HOME%\bin\java.exe" set "runtime=%JAVA_HOME%\bin\java.exe"
if not defined runtime for /d %%J in ("%ProgramFiles%\JetBrains\PyCharm *") do if exist "%%~fJ\jbr\bin\java.exe" set "runtime=%%~fJ\jbr\bin\java.exe"
if not defined runtime (
  echo Java 17 or newer is needed to run PRAAN Mesh.
  echo Install a desktop Java runtime and reopen this file.
  echo See START-HERE.txt for details.
  pause
  exit /b 1
)
if /i "%~1"=="--test" (
  "%runtime%" -jar "PRAAN-Mesh.jar" --test
  exit /b
)
"%runtime%" -jar "PRAAN-Mesh.jar"
if errorlevel 1 (
  echo The application did not start or stopped unexpectedly.
  echo Check that Java 17 or newer is on PATH and local UDP is available.
  "%runtime%" -version
  pause
)
endlocal
