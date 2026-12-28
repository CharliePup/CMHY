#!/bin/sh
# Checks the core logic without Android. Needs kotlinc on PATH and GSON set to a gson jar. See CoreTest.kt for the arguments.
set -e
cd "$(dirname "$0")/.."
kotlinc app/src/main/java/app/cmhy/core/*.kt tools/CoreTest.kt -cp "$GSON" -include-runtime -d /tmp/core.jar -nowarn
java -cp "/tmp/core.jar:$GSON" CoreTestKt "$@"
