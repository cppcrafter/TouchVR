#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
sources=(app/src/main/java/ru/cardboard/hands/SimplePhysicsEngine.java app/src/main/java/ru/cardboard/hands/LabButtons.java tests/PhysicsTest.java)
if [[ -n ${ECJ_JAR:-} ]]; then
    java -jar "$ECJ_JAR" -encoding UTF-8 -17 -d "$out" "${sources[@]}"
else
    javac -encoding UTF-8 -d "$out" "${sources[@]}"
fi
java -cp "$out" ru.cardboard.hands.PhysicsTest
