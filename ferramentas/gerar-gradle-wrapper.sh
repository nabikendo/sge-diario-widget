#!/bin/bash
# Completa o Gradle Wrapper depois de clonar o repositório.
#
# Os arquivos de texto do wrapper (gradlew, gradlew.bat e
# gradle/wrapper/gradle-wrapper.properties) estão versionados, mas o
# gradle/wrapper/gradle-wrapper.jar é binário e o bit executável do gradlew
# não sobreviveram ao envio pelo conector usado nesta rodada. Este script
# baixa o jar oficial da tag v9.5.0 do repositório gradle/gradle (a mesma
# versão que o CI usa), confere o SHA-256 e marca o gradlew como executável.
# Depois dele, ./gradlew funciona normalmente. Quem enviar o jar e o modo
# executável por git pode apagar este script.
set -euo pipefail
cd "$(dirname "$0")/.."
URL="https://raw.githubusercontent.com/gradle/gradle/v9.5.0/gradle/wrapper/gradle-wrapper.jar"
SHA256="497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7"
mkdir -p gradle/wrapper
curl -sfL --max-time 120 -o gradle/wrapper/gradle-wrapper.jar.parte "$URL"
echo "$SHA256  gradle/wrapper/gradle-wrapper.jar.parte" | sha256sum -c -
mv gradle/wrapper/gradle-wrapper.jar.parte gradle/wrapper/gradle-wrapper.jar
chmod +x gradlew
echo "Pronto: ./gradlew --version"
