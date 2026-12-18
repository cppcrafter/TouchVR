# TouchVR Android 1.19.0 (22)
This snapshot contains the Android sources of the delivered 1.19.0 APKs. Historical README and TESTING describe earlier versions.

Use JDK 17 and Android SDK 35. Configure your own SDK locally.
- ARM64 compact APK: ./gradlew -PtouchvrArm64=true :app:assembleDebug
- ARM64 and ARMv7 compact APK: ./gradlew -PtouchvrCompact=true :app:assembleDebug

The delivered signing key is not included. A locally signed build needs the same signing key to install as an update to the supplied APK; otherwise Android will reject an in-place update. Model asset is bundled.
