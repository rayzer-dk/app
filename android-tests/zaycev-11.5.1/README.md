# Zaycev 11.5.1 experimental package audit

The original and modified proprietary APK files, signing key and decompiled sources remain local and are not committed.

Local checks completed:
- JADX 1.5.7 archive integrity and startup.
- XAPK manifest, four APK entries and ten base DEX entries.
- Targeted edits in twelve ad-related methods, in classes2.dex only.
- DEX SHA-1 and Adler-32 recomputed and verified.
- All four APKs re-signed with the same local test certificate; APK v2 and v3 verification passed without warnings or errors.
- ZIP CRC checks, 4-byte alignment of stored entries and 16 KiB alignment of native libraries passed.
- Original and test package entry comparison: only classes2.dex content changed; original source-stamp and signing data replaced/removed. Other application payload entries are unchanged.
- Test XAPK SHA-256: 8a0bc6689799ec9cecc62ef97c25b1b4687c8b6f596d87ce1993508884d3d95c
- Test XAPK size: 40204394 bytes.

Not verified: Android installation, startup, playback, download, background playback and actual ad behavior. New signing certificate is not compatible with upgrading the original app in place. No purchase/paid entitlement flags were intentionally modified. No runtime tests have passed yet.
