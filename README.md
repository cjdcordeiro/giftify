# Lacinho

An Android app that remembers who you give gifts to, when, and what they'd like. *Lacinho* is Portuguese for a little loop of ribbon.

![A 25-second tour of Lacinho: a gift idea is shared to the app in March, a reminder brings it back ten days before the birthday in August, and a swipe marks it as bought.](docs/launch.gif)

- A timeline of upcoming celebrations, soonest first.
- Gift ideas saved by name, by link, or by sharing a web page to the app, which reads the name, picture and price. When a page has no picture to give, the site's icon stands in, fetched from that site and no one else. Gifts loaded from a file get theirs when their list is opened.
- Tapping a gift searches shops for it.
- One gift can be for several people. Swiping it on someone's page marks it as bought for them.
- Gifts can be saved for nobody yet. **Select** on their page, or a long press, picks several to give to people or delete at once.
- Reminders 10 days before (or the number of days chosen in **Settings**), 3 days before, and on the day, at about 9:00. If nothing is bought yet, they list the ideas saved for that person.
- **Add from contacts**, at the top of the page for adding a person, lists the phone's contacts that have a birthday or another date saved, and adds the ones you choose. It's the only thing that needs the contacts permission, asks for it there, and never changes a contact. Google Play wants a declaration of why an app needs that permission once it targets Android 17 (API 37).
- A home screen widget with the next celebrations. The taller it is, the more it shows. With the app locked it says nothing about gifts, like reminders.
- A long press on the app's icon offers **Add a person** and **Add a gift**.
- Mother's Day and Father's Day follow the phone's region setting.
- **Settings > Lock the app** asks for the phone's own screen lock (fingerprint, face or PIN) every time the app opens, hides the list from recent apps and screenshots, and leaves gifts out of reminders. Turning it off asks for the screen lock too. The backup keeps the setting, so a restored list opens with the new phone's screen lock, or without one if that phone has none. A copy you save as a file isn't locked.
- The cup at the top left of the timeline, or **Settings > Leave a tip**, opens a web page for anyone who wants to say thanks. It unlocks nothing. The page is `tipPage` in `gradle.properties`; a Google Play build must leave both out with `-PtipPage=`.
- In English, French, Portuguese (as spoken in Portugal) and Spanish. It follows the phone's language, and on Android 13 and later you can pick another one for Lacinho alone in the phone's settings.
- **Settings > Export dates** saves the celebrations as an `.ics` file that calendar apps import. It holds names and dates, never gifts, so it isn't a backup, and the app says so first. Days that move each year are written for the next 5 years.
- No account and no server. The app only goes online to read the pages you save.

## Your data

Everything is in one file, `lacinho.html`, in the Netscape bookmark format that browsers import: a folder for each person, a bookmark for each gift. A gift for several people is in each of their folders. Dates, prices, small photos and what's bought are extra attributes that browsers ignore.

Android includes that file, and whether the app is locked, in the phone's Google backup and restores it when you install the app again or set up a new phone. On Android 9 and later that backup is encrypted with the phone's screen lock, so set one if you want nobody else, Google included, to be able to read the list. To move it yourself, use **Settings > Save a copy** and **Load a copy**. If a browser imports the file and exports it again, people and gifts survive but dates, prices and photos of people don't.

## Build

You need JDK 21 and the Android SDK.

```
./gradlew testDebugUnitTest lintDebug assembleDebug
```

CI runs the same on every push and attaches the test APK and screenshots to the run. Test APKs are signed with the public key in `app/debug.keystore`, so they install over each other. They use a separate app ID, and a release must use its own private key.

Publishing a GitHub release builds the app, signs it with the release key and attaches the APK. See [docs/releasing.md](docs/releasing.md).

A second workflow, **Security**, runs on every push and every Monday. CodeQL reads the code and the workflows and reports to the repository's **Security** tab. OSV-Scanner fails the run when a library the app ships has a known vulnerability.

Texts are in `app/src/main/res/values/strings.xml` (English), with translations in `values-fr`, `values-pt` and `values-es`. `lintDebug` fails when one is missing.

The look is described in [docs/design.md](docs/design.md).

## License

Copyright (C) 2026 Cristovao Cordeiro

Lacinho is free software under the [GNU Affero General Public License, version 3 only](LICENSE) (`AGPL-3.0-only`). It comes with no warranty. Anyone may use, change and sell it, but whoever passes on a copy, changed or not, must offer its source code under the same license.

Bundled: Bricolage Grotesque (SIL OFL 1.1), jsoup (MIT), AndroidX and Kotlin (Apache 2.0).
