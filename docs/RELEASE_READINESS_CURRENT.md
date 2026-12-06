# Release readiness — current verified baseline

This note is the current-state reference for release decisions. Older candidate/version
statements in README.md, SECURITY.md, RELEASE_CHECKLIST.md, and RELEASE_PROCESS.md are
historical and must not override this status.

## Verified repository baseline

- Current application version on `main`: `2.0.5` (`versionCode = 8`), package
  `ir.salisec.autosender`.
- Current pinned build toolchain: AGP `8.13.2`, Gradle `8.13`, Kotlin `2.2.21`,
  JDK `17`, compile/target SDK `36`.
- The latest inspected `main` commit is `3d8f115e8aff90eeef9e4722b650aba48fd68147`.
  Its Build SaliBussiness APK run #99 completed successfully. This confirms that
  CI built that commit; it is not evidence of physical-device or Play validation.
- The published GitHub Release is `v2.0.5`; do not move or overwrite its tag.

## Gradle wrapper PR #8

PR #8 proposed Gradle `9.9.3` without a coordinated AGP/Kotlin migration. Its CI
failed while applying the Android application plugin. The validated project pairing
is AGP `8.13.2` with Gradle `8.13`; do not merge the wrapper-only upgrade. This
branch prevents future Dependabot major wrapper bumps. The PR should be closed as
superseded/rejected by a maintainer; its branch must not be used for a release.

## Release decision: NO-GO for public / Play distribution

The following checklist items require evidence that cannot be safely fabricated
or completed by source edits alone:

- A real, appropriately anonymized evaluation set (the committed 100-case set is
  synthetic) and documented review of factual grounding.
- End-to-end and race-condition tests proving no message can be sent without
  explicit human approval; process-death/recovery tests on an emulator or device.
- Network-fault/idempotency contract tests against a deterministic fake provider,
  including timeout, duplicate response and rate-limit behavior.
- Prompt-injection regression evaluation using representative untrusted PDF,
  sidecar, web-search, template and customer-reply fixtures.
- Per-recipient consent/business-relationship recording and completed store Data
  Safety disclosures.
- Verified SPF/DKIM/DMARC for the actual sender domain.
- Android 16 device validation, including foreground-service behavior and 16 KB
  page-size compatibility.
- Play App Signing/upload-certificate verification and staged-rollout/rollback
  evidence in Play Console.

Until each applicable blocker has recorded evidence and the release owners sign
`docs/RELEASE_CHECKLIST.md`, release remains NO-GO. A green build or signed APK
alone does not change this decision.

## Changes in this readiness branch

- Prevent uncoordinated Gradle major-version PRs through Dependabot configuration.
- Record the actual published version/toolchain and distinguish successful CI
  from release readiness.
- No application version bump or release claim is made by this documentation and
  dependency-policy change.
