# M0 plan: minimal app + free GitHub Actions build

> **Status: PLANNED. Not started.** Waiting for approval of D1–D4 in [decisions.md](decisions.md).

## Goal

A tiny Kotlin + Compose app that shows **"Hello ULTRON"**. GitHub Actions builds it, and you install it on your phone.

**Done when:**
1. You push to GitHub.
2. The build passes ✅.
3. You download the APK and install it.
4. It opens and shows "Hello ULTRON".
5. **A second build installs as an update** (no uninstall needed).

## What I'll create (small, beginner-readable)

```
ultron/
  settings.gradle.kts            project name + modules
  build.gradle.kts               plugin versions
  gradle.properties              build settings
  gradle/libs.versions.toml      all library versions in one place
  app/
    build.gradle.kts             app settings (package, SDK levels, signing)
    src/main/AndroidManifest.xml
    src/main/java/com/ultron/app/MainActivity.kt   about 30 lines: "Hello ULTRON"
    src/main/res/values/strings.xml                app name "ULTRON"
  .github/workflows/build.yml    the free build pipeline
```

## App settings

| Setting | Value |
|---|---|
| Package | `com.ultron.app` |
| minSdk | 26 (Android 8). Keeps the code simple; your phone is SDK 36. |
| targetSdk / compileSdk | **36** (Android 16) |
| UI | Jetpack Compose + Material 3, edge-to-edge |
| Language | Kotlin |
| Permissions | **None** in M0 |
| Versions | The latest stable Android Gradle Plugin, Kotlin and Compose at build time. They're pinned in `libs.versions.toml`, and I'll only call them working after the first green build. |

## Build pipeline (`.github/workflows/build.yml`)

**Runs when:**
- you push to `main`, or
- you tap **"Run workflow"** on GitHub. That button works from your phone browser.

**Steps:**
1. Check out the code.
2. Set up Java 17.
3. Set up the Android SDK (already on GitHub's build servers) and Gradle, with caching so later builds are faster.
4. Restore the signing key from GitHub secrets (see below).
5. Build the APK with `gradle assembleDebug`.
6. Upload `ultron-debug.apk` as a downloadable file, kept for 30 days.

**Cost:** ₹0. It uses the 2,000 free minutes a month that private repos get.

## Fixed signing key (so updates install over the old app)

These are your steps, done once. I'll guide you through each command when we get there.

1. **On the phone,** run `keytool` (included with your Java) to create `ultron-debug.keystore`. Keep it **outside** the repo; `.gitignore` already blocks `*.keystore`.
2. Convert the key to text (base64).
3. Add it as **GitHub repo secrets**, either with `gh secret set` (I run it, and the value never shows in chat) or in Settings → Secrets → Actions:
   - `ULTRON_KEYSTORE_B64`
   - `ULTRON_KEYSTORE_PASSWORD`
4. Back up the keystore file somewhere safe. **If you lose it, the next update means uninstalling ULTRON** (and losing its data).

## How you'll install each build (on the phone)

1. Open `github.com/thousip/ultron-ai` → **Actions**, then open the latest ✅ run.
2. Under **Artifacts**, tap **ultron-debug** to download the zip.
3. Open the zip in your file manager and tap `ultron-debug.apk`.
4. Allow "Install unknown apps" for your file manager or browser (one time).

## What I'll test, and what I can't

| Check | Who / how |
|---|---|
| The build passes on GitHub | Me, by reading the Actions result with `gh run view` |
| The APK installs and opens on your phone | **You.** I can't test on your phone. |
| Updating over the old app works | **You**, with a second build |

## After M0

**M1:** the animated character home screen.

**M1.5 (proposed):** a quick early test of whether Vosk can detect "Sonu".
