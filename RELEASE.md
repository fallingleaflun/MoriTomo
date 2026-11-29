# MoriTomo Release

Release builds require a local `keystore.properties` file in the repository root. The file, signing directory, and keystore are intentionally ignored by Git.

```properties
storeFile=signing/moritomo-release.jks
storePassword=...
keyAlias=moritomo
keyPassword=...
```

Build and verify:

```powershell
.\gradlew.bat assembleRelease bundleRelease
E:\AndroidSDK\build-tools\35.0.0\apksigner.bat verify --verbose app\build\outputs\apk\release\app-release.apk
```

Back up the keystore and credentials securely. Every future APK update intended to replace this release must be signed with the same key.
