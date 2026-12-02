# Edition 306 verified handoffs in Workspace

The Workspace entry recognizes the existing collision archive and portable route-shot formats. The renderer reads the format to route the file, then passes the original file bytes or full text to the established importer. The Java verifier and review panel own source binding, physical replay and approval. Collision imports run the native replay before offering an editable copy. The route-shot importer verifies the approved route and both takes before opening the shot.

The panel also exposes the existing native Blender file picker and saved camera, timing and collider reviews. Chat resumes those same records by explicit request. Worktop handoffs are reachable from the panel through their verified workflow. The desktop retains the existing review-specific controls for evidence, approval and export.

The renderer regression uses the Raised Switchyard archive and a previously verified portable shot with deliberately misleading filenames. It reopens a collider mission from Chat before and after approval and export. The sequence regression checks changed Blender geometry, both exact camera switches, approval and post-restart replay. The local run uses Blender to import the source and reopen the approved editable export. Portable CI runs the established collider and sequence acceptance tests with their generated fixtures.

## Reproduce

1. Run node --test workspace-desktop/test/workspace-capabilities.test.cjs.
2. Run node workspace-desktop/test/recipient-mission-integration.cjs with an output directory and the original Raised Switchyard level archive.
3. Run node workspace-desktop/test/route-shot-sequence-integration.cjs with an output directory and the verified camera fixture from the preceding camera integration. Set FRAYNIX_ROUTE_SHOT_BLENDER=1 to exercise installed Blender.
4. Run node workspace-desktop/test/workspace-shell-integration.cjs for discovery, browser, floor plan, and source editing coverage.

Edition 305’s forwarded-copy test passed on Windows, Linux, and Apple Silicon at the first check. Its full Windows runtime suite later passed, including the welcome-preview recovery. [Edition 305 portable CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46780467393)
