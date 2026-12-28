@echo off
rem Demarre tout StayEasy dans Docker, attend que le site soit pret, puis l'ouvre.
title StayEasy
cd /d "%~dp0.."
docker info >nul 2>&1
if not errorlevel 1 goto demarrer
echo Ouverture de Docker Desktop...
start "" "%ProgramFiles%\Docker\Docker\Docker Desktop.exe"
set /a n=0
:docker
set /a n+=1
if %n% gtr 60 (echo Docker Desktop ne demarre pas. Ouvrez-le a la main puis recommencez. & pause & exit /b 1)
ping -n 4 127.0.0.1 >nul
docker info >nul 2>&1
if errorlevel 1 goto docker
:demarrer
echo Demarrage de StayEasy...
docker compose up -d
if errorlevel 1 (echo. & echo Un port est deja pris : arretez les services lances dans IntelliJ, puis recommencez. & pause & exit /b 1)
echo Attente des services (1 a 2 minutes)...
set /a n=0
:site
set /a n+=1
if %n% gtr 80 (echo Le site ne repond pas encore. Regardez Docker Desktop. & pause & exit /b 1)
ping -n 4 127.0.0.1 >nul
curl -sf -m 5 -o nul http://localhost:8180/realms/stayeasy || goto site
curl -sf -m 5 -o nul http://localhost:3000 || goto site
for %%S in (USER ACCOMMODATION RESERVATION MAINTENANCE COLOCATION FACTURATION NOTIFICATION-SERVICE API-GATEWAY) do curl -sf -m 5 -o nul http://localhost:8761/eureka/apps/%%S || goto site
echo StayEasy est pret.
start "" http://localhost:8180