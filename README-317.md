# Edition 317 — Secure Portable ZIP Importer & Visual Production Diff Comparator (Phase 24)

2026-12-03 · [Edition 316 (Phase 23)](README-316.md) · [Offline walkthrough](docs/readmes/317/index.html) · [Install guide](docs/INSTALL.md) · [Full history](docs/readmes/INDEX.md)

Edition 317 completes **Phase 24**, closing the full round-trip offline production loop — **export → tamper-evident import → visual revision diff** — in 100% pure Java and Electron/HTML5 with zero FFmpeg and zero external network calls:

1. **Zero-Trust Portable `.zip` Importer (`studio.importZip` & `PrevisStudioV2.importProject`)** — Reads any portable Fraynix `.zip` bundle via `java.util.zip.ZipInputStream` with strict **zip-slip rejection** (`..`, absolute/leading `/`, nested paths), entry-count cap (`<= 32` entries), and byte-size cap (`<= 32 MB`). Before writing a single file to disk, it verifies every file's byte size and SHA-256 digest plus the canonical sorted-JSON manifest hash (`WorldFrames.hash`), rejecting any 1-byte tampered or malicious archive. Valid bundles are restored into `studio-bundles/<bundleId>` and their `previs.json` is safely re-imported (minting a fresh collision-free `pv-*` ID when needed) directly onto the Creation Canvas.
2. **Visual Production Diff & Dual-Layer Blocking Comparator (`ProductionDiffV2` / `studio.compareProjects`)** — Compares any two Previs projects (`projectIdA` vs `projectIdB`), calculating stage footprint changes, prop additions/removals/moves, and beat-by-beat runtime, camera, foley, dialogue, and actor waypoint displacement deltas (`Δ` meters) sealed with a deterministic `WorldFrames.hash` `diffSha256`. Publishes an interactive **Dual-Layer Overhead Blocking Overlay & Cutlist Diff Dashboard** (100% XSS-safe DOM `createElement`/`textContent`) contrasting Baseline A (amber dashed) against Revision B (bright teal solid), green added props, and crimson dashed removed props.
3. **Agent Tools, HTTP Routes & STUDIO HUB Integration** — Exposes `/api/v2/studio/importZip` and `/api/v2/studio/compare`, registers `studio.importZip` and `studio.compareProjects` in `AgentRuntimeV2`'s `wantsCreative` intent router (preserving the `<= 32` local-model tool budget), wires native Electron `.zip` open-file picker (`v2:studioImportZip`) and comparator (`v2:studioCompare`) IPCs, and adds **`Import .zip`** and **`Diff`** buttons to **STUDIO HUB** Row 2 with zero new renderer files (`source-integrity.cjs` 77-file manifest preserved).

---

## Live Rendered Screenshot (Captured Directly via Electron)

### Edition 317 Visual Production Diff & Dual-Layer Blocking Overlay (`Baseline A → Revision B` · `+1 / -1` Props · Beat-by-Beat Deltas · `Diff SHA-256`)
![Live Electron screenshot of Edition 317 Visual Production Diff & Blocking Overlay showing amber dashed Baseline A vs bright teal Revision B paths, added green Laser Gate and removed crimson Crate Stack props, beat-by-beat cutlist delta flags, and canonical Diff SHA-256 receipt](docs/readmes/317/production-diff-comparator-live.png)

---

## Verification Matrix (Edition 317 — Phases 1–24)

| Suite | Coverage | Result |
| --- | --- | --- |
| `npm.cmd --prefix workspace-desktop test` | 35 suites (77-file `source-integrity.cjs` intact, policy, shell, Edition 306 handoffs, all v2 panels) | **192 / 192 passed** |
| `./gradlew verifySourceIsolation` | Module boundary & source isolation guardrails | **Passed** |
| `./gradlew :factory-models:verifyModels` | Ollama `/api/chat`, `/api/embed`, `/api/ps`, OpenAI-compatible loopback SSE | **Passed** |
| `./gradlew :workspace-engine:test` (Phases 1–24 + Core) | 23 test classes (`Phase1`–`Phase24`, `Agency043`, `CreationPlanner044`, `LocalModelAdmission`) | **57 / 57 passed** |
| Live Electron Capture | Live offscreen Electron render (`production-diff-comparator-live.png`) | **Verified** |

[Main README](README.md) · [Previous edition (316)](README-316.md) · [Offline walkthrough](docs/readmes/317/index.html) · [Full edition index](docs/readmes/INDEX.md)
