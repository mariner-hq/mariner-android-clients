---
id: 016
title: "Generate TV sign-in QR codes locally from the verification address"
status: accepted
area: android
date: 2027-01-02
enforced_by:
  - scripts/adr/guards/adr-007.sh
  - app-tv/src/test/kotlin/blue/mariner/mariner/tv/VerificationQrTest.kt
---

# ADR-016: Generate TV sign-in QR codes locally from the verification address

## Rule

1. Use the catalog pin for `io.nayuki:qrcodegen` in `app-tv` only. Render the
   server's resolved HTTP(S) verification address with its full mount path.
2. Display the public code separately. Never encode a code, user information,
   query, fragment or bearer. Keep the address and password option available.
3. Use integer module sizes, fixed black on white and a four-module quiet zone.

## Enforcement

- ADR-007 checks the dependency group and version pin. `VerificationQrTest`
  checks the payload against the rendered pixels, margins and rejected inputs.

## Consequences

Android has no baseline QR writer. Nayuki 1.8.0 supplies the encoder in eight
Java classes without runtime dependencies. A handwritten encoder would require
maintaining error correction and masking. A multi-format scanner library adds
unused formats and decoding. Remote generation would disclose server addresses.

The [published artifact](https://repo.maven.apache.org/maven2/io/nayuki/qrcodegen/1.8.0/)
dates from 2022. Review upstream maintenance and advisories on upgrades. Only
bounded local text reaches the writer, off the UI thread, with no camera or
network permissions added. MIT permits both project licenses with attribution;
both TV APKs carry the upstream notice under `assets/licenses/`.
