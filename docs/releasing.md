# Releasing

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and add a changelog in `fastlane/metadata/android/en-US/changelogs`.
2. Publish a release on GitHub with a new tag, such as `v0.2.0`.

The **Release** workflow then builds the app from that tag, signs it and attaches `lacinho-0.2.0.apk` to the release. To add the APK to a release that has none, run the workflow by hand with the release's tag.

## The release key

Android installs an update only if it is signed with the same key as the installed app. If the key is lost, nobody can update: everyone has to uninstall the app and install it again. Anyone who has the key and its password can sign an app that passes for Lacinho.

`scripts/create-release-key.sh` creates the key and stores it in the repository's Actions secrets, `RELEASE_KEYSTORE` (the file, in base64) and `RELEASE_KEYSTORE_PASSWORD`. Run it once. It needs `openssl` and a signed-in `gh`, and also works on an Android phone in [Termux](https://f-droid.org/packages/com.termux/):

```
pkg install -y gh git openssl-tool curl
gh auth login --hostname github.com --git-protocol https --web
curl -fsSLO https://raw.githubusercontent.com/cjdcordeiro/lacinho/main/scripts/create-release-key.sh
bash create-release-key.sh
```

Then back up `lacinho-release.p12` and its password in different places. To copy the file to the phone's Downloads folder:

```
termux-setup-storage
cp ~/lacinho-release.p12 ~/storage/downloads/
```
