# Decision log

## 2026-12-11 — Native Android foundation

**Decision:** Kotlin + Jetpack Compose in a native Android application.

**Reason:** The first technical risk is reliable background GPS and Android lifecycle integration. A native app keeps the location service and platform permissions direct and testable.

## 2026-12-11 — MapLibre as map renderer

**Decision:** Use MapLibre Native Android for map rendering.

**Reason:** Open-source renderer, compatible with multiple tile/style sources, and avoids locking the app to a single map vendor.

**Constraint:** MapLibre is not a map-data or tile-hosting service. A production source, attribution, caching and offline distribution policy must be selected separately.

## 2026-12-11 — Local-first MVP

**Decision:** No mandatory account or backend for the first technical milestone.

**Reason:** GPS recording, track history and discovery should work without requiring a server. This reduces cost and privacy risk.

## 2026-12-11 — Explicit trip control

**Decision:** The first implementation uses manual trip start/stop. Automatic movement detection may later suggest starting a trip, but must not silently record.

## 2026-12-11 — Discovery must be evidence-based

**Decision:** A raw GPS point or line must not immediately reveal a road. Road matching and quality checks are required to reduce GPS drift and accidental discovery.
