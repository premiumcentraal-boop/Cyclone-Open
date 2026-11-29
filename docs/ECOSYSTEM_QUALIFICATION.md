# Ecosystem qualification

Cyclone Open starts with an AOSP track. Google Play distribution and provisioning require applicable written authorization. Record the issuing authority, exact backend and image, permitted activity and validity window in the approved private licensing record. The app uses only a digest reference and the reviewed decision. CI ships no Google service packages or rights records.

Qualification-only authorization is distinct from distribution approval. A result expires or becomes stale after the backend or image changes. On an authorized test target, independently record store availability, supported sign-in, test app install and update, push delivery, sync and genuine certification. Retain redacted observations scoped to guest, image, runtime, generation and test suite. Keep account names and content, credentials, tokens and security payloads out of project evidence.

Guest usability, Google Play rights, store functionality and genuine certification are independent. Production remains `NOT_RUN` for these claims. AOSP setup can continue without using Google services. [Evidence matrix](QUALIFICATION_MATRIX.csv) · [Android compatibility program](https://source.android.com/docs/compatibility/overview)

## App workflow coverage

The offline assessor accepts `--app-catalog` and `--app-observations` with the regular runtime plan, observations and artifacts. A schema-1 catalog maps workflow IDs under `workflows` to a package name, integer version code and action such as `install`, `update`, `sign_in`, `notifications` or `sync`. Use at least 100 distinct package, version and action combinations. The observation document carries the same plan, source, instance and generation as the runtime run, plus `catalog_sha256` and `cases`. Hash the catalog's UTF-8 JSON with sorted keys and compact separators. Each recorded case has `status` (`PASS` or `FAIL`) and the `sha256` of its unique capture stored as `<sha256>.blob`.

The assessor reports coverage separately from `guest_execution`, `play_licensing` and `certification`. Complete fixture coverage remains `UNQUALIFIED`. Lab captures can become eligible for review. Approval and production qualification still require the independent scope, rights and actual runtime evidence above.
