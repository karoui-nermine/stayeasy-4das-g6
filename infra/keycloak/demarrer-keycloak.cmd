@echo off
rem Demarre Keycloak sans Docker : http://localhost:8180 (console : admin / admin, developpement local uniquement)
setlocal
rem Deja demarre ? Un deuxieme lancement echouerait avec "Port(s) already bound: 8180".
curl.exe -s -f -o nul --max-time 5 http://localhost:8180/realms/stayeasy
if not errorlevel 1 (
  echo.
  echo Keycloak tourne deja sur http://localhost:8180 : rien a faire.
  exit /b 0
)
netstat -ano | findstr /r /c:":8180 .*LISTENING" >nul
if not errorlevel 1 (
  echo.
  echo Le port 8180 est pris par un autre programme, ou Keycloak est encore en train de demarrer.
  echo Attendez 20 secondes et relancez. Si le message revient, fermez le programme qui utilise le port 8180.
  exit /b 1
)
if "%KEYCLOAK_HOME%"=="" set "KEYCLOAK_HOME=%USERPROFILE%\keycloak\keycloak-26.8.4"
if not exist "%KEYCLOAK_HOME%\bin\kc.bat" (
  echo Keycloak 26.8.4 introuvable dans "%KEYCLOAK_HOME%".
  echo Telechargez keycloak-26.8.4.zip sur https://www.keycloak.org/downloads et dezippez-le la, ou definissez KEYCLOAK_HOME.
  exit /b 1
)
if "%JAVA_HOME%"=="" for /d %%J in ("%USERPROFILE%\.jdks\ms-17*") do set "JAVA_HOME=%%J"
if not exist "%KEYCLOAK_HOME%\data\import" mkdir "%KEYCLOAK_HOME%\data\import"
copy /y "%~dp0stayeasy-realm.json" "%KEYCLOAK_HOME%\data\import\" >nul
xcopy /e /i /y /q "%~dp0themes\stayeasy" "%KEYCLOAK_HOME%\themes\stayeasy" >nul
set KC_BOOTSTRAP_ADMIN_USERNAME=admin
set KC_BOOTSTRAP_ADMIN_PASSWORD=admin
rem Le realm stayeasy est importe seulement s'il n'existe pas encore : les comptes sont gardes.
call "%KEYCLOAK_HOME%\bin\kc.bat" start-dev --http-port 8180 --import-realm --spi-theme--welcome-theme=stayeasy
