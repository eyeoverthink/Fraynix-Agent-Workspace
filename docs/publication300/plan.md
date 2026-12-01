# Edition 300 bounded worktop margin search

The comparison scans increasing 10 cm offsets separately in each direction. For each position it checks floor support, assembly collision, the native figure sweep, and then the requested floor and conservative obstacle margins. It stops at the first eligible placement on a side or after 50 cm. If one direction exhausts the range with only below-minimum placements, its nearest native-clear placement remains visible as refused evidence alongside an eligible result from the other side.

The portable proposal includes the original request, exact minimums, native checks, measured margins, and directional search count. When a farther placement qualifies, it also records the nearest native-clear placement that missed the requirements. The sender regenerates the exact search and rechecks the approval digest. An earlier minimum-margin transfer preserves its original comparison rules, and the test imports the Edition 299 format to verify this.

## Reproduce

1. Build with `:workspace-engine:installDist`.
2. Run `node workspace-desktop/test/human-scale-staggered-integration.cjs build/worktop-farther --farther`.
3. Repeat with `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` and a fresh output folder.
4. Repeat with `--minimums` and with neither flag for the previous comparison cases.

The test verifies that the 50 cm endpoint is inclusive, a 60 cm position remains outside the search, and a native-clear but below-minimum request can start the search. It reopens the exact chosen option and the original scene in isolated offline projects. [Edition 299 portable CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46715361446) · [Full Windows build](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46715361697)
