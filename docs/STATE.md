# Cyclone Open engineering state

Updated 29 November 2026. The milestone table records M00–M18 software evidence and the external acceptance required for each remaining gate. Unperformed guest and physical tests remain `NOT_RUN`. [Milestone status and external requirements](MILESTONES.md)

The app manages the current host, draft configurations, and imported image references. Both guest runtimes report unavailable. Physical verification, security review, app compatibility, and Google Play licensing each have their own release gates.

Builds #3, #4, and #5 have different debug signers. The repository secret is required to publish APKs under one stable CI signer. [Signing setup](DEBUG_SIGNING.md)

Owner-authorized Pixel installation and both tile paths remain tracked separately from Android emulator tests.

Whole-filesystem exhaustion, sudden power loss, live third-party document-provider behavior, manual TalkBack, and updates signed by the owner's key remain unverified.

The Cloak reuse handoff builds on the C1/C2 glass gallery and Aurora. C3 supplies strict bundled references. C4 adds draft review, settings backup and restore, and bounded operation outcomes around the existing volume transaction. C5 adds read-only host and selected-draft observations and explicit guest gates. C6 has a scoped evidence evaluator and fixture tests. C8 has an offline A/B test harness that checks separately captured observations. Authenticated guest evidence, C7 guest sessions and C8 lab measurements require an actual backend. [Source provenance](UPSTREAM.md) · [Runtime qualification](RUNTIME_QUALIFICATION.md)

## Access needed for first guest boot

- **Pixel 8 track.** The owner's rooted Pixel 8 connected by USB and authorized for ADB on a trusted machine accessible to the operator. Start with read-only Android build, ABI, memory, disk, and AVF checks. Booting a full Android guest also needs a supported Android-capable virtualization interface on that firmware, a matching AOSP image, and authorization to run it with disposable guest data. The supported AVF Linux test is a capability check.
- **Linux reference track.** Shell access on an authorized ARM64 Linux host with usable `/dev/kvm`, sufficient RAM and writable persistent storage for the matching Cuttlefish host packages, AOSP image, and one guest. The operator needs permission to install or use those packages, launch and restart the VM, and reach guest ADB and WebRTC over a private connection. An x86_64 KVM host can qualify an x86_64 reference with its matching images.

[Milestone tracker](TASK_BACKLOG.json) · [Qualification matrix](QUALIFICATION_MATRIX.csv) · [Engineering evidence](EVIDENCE.md)
