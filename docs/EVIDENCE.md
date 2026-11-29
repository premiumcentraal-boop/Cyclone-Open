# Engineering evidence

## 28 November 2026 — M00 / B001 baseline verification

- `main` at `b17162b91592408b06510d89f5bc92ba5e82ad93`. Foundation head and archived `SOURCE_SHA` both `da8aa05b3388b5c838f38d2a22b3787d4d2a090f`. PR #1 was open, mergeable, and had zero submitted reviews. [PR #1](https://github.com/premiumcentraal-boop/Cyclone-Open/pull/1)
- Build #3 and job `140035355365` completed successfully. The report shows 12 passing unit tests, zero lint errors, and four warnings (`OldTargetApi`, two `GradleDependency`, and `DataExtractionRules`). [Build #3](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/45856271927) · [Report archive](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/45856271927/artifacts/15135339683)
- Both downloaded ZIPs matched the GitHub digests. The APK archive was 8,262,051 bytes and contained the 23,802,175-byte APK, `SHA256SUMS`, and `SOURCE_SHA`. `sha256sum -c SHA256SUMS` and SDK 35.0.0 `apksigner verify --verbose --print-certs` passed. `aapt dump badging` reported `com.cyclone.open`, `0.1.0-alpha.1`, versionCode 1, minSdk 33, and target/compile SDK 35. [APK archive](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/45856271927/artifacts/15135543222)
- Read-only comparison confirmed the pinned Cyclone version `5.0.0-alpha.155.dev1` (versionCode 309) and that the copied `GlassOptics.kt` differs from upstream in its namespace and one documentation link. [Upstream version metadata](https://github.com/premiumcentraal-boop/Cyclone/blob/1ad783823c79960d9cc09935e8f46253c3823dcc/release/version.toml)

| Object | SHA-256 |
| --- | --- |
| APK ZIP | `8abf8ec208705cfb0bc6832bd75bfb4a992d1c7e85f177de80f6584fa9a26a35` |
| Report ZIP | `25f4b489b2786c4dc405e37e5410d6d3be255f0ed8e48e6d3c83098cdd350a25` |
| APK | `522ee752f7010863366323d901b037e91d69fa949bd781154472f942b5f4aa12` |
| Debug signer certificate (APK Signature Scheme v2) | `45854036eb13851edbfb5344b4ec2fd72161fe4474c7ae7d1bc1ede766f8c775` |

Pixel install, coexistence, Quick Settings, process death, and signing continuity are `NOT_RUN`. The foundation APK remains the preserved baseline. A new CI build may use a different debug certificate, so compare signers before attempting an update on a device with saved data.

## 28 November 2026 — M01 / B004 registry persistence

- Starting source `da8aa05b3388b5c838f38d2a22b3787d4d2a090f`, branch `hardening/registry-persistence`, based on PR #1. Upstream Cyclone source remains at the documented provenance pin.
- `RegistryStore` retains the same private path, schema, and Android `AtomicFile` recovery. Mutations validate the current data, sync the staged file, and verify publication by comparing the committed bytes. The app surfaces read failures and unconfirmed writes. An unconfirmed import keeps URI access when a saved reference might still need it.
- Android instrumentation exercises draft create, rename, select and remove across store reopen, malformed and unknown schemas, interrupted first and subsequent writes, legacy backup recovery, failed staging, and 20 concurrent changes. The interrupted-write fixtures stage actual platform `AtomicFile` writes. Full app process death, filesystem exhaustion, and sudden power loss need separate tests.
- Local Gradle 8.9 build passed `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest` with 12 unit tests and zero lint errors. `actionlint` passed. GitHub Actions build #4 at `f6fa52c4ea2bb7d29d67989e8bc284ad0bb7fd1c` also passed the APK build and its 12 unit tests, with zero lint errors and six warnings. The additional warnings concern available AndroidX instrumentation dependency updates. [Build #4](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46154724970) · [Lint and unit test reports](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46154724970/artifacts/15267187131)
- Build #4's downloaded APK ZIP SHA-256 was `251952de91df25b74c5a03307c7323b3a6a0e98de890f7a0fdb9b7038bf8b9fc`. Its `SOURCE_SHA` matched the PR commit, its APK SHA-256 was `9b6ccb107b1f2bca198c52798879b8707e586ca13d8ee3efa30b30518c25e4d8`, and `apksigner` verified it. The debug signer SHA-256 was `685425f117e5e29f69576135f487d45decbaaf6534a7206cd29273a0e62bee0b`, which differs from the baseline signer. Android requires signing continuity for an in-place update. [Build #4 APK archive](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46154724970/artifacts/15266662920)
- Build #4 instrumentation stopped before running any tests. The emulator reported `Unknown AVD name [cyclone-registry]`, and the ADB wait timed out with exit 124. The follow-up workflow sets a shared AVD directory, checks the emulator can list the AVD, and prints startup errors if the process exits or misses the boot deadline. [Emulator startup log](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46154724970/artifacts/15267203827)
- Build #5 at `0b1c9e45177718c8d93b7475f067dd05bc51f5d9` passed both jobs. The reports show 12 unit tests passed and zero lint errors with six warnings. Android 15 AOSP x86_64 emulator job `141010690761` ran all seven `RegistryStoreTest` cases with zero failures, errors, or skips. The downloaded instrumentation ZIP matched SHA-256 `e65d5d5fb63f02d6f567c104325c2be02b9aea9e265c598c2ae1ab829d06980e`. [Build #5](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46155353640) · [Instrumentation report](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46155353640/artifacts/15267870806)
- Build #5's downloaded APK ZIP matched SHA-256 `20585d81954b7fa17357ae832f89aa958989a9eb65646dd2c86f2c5a190a8da1`. Its `SOURCE_SHA` matched the PR commit, its APK SHA-256 was `fb593fa9a709dfdd28e40ac56cd07cfba58bb2362aef6d72dda1592267f9b90b`, and `apksigner` verified the debug signer `d5b41438d7ddbcdf35d63bbd09a536a9fa7f567e737099a6afdeaa2c2cfa0556`. The signing certificate differs from both earlier builds. [Build #5 APK archive](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46155353640/artifacts/15267378713)
- Rollback is a code revert. Registry schema, filename, and serialization remain compatible with the foundation. Keep the existing APK signer when updating an installed copy with saved data.
- Pixel hardware and Android guest execution are `NOT_RUN`. No local KVM or authorized Cuttlefish node was available. Google Play rights and application compatibility remain unverified.
- [Draft PR #2](https://github.com/premiumcentraal-boop/Cyclone-Open/pull/2) targets the foundation branch. Both PRs are open for review.

## 28 November 2026 — CI debug signing

Local Gradle verification passed `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest` with a disposable JKS injected through the workflow restore script. Both APKs and an app rebuild matched that certificate. The restore script rejected missing and malformed inputs and removed the temporary file after invalid input. The test keystore was disposed of. Owner secret provisioning, stable CI artifact comparison, and installed update data persistence are pending. [Signing setup](DEBUG_SIGNING.md)

Build #7 passed on `bc07d23b50d2c25755c3af3c0b5253a10da75020` and published test and lint reports. The signing secret was unavailable, so the workflow withheld the APK artifact. [Build #7](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46157681556)

## 28 November 2026 — M01 storage and recovery port

The Forge storage adapter adds private files, preferences, and cache areas and maps `ENOSPC` and `EDQUOT` to an actionable error. Android tests inject those errno values after a partial registry write. They compare the committed bytes and retry through the existing `RegistryStore`. A separate CI sequence force-stops the application between two instrumentation invocations and asserts a different process ID before checking state. These faults model a disk-full write. Whole-filesystem exhaustion and sudden power loss are separate cases. [Source provenance](UPSTREAM.md)

Build #8 passed on `4faf65e9b4ea62eb44bde326f43a20e68abd8b6f`. The Android 15 test archive shows ten instrumentation cases and both restart phases passing. I matched its ZIP digest before inspecting the results. [Build #8](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46158138124) · [Instrumentation reports](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46158138124/artifacts/15268856452)

## 28 November 2026 — transactionally provisioned profile volumes

New drafts prepare a private volume before the existing registry publishes them. App startup recovers the interrupted creation markers and provisions older drafts using their existing IDs. Recovery removes an empty unfinished volume, keeps prepared committed data, and defers cleanup if unexpected files are present. Removing a draft retains its profile files. The registry remains schema 1 with an optional volume marker. Profile volumes store controller files and preferences, and cache can be discarded by Android. Guest disks and guest filesystem behavior remain unverified.

Build #9 passed on `f348689dc08e11acd878db1cfa4d50be59961895`. Thirteen Android 15 tests and both restart phases passed. The second process retained data from the committed volume and cleaned an orphan left before publication. [Build #9](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46158646840) · [Instrumentation reports](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46158646840/artifacts/15268792600)

## 28 November 2026 — M03 typed switch journal

The switch coordinator writes preflight, prepare, and confirm to a separate AtomicFile journal before calling the runtime. Recovery clears an interrupted operation and retains the last confirmed lease. A confirmation with a different target or generation is rejected. The app routes its Android Home action through the host adapter, and draft selection still uses the registry. Guest adapters return `NOT_IMPLEMENTED`. Tests use a fake adapter for positive attachment and cover timeout, interruption, stale messages, and a wrong target.

Build #10 passed on `c090890fe496d536686b47f511dbb10169be248b`. The downloaded Android 15 report contains 14 successful tests and two successful restart phases. Lifecycle unit tests used typed fixture responses. [Build #10](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46158968287) · [Instrumentation reports](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46158968287/artifacts/15268932739)

## 28 November 2026 — profile gallery and Aurora

The app uses the adapted glass theme and labelled profile cards. Glass selection motion snaps when Android disables animations. Aurora is an in-app sheet with access to Android Home and the saved draft list. The image chooser searches every imported reference, including results beyond the first eight. Compose tests cover semantic selection and action labels, the Home action in Aurora, and selecting a search result. Manual TalkBack, font-scale and device checks remain separate. [Source provenance](UPSTREAM.md)

Build #11 passed on `ceafbe68199893433593ca5f46f979dd8b3fdd00`. The verified test archive contains 17 successful Android 15 instrumentation cases and both restart phases. [Build #11](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46159591823) · [Instrumentation reports](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46159591823/artifacts/15269158163)

## 28 November 2026 — M01 registry and document grants

An Android ViewModel owns in-flight registry operations across activity recreation. UI instances observe committed records from the same store. Image references release access only when no saved reference needs it. Startup reconciles interrupted-import grants, and a failed import retains its grant if the saved state is uncertain. Recheck verifies the current bytes, and Restore access verifies the original document and digest before renewing a revoked grant. Instrumentation covers duplicate references, failed publication, revoked access, changed input and activity recreation.

Build #12 passed on `3fadc9e70dd76b61f5e6e665411affcf020ce2e2`. The verified archive contains 21 passing Android 15 tests and both force-stop phases. Grant and provider scenarios use controlled fixtures. No downloadable APK was published because the owner signing secret was unavailable. These results close M01 at CI scope. [Build #12](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46160032575) · [Instrumentation reports](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46160032575/artifacts/15268864972)

## 28 November 2026 — Cloak reuse for references and readiness

- Starting source was Cyclone Open PR #2 at `7445be5d91b0bdf792dd8b243b281d6a39b0b875`. Build #13 passed both jobs at that exact head. PR #1 remained open at `da8aa05`. [PR #2](https://github.com/premiumcentraal-boop/Cyclone-Open/pull/2) · [Build #13](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46160486001)
- The app reads a bounded, versioned catalog bundled in the APK. Saved draft records refer to an optional reference ID and revision. A stale or missing reference cannot create a new volume. Existing drafts still load with their original IDs. Validation rejects unknown fields, duplicate entries and malformed data. [Catalog sources](UPSTREAM.md)
- Draft confirmation revalidates the catalog digest, reference revision, image metadata and memory choice under the same registry lock used for volume publication. The review creates no volume. Retrying the same approved instance preserves its first publication, and the existing startup journal reconciles interruptions. Runtime Doctor observes controller facts only. The qualification evaluator keeps application compatibility, isolation, Google Play licensing, store and certification checks independent and invalidates evidence after expiry or scope changes, including a new guest generation.
- `python3 -B -m unittest discover -s tools/qualification -p 'test_*.py' -v` passed two preflight tests. The workspace probe exited `2` with host ABI mismatch, KVM missing, and missing pinned artifacts and build ID. The workspace reported 61,799,059,456 free bytes in the selected directory. No Pixel was attached. Actual guest boot, functional isolation, and application compatibility remain `NOT_RUN`. [Cuttlefish preflight](CUTTLEFISH_REFERENCE.md)

## 28 November 2026 — deferred Cloak ports

- PR #3 at `f9cf1d7f90ad09c06f2a2234958e76076df27aeb` passed build #14 after retrying a Maven Central HTTP 429 on the same commit. PR #3 was marked ready after both jobs passed. PRs #1 through #3 remain unmerged. [Build #14](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46169697708)
- Draft settings backups store a label, requested backend and memory, reference revision and image digest in a synced private directory. Restore requires a unique matching imported image and a fresh review. The normal creation transaction allocates a new empty profile volume. The snapshots are local to this installation and contain no guest disk data, document URI or original instance ID. [Source provenance](UPSTREAM.md)
- Build #15 passed at `15a377261cd77958cbd9167310598150bf674b56` with 22 unit tests, 29 Android 15 emulator tests, both force-stop phases and zero lint errors. Verified the ZIP digests before reading the strict-parser, backup rollback, and restore results. The owner signing secret was unavailable. [Build #15](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46173464998) · [Instrumentation](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46173464998/artifacts/15275070965)
- The operations history stores up to 48 typed controller runs. Runtime Doctor displays outcomes and fixed reasons. Aurora flags an interrupted last operation and keeps Android Home available. On restart, unfinished history records become interrupted and the separate registry and volume journals keep responsibility for actual recovery. Neither history nor the additional Pixel references can qualify a guest.
- Build #16 passed at `fea24e017628a2b97b58171bbb3236bfef7388b0` with 22 unit tests, 31 Android 15 emulator tests, both force-stop phases and zero lint errors. Both downloaded report digests matched. The diagnostics tests covered interrupted operations, the record limit, redaction and operation access when history is corrupt. The owner signing secret was unavailable. [Build #16](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46174117732) · [Instrumentation](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46174117732/artifacts/15275340610)

## 28 November 2026 — offline runtime qualification

- Locally passed eight Python tests covering host preflight, changed pins and symlinks, strict report scope, distinct target and capture requirements, and both positive and negative A/B observations. These use synthetic bytes.
- Ran the command-line pin and inspect flows for both backends with synthetic bytes. Both pins matched. This x86_64 workspace blocked the ARM64 Cuttlefish plan with an ABI mismatch and missing KVM. The AVF plan blocked on authorized Android-host access and unverified backend/image compatibility. The offline compatibility CLI reported `FIXTURE_MATCHED` for eight scoped cases. Guest execution and certification remained `NOT_RUN`. Actual application, hardware, security and Google Play acceptance remain open. [Qualification guide](RUNTIME_QUALIFICATION.md)
- Build #17 passed at `033de525555e73082111e4b1d05f9497e823436c` with the eight Python tests, 22 JVM tests, 31 Android 15 emulator tests, both force-stop phases and zero lint errors. The report archive digests matched. The owner signing secret was unavailable. [Build #17](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46174663182) · [Instrumentation](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46174663182/artifacts/15275495955)

Runtime Doctor now inspects the selected draft's private directory and persisted image read grant without provisioning a volume or reading image contents. It clears the displayed facts when a different draft is selected. The Android tests exercise selected-target scope and verify the panel distinguishes a missing directory from a held grant. Guest disks and trusted image manifests remain separate checks.

## 29 November 2026 — draft stages and startup recovery

Draft creation and restore record approval validation, profile storage preparation and registry publication stages. Recovery records the final observed stage for interrupted operations without promoting them to success. The storage journal independently reports retained committed volumes, cleared unfinished preparations and checks deferred to preserve unexpected data. The gallery and Aurora link to recovery details in Runtime Doctor. [Source provenance](UPSTREAM.md#coverage-checklist)

## 29 November 2026 — controller destinations

The five-destination app shell adds Live Control and Settings. Live Control reports no guest connection and offers host-owned Aurora and runtime readiness. Settings shows local data handling, motion behavior and the actual bundled MIT notice. The Phones gallery filters drafts by name. Screenshot review, manual TalkBack and a real viewer remain open.

## 29 November 2026 — runtime and native workspace boundaries

The switch coordinator requires matching display evidence after the initial frame and input path agree. Its in-process input broker validates device, generation, session ID, expiry and sequence. Process restart and uncertain guest switches return to the host without reusing an earlier guest lease. The production guest adapters remain unavailable. Runtime Doctor identifies the current Android user kind. A typed Android-owned settings handoff has an explicit fallback and exposes no privileged provisioning. Actual two-user switching, isolation and capability measurement remain open.

## 29 November 2026 — signed managed images

The offline repository checks exact signed manifest bytes, owner-supplied trust and revocation, ABI and backend compatibility, signed sizes and container shape. It publishes a synced read-only copy within a configured quota. Local tests use ephemeral signature fixtures, tampering, an incompatible manifest, ENOSPC and interrupted staging. The app's imported Android references remain unqualified. [Managed images](MANAGED_IMAGES.md)

## 29 November 2026 — backend and viewer contracts

Cuttlefish switch requests carry tenant, node, backend, target, generation and idempotency scope. Replies must match the request and confirmation requires viewer evidence. The production app has no paired channel. Pixel AVF, Cuttlefish and genuine stock Android have separate hardware observation scopes. Tests use fixture observations for freshness, renderer and peripheral boundaries, and verify rotation and letterbox mapping and consent revocation. Hardware acceptance stays open and no guest was started. [Qualification matrix](QUALIFICATION_MATRIX.csv)

## 29 November 2026 — encrypted offline cold backup

The pilot encrypts a bounded stopped-volume file to an operator-approved certificate. Recovery requires the trusted ciphertext pin, source instance and base image digest and publishes only a new file after authenticated decryption and content verification. Local fixtures cover round-trip bytes, tampering, scope mismatch, interrupted staging and no-clobber behavior. Guest backup and restore remain `NOT_RUN`. [Cold backup guide](COLD_BACKUP.md)

## 29 November 2026 — independent distribution rights

An independently reviewed record binds Google Play rights to the exact backend and image with expiry. Qualification-only authorization remains below distribution approval. Unit fixtures cover a claimed licensing outcome in a runtime report, expired records, changed image scope and missing certification. Written rights and all Google Play functionality remain unverified. [Ecosystem qualification](ECOSYSTEM_QUALIFICATION.md)

## 29 November 2026 — release evidence

CI verifies the built APK signature, exact source SHA, `com.cyclone.open` package, Android 13 minimum and bundled MIT notice. Reports retain the APK digest, signer scope, permission inventory and resolved runtime dependency listing. Publishing a downloadable APK still uses the owner-secret gate. Physical acceptance and production release remain open. [Signing setup](DEBUG_SIGNING.md)

### Verified stack

| Slice | Exact source | CI evidence |
| --- | --- | --- |
| Handoff and milestone coverage | `1ddd8a21502beb9ee7669d11c2d87e8bb98e9c21` | [Build #19](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46212098071) |
| Draft recovery | `b29f99d543cc191203308ac6d6684f027670f0f3` | [Build #20](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46212396996) |
| Controller destinations | `2c848ad2e8e24e551809c0397e22438c09331cde` | [Build #21](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46212585556) |
| Runtime and native workspace | `87af732d4d3754d0606181136f6703793843a2fb` | [Build #22](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46212952428) |
| Signed managed images | `c58b038ed9be4d45e6b8228f43fe8e260b5cd943` | [Build #23](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46213037037) |

The stacked PR descriptions record exact checks after CI finishes for each later slice.

## 29 November 2026 — adaptive controller

The glass controller uses the Android appearance setting and maintains the existing reduced-motion preference. Instrumentation covers all five destinations at 320 dp and 150% text size, plus host escape on the 360 dp dark layout. CI captures real Android controller screenshots for review. These controller tests leave guest execution and physical TalkBack acceptance open.

Build #35 verified the full-width compact menu and selected navigation semantics. Visual review confirmed complete labels at 320 dp and 150% text and an unbroken five-item bar in the 360 dp dark view. Both verified captures are in the Android 15 artifact. [Build #35](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46219724808) · [Screenshot evidence](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46219724808/artifacts/15293810822)

## 29 November 2026 — durable switch receipts

Switch intents persist a request ID, target and expected generation before runtime steps. Recovery reuses a completed host receipt and rejects interrupted work, conflicting IDs and stale generations without repeating the side effect. A failed final journal publication is injected in the JVM tests. The Android test reopens an actual AtomicFile. Guest adapters still resolve to unavailable in production.

Build #29 passed both jobs at `72c629762cf93f14f17209a0795d60ab11027e4f`. This verifies M03 at the adapter, operation journal and controller scope. [Exact CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46218512404)

## 29 November 2026 — native Android user isolation

The dedicated CI emulator test checks whether the system image supports a second full Android user. When supported, it installs the controller and test packages into that user, checks private file isolation, switches back, and verifies the original data. A single-user emulator produces an explicit `NOT_RUN` report. Physical settings navigation, an authorized companion and all guest execution remain open.

Build #30 reported capability for four Android users and passed the three isolated setup, switch and return phases. The verified artifact contains `CI_EMULATOR_VERIFIED`. [Exact CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46218663473) · [Native evidence](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46218663473/artifacts/15292533207)

## 29 November 2026 — signed image downloads

The host image repository adds publisher-signed HTTPS sources, bounded range resume, a minimum patch policy and quota checks before final immutable publication. Local tests exercise an interrupted response, correct resume, malformed ranges, rejected cleartext and duplicate publication. The controller screenshot step captures after reinstall and checks PNG signatures before upload.

Build #31 passed both jobs and supplied valid light and dark screenshot PNGs. Visual review identified that 150% text could split labels in the five-item bottom bar. The subsequent compact layout uses a full-width navigation menu. [Build #31](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46218881971)

The same run verified the M07 host repository acceptance. Fixture signatures bind publisher, source, release, license and image bytes. Tests reject invalid publisher signatures and ranges, preserve publication through failures, and enforce quotas. The added loopback test exercises real certificate validation and redirect rejection with a fixture issuer. No externally approved production image or Android activation was tested.

## 29 November 2026 — paired-node client and disconnect recovery

The client pins the HTTPS peer certificate alongside platform trust validation. A short-lived tenant-scoped grant stays out of the protocol body. The reply must repeat the exact request and carry valid display proof for attachment. A disconnect invalidates only the active matching display. JVM fixtures exercise wrong-tenant grants, reply scope and late disconnect callbacks. No production node is paired. [Node protocol](REMOTE_SESSION_PROTOCOL.md)

Build #32 passed both jobs at the scoped viewer client head. [Exact CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46219092081)

## 29 November 2026 — restore storage admission

The cold-file restore checks signed archive metadata, the target quota and actual free space before copying volume bytes. An injected `ENOSPC` after partial writes leaves the original archive and committed file untouched. The same archive restores successfully on retry. Guest-volume recovery and soak tests remain open. [Cold backup](COLD_BACKUP.md)

Build #33 passed both jobs at the restore budget head. [Exact CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46219340595)

## 29 November 2026 — app workflow coverage

The offline app workflow assessor validates catalog and runtime scope, distinct package, version and action combinations and pinned captures. Local fixtures cover a full set of 100 cases, incomplete evidence and duplicate definitions or captures. Guest execution, Google Play rights, and certification remain `NOT_RUN`. [App workflow scope](ECOSYSTEM_QUALIFICATION.md#app-workflow-coverage)

Build #34 passed on the same commit after the emulator job was retried following Maven Central rate limiting. [Exact CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46219405398)

## 29 November 2026 — release acceptance boundaries

The Android controller emulator reinstalls the same APK between force-stop phases to check storage preservation. It then uninstalls the controller and verifies removal in the system user. Reference review exposes source domains and date with runtime compatibility status in its own row. Virtual hardware evidence now requires the image digest, while stock hardware uses its reviewed firmware scope. Cross-version owner signing, physical tests and guest execution remain open. [CI signing](DEBUG_SIGNING.md) · [Fleet plan](FLEET_QUALIFICATION.md)

Build #35 passed at `b0f6f13a8280b745436045c9236695cc26180030` with 35 JVM tests, 19 offline Python tests, 39 connected Android cases and both force-stop phases. All three native user phases, both screenshot cases and reinstall and uninstall passed. Verification and instrumentation archive digests matched. Lint reported eight warnings and zero errors. The report records `TEST_BUILD_KEY`, and the owner key remained unavailable. [Verification](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46219724808/artifacts/15293715550) · [Android evidence](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46219724808/artifacts/15293810822)

## 29 November 2026 — native workspace acceptance

Build #36 verified two full Android emulator users with app data isolation and return. The extended fixture exercises the actual registry and volume store using the same logical draft ID in both native users. The controller uses Android's current user and unlock state to decide whether it can dispatch Android Settings. Native user tests do not boot a Cyclone guest. [Build #36](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46220343452)

Build #37 passed both CI jobs for the enhanced native workspace adapter at `50a2219a2f80a8dbab7e39e1f2a4b56aae82c1c2`. [Native CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46222603034)

The exact build #37 native report verified all three phases using the enhanced private registry and volume tests. [Native report](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46222603034/artifacts/15295040444)

## 29 November 2026 — remote node admission

The node contract checks the transport-authenticated tenant, exact target and expiry before dispatch. The node owns the target-to-volume assignment and accepts ordered idempotent stages. Transport interruption leaves the stage unavailable until fresh preflight. JVM fixtures connect the existing client to an in-process gate. The server transport, persistent node driver and guest execution remain external. [Node protocol](REMOTE_SESSION_PROTOCOL.md)

Build #38 passed both jobs at `ad80d63eaa3e393e20428168d8f601cd625100b1`. [Node CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46234763860)

## 29 November 2026 — viewer input and Aurora escape

Aurora revokes active guest input before launching Android Home and confirms host routing separately. In-flight display confirmation cannot bind a new guest session during host escape. A typed pointer route maps coordinates and checks the active session, device, generation and sequence before local enqueue. The software test repeats 100 fixture switches and rejects stale, out-of-frame and replayed input. Live frames, audio, frozen-guest measurements and real switch trials remain external.

Build #39 passed both jobs at `e6e2c39a49107f770d007d268c316360f46c447d`. [Viewer CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46234942176)

## 29 November 2026 — backup process recovery

In addition to the authenticated restore and disk-full fixtures, a child process exits abruptly after syncing private staged bytes without publishing the target. The next process takes the lock, cleans and syncs abandoned staging, and restores the original encrypted archive to a new file with exact bytes. Host files and archived bytes are preserved. Guest rollback and soak remain external. [Cold backup scope](COLD_BACKUP.md)

Build #40 passed both jobs at `efa9d831cb5df136de1855667afc546cdaeda187`. [Restore CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46234995511)

## 29 November 2026 — signed rights intake

The offline intake verifies Ed25519 signatures over exact rights records and checks reviewer revocation, pinned runtime and image, expiry and written evidence digest. Tests reject tampering, a changed image, an expired interval and altered written evidence. The CLI reports the validated record's declared decision. Guest execution, legal rights acceptance and certification stay NOT_RUN. [Ecosystem records](ECOSYSTEM_QUALIFICATION.md#signed-rights-intake)

Build #41 passed both jobs at `5a72be6d6272abe9b0d22c37d7d8b17075fe7fc3`. [Rights-intake CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46235170867)

## 29 November 2026 — reference capability compatibility

The reference assessor takes an independently supplied observed resolution and refresh from one mode and the actual memory budget. It rejects a changed image, backend, generation or expired observation and reports separate limits for display, refresh and memory. The production app keeps the compatibility row at Not run until measured evidence is available. Virtual templates retain their manufacturer source labels. OEM fallback remains external.

Build #42 passed both jobs at `1509607182ddfdc89c986eeefca649a989da98d9`. [Catalog CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46235296411)

## 29 November 2026 — signed release manifest

The offline verifier checks the detached release approval, both exact APK digests and source records, actual Android package/minimum/version and signer, and the runtime scope bound to the candidate APK, image, backend and firmware. A test-signer report, changed bytes, downgrade or wrong runtime scope fails. CI parses the real built APK with the production metadata inspector. The previous controller-only emulator acceptance remains build #36. Owner signing, cross-version installation and production release remain external. [Signing workflow](DEBUG_SIGNING.md#signed-release-verification)

Build #43's build job passed at `583442e6b8087b1a97d1e8e3389bab8f03e260e5`. The verified archive records 43 JVM tests, zero lint errors, eight warnings, exact source and the test-signed APK. It did not contain a downloadable owner-signed artifact. Android controller installation evidence remains scoped separately. [Release CI](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46235580996) · [Verification archive](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46235580996/artifacts/15300005979)
