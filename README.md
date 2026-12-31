# Card Nudge

Shows a due AnkiDroid card over the apps you choose, at a random interval. Your answer is
saved in AnkiDroid. Needs Android 10 or later and AnkiDroid.

## Get the APK

Download the `.apk` from the [latest release](https://github.com/htadashi/CardNudge/releases/latest)
and open it on your phone.

To build it yourself, open this folder in Android Studio, connect your phone and press Run.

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

## Publish a new version
1. In `app/build.gradle`, raise `versionCode` by 1 and set the new `versionName`, such as `1.1`.
2. Push the change, then create a release on GitHub with the matching new tag, such as `v1.1`.
3. GitHub builds the APK and attaches it to the release.

## License
[MIT](LICENSE)
