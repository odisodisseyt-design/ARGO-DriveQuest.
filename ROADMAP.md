# ARGO DriveQuest — Roadmap

Last updated: 2026-12-11

## Current milestone: Android foundation

- [x] Create repository and document product direction.
- [x] Add native Android/Compose project scaffold.
- [x] Add MapLibre dependency and embed the native map view.
- [ ] Verify Gradle sync and debug build in Android Studio.
- [x] Add a map screen with a development style source (not for production).
- [x] Add runtime fine/coarse location permission flow.
- [x] Display current location and reported horizontal accuracy (foreground screen only).
- [x] Add manual trip start/stop controls (initial prototype).
- [x] Implement location foreground service with persistent notification (initial prototype; device validation pending).
- [x] Persist timestamped GPS samples and trip metadata in local SQLite (Room migration remains open).
- [x] Render a selected saved trip as a GeoJSON line on the map (device validation pending).
- [x] Add a local trip-history panel with date, duration, sample count and filtered distance (device validation pending).
- [x] Add unit tests for GPS distance calculation, poor accuracy and impossible jumps.
- [x] Fit the map camera to the selected saved trip (device validation pending).
- [x] Preserve active trip state if Android recreates the sticky recording service (device validation pending).

## Milestone 2: trustworthy road discovery

- [x] Select Valhalla as the initial map-matching engine and document its graph requirements; production hosting/licensing plan remains open.
- [x] Define a Valhalla-first map-matching contract and a conservative quality gate (thresholds provisional; real-trace calibration pending).
- [x] Implement Valhalla trace_attributes request/response adapter and parser with unit tests.
- [ ] Benchmark Valhalla, OSRM and GraphHopper on representative real sample traces.
- [x] Add direction-independent OSM way/node road-segment identity; keep graph data version separate.
- [ ] Persist accepted road-segment discoveries and per-trip match evidence.
- [ ] Add a consent-based network client, endpoint configuration, retry/rate-limit handling and trace chunking.
- [ ] Filter poor accuracy, stationary drift, impossible jumps and non-driving transport.
- [ ] Open only road segments supported by validated traces.
- [ ] Award discovery XP once per unique segment.
- [ ] Test in a real car and on multiple Android devices.

## Milestone 3: offline foundation and routing

- [ ] Validate an offline map package format and MapLibre loading path (PMTiles/MBTiles).
- [ ] Define a sustainable map/style/tile distribution plan.
- [ ] Add local place search.
- [ ] Evaluate routing and route recalculation.
- [ ] Add a basic route preview and safe, minimal driving screen.

## Milestone 4: learning and progression

- [ ] Build the Russian traffic-rules content model using verified, dated sources.
- [ ] Add lessons, tests and explanations.
- [ ] Add profile, XP, levels, achievements and three specializations.
- [ ] Add safe, non-driving learning flows.

## Milestone 5: personal map and garage

- [ ] Add geotagged photos, notes and private places.
- [ ] Add personal travel map and export/backup.
- [ ] Add 3D garage and the starter VAZ-2114 model.
- [ ] Add cosmetic vehicle customization.

## Milestone 6: optional intelligence

- [ ] Add an optional provider-independent AI tutor/recommender.
- [ ] Keep core recording, map discovery and lessons usable without AI or network access.

## Release gates

A milestone is not complete because code exists. It must build, be tested, and have documented known limitations. Location tracking must be tested with screen off, process recreation, weak GPS, tunnels, urban canyons and battery constraints. No feature may reward speeding or unsafe driving.
