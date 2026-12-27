# ViSave stable updates

The stable channel starts at **0.8**, version code **8**, package **dev.shahrear.visave.stable**. The prior preview apps have different package IDs and signing keys. Install the first stable APK manually, leaving old apps and files in place. Preview history, queue and preferences do not migrate automatically. Never change the stable ID or key for a routine update.

The expected public signing certificate SHA-256 is `b94364a0c4e1510827d86160b51d6f0cf5dea9152f9fc69a6cd8559492fe9428`. The secret key, keystore and password stay outside Git. Store the encrypted PKCS12 and its password in separate secure locations with independent backups. Check the fingerprint with `keytool -list -v -keystore ViSave-stable.p12 -alias visave`. Never replace the pin to accept a different key.

## Configure once

1. After review, merge the release workflow into the default branch, main. Protect main and restrict the GitHub environment **visave-production** to main. Require a trusted reviewer for releases where available.
2. Set two environment secrets, **VISAVE_KEYSTORE_BASE64** (one-line Base64 of the encrypted PKCS12) and **VISAVE_STORE_PASSWORD**. The alias is visave and the same password unlocks the store and key. Never put secrets into repository variables, logs or workflow inputs.
3. With authenticated GitHub CLI on a trusted machine, the following commands read the two files without putting secret values in the command line. Run from a secure directory outside Git.

```powershell
$repo = 'shahrear-dev/ViSave'
[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path './ViSave-stable.p12').Path)) | gh secret set VISAVE_KEYSTORE_BASE64 --env visave-production --repo $repo
(Get-Content -Raw './ViSave-key-password.txt').Trim() | gh secret set VISAVE_STORE_PASSWORD --env visave-production --repo $repo
gh secret list --env visave-production --repo $repo
```

## Release from main

1. For a future update increase versionCode above 8 and every published code, set a dotted versionName in app/build.gradle and edit tools/release-notes.txt. Keep both ARM targets. Review, test and merge. Debug-only builds are never valid stable updates.
2. Run **Build and test ViSave** manually from main. The tag must be visave- followed by the version code, such as `visave-9` for code 9. Keep publish and critical off for a dry run. The signing job verifies the real APKs against the package, certificate, ABI and version gates, then computes version.json using final file sizes and SHA-256 digests. It does not publish signed assets during a dry run.
3. Test an actual upgrade on a spare device before wide distribution. Use a matching signed stable candidate and install over the existing stable app without uninstalling. Check history, queue, local files, settings and first launch. The emulator preview smoke test uses a disposable key and does not substitute for this check.
4. After explicit release approval, use the same reviewed revision with publish enabled. Enable critical only for a mandatory release. Confirm the production environment approval. A draft is prepared with both signed APKs and version.json, then made public as Latest. Existing codes and tags must never be reused. Inspect any partial draft before proceeding.
5. Verify [version.json](https://github.com/shahrear-dev/ViSave/releases/latest/download/version.json) and both artifact hashes. Installed stable clients check on Dashboard startup at most once per 24 hours or on demand in Settings. Android requires user confirmation before installation. Until the first release is published, Settings may report that no release information is available.
