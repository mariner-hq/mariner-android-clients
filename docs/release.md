# Release and distribution

## Current state

The repository is an initial scaffold. There are no signed builds or store
listings yet. The release pipeline will be added with the first runnable
feature milestone.

## Store targets

- Google Play: `app-tv` `playstore` flavor and `app-mobile`.
- Amazon Appstore: `app-tv` `amazon` flavor for Fire TV.
- Package IDs use the placeholder domain `https://mariner.blue`:
  `blue.mariner.mariner` (mobile) and `blue.mariner.mariner.tv` (TV).

## Signing and secrets

- Never commit keystores, signing properties, passwords or service credentials.
- Release signing configuration comes from CI secrets or a local ignored
  properties file.
- The `android` GitHub Actions workflow and store credentials are added when
  release packaging lands.

## Release checklist

- Applicable verification gates pass on the release commit.
- App version codes increase monotonically per store.
- Privacy declarations, store metadata and screenshots are updated.
- Version and notable changes are recorded in `CHANGELOG.md`.
- Signed artifacts are built from a clean tag and smoke-tested on phone,
  tablet and TV targets.
