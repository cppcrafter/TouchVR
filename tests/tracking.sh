#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
src=app/src/main/java/ru/cardboard/hands
javac -encoding UTF-8 -d "$out" "$src"/{HandAlignment,TrackingTuning,OneEuroHand,OkPose,VRSpatial}.java \
  tests/{HandAlignmentTest,OneEuroTest,OkPoseTest,VRSpatialTest,VRPointerTest}.java
for suite in HandAlignmentTest OneEuroTest OkPoseTest VRSpatialTest VRPointerTest; do java -cp "$out" "ru.cardboard.hands.$suite"; done
