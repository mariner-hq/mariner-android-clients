# Mariner for Android engineering documentation

This tree documents the Android clients' internals, tests and verification
harness. User-facing guides live in
[mariner-docs](https://github.com/mariner-hq/mariner-docs).

## Start here

| Doc | Covers |
|---|---|
| [Architecture](architecture.md) | Modules, layers, server contract, design tokens, offline storage |
| [Testing](testing.md) | Test strategy, ADR guards, verification gates, CI |
| [Release](release.md) | Signing, store flavors, release readiness |
| [UX redesign](ux-redesign.md) | Journey gaps, product direction, delivery slices, destination map and acceptance gates |

## API contract

The server contract lives in the
[mariner repository](https://github.com/mariner-hq/mariner). Its OpenAPI
document is [`openapi/spec.json`](https://github.com/mariner-hq/mariner/blob/main/openapi/spec.json).

## Decisions and local planning

Architecture decisions live in
[`.agents/decisions/`](../.agents/decisions/README.md). Agent rules live in
[`AGENTS.md`](../AGENTS.md). Contribution rules live in
[`CONTRIBUTING.md`](../CONTRIBUTING.md).

## Keeping this tree useful

- Keep `architecture.md` in sync with module boundaries, server contract or
  storage changes.
- Update `testing.md` when gates, guards or test patterns change.
- Update `release.md` for signing, flavors and store submission changes.
- Do not append feature history to `architecture.md`; put user-facing feature
  prose in `README.md` or `mariner-docs`.
