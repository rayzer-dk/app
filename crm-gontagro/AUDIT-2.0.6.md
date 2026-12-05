# CRM_gontagro 2.0.6 — audit follow-up

Local reviewed source archive: CRM_gontagro_v2.0.6_CI_source.zip
SHA-256: 1bc9664c6d2254b0e9bbad9f80b8799180ce174cbb167410ea67b7d222bf6062

## Fixed
- All 14 previously reported unused declarations and parameters. Both unused checks are mandatory in the five TypeScript configurations; strict checks pass.
- Five automation rules now exclude processed fingerprints in SQL before applying LIMIT; no per-row existence query. Regression: five rules produce five tasks, repeat produces zero, changed risk creates one, and an older order behind 10000 processed rows is no longer skipped.
- Order pipeline list: two SQL queries, not one plus one per pipeline.
- Four verified duplicate CSS selector/declaration groups removed; previous count of five was not reproduced using exact declarations.
- Failed logout now shows the error and retains the current session. Invalid persisted role permissions are not silently expanded.
- Removed redundant runtime legacy frontend and visual bundle from the embedded EXE payload; 176 to 164 files, 34385331 to 34046953 bytes. Source and licenses retained.
- Source AST report: 25 to 20 empty catch blocks; four setInterval sites; zero TS suppression comments; 52 db.prepare calls syntactically in loops (candidates, not confirmed defects).

## Verified locally
63/63 Node unit tests, 14/14 HTTP test scripts, 8/8 portable Go tests, Vite build, Chromium offline API-fixture audit of 20 sections and four viewport widths, real API sorting and new logout regression. Five PHP files syntax checked and two mock connector tests passed; 88 local SVGs and seven PE icon resources verified. Windows executable and native smoke test cross-compiled. Full archive CRC passed.

## CI
The compact source ZIP is approximately 2.32 MB; it excludes production data, node.exe and compiled Windows executables. The updated workflow expects it at crm-gontagro/CRM_gontagro_v2.0.6_CI_source.zip. Windows CI restores the pinned Node 22.16.0 runtime from setup-node before building. The ZIP is not yet uploaded: direct GitHub connectivity is unavailable and the connector cannot directly transfer a local binary file. Therefore full GitHub CI, actual Windows GUI/tray/autostart/performance, fresh npm install/advisory audit, live store writes and full automatic bidirectional synchronization remain unverified. No main-branch changes.
