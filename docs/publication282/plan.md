# Edition 282 implementation and verification

## Scope and authority

The desktop stages the selected .blend, records its original SHA-256 and opens it with Blender's automatic execution disabled. Blender reads the evaluated visibility channels and captures protected scene configuration, geometry, camera data and animation, text, materials, attachments and object structure. The same process makes a fresh reference bake from the retained Fraynix shot and compares protected fields. The primary view must have an intentional change. A matching or original reserved schedule is accepted, and disagreement is refused.

Java validates distinct existing labels and whole-frame bounds, pins the Blender file and source shot, and retains the pending change. Approval uses the review's exact digest. Java copies the original definition, changes only the intervals and verifies the candidate identity and clean AVI receipt before selecting the new revision. An applied review reopens the exact shot and confirms the same identities.

```mermaid
flowchart LR
    A["Retained Fraynix shot"] --> B["Fresh Blender reference"]
    C["Edited .blend"] --> D["Compare protected scene and keys"]
    B --> D
    D --> E["Timing-only review and exact approval"]
    E --> F["Regenerate and verify both takes"]
    F --> G["Restart and independently reopen the Blender export"]
```

## Reproduce

1. Build the Java distribution with the Gradle wrapper and `:workspace-engine:installDist`.
2. With `FRAYNIX_ROUTE_SHOT_BLENDER=1`, run the edition 281 fixture test with `node workspace-desktop/test/route-shot-timed-integration.cjs build/timed-route-shot` to produce the base package and .blend.
3. Keep the Blender flag enabled and run `node workspace-desktop/test/route-shot-retime-integration.cjs build/blender-retime build/timed-route-shot`.
4. The result folder contains the true .blend edit, refusal controls, approval receipt, portable result, rebuilt .blend, two app captures and the paired Blender renders.
5. Hosted CI runs the Java review, authority and replay portion from the independently generated timed-shot fixture. The native Blender round trip section runs when Blender is explicitly enabled. The documented native run used Blender 5.3.0 on Windows.

[Edition 281 CI](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46128922094) passed the timed-label and reserved-angle check on all four runners. The full run failed later in the separate mesh and browser-trace step on Windows and Apple Silicon.

## Next design test

Review a deliberate Blender camera cut as a separate typed edit. Verify visible label geometry and retained route data against the revised camera before approval.
