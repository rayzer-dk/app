# Russian fallback and compact layout test v2

Local experimental build of the user-supplied package. No proprietary APKs, signing keys, or decompiled source are published.

- 1,215 translated resource entries (1,187 unique names), including styled strings; Russian text is the default fallback, not a forced Android system locale.
- Seven banner layouts collapsed, shared banner style GONE and height limits zero. Daily playlist information uses wrap_content, smaller margins and a shorter message.
- Removed 47 isolated advertising assets (2,398,887 uncompressed bytes) and nine advertising/location/referrer permissions. Disabled Android backup and added four Firebase collection opt-out metadata flags.
- Existing DEX files unchanged from prior experimental build. Advertising SDKs remain linked; runtime tracking and compatibility not verified.
- JADX resource decode, XML parse, ZIP CRC, DEX checksum, entry comparison, 4-byte/16 KiB alignment and all four APK v2/v3 signature checks passed locally. Same certificate as previous experimental build.
- XAPK size: 39,572,210 bytes; SHA-256: 671d9e3885d22c3d379de9dd60410d00721f02e469d77542a435e5d5e804a48c.
- Android runtime, audio playback, download, privacy traffic and GitHub Actions emulator tests not run. No dependency upgrades attempted without original sources.
