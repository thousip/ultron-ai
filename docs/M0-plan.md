# M0: Build pipeline + Hello ULTRON

> **Status: IN PROGRESS.** It's done only when the build is green **and** you've installed the APK and an update on your phone.

## Goal

A tiny Kotlin + Compose app showing **"Hello ULTRON"**. GitHub Actions builds it for free, and it's signed with a fixed key, so later versions install as updates.

## Files

```
settings.gradle.kts            project name + modules
build.gradle.kts               plugin versions (top level)
gradle.properties              build settings
gradle/libs.versions.toml      all versions in one place
app/build.gradle.kts           app settings + signing (reads secrets from environment variables only)
app/src/main/AndroidManifest.xml
app/src/main/java/com/ultron/app/MainActivity.kt
app/src/main/res/values/strings.xml, themes.xml
.github/workflows/build.yml    the free build pipeline
```

## App settings

| Setting | Value |
|---|---|
| Package | `com.ultron.app` |
| minSdk / targetSdk / compileSdk | 26 / **36** (Android 16 behaviour) / **37.1** (the newest Compose libraries require it) |
| Versions (stable, checked 2026-12-04) | Android Gradle Plugin 9.5.3 · Kotlin 2.4.21 · Compose BOM 2026.12.00 · Gradle 9.9.3 · JDK 21 |
| Permissions | **None** in M0 |

## Build pipeline

- **Runs when:** you push to `main`, or you tap **Actions → Build ULTRON APK → Run workflow** in your phone browser.
- **Steps:**
  1. Set up JDK 21 and Gradle.
  2. Restore the signing key from GitHub secrets, if they're set.
  3. `gradle assembleDebug`
  4. Upload **`ultron-apk`**, kept for 30 days.
- **If the secrets are missing:** the build still works, but uses a temporary key. The build summary shows a warning.

## Signing key (fixed, so updates install)

1. I create the key **on your phone** with `keytool`, with a strong random password. It's saved **outside the repo** in `~/ultron-secrets/` (only Ubuntu's root user can read it).
2. I upload it to GitHub secrets with `gh secret set`. The value is never printed.
   - `ULTRON_KEYSTORE_B64`
   - `ULTRON_KEYSTORE_PASSWORD`
   - `ULTRON_KEY_ALIAS`
3. **Your backup (important):** copy `~/ultron-secrets/` to a private place you control (for example your own Google Drive, **not** this repo). I'll give you one command for this.
   - If the key is lost, the next update means uninstalling ULTRON and losing its data.

## How you install each build

1. Open **github.com/thousip/ultron-ai/actions** and tap the latest run with a ✅.
2. Scroll to **Artifacts** and tap **ultron-apk** to download the zip.
3. Open the zip and tap `ULTRON-*.apk` → **Install**. The first time, allow "Install unknown apps" for your browser or file manager.

## Test checklist (you, on the phone)

- [ ] The APK installs
- [ ] ULTRON opens and shows "Hello ULTRON" with build info
- [ ] A second build installs **as an update** (no "App not installed" error)
