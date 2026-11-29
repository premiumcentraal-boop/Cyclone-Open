# CI debug signing

Every published CI APK for `com.cyclone.open` uses the Cyclone Open debug certificate from the repository secret. The workflow restores the keystore into the runner's temporary directory and deletes it before the jobs finish. The downloadable ZIP includes the APK, `SHA256SUMS`, `SOURCE_SHA`, and `APK_SIGNER_SHA256`.

## One-time setup

Back up the keystore in owner-controlled storage. Use the same file for every run and keep it outside Git. To start a new Cyclone Open debug signing identity, generate a keystore once in a private directory.

```sh
umask 077
keytool -genkeypair -keystore cyclone-open-debug.jks -storetype JKS \
  -alias androiddebugkey -storepass android -keypass android \
  -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Cyclone Open CI Debug'
```

While authenticated as a repository administrator, pipe the encoded file straight to the repository Actions secret.

```sh
base64 < cyclone-open-debug.jks | tr -d '\n' | \
  gh secret set CYCLONE_OPEN_DEBUG_KEYSTORE_B64 --repo premiumcentraal-boop/Cyclone-Open
```

The standard debug alias and passwords are part of the build configuration. Protect the keystore bytes and their Base64 encoding as the signing credential. Fork PRs and runs without the secret can still run checks using disposable test APKs inside CI. APK publication is disabled for those runs. An invalid configured secret fails the workflow.

CI includes the exact source SHA, APK digest, certificate verification, package identity, permissions, and runtime dependency inventory in `verification-reports`. `SIGNING_SCOPE` identifies an owner-key or test-key build. Owner-key verification and downloadable APK publication follow the existing secret gate. Production release additionally requires the approved signing identity, update and uninstall evidence, security review, and the applicable runtime and hardware gates. [Milestone status](MILESTONES.md)

## Verify update compatibility

Check `APK_SIGNER_SHA256` in two successive CI artifacts, then verify both APKs with `apksigner verify --print-certs`. The signer must match across artifacts. To test an update, use an authorized emulator or test handset. Install the first APK, create persistent test data, update with `adb install -r`, and check that the data survives.

Existing artifacts signed before this setup may have different certificates. Android rejects those as in-place updates across signing identities. Keep installed data and use an approved backup or migration procedure if an existing installation needs to cross that boundary. This key is for Cyclone Open debug CI only.

The controller emulator records same-candidate reinstall and uninstall in `install-evidence/`. Registry data is checked after reinstall; package removal is checked after uninstall. Owner-key continuity across different APK versions remains a separate release check.

## Signed release verification

The release verifier takes an operator-approved reviewer PEM, a detached Ed25519 signature, and a schema-1 manifest. The manifest identifies `package`, `min_sdk`, `signer_sha256`, `key_sha256`, `previous` and `candidate`. Both APK records contain `source_sha`, `apk_sha256` and `version_code`. The manifest also pins `runtime_evidence_sha256`, `image_sha256`, `backend_sha256` and `firmware_sha256`. The runtime scope report is schema 1 and carries the candidate `source_sha`, `apk_sha256` and the three runtime pins. Keep that scope report and its underlying lab captures together under the approved release record.

Supply both unmodified APKs and the `verification/` directories from their exact owner-key runs. The verifier checks the actual APK certificates and metadata with Android SDK build tools, the owner certificate pin and increasing version codes. The approved signing process supplies the manifest and its signature. The verifier produces review evidence. Installation, production approval and publication are independent acceptance checks.
