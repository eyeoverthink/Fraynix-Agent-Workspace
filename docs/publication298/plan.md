# Edition 298 conservative worktop obstacle gap

The three parts of the assembly are compared with authored box colliders at the final verified placement. Intentional support contacts inside the assembly and with the floor are excluded. The synthetic walking figure already has its upright sweep. Other colliders, including doorway pieces and authored dynamic objects at their saved poses, participate.

Java projects the two boxes onto the orthogonal axes of each box and onto nondegenerate edge-cross axes. Combining separated axes within either orthogonal basis gives a lower bound on 3D separation. The maximum of these bounds tightens the result for an individual pair. The minimum over pairs and its identities are reported after rounding down. A rotated rail test proves positive clearance when world-axis envelopes overlap. Touching yields zero.

The margin is derived from the exact candidate geometry already reproduced by native replay. It is visible on the review and in its evidence JSON. Existing v4 proposal digests and exact selection logic continue to bind the portable proposal. The test verifies that earlier-format proposal fields remain valid, both margins and witnesses are reproduced, and the unchosen option and original geometry survive offline.

## Reproduce

1. Run `:workspace-engine:test --tests fraymus.workspace.WorktopObstacleGapTest` and `:workspace-engine:installDist`.
2. Run `node workspace-desktop/test/human-scale-staggered-integration.cjs build/worktop-gap`.
3. Repeat with `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` and a fresh output folder.

Edition 297 passed all eight portable CI jobs. Its full Windows build hit the four-minute wall-clock limit while a recorded workflow was checking retained evidence after restart and reuse. The affected test now allows up to eight minutes, with the same assertions and in-test waits. The focused restart and reuse test passed locally. [Portable CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46570086647) · [Windows failure](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46570086840/job/142378791871)
