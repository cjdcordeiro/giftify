# Lacinho

An Android app that remembers who you give gifts to, when, and what they'd like. *Lacinho* is Portuguese for a little bow.

- A timeline of upcoming celebrations, soonest first.
- Gift ideas saved by name, by link, or by sharing a web page to the app, which reads the name, picture and price.
- Tapping a gift searches shops for it.
- Reminders 14 days before, 3 days before, and on the day, at about 9:00.
- Mother's Day and Father's Day follow the phone's region setting.
- No account and no server. The app only goes online to read the pages you save.

## Your data

Everything is in one file, `lacinho.html`, in the Netscape bookmark format that browsers import: a folder for each person, a bookmark for each gift. Dates, prices and small photos are extra attributes that browsers ignore.

Android includes that file in the phone's Google backup and restores it when you install the app again or set up a new phone. On Android 9 and later that backup is encrypted with the phone's screen lock, so set one if you want nobody else, Google included, to be able to read the list. To move it yourself, use **Backup > Save a copy** and **Load a copy**. If a browser imports the file and exports it again, people and gifts survive but dates, prices and photos of people don't.

## Build

You need JDK 21 and the Android SDK.

```
./gradlew testDebugUnitTest lintDebug assembleDebug
```

CI runs the same on every push and attaches the test APK and screenshots to the run. Test APKs are signed with the public key in `app/debug.keystore`, so they install over each other. They use a separate app ID, and a release must use its own private key.

The look is described in [docs/design.md](docs/design.md).

## License

[PolyForm Noncommercial 1.0.0](LICENSE). Bundled: Bricolage Grotesque and the name in Parisienne (SIL OFL 1.1), jsoup (MIT), AndroidX and Kotlin (Apache 2.0).
