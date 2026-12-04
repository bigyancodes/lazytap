# Releasing LazyTap 1.0: step by step

Do the parts in order. Parts A–D take about an hour. Part E (Google Play) takes about 3 weeks in total, because Google makes new accounts test for 14 days first.

---

## A. Build the Windows installer (10 min)

1. Install **Inno Setup** (free). In PowerShell:
   ```powershell
   winget install JRSoftware.InnoSetup
   ```
   (or download it from https://jrsoftware.org/isdl.php)
2. Right-click the purple LazyTap icon by the clock → **Quit LazyTap** (so the files aren't in use).
3. Double-click **`windows\build-installer.bat`**.
   It builds the app (no .NET needed on other PCs) and then the installer. It finishes with:
   `windows\installer-output\LazyTap-Setup-1.0.0.exe`
4. Test it: run the installer → keep **Start LazyTap when Windows starts** ticked → Finish. The tray icon appears and your phone connects as before.
   - Windows will say **"Windows protected your PC"**, because the installer isn't code-signed yet. Click **More info → Run anyway**. Everyone who downloads it sees this until you buy a code-signing certificate (optional, ~$100–300/year).
   - From now on, use the installed LazyTap. `run-agent.bat` is still there for development.

## B. Create your app signing key (10 min, once, forever)

Google Play needs every update to be signed with the same key. **If you lose this key or its password, updating the app gets very hard.** Back it up.

1. In PowerShell (this uses the Java that comes with Android Studio):
   ```powershell
   mkdir "$env:USERPROFILE\lazytap-keys"
   & "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -v `
     -keystore "$env:USERPROFILE\lazytap-keys\lazytap-upload.jks" `
     -keyalg RSA -keysize 2048 -validity 10000 -alias lazytap
   ```
   Choose a strong password and answer the questions (your name, Nepal / NP…).
2. **Back up** `lazytap-upload.jks` and the password: a USB stick, plus a cloud drive or password manager. Never put it on GitHub.
3. In the `android` folder, copy `keystore.properties.example` to **`keystore.properties`** and fill in your password (twice). Git already ignores this file.

## C. Build the phone app for release (10 min)

1. Android Studio → **Sync Now** (the app now targets Android 16; if it asks to install "Android SDK Platform 36", click **Install**).
2. Build both files in the Android Studio **Terminal** tab:
   ```powershell
   cd android
   .\gradlew bundleRelease assembleRelease
   ```
   - For Google Play: `android\app\build\outputs\bundle\release\app-release.aab`
   - For GitHub (direct download): `android\app\build\outputs\apk\release\app-release.apk`
3. **Test the release version on your phone** (release builds are optimised, so test before you publish): uninstall the debug LazyTap from the phone, then in Android Studio choose **Build Variants → release** and press Run ▶. Check pairing, trackpad, media, widget and the lock-screen controls. Switch back to **debug** afterwards.

## D. Website + GitHub release (15 min)

1. **Turn on the website:** GitHub → your **lazytap** repo → **Settings → Pages** → Source: **Deploy from a branch** → Branch **main**, folder **/docs** → **Save**. After a minute it's live at **https://bigyancodes.github.io/lazytap/**. The privacy policy is at `/privacy.html`; Google Play needs that link.
2. **Publish the release:** repo → **Releases → Draft a new release** → tag **`v1.0.0`** → title **LazyTap 1.0** → attach:
   - `LazyTap-Setup-1.0.0.exe`
   - `app-release.apk`, renamed to **`LazyTap-1.0.0.apk`**

   Paste the v1.0.0 notes from `CHANGELOG.md` → **Publish release**. The website's download buttons always point to the latest release.

## E. Google Play (about 3 weeks, mostly waiting)

1. **Developer account:** https://play.google.com/console → **Personal** account → pay **$25** → verify your identity (a government ID; can take a few days).
2. **Create the app:** **Create app** → name **LazyTap**, language English, **App**, **Free** → accept the declarations.
3. **Store listing and app content:** copy everything from **`docs/play-store-listing.md`**: description, graphics, privacy policy, content rating, data safety, and the **foreground service** declaration (it needs a short screen-recording; upload it to YouTube as *Unlisted*).
4. **Closed test, required for new personal accounts:** **Test and release → Testing → Closed testing → Create track** → upload **`app-release.aab`** → add testers (an email list or a Google Group) → send them the opt-in link.
   - You need **at least 12 testers opted in for 14 days in a row**. Ask friends, family and classmates with Android phones. Invite ~15–20 in case some drop out. They join with the link, install LazyTap from Play, and should open it a few times.
5. **After 14 days:** Dashboard → **Apply for production** → answer the short questions about your test. Google usually replies within about a week.
6. **Go live:** **Production → Create new release** → upload the AAB (or promote the tested one) → choose countries (all) → **Start rollout**. 🎉
7. Change the website's **📱 Android app** button to your Play Store link:
   `https://play.google.com/store/apps/details?id=com.bigyancodes.lazytap`

## Updating later
Change the version in **three** places, then repeat A, C and D (and upload the new AAB to Play):
- `android/app/build.gradle.kts`: `versionCode` (+1 every time) and `versionName`
- `windows/LazyTap.Agent/LazyTap.Agent.csproj`: `<Version>`
- `windows/installer/LazyTap.iss`: `#define AppVersion`
