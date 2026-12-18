#!/usr/bin/env python3
"""Verify the built APK's camera and browser manifest, ABIs, integrity and model."""
import hashlib
import subprocess
import sys
import zipfile

aapt, apk, *options = sys.argv[1:]
abis = ("arm64-v8a",) if "--arm64" in options else ("armeabi-v7a","arm64-v8a")
def aapt_dump(*items):
    return subprocess.check_output([aapt, "dump", *items, apk], text=True)
badging = aapt_dump("badging")
assert "name='ru.cardboard.hands'" in badging and "sdkVersion:'24'" in badging
assert "versionCode='22' versionName='1.19.0'" in badging and "application-label:'TouchVR'" in badging
assert "launchable-activity: name='ru.cardboard.hands.MainActivity'" in badging
assert "android.permission.CAMERA" in badging and "android.permission.INTERNET" in badging
manifest = subprocess.check_output([aapt, "dump", "xmltree", apk, "AndroidManifest.xml"], text=True)
assert "android:glEsVersion" in manifest and "0x30000" in manifest
assert 'android:screenOrientation' in manifest and '(type 0x10)0x6' in manifest
assert "MEDIA_PROJECTION" not in manifest and "VrRecorderService" not in manifest
assert "com.google.ar.core" not in manifest and "android.hardware.camera.ar" not in manifest
assert any('android:usesCleartextTraffic' in line and '(type 0x12)0x0' in line for line in manifest.splitlines())
expected = "fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1"
with zipfile.ZipFile(apk) as archive:
    assert archive.testzip() is None
    assert "classes.dex" in archive.namelist()
    asset = "assets/hand_landmarker.task"
    assert archive.getinfo(asset).compress_type == zipfile.ZIP_STORED
    assert hashlib.sha256(archive.read(asset)).hexdigest() == expected
    native_paths = [f for f in archive.namelist() if f.endswith("/libmediapipe_tasks_vision_jni.so")]
    assert set(native_paths) == {f"lib/{abi}/libmediapipe_tasks_vision_jni.so" for abi in abis}
    if "--arm64" in options:
        assert archive.getinfo(native_paths[0]).compress_type == zipfile.ZIP_DEFLATED
    assert not any("libarcore" in name for name in archive.namelist())
    for entry in native_paths:
        with archive.open(entry) as lib:
            assert lib.read(4) == b"\x7fELF"
print("PASS APK: launcher, API 24, GLES3, camera and INTERNET permissions, selected ARM ABIs, no ARCore, model SHA-256 and ZIP integrity")
