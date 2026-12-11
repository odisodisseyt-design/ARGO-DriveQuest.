# Architecture

## Initial shape

- **Platform:** Android native.
- **Language/UI:** Kotlin, Jetpack Compose, Material 3.
- **Map renderer:** MapLibre Native Android.
- **Map data:** OpenStreetMap-derived data only under compatible attribution and usage terms.
- **Location:** Android location APIs; evaluate Google Play services fused location as an optional implementation where available.
- **Persistence:** local SQLite via `SQLiteOpenHelper` for the first recording prototype. Evaluate migration to Room after the first end-to-end build and schema tests.
- **Secrets:** Android Keystore for future local encryption keys.
- **Networking:** none required for the initial local GPS recorder.

## Proposed module boundaries

The initial repository starts as one `app` module to reduce setup overhead. Keep packages separated by responsibility:

- `core/model`: domain models and validation rules.
- `core/location`: location sampling and quality checks.
- `core/storage`: Room entities, DAOs and repositories.
- `core/map`: MapLibre adapter, styles and map overlays.
- `feature/map`: map and discovery UI.
- `feature/trips`: trip lifecycle and history.
- `feature/garage`, `feature/learning`, `feature/profile`: later feature areas.

Do not add all these packages as empty abstractions before there is a concrete use case.

## GPS and trip flow

1. User explicitly starts a trip.
2. App obtains the required location permission and starts a foreground service.
3. Service records timestamped samples with accuracy and provider metadata.
4. Validation rejects or flags low-quality samples; raw samples are not themselves proof that a road was travelled.
5. A later map-matching stage associates validated traces with road-network segments. The adapter builds POST `/trace_attributes` requests with `costing=auto`, `shape_match=map_snap`, requested OSM way/node IDs, matched-point types, offsets and discontinuity flags. Parse edge identity from `way_id`, beginning `node_id` and `end_node.node_id`; these node fields are requested through `edge.begin_osm_node_id` and `edge.end_osm_node_id`. Never use Valhalla's graph-build-specific `edge.id`. Store `osm_changeset` separately. The current adapter is pure request/response code and does not send location data over the network. A self-hosted Valhalla graph must be built with `mjolnir.keep_osm_node_ids=true`; without it, stable OSM node identity may be absent and discovery must fail closed. The FOSSGIS public demo is for fair use, not a guaranteed production dependency; public app clients should contact the operator and send an identifying `X-Client-Id` header.
6. A trace must pass an explicit quality gate before any segment can affect discovery: minimum sample count, matched-point ratio, offset limits, no unresolved discontinuities, and only driveable edges. Initial thresholds are provisional and must be calibrated against real traces before release. Missing OSM node IDs, missing matched-point offsets, pedestrian/bicycle travel modes, and non-road uses fail closed; interpolated points do not count as independent GPS evidence.
7. Only accepted, previously unseen segments update permanent discovery progress.
8. User can stop the trip and inspect the saved track.
9. The history view reads local trip summaries; a selected trace is filtered for display and approximate distance statistics. This filtering is not map matching and does not unlock roads. Selecting a saved trip fits the map camera to its trace. If Android recreates the sticky location service, onDestroy removes callbacks but does not close the active trip; explicit stop or permission failure closes it.

## Trust boundaries

- GPS input is noisy and can be spoofed; treat it as untrusted.
- Map styles, tiles, routing and geocoding are separate services with separate policies.
- AI output must never be authoritative for traffic rules or driving safety.
- Location/photo metadata stays on-device unless the user explicitly enables a future sync feature.
