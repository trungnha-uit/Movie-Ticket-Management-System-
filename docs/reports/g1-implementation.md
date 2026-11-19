# G1 implementation

Scope: the five checklist requirements in the SRS alignment plan, one commit each.
Sources: business rules 2/7–10/16–20; ADR 0008/0016/0018; G0 contracts;
CFG-01–16 and SRH-01–18; database guide/deployment record; test plan/setup.

1. Versioned settings: Booking public contract, strict Admin API, immutable SQL
   version/audit persistence from V3, optimistic update and checked Java arithmetic.
   Verification: `BookingSettingsTests` and `BookingSettingsSecurityTests` passed
   on Java 21, including role/CSRF, malformed numeric values and stale publication.

No live schema deployment is implied. V1–V5 and the installed bundled migration
must not be replayed. End-to-end purchase/payment and Staff admission APIs remain
the responsibility of G4–G8; G1 verifies their settings persistence seams.
