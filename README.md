# Keystore Runner

A small Android app with a home screen widget that starts the **Generate signing key** workflow in
[android-keystore-generator](https://github.com/aman-dhakar-191/android-keystore-generator) from your
phone, and follows the run until it finishes.

## Setup

1. Make a [fine-grained token](https://github.com/settings/personal-access-tokens/new):
   - Repository access: **Only select repositories** → `android-keystore-generator`.
   - Repository permissions: **Actions: Read and write** (Metadata read-only is added for you).
   - Nothing else. It can start and read runs of that repo, and can't read code or change secrets.
2. Open the app, paste the token in Settings and tap **Check and save**. The token is encrypted with
   an AES key kept in the Android Keystore and is only sent to `api.github.com`.
3. Add the **Signing key** widget to your home screen.

## Using it

- **New key** (widget or app): pick the target repo (your repos are suggested; private ones can be
  typed), and the alias fills itself from the repo name. Name, organization, country and validity are
  remembered from the last run. **Replace existing signing secrets** is off by default and asks twice.
- **Run** calls the workflow's `workflow_dispatch` API, then follows the run in the background. The
  widget and app show Starting, Waiting, Running, then Key ready or Failed, and a notification
  arrives when it ends. Tap the widget's status to open the run on GitHub.
- **Save backup** downloads the `signing-key-<alias>` artifact (the encrypted 7z, inside a zip) to a
  place you choose. GitHub deletes it a day after the run, so save it soon.

The workflow's inputs are fixed in `Inputs.kt`; if the generator's inputs change, change them there.

## Build and release

Same setup as the other private-store apps: CI builds `main` and `feat/**`; the **Release** workflow
(tag `vX.Y.Z` or run it by hand) builds a signed APK from the `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`,
`KEY_ALIAS` and `KEY_PASSWORD` secrets and publishes a GitHub release.
