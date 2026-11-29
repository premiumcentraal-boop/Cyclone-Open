# Managed reference images

The offline repository verifies a detached Ed25519 signature against an independently approved publisher PEM chosen by the operator. It checks byte count, SHA-256 and the declared container before publication. A manifest is signed over its exact bytes. The `key_sha256` field is the digest of the exact trusted PEM file. Use OpenSSL 3, Python 3.11 or newer and a private Linux directory.

The closed schema requires `schema: 1`, `id`, `build`, `api`, `abi`, `backend`, `format`, `size`, `sha256`, `key_sha256`, `patch` and `license`. Supported reference combinations are `cuttlefish` with `cuttlefish-zip` on `arm64` or `x86_64`, and `avf` with `android-boot` on `arm64`. Container checks establish the expected archive or boot header. A full system image and backend still require independent compatibility, patch and licensing review. Supply a revoked PEM digest with `--revoked-key` to reject that publisher.

```sh
python3 -B tools/qualification/managed_images.py \
  --manifest /approved/manifest.json --signature /approved/manifest.sig \
  --trusted-publisher /approved/publisher.pem --image /approved/guest.zip \
  --repository /private/managed-images --quota-bytes 17179869184
```

The repository locks concurrent writes. Staging checks bytes and available space, syncs files and atomically publishes a digest-named directory. Files are read-only by default. Repeating the command rechecks the existing managed copy. Recovery clears only the tool's incomplete staging and preserves unexpected contents. Omitting `--repository` verifies without publishing. No bundled trust keys, image downloads, runtime installation or guest execution are part of this tool. [Launch planning](RUNTIME_QUALIFICATION.md)
