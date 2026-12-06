# P0 remediation and evidence plan

**Status: NO-GO.** This plan is a gate, not evidence that the gate has passed. Do not check an item off or publish a release until the listed proof is recorded. Do not commit real reports, personal data, credentials, or provider responses; use synthetic fixtures or privately retained, approved evidence.

## Build and toolchain

- [x] Keep the currently CI-validated toolchain: AGP 8.13.2, Gradle 8.13, Kotlin 2.2.21, JDK 17, SDK 36.
- [x] Configure Dependabot not to propose a wrapper-only Gradle major upgrade.
- [ ] Close PR #8 as superseded. The PR branch now contains a revert to the base wrapper version and has no meaningful diff; do not merge it as an upgrade.
- [ ] Require the Android workflow's test, lint, debug APK, release APK, and AAB jobs to pass on the final candidate commit. Record the Actions run URL and SHA.
- [ ] Verify the production APK signature and AAB signing configuration using the intended production key; never publish unsigned CI validation artifacts.

## Application correctness and privacy

- [ ] Add deterministic fake-provider/MockWebServer contract tests for Brevo success, structured duplicate response, timeout/connection loss, 429/Retry-After, and definitive 4xx. Verify an ambiguous outcome is terminal `UNCERTAIN` and never automatically retried.
- [ ] Add instrumented or emulator end-to-end coverage: DRAFT is never submitted; only explicit approval can reach provider; editing/demotion, opt-out, cancellation, and process death at each preflight boundary fail closed.
- [ ] Exercise WorkManager restart, expired lease, app process death, queue recovery, and duplicate worker claim. Verify messages left in `SENDING` become `UNCERTAIN`, not silently re-queued.
- [ ] Add prompt-injection regression fixtures for PDF text, JSON sidecar fields, search snippets, user templates, and customer reply text. Assert the fixed system policy remains authoritative and that generated output still passes `QualityGate` or is blocked.
- [ ] Build and review a non-customer-derived synthetic evaluation corpus. The existing 100-case `GoldenSetTest` is synthetic; it does not count as validation against a real anonymized corpus. Keep any approved anonymized evaluation private and record reviewer, dataset version/hash, run result, and zero unsupported factual claims outside GitHub.
- [ ] Verify `PrivacyRedactor` on all new provider errors/log paths. Confirm no secrets, raw recipient data, message body, PDF text, or sidecar content enters CI artifacts.

## Data, consent, and sender configuration

- [ ] Product owner decides and implements a durable per-recipient consent/business-relationship record and prevents send until its required state is present. Add tests for create, persist, edit, suppression, deletion, and process recreation.
- [ ] Sender-domain owner verifies SPF, DKIM, and DMARC against the actual sending service and records the domain, selector/provider, date, and test evidence privately. Never infer this from repository code.
- [ ] Complete Play Console Data Safety answers from actual runtime data flows and third-party SDK/API behavior; have the responsible publisher review them.

## Android distribution

- [ ] Test the candidate on Android 16 hardware or an equivalent supported device matrix: edge-to-edge, foreground-service `dataSync` start/stop and restrictions, notifications, SAF grants, process death, and 16 KB page-size compatibility for native dependencies.
- [ ] Confirm Play App Signing enrollment and that the upload certificate matches the CI production signing identity. Record the certificate fingerprint privately.
- [ ] Test internal-track installation/update and rollback; then stage rollout per the release owner’s approved percentages and monitor crash/ANR metrics before increasing rollout.
- [ ] Download the final GitHub Release APK/AAB, verify checksums and APK signature, install/update on a clean device, and record results.

## Release procedure

1. Keep the public decision **NO-GO** while any required P0 above is unchecked.
2. Implement source changes on a reviewable PR. Do not mix a Gradle major migration into a patch release.
3. Run all automated checks on the final candidate SHA and review the logs/reports, not just the aggregate green badge.
4. Obtain owner, engineering, security/compliance, sender-domain, and Play Console evidence/sign-off for applicable gates.
5. Only then increment `versionCode` and `versionName`, update changelog and current-version documentation consistently, merge with green CI, and publish a new immutable matching `vX.Y.Z` tag.
6. Confirm the tag workflow created signed production APK/AAB and checksums from the exact merged SHA. Do not overwrite or move existing tags/releases.

## Current limitations of this branch

This branch records the verified baseline and prevents the known unsupported toolchain update. It does not claim that provider contract tests, device/Play Console checks, sender DNS checks, recipient consent workflow, or real-world evaluation have been completed. Keep release **NO-GO** until evidence is supplied and the relevant code/test changes are merged.
