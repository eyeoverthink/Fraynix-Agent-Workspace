# Edition 295 worktop placement validation

Each case fixes its doorway width, worktop assembly and obstruction geometry. The test calls the exact placement path independently for each of the ten grid positions and compares the observed result with the fixture’s expected collision, floor, or passage outcome. It then calls the bounded automatic search and checks that it returns the first clear candidate. The same exercise runs through real Electron windows and the Java native physics engine with offline projects.

The lower-X fixture rules out every higher-X candidate. The near-edge fixture tests a 5 mm authored margin and measures refusal past the boundary. The inward fixture skips an off-floor candidate before trying the opposite direction at the same distance. The tie fixture independently establishes that both fourth-step placements work. The limit fixture reaches the last candidate. The narrow-floor fixture has two physically valid placements that leave the passage blocked and produces no proposal.

The renderer adds offset and direction using the sealed requested coordinate and exact approved destination. Sender import tests reject a proposal bound to a different handoff. The test reopens the pending reviews, approves each exact choice, then reopens every saved result offline and checks the original, proposal and clearance again.

## Reproduce

1. Build the Java engine with `:workspace-engine:installDist`.
2. Run `node workspace-desktop/test/human-scale-worktop-integration.cjs build/doorway-placement-matrix`.
3. Repeat with `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` and a fresh output directory.
4. With Blender installed, run `node workspace-desktop/test/human-scale-integration.cjs build/doorway-placement-regression` with `FRAYNIX_HUMAN_SCALE_BLENDER=1` for the earlier exact approval and Blender exchange.

The Edition 294 worktop check passed on all four targets. [Previous GitHub run](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46467791906)

## Next acceptance test

When two nearby worktop positions pass, let the sender compare their displacement, floor margin and passage clearance before explicitly approving one of them.
