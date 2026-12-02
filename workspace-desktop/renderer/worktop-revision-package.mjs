const metres = value => value.toFixed(2) + ' m';
const centimetres = value => (value * 100).toFixed(1) + ' cm';
const errorMessage = error => error.message.replace(/^Error invoking remote method '[^']+': (?:Error: )?/, '');

export class WorktopRevisionPackagePanel {
    constructor(owner, anchor, origin) {
        this.owner = owner;
        this.root = document.createElement('details');
        this.root.id = 'worktop-revision-package';
        this.root.innerHTML = `
            <summary>Recipient worktop revisions</summary>
            <div class="spatial-task">
                <label class="spatial-file">Replay worktop revision package
                    <input id="worktop-revision-file" type="file" accept=".json,application/json"
                        aria-label="Replay worktop revision package">
                </label>
                <button id="worktop-revision-reopen" type="button">Recheck saved revision package</button>
            </div>
            <p id="worktop-revision-package-status" class="spatial-note" role="status"></p>
            <ol id="worktop-revision-steps" hidden></ol>`;
        anchor.after(this.root);
        this.status = this.root.querySelector('#worktop-revision-package-status');
        this.steps = this.root.querySelector('#worktop-revision-steps');
        this.exportButton = document.createElement('button');
        this.exportButton.type = 'button';
        this.exportButton.id = 'worktop-origin-export';
        this.exportButton.textContent = 'Export locally approved revision';
        this.exportButton.hidden = true;
        origin.append(this.exportButton);
        this.exportButton.onclick = () => {
            const id = this.sceneId;
            return this.owner.action(async () => {
                try {
                    const result = await this.owner.call('worktop-revision-export', {id});
                    this.steps.hidden = true;
                    this.root.open = true;
                    this.status.textContent = 'Saved verified recipient revision to ' + result.path;
                } catch (error) {
                    this.steps.hidden = true;
                    this.root.open = true;
                    this.status.textContent = errorMessage(error);
                }
            });
        };
        const fileInput = this.root.querySelector('#worktop-revision-file');
        fileInput.onchange = () => {
            const file = fileInput.files[0];
            fileInput.value = '';
            if (file) return this.replay(file);
        };
        this.root.querySelector('#worktop-revision-reopen').onclick = () => this.replay();
    }

    bind(scene) {
        this.sceneId = scene?.worktopLocalApproval ? scene.id : undefined;
        this.exportButton.hidden = !this.sceneId;
    }

    replay(file) {
        return this.owner.action(async () => {
            this.root.open = true;
            this.steps.hidden = true;
            this.steps.replaceChildren();
            this.status.textContent = 'Replaying the original evidence and each local approval…';
            try {
                if (file?.size > 3 * 1024 * 1024) throw Error('Choose a worktop revision package up to 3 MiB.');
                const result = await this.owner.call('worktop-revision-replay', file ? {text: await file.text()} : {});
                if (!result.packageSha256) {
                    this.status.textContent = 'Choose a recipient worktop package to replay.';
                    return;
                }
                const label = result.revisions.length === 1 ? ' local approval' : ' local approvals';
                this.status.textContent = 'Native replay matched the original and ' + result.revisions.length + label +
                    ' · ' + result.packageSha256.slice(0, 12);
                this.steps.append(this.step('Sender’s recorded choice', result.original));
                for (const [index, revision] of result.revisions.entries())
                    this.steps.append(this.step('Local approval ' + (index + 1), revision));
                this.steps.hidden = false;
            } catch (error) {
                this.status.textContent = errorMessage(error);
            }
        });
    }

    step(label, report) {
        const choice = report.options.find(option => option.chosen);
        const row = document.createElement('li');
        const heading = document.createElement('strong');
        heading.textContent = label + ' · X ' + metres(choice.worktopXM);
        const measures = document.createElement('div');
        measures.textContent = 'Floor ' + centimetres(choice.margins.floorM) +
            ' · Obstacles ≥ ' + centimetres(choice.margins.obstacleGap.lowerBoundM) +
            ' · Passage ' + report.measured.status + ' · Approval ' + report.recordedApproval.sha256.slice(0, 12);
        measures.title = report.recordedApproval.sha256;
        const request = document.createElement('p');
        request.className = 'spatial-note';
        request.textContent = [report.request, ...report.answers].join(' · ');
        row.append(heading, measures, request);
        return row;
    }
}
