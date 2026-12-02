# Edition 305 verified handoff between editable projects

The forwarded package uses one original source, an ordered list of approved edits, and an explicit record of each editable copy. Each copy record binds the digest of the complete earlier package. During replay, Java reconstructs that earlier package and checks its digest before deriving the new copy’s scene identity from it. This keeps the forwarded history auditable across projects without embedding copies of earlier packages.

After full verification, Java pins the exact package to the new root. Each later Chat edit verifies the attached package and the scene it starts from. Local approval binds the checked edit to the new scene. A clean viewer can reconstruct the final result from the original scene and run all checks again after restart.

The main Workspace catalog is the common entry point. The worktop is the concrete case for an app-wide workflow: discover a verified artifact, preserve its sources when making an editable copy, run the artifact’s own checks on new changes, and hand off a portable record. A next application of that workflow is an imported Blender scene where a local prop or collider edit must pass native measurements before export. Data and media would use their existing source, content, and replay checks at the same stage.

## Reproduce

1. Build the Java distribution with the Gradle task :workspace-engine:installDist.
2. Run node workspace-desktop/test/worktop-forwarded-copy-integration.cjs build/worktop-forwarded-copy.
3. Run node --test workspace-desktop/test/workspace-capabilities.test.cjs and node workspace-desktop/test/workspace-shell-integration.cjs build/workspace-check.
4. Run node workspace-desktop/test/startup-canvas-retry-integration.cjs for the desktop recovery check.

The previous Windows runtime job passed the forwarded-package test, then stopped when Electron reported ERR_NO_BUFFER_SPACE while opening the welcome canvas in the route-shot test. Startup now retries opening the already-saved artifact once. If the preview still fails, the desktop records the failure and stays available. [Edition 304 Windows runtime](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46777557456/job/143106935773)
