# Edition 292 worktop obstruction and exact approval

The study places the worktop just across the outside edge of the figure's swept envelope. The pedestal and toolbox stay beyond the envelope. The primary test sends two ordinary width-only proposal documents for the same original. A separate control has the same 0.88 m doorway and figure, with the worktop outside the path. Both sources retain their exact identities.

The sender still rebuilds only the jambs and header. Java compares the bound source identity, proposed geometry and native measurement report. The approval reason comes from the freshly replayed worktop hit. The desktop uses that reason to show the result and hide its approval choice. Java independently refuses approval for that exact digest. The clear control proceeds through the existing explicit approval into a separate scene. Earlier approved scenes remain readable.

```mermaid
flowchart LR
    A["Same doorway and figure"] --> B["Worktop crosses the path"]
    A --> C["Worktop outside the path"]
    B --> D["2.00 and 2.35 m proposals hit worktop"]
    D --> E["Retain evidence and refuse approval"]
    C --> F["2.00 m proposal clears"]
    F --> G["Approve exact digest and save scene"]
    E --> H["Replay offline"]
    G --> H
```

## Reproduce

1. Build with `:workspace-engine:installDist` and use the locked Electron dependencies.
2. Run `node workspace-desktop/test/human-scale-worktop-integration.cjs build/doorway-worktop`. The test uses separate disposable sender and recipient projects and drives the real desktop.
3. Set `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` to exercise the same path without WebGL. The older three-proposal regression and optional Blender check are in `workspace-desktop/test/human-scale-integration.cjs`.
4. Use the saved worktop comparison and clear-path approval to inspect the original and revised measures. The test challenges cross-handoff substitution, a rehashed false claim, exact approval of a still-blocked option and duplicate approval of the control.

The preceding full run reported a clipped floor plan on Windows, a clipped sprite crop on Apple Silicon and job cancellations at 40 minutes. Chat now reveals the fitted diagram in a short window, and the fixture waits for the whole sprite. Both fixed steps passed on all four hosted platforms. The portable suite now runs in two independent groups per platform with every original test command preserved. The split run also exposed a Linux compositor error during chart screenshot capture. The test now retries that error within three seconds and still requires a real image. A local run injected the same error and then captured all five required screenshots. [Edition 291 full CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46317798328) · [CI repair run](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46322800092) · [GitHub Actions branch filter behavior](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#onpushbranchestagsbranches-ignoretags-ignore)

## Next acceptance test

Compare width-only proposals with an explicit worktop relocation proposal. Require the same native sweep and exact-scope approval before saving a changed furniture layout.
