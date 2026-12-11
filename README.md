# ARGO DriveQuest

**ARGO DriveQuest** is an Android app for learning to drive and exploring real roads. The first release focuses on a reliable, privacy-first GPS trip recorder and a map that permanently reveals roads the user has actually travelled.

## Current status

Early development. The repository currently contains the Android project foundation and the product/engineering roadmap. The app is not yet a release build.

## Product principles

- Android-first, native Kotlin + Jetpack Compose.
- MapLibre Native for map rendering; OpenStreetMap data where the chosen data/tile service terms permit.
- GPS recording must be explicit, transparent, and reliable in the background.
- Road discovery is based on validated real movement, not raw GPS points.
- Trip history and location data are local by default.
- No ads, subscriptions, paid advantages, or mandatory account in the first version.
- Prefer proven open-source libraries and services before custom implementations.

## Build

Open the project root in Android Studio and allow Gradle sync. Use JDK 17 or the JDK required by the installed Android Gradle Plugin. The app module is `app`.

The initial scaffold targets Android API 36 and uses a pinned MapLibre Native Android dependency. A map style/tile provider must be selected before the map is considered production-ready. Do not use the public OpenStreetMap standard tile endpoint as an unlimited/offline tile source.

## Project documents

- [Roadmap](ROADMAP.md)
- [Architecture](docs/architecture.md)
- [Decision log](docs/decisions.md)
- [Risks](docs/risks.md)

## License

No license has been selected yet. Do not assume the project is open for reuse until a license is added.
