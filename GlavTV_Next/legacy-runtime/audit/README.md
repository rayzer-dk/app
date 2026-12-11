# Original GlavTV installation — verified inventory

Evidence: [normal emulator installation audit](https://github.com/rayzer-dk/app/actions/runs/48763417704) and [downloaded diagnostic archive](https://github.com/rayzer-dk/app/actions/runs/48763417704/artifacts/16510524773). The ZIP was downloaded and its CRC checked. SHA-256 and structured counts are recorded in `original-installation-2026-12-11.json`.

## What is actually available

- The original updater completed normally. The file listing contains 296 unique paths.
- 138 PHP/INC files were listed: 74 under services and 64 under providers (including the seven shared components).
- 53 distinct service descriptors were exported as metadata.
- 101 inventory records were exported: 45 INC metadata records, 28 descriptor records and 28 logo records.
- 28 PNG logos are in the diagnostic archive.
- All seven shared framework components are present in the emulator file listing.
- The archive contains 42 files, **zero executable PHP/INC files**, and zero native binaries. An inventory record or hash is not a copy of the source file.

## Integration status

The original runtime is not complete in this repository. No downloaded third-party module source, account configurations, credentials or bypass mechanisms were committed. Presence in the original installation does not establish redistribution permission or successful playback in GlavTV Next. The structural preflight and independent fixture tests are not proof of integration. Do not mark the original service integration complete until authorized components are available and actual native Android catalogue loading and playback are verified.

This report intentionally records only safe inventory facts, not private file contents, extracted URLs, or executable modules. The diagnostic artifact is temporary; the JSON report remains in version control.
