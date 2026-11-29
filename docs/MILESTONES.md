# Milestone status

Baseline for 29 November 2026 is the exact PR #7 head `435a4438b6d00b8c4c1110d19d31bac1202287fb`. Build #18 passed with 22 JVM tests, eight Python tests, 33 Android 15 emulator tests and both force-stop phases. Physical acceptance and guest execution remain `NOT_RUN`. [Build #18](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46175197936)

`CI_VERIFIED` closes the milestone at its source and CI scope. `PARTIAL` records usable implementation with unmet gates. `BLOCKED_HARDWARE` records a required device or host that is unavailable. `NOT_RUN` records work with no implementation evidence. The qualification matrix tracks individual tests and the machine-readable backlog tracks dependencies. [Qualification matrix](QUALIFICATION_MATRIX.csv) · [Backlog](TASK_BACKLOG.json)

| ID | Milestone | Status | Evidence and remaining gate |
| --- | --- | --- | --- |
| M00 | Preserve green APK baseline | CI_VERIFIED | Original build #3 APK archive, SHA and signer verified. Owner-signed update and physical install pending. [Baseline](EVIDENCE.md#28-november-2026--m00--b001-baseline-verification) |
| M01 | Core hardening | CI_VERIFIED | Android registry, grants, corruption, activity recreation, force-stop, transaction and disk-full checks passed. [Registry evidence](EVIDENCE.md#28-november-2026--m01-registry-and-document-grants) |
| M02 | Premium interface | PARTIAL | The five-destination shell includes a searchable gallery, disconnected Live Control and local settings. Screenshot and manual TalkBack review remain open. [UI evidence](EVIDENCE.md#29-november-2026--controller-destinations) |
| M03 | Typed lifecycle and runtime | PARTIAL | Persisted switch stages require target-bound display evidence. Input leases enforce scope, expiry and replay protection. Actual lifecycle transport remains open. [Contract evidence](EVIDENCE.md#29-november-2026--runtime-and-native-workspace-boundaries) |
| M04 | Native workspace | PARTIAL | Reports the current Android workspace and offers an Android-owned settings handoff. Authorized two-user switching, app provisioning and return remain open. [Contract evidence](EVIDENCE.md#29-november-2026--runtime-and-native-workspace-boundaries) |
| M05 | Pixel feasibility | BLOCKED_HARDWARE | Needs an ADB-authorized Pixel 8, observable firmware support and a supported AVF capability test. [Lab plan](RUNTIME_QUALIFICATION.md) |
| M06 | Linux Android reference | BLOCKED_HARDWARE | The workspace has no KVM. Needs an authorized KVM host and a matched AOSP artifact pair. [Measured preflight](CUTTLEFISH_REFERENCE.md) |
| M07 | Image repository | PARTIAL | The offline repository verifies owner-trusted manifests and publishes bounded managed copies. Android installation, downloads, reviewed release catalog and updates remain open. [Managed images](MANAGED_IMAGES.md) |
| M08 | Local graphical Android guest | BLOCKED_HARDWARE | Needs a confirmed full-Android backend on the Pixel, a matching image and a working display and input path. [Lab plan](RUNTIME_QUALIFICATION.md) |
| M09 | Remote VM adapter | PARTIAL | The Cuttlefish adapter validates scoped node replies and idempotency. Peer authentication, node deployment and a private session remain open. [Backend contracts](EVIDENCE.md#29-november-2026--backend-and-viewer-contracts) |
| M10 | Viewer and Aurora | PARTIAL | Host Aurora, input leases and rotation-aware coordinate mapping are implemented. Guest surfaces, input transport and verified switch trials remain open. [Backend contracts](EVIDENCE.md#29-november-2026--backend-and-viewer-contracts) |
| M11 | GPU and media | BLOCKED_HARDWARE | Separate scoped renderer and codec observations have fixture coverage. Needs a real guest and measured performance. [Backend contracts](EVIDENCE.md#29-november-2026--backend-and-viewer-contracts) |
| M12 | Virtual hardware | BLOCKED_HARDWARE | Per-session consent and revocation policy have fixture coverage. Needs actual camera, microphone, audio and location integration. [Backend contracts](EVIDENCE.md#29-november-2026--backend-and-viewer-contracts) |
| M13 | Reliability and data protection | PARTIAL | Local draft recovery and an encrypted offline cold-file backup pilot exist. Guest-volume restore, rollback and soak remain open. [Cold backup](COLD_BACKUP.md) |
| M14 | Licensing and compatibility | PARTIAL | Rights have an independent reviewed record with target and expiry checks. Distribution approval, authorized targets and real app measurements remain open. [Ecosystem qualification](ECOSYSTEM_QUALIFICATION.md) |
| M15 | Reference catalog | PARTIAL | Four virtual references carry sourced display facts. Runtime compatibility and actual capabilities remain open. [Provenance](UPSTREAM.md#operation-diagnostics-and-additional-references) |
| M16 | Genuine physical backend | BLOCKED_HARDWARE | Stock Android has a distinct evidence scope. Needs an authorized stock phone and actual connection and control evidence. [Matrix](QUALIFICATION_MATRIX.csv) |
| M17 | Release engineering | PARTIAL | CI records exact source, APK digest, signature, package, permissions and dependency evidence. Owner signing, update acceptance and production review remain open. [CI signing](DEBUG_SIGNING.md) |
| M18 | Optional scale and economy | NOT_RUN | Depends on a qualified premium backend and measured cost and tenant isolation. [Backlog](TASK_BACKLOG.json) |
