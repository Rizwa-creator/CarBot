# CarBot (Android, Java + XML)

Screens: animated **Splash** → **Login (Google only)** → **Main** (map, my location, From/Destination with mic, real driving route with distance + time).

## 1. Open and run
1. Android Studio → **Open** → choose this `CarBot` folder (JDK 17+, Android SDK Platform 35; Studio offers to install what is missing).
2. After the first Gradle sync, open `local.properties` (Studio creates it with `sdk.dir`) and add two lines:
   ```
   MAPS_API_KEY=your_maps_key
   GOOGLE_WEB_CLIENT_ID=1234567890-xxxx.apps.googleusercontent.com
   ```
   Then **Sync Project** again. These values are injected at build time, so no key is hard-coded in the source.
3. Run on a phone or an emulator **with Google Play** that has a Google account added.

## 2. Google Cloud setup (one project for everything)
1. **APIs & Services → Library**: enable *Maps SDK for Android* and *Routes API*. Google Maps Platform needs a billing-enabled project.
2. **Credentials → API key** → restrict it: *Android apps* (`com.carbot.app` + your SHA-1) and *API restrictions* (Maps SDK for Android, Routes API). Put it in `MAPS_API_KEY`.
3. **OAuth consent screen**: External. While it is in *Testing*, add your Google accounts under *Test users*.
4. **Credentials → OAuth client ID → Android**: package `com.carbot.app` + SHA-1 of your signing key.
   Debug SHA-1: run `./gradlew signingReport` (or Gradle panel → app → Tasks → android → signingReport).
5. **Credentials → OAuth client ID → Web application** (nothing else to fill). Copy its **Client ID** into `GOOGLE_WEB_CLIENT_ID`.
   The code needs the *Web* client ID; the Android client only has to exist in the same project.

## 3. How it works
- `SplashActivity` – logo pops in, waves appear, "CarBot" slides up; then Main if signed in, else Login.
- `LoginActivity` – Google Sign-In through Credential Manager; saves name/email/photo URL via `SessionManager`.
- `MainActivity` – map + my location, From/Destination (type or mic), geocoding biased to the user's area, route from `RouteClient` (Routes API). If the route call fails it shows a dashed straight line instead. Tap the info chip or press Back to clear the route. Profile/menu → Sign out.

## 4. Troubleshooting
| Symptom | Cause / fix |
|---|---|
| "Couldn't find a usable Google account" (Logcat: `No credentials available` or `[28444]`) | Package name or SHA-1 in the **Android** OAuth client does not match the build you run (debug and release keys differ), or the device/emulator has no Google account / no Google Play. |
| "Sign-in isn't configured yet" | `GOOGLE_WEB_CLIENT_ID` is empty in `local.properties`. Add it and sync. |
| Map is grey or blank | `MAPS_API_KEY` missing, wrong, restricted to another SHA-1, or billing is off. Logcat shows "Authorization failure". |
| Dashed straight line + "route isn't available" | Routes API not enabled for the key, or key restrictions block it. Logcat tag `CarBotMain` prints the HTTP code. |
| "Couldn't find <place>" | Try a more specific name, e.g. "Kalma Chowk, Lahore". |
| `Cannot resolve symbol R` | Package/namespace mismatch. Keep `com.carbot.app`, or change `namespace`/`applicationId` in `app/build.gradle.kts` and the `package` lines. |
| Gradle plugin version error | Tools → AGP Upgrade Assistant lets Studio update it. |

## 5. Before publishing
- Add the **release** keystore SHA-1 (and the Play App Signing SHA-1 from Play Console) as another Android OAuth client and to the API-key restriction.
- Add your privacy-policy and terms URLs on the OAuth consent screen and link them from the login note.
- Add `signingConfig` in `app/build.gradle.kts`, then `./gradlew bundleRelease` (R8 is on; rules are in `app/proguard-rules.pro`).
- If you add a backend, send `GoogleIdTokenCredential.idToken` to it and verify it server-side.
