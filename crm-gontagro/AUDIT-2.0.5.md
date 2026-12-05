# CRM_gontagro 2.0.5 — audit

Reviewed input: CRM_gontagro_v2.0.5_source.zip
SHA-256: 3deab6b26d4d1f829a6b91b8323851504548aabbf263be9b114140e37020a044

## Reproduced locally
- Node 22.16.0: 63/63 unit tests.
- 13 HTTP test scripts completed successfully, using isolated databases and synthetic stores.
- Go launcher portable tests passed on Linux.
- Vite production build and existing strict type checks passed using local dependencies.
- Chromium offline UI test with real API fixtures: 20 sections, four viewport widths, sorting, dialogs, graph disposal and reduced motion.
- Connector 1.3.0: five PHP files syntax-checked; HMAC and mock database write tests passed.
- Source archive CRC verified; no sensitive file-path candidates matched the path scan (not a comprehensive secret scan).

## Findings
The additional TypeScript noUnusedLocals/noUnusedParameters check is NOT green: 14 diagnostics (5 frontend, 9 server).
- app/public/app.js:3 shadeHex; :946 r; :992 index; :1784 applyTheme; :1855 openConditionalRules.
- app/customer_engagement.mjs:4 noteChannels.
- app/server.mjs:738 valueBy; :947 findCustomer; :952 normalizeRemoteValue; :1007 remote; :1897 validEmailForExcel; :3370 result; :4049 req.
- app/xlsx_export.mjs:278 options.
Review each call site before deleting; an unused result does not imply its producing operation is unnecessary.
A lexical scan found 25 empty catch blocks in first-party JS/TS and four setInterval occurrences. These require contextual review, not blanket deletion.
No @ts-ignore, @ts-nocheck or @ts-expect-error in the scanned first-party files.

Five groups of identical CSS selector/declaration rules in styles.css and modern.css:
- styles.css:15 / modern.css:8
- styles.css:17 / modern.css:9
- styles.css:33 / styles.css:95
- styles.css:75 / modern.css:59
- styles.css:77 / modern.css:9
Cascade order and visual regressions must be verified before consolidation.

Main source modules remain large: app/public/app.js 382412 bytes, server.mjs 330970 bytes. Vite emitted main JS 326.17 kB, dashboard lazy chunk 565.83 kB and a separate legacy visual bundle 815.14 kB. Review whether legacy assets are required before removing; Vite warns about the lazy chunk exceeding 500 kB. These sizes are not proof of dead code.

## GitHub status
Audit workflow run 47499682793 stopped at the source archive preflight. Regression, unused-code and native jobs were skipped. Upload the reviewed ZIP to crm-gontagro/CRM_gontagro_v2.0.5_source.zip on this branch to trigger the full workflow. Do not upload production data or keys. No main-branch change.

## Not verified
Fresh npm install and dependency vulnerability audit; comprehensive clone/dead-code analysis; SQL query counts under representative load; live store writes and full automatic synchronization; native Windows GUI, tray, autostart and total Windows resource consumption. Chromium fixtures do not establish native Windows acceptance.
