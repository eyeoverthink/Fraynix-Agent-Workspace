const MAX_SHOT = 10_000_000;
const MAX_COLLISION = 1_500_000;
const COLLISION_FORMATS = new Set([
    'fraynix.verified-placement-export-v1',
    'fraynix.verified-spatial-level-v1',
    'fraynix.verified-spatial-level-v2',
    'fraynix.verified-recipient-level-v1',
    'fraynix.verified-recipient-handoff-v2',
]);

export function handoffKind(text) {
    const format = JSON.parse(text)?.format;
    if (format === 'fraynix.route-shot-bundle-v1') return 'shot';
    if (COLLISION_FORMATS.has(format)) return 'collision';
    throw Error('Choose a verified collision archive or a portable route-shot package.');
}

export function savedHandoffRequest(text) {
    const match = /^(?:resume|reopen) (?:the |my )?(?:saved )?(collider mission|blender camera review|blender timing review)[.!?]?$/i.exec(text);
    return match?.[1].toLowerCase();
}

export class VerifiedHandoffsPanel {
    constructor(spatial, stage) {
        this.spatial = spatial;
        const root = document.createElement('details');
        root.id = 'verified-handoffs';
        root.className = 'spatial-detail';
        root.innerHTML = `
            <summary>Verified handoffs</summary>
            <div class="spatial-task">
                <label class="spatial-file">Open and verify handoff
                    <input id="verified-handoff-file" type="file" accept=".json,application/json"
                        aria-label="Open and verify handoff">
                </label>
                <button id="handoff-collision-viewer" type="button">Reopen collision archive</button>
                <button id="handoff-collider-mission" type="button">Resume collider mission</button>
                <button id="handoff-blender-file" type="button">Review Blender camera file</button>
                <button id="handoff-blender-camera" type="button">Resume Blender camera review</button>
                <button id="handoff-blender-timing" type="button">Resume Blender timing review</button>
                <button id="handoff-worktop" type="button">Worktop handoffs</button>
            </div>
            <p id="verified-handoff-status" class="spatial-note" role="status">Choose a verified collision archive or portable route-shot package.</p>`;
        stage.before(root);
        this.root = root;
        this.status = root.querySelector('#verified-handoff-status');
        this.file = root.querySelector('#verified-handoff-file');
        this.file.onchange = () => {
            const file = this.file.files[0];
            this.file.value = '';
            if (file) return this.run(() => this.openFile(file));
        };
        root.querySelector('#handoff-collision-viewer').onclick = () => this.run(() => spatial.exchange.open());
        root.querySelector('#handoff-collider-mission').onclick = () => this.resume('collider mission');
        root.querySelector('#handoff-blender-camera').onclick = () => this.resume('blender camera review');
        root.querySelector('#handoff-blender-timing').onclick = () => this.resume('blender timing review');
        root.querySelector('#handoff-blender-file').onclick = () => this.run(async () => {
            const shot = this.showShotPanel();
            if (!shot.record) await shot.resumeSavedShot();
            await shot.cameraReview.reviewFile();
        });
        root.querySelector('#handoff-worktop').onclick = () => {
            spatial.humanScale.root.open = true;
            const panel = spatial.humanScale.revisionPackage.root;
            panel.open = true;
            panel.scrollIntoView({block: 'start'});
        };
    }

    reveal() {
        this.root.open = true;
        this.root.scrollIntoView({block: 'start'});
    }

    run(work) {
        return this.spatial.action(async () => {
            this.file.disabled = true;
            try { await work(); }
            catch (error) {
                this.status.textContent = error.message.replace(/^Error invoking remote method '[^']+': (?:Error: )?/, '');
                this.spatial.notice(this.status.textContent);
            } finally {
                this.file.disabled = false;
            }
        });
    }

    async openFile(file) {
        if (file.size > MAX_SHOT) throw Error('Choose a handoff package up to 10 MB.');
        const text = await file.text();
        let kind;
        try { kind = handoffKind(text); }
        catch (error) {
            if (!(error instanceof SyntaxError)) throw error;
            throw Error('The selected handoff file contains invalid JSON.');
        }
        if (kind === 'collision') {
            if (file.size > MAX_COLLISION) throw Error('Choose a collision archive up to 1.5 MB.');
            this.status.textContent = 'Checking the collision archive…';
            const matched = await this.spatial.exchange.openVerifiedFile(file);
            this.status.textContent = matched ? 'Collision archive replay matched.' : 'Review the decision in the collision evidence viewer.';
            return;
        }
        this.status.textContent = 'Checking the route, camera and both video takes…';
        await this.showShotPanel().importPortable(text);
        this.status.textContent = 'Portable shot verified. The Blender review controls are ready.';
        this.spatial.notice(this.status.textContent);
    }

    resume(kind) {
        return this.run(async () => {
            this.reveal();
            if (kind === 'collider mission') {
                await this.spatial.recipientMission.open();
                return;
            }
            const shot = this.showShotPanel();
            if (kind === 'blender camera review') await shot.cameraReview.resumeSaved();
            else await shot.resumeSavedTiming();
        });
    }

    showShotPanel() {
        const shot = this.spatial.routeShot;
        shot.root.open = true;
        shot.root.scrollIntoView({block: 'start'});
        return shot;
    }
}
