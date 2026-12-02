# Edition 304 forwarded worktop revision packages

The export starts at the selected locally approved scene and follows the saved approval records to the verified recipient root. It places the original Edition 302 package and the later local worktop approvals in one checked document. A local step stores its parent identity and source digest, request, answers, parameters, full placement comparison, selected approval and resulting scene identity. Export verifies the entire document before writing it.

On replay, Java reconstructs the original approved geometry and derives the same local root. It then uses the existing worktop verifier to reproduce each step from the preceding result. Each step independently checks the request, original scene binding, accepted comparisons, exact selected approval and final native geometry. It refuses repeated mission and scene identities. The last successfully replayed document is retained for the read-only viewer. The evidence checks the recorded choices and resulting geometry. Sender identity is outside the scope of the package.

The acceptance test uses a published Edition 302 package and two new local approvals. It exports after restarting the editing project, reproduces the result in a clean offline project, refuses six modified packages and rechecks the same final scene after restarting the viewer. Repeated exports produce identical bytes. An export from the first local revision contains just its approval and the original evidence.

## Reproduce

1. Build the Java distribution with the Gradle task :workspace-engine:installDist.
2. Run node workspace-desktop/test/worktop-revision-package-integration.cjs build/worktop-revision-handoff.
3. Run the Edition 302 package test and Edition 303 recipient test for the existing replay and edit paths.

Portable CI exercises the handoff on Windows, Linux, Intel Mac and Apple Silicon. The Edition 303 recipient test passed on all four platforms before this work. [Edition 303 portable CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46775050292)
