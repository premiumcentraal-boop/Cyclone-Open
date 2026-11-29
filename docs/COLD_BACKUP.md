# Offline cold volume backup

This pilot uses OpenSSL 3 CMS with AES-256-GCM and an operator-approved recipient certificate. Supply a volume from a stopped and independently verified runtime. Use a dedicated, private output directory owned by the operator. The pilot accepts regular volume files up to 256 MiB to bound the CMS decoder's memory use. The Android app's local draft settings backups continue to use their own settings-only format.

```sh
python3 -B tools/qualification/cold_backup.py export \
  --confirmed-stopped --volume /lab/stopped.img --archive /private/cold.der \
  --recipient /approved/owner-cert.pem --instance SOURCE_INSTANCE_UUID \
  --base-image-sha256 BASE_IMAGE_SHA256
```

Save the printed ciphertext SHA-256 in the trusted lab record separately from the archive. Keep the owner-controlled private key separately from both. On restore, use the trusted pin and the original source instance and base digest. Restore requires a new output path and never replaces the source file. Attach the output only to an isolated test target after checking its compatibility.

```sh
python3 -B tools/qualification/cold_backup.py restore \
  --volume /private/new-test-volume.img --archive /private/cold.der \
  --recipient /approved/owner-cert.pem --private-key /approved/owner-key.pem \
  --archive-sha256 TRUSTED_ARCHIVE_SHA256 --instance SOURCE_INSTANCE_UUID \
  --base-image-sha256 BASE_IMAGE_SHA256
```

Restore authenticates the archive, validates its scope and checks the volume digest before publishing. Use `--quota-bytes` for the target budget. The tool checks that budget and available disk space before writing volume bytes. Private staging is removed on error. Reopening the private directory recovers interrupted staging under a lock. CI uses synthetic data and short-lived test certificates. Actual runtime quiescence, guest restore, power-loss recovery, image rollback and soak tests still require lab evidence. [Qualification matrix](QUALIFICATION_MATRIX.csv)
