#!/usr/bin/env sh
set -eu

DIRNAME=$(dirname "$0")
APP_HOME=$DIRNAME

if [ -x "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" ]; then
  exec java -Xmx2048m -jar "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" "$@"
fi

if command -v gradle >/dev/null 2>&1; then
  exec gradle "$@"
fi

echo "Gradle introuvable. Installez Gradle ou exécutez 'gradle wrapper' dans le projet." >&2
exit 1
