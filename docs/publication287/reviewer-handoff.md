# Fresh-computer review and parallel work

Start from the public repository in a separate local project. Record the source commit and baseline behavior before editing. The [installation guide](../INSTALL.md) lists JDK 21, Node.js 24 and platform requirements. Prepare once with internet access and use a graphical login for desktop and Game Lab testing.

```bash
git clone --depth 1 --single-branch --branch main --filter=blob:none --sparse https://github.com/eyeoverthink/Fraynix-Agent-Workspace.git
cd Fraynix-Agent-Workspace
git sparse-checkout set assets fraynix-modules gradle levels libs licenses models scripts src workspace-desktop workspace-engine docs/datasets/delfys75-013 docs/readmes/286 docs/readmes/287 docs/publication286 docs/publication287
git rev-parse HEAD
```

Reference links to older edition evidence can be opened on GitHub. Add the corresponding numbered directory to the sparse checkout to use its assets offline. On Windows prepare with `.\Launch-Agent-Workspace.bat -PrepareOnly`. On Mac or Linux prepare with `./Launch-Agent-Workspace.sh --prepare`. Start the review with a new project.

```powershell
$env:FRAYNIX_WORKSPACE_PROJECT = Join-Path $env:USERPROFILE 'Fraynix-review-windows'
.\Launch-Agent-Workspace.bat -Offline
```

```bash
FRAYNIX_WORKSPACE_PROJECT="$HOME/Fraynix-review-mac" ./Launch-Agent-Workspace.sh --offline
```

## Baseline review

| Check | Steps | Record |
| --- | --- | --- |
| A · First boot | Open **Tools → Interface options → Show all manual controls**, then select **Run guided proof**. Inspect the embedded page, generated counter, actual test result and saved recipe. Reopen the project. | Screenshot and pass/blocked reason. |
| B · Spatial | Build default standing and arms-extended poses in **Spatial → Human scale and doorway clearance**. Reopen offline and **Recheck open scene**. | Width, closest side/head clearance and blockers. [Expected measurements and sample](../../README-286.md) |
| C · Game Lab | Open **Relay Garden** and play a short segment. Record the real renderer outcome. | Screenshot or exact display message, controls, OS. [Original courses](../../README-170.md) |
| D · Saved evidence | Select a verified comparison or motion source and request a chart. Repeat with an ambiguous reference and reopen the exact selected result. | Input identity, clarification, output and restart result. [Example](../../README-211.md) |
| E · Local inference | Start an installed Ollama model that advertises tools. On a prepared test scene, try the documented collider prompt and its ambiguous control. | Model tag/digest if available, exact prompt, selected action, time and verified result. [Real local model test](../../README-246.md) |
| F · Cross-machine exchange | Export the human-scale scene to Blender. Import into another clean project and check again. Widen the opening in Blender and recheck. | Export hash, Blender version, both clearance results and whether the mesh stayed the same. [Recipe](../publication286/plan.md) |

From the repository root on a prepared checkout, run `node workspace-desktop/test/portable-smoke.cjs build/review-smoke` for an isolated repeatable smoke test. For human scale use `node workspace-desktop/test/human-scale-integration.cjs build/review-human-scale`. With Blender installed, set `FRAYNIX_HUMAN_SCALE_BLENDER=1` and use a fresh output folder. On a model machine, record the actual version and active residency with `ollama --version` and `ollama ps`.

Edition 286’s Intel Mac and Linux hosted runs timed out waiting for the Spatial canvas screenshot. Run the same workflow on a normal graphical session and record the exact result. Windows and Apple silicon passed that step. [Hosted workflow](https://github.com/eyeoverthink/Fraynix-Agent-Workspace/actions/runs/46223636705)

## Run three or four agents against one goal

| Participant | Independent work | Handoff |
| --- | --- | --- |
| Integration machine and Codex | Own the baseline and acceptance checks. Review and combine patches. Replay the accepted change on clean inputs. | Integration commit, verification results and remaining gaps. |
| Windows GPU machine | Run Ollama inference, Blender edits/rendering and larger native fixtures. Measure time and active model residency. | Model tag/digest, fixture version, timings and exact artifact with redacted proof. |
| Mac or another PC | Install like a new user. Replay the handed-off export. Check display, path, version and restart differences. | Exact steps, measured results, refusals and logs scoped to the test. |
| Claude or Grok in a separate session | Review one bounded public workflow or prepare an isolated patch. Look for an input that could falsify a result. | Code references, a minimal reproduction and confidence. |

Use **one integration owner, separate checkouts and separate project directories**. A private network can carry intentional exports. Keep project databases, credentials and model stores local. Stop the owning process before taking a deliberate full project snapshot. The interoperable path is a supported export plus its source and verification receipt.

Parallel independent jobs can use separate GPUs and processors. Each host has its own model memory and compute limits; the current local runner has no cross-host job protocol. For engineering collaboration, put patches on separate branches against the same baseline. Review an export or patch on another machine before the integration owner publishes it. Use separate Claude and Grok sessions for review with the subscriptions you already have. API automation is a separate billed service. [Claude billing](https://support.claude.com/en/articles/9876003-why-is-claude-api-usage-billed-separately-from-my-paid-claude-plan) · [xAI account billing](https://docs.x.ai/console/faq/accounts)

### Review packet

```text
Goal and observable acceptance checks
Git commit and checkout branch
Machine, OS/architecture, Java and Node versions
Optional model tag/digest, inference and Blender versions
Public inputs and SHA-256 values
Exact UI steps, prompt or command
Expected result, measured result and any refusal
Output hashes and links to screenshots or receipts
What repeated after restart and on the second machine
Review findings or patch branch, with its owned files
```

Ask the reviewer to distinguish **confirmed behavior**, **inference from code**, and **new proposal**. Have them name the test that might disprove each high-priority finding. To measure whether the extra machines help, compare elapsed time to an accepted and replayable result on a single machine versus the divided run. Include total work, handoff time, reruns and any optional API cost.


### Assignment to give the fresh reviewer

> Install this Git commit in a clean local project. Run the first-boot and human-scale checks before reading the historical results. Report what you personally reproduced, then compare it with the capability guide and receipts. Rank the three gaps most likely to affect a new user or weaken a verification claim. Give each finding a reproduction, a file or screen reference, and one test that could disprove it. Propose one bounded improvement that another computer can replay. Keep product ideas separate from confirmed defects.

[Capabilities and screenshots](../../README-287.md) · [Runtime and serialization](runtime-and-storage.md) · [Exact tool inventory](tools.md)
