# Edition 303 editable recipient worktop copy

The copy action receives the digest of the displayed package and independently replays that package before opening editable geometry. Java saves the original by its verified package digest and reconstructs the reviewed scene under a deterministic local ID. Repeating the copy action opens the same protected root. The original package, recorded choice and original source digest are available from the root and its local revisions.

A new Chat mission binds to the exact local scene and its attached package. The engine rechecks the original attachment when reading the branch and verifies proposed worktop placement, obstacle margins and doorway clearance before a local approval. Approval binds the selected proposal and mission to a separate new scene. Later reads follow the parent chain back to the copy and require the corresponding local approval records. The original package can be replayed directly from any scene on that chain.

The clean-project test uses a published Edition 302 package. It checks duplicate copy, stale package selection, original approval reuse, the legacy sender proposal route, damaged attached evidence, fresh approval, and reuse of the old approval on a second proposed edit. This edition supports local worktop moves and their associated doorway widths on the recipient copy.

## Reproduce

1. Build the Java distribution with the Gradle task :workspace-engine:installDist.
2. Run node workspace-desktop/test/worktop-recipient-integration.cjs build/worktop-recipient.
3. Run the Edition 302 archive and Edition 301 mission tests for the earlier paths.

The previous worktop CI test passed on all four platforms. The Apple Silicon runtime job timed out later while waiting for the avatar panel to display a refusal that Java had issued. The avatar test now gives that one refusal step up to 120 seconds. It still checks the exact message and then verifies restart recovery once the original file is restored. [Edition 302 Apple Silicon CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46751768174/job/143016531217)
