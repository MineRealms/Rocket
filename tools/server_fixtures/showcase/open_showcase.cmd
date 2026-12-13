@echo off
cd /d "%~dp0..\..\.."
python -B tools\launch_production_client.py --game-dir .local-cache\showcase-20261213\client --world Immersive-Astra-Showcase-1.20.1 --validation-bridge --proxy http://127.0.0.1:7897
if errorlevel 1 pause
