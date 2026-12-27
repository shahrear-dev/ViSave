# ViSave release procedure

## Compatibility gate

The installed baseline for this channel is the pair of version 0.7 APKs distributed from the first build attempt of commit `38ea4f8d52a38f78768d27b2455df4b4c3197571`. The package is `dev.shahrear.visave.preview7`, version code 7. The base Gradle ID remains `dev.shahrear.visave`. Always use `-PpreviewInstall` for the distributed channel, including release builds. The suffix stays constant across releases.

The certificate SHA-256 for both distributed APKs is `e12206b669e32731dd966e086bd7d3abcee0a009a0fe2fe2d3e7545fdb60ada6`. This was an Android Debug certificate on an ephemeral runner. The corresponding signing key was not found. The APK contains the public certificate only. A rerun may have another signer even at the same source revision.

**Do not publish this channel until that exact signing key is recovered and the original installation is tested.** Do not change the pinned certificate to make an unrelated key pass. The 0.6 APK used another ID and signer. A separate installation channel with a durable release key would require a new decision and a data transfer plan. Do not uninstall or clear existing installations.

## Setup after the original key is recovered

1. Check the keystore certificate against the fingerprint above with `keytool -list -v -keystore <path> -alias <alias>`. Enter credentials only when prompted. Keep an encrypted backup outside the repository.
2. After review, merge the existing feature branch into `main` through a pull request. The manual release workflow must be present on the default branch.
3. Protect the GitHub environment `visave-production` with required reviewers and restrict deployment to `main`. Add the environment secrets `VISAVE_KEYSTORE_BASE64`, `VISAVE_KEY_ALIAS`, `VISAVE_STORE_PASSWORD` and `VISAVE_KEY_PASSWORD`. Use the original keystore bytes encoded as one line of Base64. Base64 is reversible. Never put secrets in issues, chat, commits, artifacts or logs.
4. Pushes run tests. Test APKs use temporary debug credentials. The emulator upgrade test recompiles the old source with the same test key as the new build. It cannot prove compatibility with an original installation.

## Preparing each release

1. Increase `versionCode` in `app/build.gradle` above every released version. Set a dotted numeric `versionName`. Edit `tools/release-notes.txt` with one short change per line. Review and merge using the normal approval process.
2. In Actions, select **Build and test ViSave**, then **Run workflow** on `main`. For code 8 use tag `visave-8`. Leave **publish** and **critical** off. Inspect the signing, metadata and verification results. A dry run never uploads signed APKs. Unsigned build artifacts are temporary and must not be installed.
3. Test a matching release candidate in a controlled environment. For a local candidate run `bash tools/build-mp3.sh` on Linux with the NDK, prepare the verified yt-dlp resource as in the workflow, and run `./gradlew -PpreviewInstall -PphoneAbi=arm64-v8a :app:assembleRelease` for each target ABI. Copy the unsigned outputs into `unsigned/ViSave-<abi>.apk`. Use the original credentials in an isolated environment, a private temporary RUNNER_TEMP directory and `bash tools/sign-release.sh`. Run `apksigner verify --verbose --print-certs` and inspect the application ID and version. Do not distribute these candidates.
4. On dedicated test devices install the originally distributed APK first. Create a real download, a queued file and a non-default theme. Snapshot the data. Install the candidate over it with Android confirmation or `adb install -r`. Reopen it and verify settings, history, files and queue. Never uninstall or clear data in this test. Verify the unknown-source settings round trip, cancellation, a failed checksum and offline operation.
5. After explicit production approval for the reviewed revision, run the workflow on the same main revision with **publish** enabled and approve the protected environment. Only select **critical** for a reviewed, mandatory update. Signing and all gates run again. Both APKs and version.json are uploaded into a new draft before it is made public. A pre-existing tag or a non-increasing code blocks publication. Inspect a partial draft if a run fails. Do not overwrite it. An unfamiliar release naming scheme requires manual history review.
6. Check the published metadata at [version.json](https://github.com/shahrear-dev/ViSave/releases/latest/download/version.json). Compare SHA-256 for both assets to the manifest. Keep Latest reserved for this channel. All installed 0.7 users must manually install the first compatible updater. Subsequent versions check at Dashboard startup at most once per 24 hours and on demand in Settings. Android always handles installation confirmation.
