# Gesture Control App (Android 11)

Haath ke gesture se phone chalao, bina touch kiye.

| Gesture | Kaam |
|---|---|
| 👍 | Like (double tap) |
| ✊ | Play / Pause |
| 🤟 | Up (pichla reel / upar scroll) |
| ☝️ | Scroll (agla reel / neeche scroll) |

## APK banane ka tarika (GitHub se, PC ki zarurat nahi)

1. github.com par naya repository banao.
2. Is zip ke andar ka sara content (app folder, .github folder, build.gradle, settings.gradle, gradle.properties, README.md) repo me upload karo.
   - Dhyan: `.github` folder bhi upload hona chahiye (hidden folder hai).
3. Repo me **Actions** tab kholo -> **Build APK** -> **Run workflow**.
4. 3-5 minute baad green tick aayega. Us run ko kholo, neeche **Artifacts** me `GestureControl-apk` download karo.
5. Zip extract karke `app-debug.apk` phone me install karo (Unknown sources allow karna padega).

## Phone me use karna

1. App kholo -> **Accessibility ON karo** -> list me "Gesture Control" ko ON karo.
2. Wapas app me aao -> **Start** dabao -> Camera permission do.
3. Home dabao, Instagram / YouTube Shorts kholo, front camera ke saamne haath dikhao.

## Settings / tips

- Haath camera se 30-60 cm door, achhi roshni me rakho.
- Gesture 1 second tak stable rakho.
- Direction ulta chahiye to `GestureService.kt` me `ILoveYou` aur `Pointing_Up` wali lines swap karo.
- Android 11 me Start tabhi dabao jab app screen par khula ho.
