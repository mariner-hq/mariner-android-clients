# Security policy

Mariner for Android is an open-source project. This policy covers the Android
clients in this repository; the Mariner server has its own policy in the
[mariner repository](https://github.com/mariner-hq/mariner/blob/main/SECURITY.md).

## Supported versions

| Version | Supported |
|---|---|
| Main branch | Pre-release development. Report issues against the latest commit. |
| Published releases | None yet. |

## Reporting a vulnerability

Please use [GitHub private vulnerability reporting](https://github.com/mariner-hq/mariner-android-clients/security/advisories/new).
Do **not** open a public issue, discussion or pull request for a suspected
vulnerability.

Include:

- the affected version or commit, Android version and device model;
- a minimal reproduction or proof of concept;
- the impacted boundary, such as session token handling, credential storage,
  server URL validation, credential leakage, artwork fetching or deep links;
- observed impact and any logs, with tokens, passwords and server addresses
  redacted.

## Response

- Acknowledge within 7 days.
- Triage severity and affected versions within 14 days.
- Coordinate fix and disclosure with the reporter; target 90 days, sooner for
  critical issues.
- Credit reporters who want credit.
- Publish an advisory with affected versions, fixed versions and mitigations.

This is a self-hosted project without a bug bounty. Good-faith research that
follows this policy is welcome; we will not pursue legal action for accidental
impact that stays within the reporter's own deployment and follows responsible
disclosure norms.

## Scope

In scope once client code lands:

- the Android phone/tablet, Android TV, Google TV and Fire TV applications;
- shared Android modules for networking, authentication, playback, offline
  storage and artwork;
- session and credential handling, including bearer tokens, device tokens,
  encrypted persistence, sign-out and session expiry;
- transport and privacy defaults, including plain-HTTP self-hosted servers,
  credential scoping and artwork fetching.

Out of scope:

- the Mariner server, its web app, container image and bundled ffmpeg (report
  those to the [mariner repository](https://github.com/mariner-hq/mariner/blob/main/SECURITY.md));
- third-party clients, metadata/artwork/subtitle providers, reverse proxies and
  host or network configuration;
- issues that require a compromised device or physical access;
- missing hardening with no demonstrated impact, and automated scanner output
  without a reproduction.
