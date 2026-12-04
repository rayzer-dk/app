# Response format review

CI 47278465893: compilation, lint, unit tests and APK verification succeeded. The Easy Apps RU and UK live catalog tests no longer reported a timeout but rejected the response media type. Neither response body nor actual type was logged, so an incorrectly labelled JSON payload is only one possible explanation. The two real Z3/Zaycev playback tests still reported NO_HTML_AUDIO_SOURCE for five tracks each.

The decoder now accepts only bounded valid JSON arrays from text/JSON/octet-stream or unspecified media types, rejects HTML/XML, invalid JSON, unexpected record schemas and unsupported media types. Error messages distinguish failure modes; no server response bodies, cookies or credentials are logged. No alternate private endpoint, identity spoofing or access bypass. Add Android contract regression cases. Existing real playback gates remain unchanged. Actual server catalog and streaming success still require live tests. Version remains 0.3.5 experimental.
