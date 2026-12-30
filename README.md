# Card Nudge

Shows a due AnkiDroid card over the apps you choose, at a random interval. Your answer is
saved in AnkiDroid. Needs Android 10 or later and AnkiDroid.

## Get the APK

**With GitHub (nothing to install)**
1. Create a new private repository on GitHub.
2. Choose "uploading an existing file" and drag in everything inside this folder.
3. Check that `.github/workflows/build.yml` was uploaded. Computers often hide folders that
   start with a dot. If it is missing, choose Add file > Create new file, name it
   `.github/workflows/build.yml` and paste in the contents.
4. Open the Actions tab, wait for "Build APK" to finish, open it and download `CardNudge-apk`.
5. Unzip it and open `app-debug.apk` on your phone.

**With Android Studio:** open this folder, connect your phone and press Run.

## Set up
1. Install AnkiDroid **before** Card Nudge and open it once.
2. Open Card Nudge and allow each item under Permissions.
3. Choose your apps, decks and interval.
4. Tap "Try a sample card", then turn on the switch at the top.

If Android says a setting is restricted: phone Settings > Apps > Card Nudge > three-dot menu >
Allow restricted settings.

## Good to know
- Only time spent in the chosen apps counts. The wait is not reset when you switch apps.
- Leaving the app closes the card without grading it. It returns after 30 seconds of use.
- Cards do not appear during calls.
- Images and audio show as [image] and [audio]: AnkiDroid does not share its media files.
- Daily limits and scheduling are AnkiDroid's. When nothing is due, nothing appears.
- A browser is one app: cards appear on every site, not only manga sites.
- GitHub builds are signed with the `SIGNING_KEY_BASE64` Actions secret. Without it, each build
  gets a new key and you must uninstall the old version before updating.

## Problems
- **No cards:** read the Card Nudge notification; it says why. For a quick test, set 1 to 1 minutes.
- **It stops after a while:** set the app's battery use to Unrestricted.
- **AnkiDroid access is refused:** install AnkiDroid first, then reinstall Card Nudge.

## Privacy
The app has no internet permission. It stores only its settings.
