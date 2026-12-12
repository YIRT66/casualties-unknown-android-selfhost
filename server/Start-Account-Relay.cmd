@echo off
setlocal
cd /d "%~dp0"
python -u "%~dp0start_server.py" --http-listen http://0.0.0.0:8080 --udp-bind 0.0.0.0 --udp-port 7777 --relay-auth account %*
set "server_exit=%ERRORLEVEL%"
if not "%server_exit%"=="0" pause
exit /b %server_exit%
