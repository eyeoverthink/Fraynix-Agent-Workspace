# Edition 289 sender-side replay verification

Java accepts the existing version 1 replay file up to 16 KiB. It checks the declared schema, digest, sent package, source scene and recipient scene identity. It reconstructs the sender’s deterministic handoff from the unchanged source and a fresh native measurement. The complete portable report must agree, including the figure, doorway and worktop dimensions, path, head and side clearances, verdict and native blocker IDs.

Returns live in a separate checked project record. A source scene keeps up to 32 exact receipts. The receipt’s canonical fingerprint identifies repeats across JSON formatting changes. The sender retains the original receipt and its local acceptance time under an atomic write. The scene record stays intact. Rechecking opens the saved record, tests each receipt, and compares it to another sender replay.

```mermaid
flowchart LR
    A["Original sender scene"] --> B["Send exact handoff"]
    B --> C["Recipient checks and exports receipt"]
    C --> D["Sender reruns native sweep"]
    D --> E["Match original source and full report"]
    E --> F["Save and recheck returned receipt"]
```

## Reproduce

1. Build with `:workspace-engine:installDist` and use the locked Electron dependencies.
2. Run `node workspace-desktop/test/human-scale-integration.cjs build/human-scale-returns`. This uses separate disposable projects, the fixed Windows fixture, receipt and storage controls, and restarts both projects.
3. Set `FRAYNIX_HUMAN_SCALE_BLENDER=1` to add the native Blender check. Set `FRAYNIX_HUMAN_SCALE_NO_PREVIEW=1` to trigger and test the unavailable-viewport path.
4. Review `sender-return-history.json` beside the original handoff and the receipt. The test also changes stored measurements and recomputes the checkpoint checksum, then verifies that the sender refuses the discrepancy.

Edition 288’s handoff and receipt-selection check passed on Windows, Linux, Intel Mac and Apple Silicon. [Baseline CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46295548803)
