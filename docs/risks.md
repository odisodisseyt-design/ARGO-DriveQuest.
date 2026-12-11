# Technical and product risks

| Risk | Impact | Mitigation / validation |
|---|---|---|
| GPS drift and urban-canyon errors | False road discovery | Accuracy thresholds, temporal filtering, map matching, confidence scores and real-world tests |
| Background execution restrictions | Trips stop when screen is off | Foreground service, persistent notification, lifecycle/process-death tests and device-specific testing |
| Battery consumption | Poor user experience | Adaptive sampling, distance/time thresholds, profiling on real devices |
| OSM tile/service misuse | Service blocks or unsustainable costs | Never assume public tile servers are unlimited; choose a compliant provider or operate a suitable tile pipeline |
| Map data licensing/attribution | Legal or distribution issues | Record data provenance, licenses and attribution requirements before release |
| Public routing demo dependency | Rate limiting or service access withdrawn | Use only for controlled prototype testing; production requires an agreed provider or self-hosted service |
| Missing OSM node IDs in Valhalla graph | Cannot form stable app segment IDs | Build graph with `mjolnir.keep_osm_node_ids=true`; reject responses missing node identity |
| Map matching complexity | Incorrect road segments | Valhalla request/response parser is unit-tested; gate by matched-point ratio, offsets, continuity, OSM node identity and driveable edge checks; benchmark against representative traces |
| Road identity changes after map updates | Duplicate or lost discovery progress | Use OSM way/node identity, retain source data version, and define reconciliation rules for OSM edits/splits before release |
| GPS spoofing | Cheated progress | Plausibility checks and server-independent local anti-abuse limits; avoid claiming perfect spoofing prevention |
| Driver distraction | Safety risk | Minimal driving UI; disable learning, photo and configuration interactions while moving |
| AI-generated incorrect traffic rules | Safety/legal risk | AI is optional; use verified, versioned rule content and human review |
| Scope expansion | Solo project delay | Complete milestone gates in order; defer 3D garage, social and AI features until GPS core is proven |
