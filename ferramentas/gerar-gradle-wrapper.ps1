# Completa o Gradle Wrapper no Windows depois de clonar o repositório.
# Ver ferramentas/gerar-gradle-wrapper.sh para o motivo: o
# gradle/wrapper/gradle-wrapper.jar (binário) não está versionado nesta
# rodada. Este script baixa o jar oficial da tag v9.5.0 do repositório
# gradle/gradle (a mesma versão que o CI usa) e confere o SHA-256.
# Depois dele, .\gradlew.bat funciona normalmente.
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")
$url = "https://raw.githubusercontent.com/gradle/gradle/v9.5.0/gradle/wrapper/gradle-wrapper.jar"
$sha256 = "497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7"
New-Item -ItemType Directory -Force gradle\wrapper | Out-Null
Invoke-WebRequest -Uri $url -OutFile gradle\wrapper\gradle-wrapper.jar.parte
$obtido = (Get-FileHash gradle\wrapper\gradle-wrapper.jar.parte -Algorithm SHA256).Hash.ToLower()
if ($obtido -ne $sha256) { throw "SHA-256 não confere: $obtido" }
Move-Item -Force gradle\wrapper\gradle-wrapper.jar.parte gradle\wrapper\gradle-wrapper.jar
Write-Host "Pronto: .\gradlew.bat --version"
