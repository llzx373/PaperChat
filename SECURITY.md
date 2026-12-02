# Security Policy

## Supported versions

Only the latest `main` branch is supported. Development builds and Debug APKs are for local testing and must not be distributed publicly.

## Reporting a vulnerability

Please use GitHub's **Report a vulnerability** flow in the Security tab of this repository. Do not open a public issue for:

- exposed API keys, tokens, signing material or `.env` contents;
- key extraction from an APK or backup;
- data leakage in `.paperchat` exports, logs or screenshots;
- authentication, network or file-access vulnerabilities.

Do not include real API keys in a report. Use redacted examples and describe where the value can be found. If a key may have leaked, rotate it at the provider immediately.

## Scope

In scope:

- the Android application under `app/`;
- Gradle build logic, release workflow and `scripts/verify-release-apk.ps1`;
- local backup/export and attachment handling;
- network clients and URL/security policies.

Out of scope:

- outages or policy changes of third-party model, search or map providers;
- self-built APKs that intentionally embed the builder's own keys;
- vulnerabilities that require a rooted device or an already-compromised OS.

## Safe defaults

- Public Release builds contain no API keys and disable map features by default.
- Debug builds may read `.env`; they are local-only and must never be published.
- Every public APK should pass `scripts/verify-release-apk.ps1` before upload.
