# Edition 301 local worktop mission

A worktop request in Chat uses the current project's Spatial tools. The typed intake recognizes explicit X, doorway width, minimum floor margin and minimum obstacle gap. It asks for missing or ambiguous values. A checked record retains the request, follow-ups, original scene ID and native handoff identity. The most recently started mission can reopen in Chat. Existing records retain their IDs and evidence.

Java uses the existing 10 cm comparison steps up to 50 cm on each side. It applies the established geometry, collision, passage and requested-margin checks. Approval requires the selected result's exact digest and repeats those checks from the bound source. The approval intent is saved before creating the isolated revision. If saving a scene is interrupted at that point, choosing the same option again can complete the pending write. A resumed mission shows an approved result when it can read the approved scene and match its receipt.

The first test uses a generated human-scale workshop with staggered blockers. It closes the app before a missing answer, after review, after temporarily replacing the test source and after approval. It also tests refusing an unknown digest and the lower-margin option, answering after selecting a different scene, and approving idempotently. It repeats with WebGL disabled. The original sender/recipient workflow has its own regressions.

## Reproduce

1. Build with the Gradle task `:workspace-engine:installDist`.
2. Run `node workspace-desktop/test/worktop-mission-integration.cjs build/worktop-mission`.
3. Run the same test with `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` and a new output folder.
4. Run `node workspace-desktop/test/human-scale-staggered-integration.cjs build/worktop-farther --farther` for the earlier transfer case.

The release pipeline runs the Chat acceptance test on Windows, Linux, Intel Mac and Apple Silicon. Edition 300's Intel Mac job passed its workflow checks before GitHub timed out creating the uploaded evidence artifact. The upload now retries once at the workflow step level. A second failure still fails the job. [Edition 300 portable CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46724809465)
