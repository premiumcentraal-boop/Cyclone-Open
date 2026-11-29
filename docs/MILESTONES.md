# Milestone status

Baseline for 29 November 2026 is the exact PR #25 head `1074f0736e1476aa6071010a49781c4c7e5e26a8`. Build #36 passed with 35 JVM tests, 20 Python tests and 39 Android 15 emulator tests. Guest execution and physical acceptance remain `NOT_RUN`. [Build #36](https://github.com/premiumcentraal-boop/Cyclone-Open/actions/runs/46220343452)

`CI_VERIFIED` records verified software scope. Independent external gates remain in the table below. `PARTIAL` records unverified software requirements. `BLOCKED_HARDWARE` identifies a milestone whose main result needs an unavailable device or host. `NOT_RUN` records unperformed work. The qualification matrix tracks individual tests and the machine-readable backlog tracks dependencies. [Qualification matrix](QUALIFICATION_MATRIX.csv) · [Backlog](TASK_BACKLOG.json)

| ID | Milestone | Status | Evidence and remaining gate |
| --- | --- | --- | --- |
| M00 | Preserve green APK baseline | CI_VERIFIED | Original build #3 APK archive, SHA and signer verified. Owner-signed update and physical install pending. [Baseline](EVIDENCE.md#28-november-2026--m00--b001-baseline-verification) |
| M01 | Core hardening | CI_VERIFIED | Android registry, grants, corruption, activity recreation, force-stop, transaction and disk-full checks passed. [Registry evidence](EVIDENCE.md#28-november-2026--m01-registry-and-document-grants) |
| M02 | Premium interface | CI_VERIFIED | Build #35 verified five destinations at 320 dp and 150% text, light and dark screenshots, and host escape. Physical TalkBack acceptance remains open. [UI evidence](EVIDENCE.md#29-november-2026--adaptive-controller) |
| M03 | Typed lifecycle and runtime | CI_VERIFIED | Build #29 verified durable switch receipts, generation binding, interrupted recovery and explicit unavailable adapters. Live transport is tracked under M09 and M10. [Contract evidence](EVIDENCE.md#29-november-2026--durable-switch-receipts) |
| M04 | Native workspace | CI_VERIFIED | Two Android emulator users preserve separate controller data and return. The settings adapter reports the current workspace and unlock state. [Native software evidence](EVIDENCE.md#29-november-2026--native-workspace-acceptance) · [External gates](#external-acceptance) |
| M05 | Pixel feasibility | BLOCKED_HARDWARE | Needs an ADB-authorized Pixel 8, observable firmware support and a supported AVF capability test. [Lab plan](RUNTIME_QUALIFICATION.md) |
| M06 | Linux Android reference | BLOCKED_HARDWARE | The workspace has no KVM. Needs an authorized KVM host and a matched AOSP artifact pair. [Measured preflight](CUTTLEFISH_REFERENCE.md) |
| M07 | Image repository | CI_VERIFIED | Build #31 verified host signature and source validation, quota, resume, patch policy and atomic publication. Approved production image records and Android activation remain open. [Managed images](MANAGED_IMAGES.md) |
| M08 | Local graphical Android guest | BLOCKED_HARDWARE | Needs a confirmed full-Android backend on the Pixel, a matching image and a working display and input path. [Lab plan](RUNTIME_QUALIFICATION.md) |
| M09 | Remote VM adapter | PARTIAL | The paired client and node admission contract enforce tenant and target scope, ordered idempotent stages and per-target volumes. Exact-head contract evidence is tracked here. [Node evidence](EVIDENCE.md#29-november-2026--remote-node-admission) · [External gates](#external-acceptance) |
| M10 | Viewer and Aurora | PARTIAL | Host escape revokes guest input immediately. Typed pointer routing combines active lease and rotation checks and has 100 fixture switches. Exact-head software evidence is tracked here. [Viewer evidence](EVIDENCE.md#29-november-2026--viewer-input-and-aurora-escape) · [External gates](#external-acceptance) |
| M11 | GPU and media | BLOCKED_HARDWARE | Separate scoped renderer and codec observations have fixture coverage. Needs a real guest and measured performance. [Backend contracts](EVIDENCE.md#29-november-2026--backend-and-viewer-contracts) |
| M12 | Virtual hardware | BLOCKED_HARDWARE | Per-session consent and revocation policy have fixture coverage. Needs actual camera, microphone, audio and location integration. [Backend contracts](EVIDENCE.md#29-november-2026--backend-and-viewer-contracts) |
| M13 | Reliability and data protection | PARTIAL | Authenticated cold-file restore checks quota and free space. Software tests cover process death, interrupted staging, tampering, no-clobber and disk-full retry. [Backup evidence](EVIDENCE.md#29-november-2026--backup-process-recovery) · [External gates](#external-acceptance) |
| M14 | Licensing and compatibility | PARTIAL | The assessor checks coverage of 100 distinct app workflows and keeps rights independent. Written approval, authorized targets and real app measurements remain open. [Ecosystem qualification](ECOSYSTEM_QUALIFICATION.md) |
| M15 | Reference catalog | PARTIAL | Draft review shows the provenance of public display facts separately from runtime compatibility. Actual capabilities and genuine OEM fallback remain open. [Provenance](UPSTREAM.md#operation-diagnostics-and-additional-references) |
| M16 | Genuine physical backend | BLOCKED_HARDWARE | Stock Android has a distinct evidence scope. Needs an authorized stock phone and actual connection and control evidence. [Matrix](QUALIFICATION_MATRIX.csv) |
| M17 | Release engineering | PARTIAL | Build #35 verified same-candidate reinstall, controller data preservation and uninstall. Signed cross-version updates, the owner key and production review remain open. [CI signing](DEBUG_SIGNING.md) |
| M18 | Optional scale and economy | NOT_RUN | The qualification plan is recorded. Benchmarking depends on a qualified premium backend, authorized tenants and measured cost. [Fleet qualification](FLEET_QUALIFICATION.md) |

## External acceptance

These gates remain open independently of the software status. `BLOCKED` identifies the external requirement. Any unperformed guest or physical test remains `NOT_RUN` in test evidence.

| Check | Acceptance | Status | Exact unblock requirement |
| --- | --- | --- | --- |
| EXT04A | Pixel workspace creation and return | BLOCKED | Provide an ADB-authorized Pixel 8 on its target firmware with Android multiple users enabled and owner consent to create or use a second full user. Exercise Android Settings, enter each user, and verify return and data isolation. |
| EXT04B | Companion provisioning | BLOCKED | Provide an owner-approved companion package and signing identity for the same Pixel, with permission to install in both users. Verify presence, app scope and the return handshake in each user. |
| EXT09A | Authorized Cuttlefish node and lifecycle | BLOCKED | Provide an owner-authorized Linux host with working KVM, matched pinned host and guest artifacts for its ABI, a reviewed node deployment with TLS certificate and tenant credentials, and a qualified Cuttlefish driver. Measure real start, stop, reconnect, and per-device storage. |
| EXT09B | Private remote viewer transport | BLOCKED | Provide private authorized connectivity to the deployed node and a reviewed TLS-authenticated WebRTC or equivalent session transport. Verify first frame, routed input, credential expiry and reconnection against a real remote guest. |
| EXT10A | Real viewer and Aurora acceptance | BLOCKED | Provide a qualified local AVF or authorized remote Cuttlefish guest and a working private frame, audio and input transport. Measure first frame, touch, audio, rotation, input isolation and return to Android Home while the guest is frozen. |
| EXT10B | Live switch repetition | BLOCKED | Provide two separately provisioned real guests on a qualified backend and a private viewer. Record 100 completed switches with exact target, generation, first frame, input isolation and recovery evidence. |
| EXT13A | Guest backup and rollback | BLOCKED | Provide a qualified guest with an owner-approved disposable persistent volume, approved encryption recipient and isolated restore target. Stop the guest, verify a real cold backup and restore, then test approved image update and rollback with app data preserved. |
| EXT13B | Host reboot and soak | BLOCKED | Provide the same qualified runtime and a scheduled host outage window with owner-approved workloads and durable telemetry. Measure crash and host reboot recovery and complete the 24-hour and 168-hour soak runs. |
