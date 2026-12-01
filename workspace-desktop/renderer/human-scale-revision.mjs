const size = value => value.toFixed(2) + ' m';
const gap = value => (value * 100).toFixed(1) + ' cm';
const direction = row => row.worktop.toXM < row.alternative.requestedXM ? 'lower X' : 'higher X';
const displayState = { pending: 'Awaiting choice', approved: 'Approved', 'not-chosen': 'Not chosen' };
const blockerNames = { 'human-study-left': 'left jamb', 'human-study-right': 'right jamb', 'human-study-header': 'door header', 'human-study-worktop': 'worktop' };
const errorMessage = error => error.message.replace(/^Error invoking remote method '[^']+': (?:Error: )?/, '');

function worktopChatMode(text) {
    if (/^(?:show|open|resume|continue)(?: the| my)?(?: latest| saved)? worktop (?:mission|review)[.!]?$/i.test(text))
        return 'resume';
    if (/\bworktop\b/i.test(text) && /\b(?:find|move|place|position|compare|adjust|relocate)\b/i.test(text))
        return 'start';
    if (/^(?:x\b|target x\b|doorway (?:width|clear)|door opening|(?:minimum )?floor (?:margin|edge|clearance)|(?:minimum )?obstacle (?:gap|margin|clearance))/i.test(text))
        return 'answer';
    return '';
}

export class HumanScaleRevisionPanel {
    constructor(owner, parent) {
        this.owner = owner;
        this.root = document.createElement('details');
        this.root.id = 'human-scale-revision';
        this.root.hidden = true;
        this.root.innerHTML = `
            <summary>Doorway width revision</summary>
            <form id="doorway-propose" class="spatial-task" hidden>
                <label>New clear width · m <input id="doorway-width" type="number" min="0.60" max="2.60" step="0.01"
                    value="2.00" required></label>
                <label class="doorway-relocate"><input id="doorway-relocate" type="checkbox"> Move worktop assembly</label>
                <label id="doorway-worktop-field" hidden>Target worktop X · m
                    <input id="doorway-worktop-x" type="number" min="-20" max="20" step="0.01" value="1.85" disabled required>
                </label>
                <label id="doorway-alternative-field" class="doorway-relocate" hidden>
                    <input id="doorway-alternative" type="checkbox" disabled> Find nearby position if occupied
                </label>
                <label id="doorway-floor-minimum-field" hidden>Minimum floor margin · cm
                    <input id="doorway-floor-minimum" type="number" min="0" max="4000" step="0.1" placeholder="Optional" disabled>
                </label>
                <label id="doorway-obstacle-minimum-field" hidden>Minimum obstacle gap · cm
                    <input id="doorway-obstacle-minimum" type="number" min="0" max="4000" step="0.1" placeholder="Optional" disabled>
                </label>
                <button id="doorway-single" type="submit">Test and export proposal</button>
                <button id="doorway-compare" type="submit" hidden disabled>Compare and export both directions</button>
            </form>
            <div id="doorway-sender" class="spatial-task" hidden>
                <label class="spatial-file">Import doorway proposal<input id="doorway-proposal-file" type="file"
                    accept=".json,application/json" aria-label="Import doorway proposal"></label>
                <button id="doorway-recheck" type="button">Recheck saved proposals</button>
                <button id="doorway-mission-reopen" type="button">Reopen worktop mission</button>
                <button id="doorway-approve" type="button" class="primary" disabled>Approve and save revision</button>
                <button id="doorway-open-revision" type="button" hidden>Open approved scene</button>
                <button id="doorway-mission-export" type="button" hidden>Export approved mission</button>
            </div>
            <p id="doorway-mission-request" class="spatial-note" hidden></p>
            <p id="doorway-status" class="spatial-note" role="status"></p>
            <div id="doorway-placements" hidden></div>
            <div class="doorway-table" hidden>
                <table aria-label="Doorway proposal measurements">
                    <thead><tr><th scope="col">Option</th><th scope="col">Width</th><th scope="col">Clearance</th>
                        <th scope="col">Side</th><th scope="col">Head</th><th scope="col">Worktop</th><th scope="col">Native blockers</th>
                        <th scope="col">Review</th></tr></thead>
                    <tbody id="doorway-comparison"></tbody>
                </table>
            </div>`;
        parent.append(this.root);
        const find = selector => this.root.querySelector(selector);
        this.propose = find('#doorway-propose');
        this.sender = find('#doorway-sender');
        this.status = find('#doorway-status');
        this.missionRequest = find('#doorway-mission-request');
        this.comparison = find('#doorway-comparison');
        this.placements = find('#doorway-placements');
        this.table = find('.doorway-table');
        this.approve = find('#doorway-approve');
        this.openApproved = find('#doorway-open-revision');
        this.exportMission = find('#doorway-mission-export');
        this.relocate = find('#doorway-relocate');
        this.targetX = find('#doorway-worktop-x');
        this.alternative = find('#doorway-alternative');
        this.floorMinimum = find('#doorway-floor-minimum');
        this.obstacleMinimum = find('#doorway-obstacle-minimum');
        const single = find('#doorway-single');
        const compare = find('#doorway-compare');
        const hasMinimums = () => this.relocate.checked && (this.floorMinimum.value !== '' || this.obstacleMinimum.value !== '');
        const updateMode = () => {
            single.disabled = hasMinimums();
            this.alternative.disabled = this.targetX.disabled || hasMinimums();
            if (this.alternative.disabled) this.alternative.checked = false;
        };
        this.relocate.onchange = () => {
            find('#doorway-worktop-field').hidden = !this.relocate.checked;
            this.targetX.disabled = !this.relocate.checked;
            find('#doorway-alternative-field').hidden = this.targetX.disabled;
            for (const field of [this.floorMinimum, this.obstacleMinimum]) {
                field.disabled = this.targetX.disabled;
                field.parentElement.hidden = this.targetX.disabled;
            }
            compare.hidden = this.targetX.disabled;
            compare.disabled = this.targetX.disabled;
            updateMode();
        };

        this.propose.oninput = () => {
            updateMode();
            this.show({}, 'Proposal settings changed. Test this edit before sharing it.');
        };
        this.propose.onsubmit = event => {
            event.preventDefault();
            const edit = { widthM: find('#doorway-width').valueAsNumber };
            if (this.relocate.checked) {
                edit.worktopXM = this.targetX.valueAsNumber;
                if (event.submitter === compare || hasMinimums()) {
                    edit.compareAlternatives = true;
                    if (hasMinimums()) {
                        const metres = input => Math.round(Number(input.value) * 10) / 1000;
                        edit.minimumMargins = {floorM: metres(this.floorMinimum), obstacleM: metres(this.obstacleMinimum)};
                    }
                }
                else if (this.alternative.checked) edit.findAlternative = true;
            }
            return this.action(async id => {
                const result = await owner.call('human-scale-revision-offer', { id, ...edit });
                const label = result.comparison ? 'worktop comparison' : 'doorway proposal';
                this.show({ before: result.before, proposals: result.proposals ?? [result] },
                    'Saved ' + label + ' to ' + result.saved.path);
            });
        };
        const input = find('#doorway-proposal-file');
        input.onchange = () => {
            const file = input.files[0];
            input.value = '';
            if (!file) return;
            return this.action(async id => {
                if (file.size > 16384) throw Error('Choose a doorway proposal up to 16 KiB.');
                const review = await owner.call('human-scale-revision-import', { id, text: await file.text() });
                this.clearMission();
                this.show(review, review.duplicate ? 'Proposal already retained. Measurements rechecked.' : undefined);
            });
        };
        find('#doorway-recheck').onclick = () => this.action(async id => {
            if (this.mission) this.showMission(await owner.call('worktop-mission-latest', { id: this.mission.id }));
            else this.show(await owner.call('human-scale-revision-review', { id }));
        });
        find('#doorway-mission-reopen').onclick = () => this.action(async () => {
            const mission = await owner.call('worktop-mission-latest');
            if (mission.id) await this.presentMission(mission);
            else this.show({}, 'There is no saved worktop mission. Start one in Chat.');
        });
        this.approve.onclick = () => {
            const choice = this.selectedRow();
            if (choice?.status !== 'pending' || choice.approvalBlock) return;
            return this.action(async id => {
                if (this.mission) {
                    this.showMission(await owner.call('worktop-mission-approve',
                        { id: this.mission.id, sha256: choice.proposal.sha256 }));
                } else this.show(await owner.call('human-scale-revision-approve', { id, sha256: choice.proposal.sha256 }),
                        'Approved. Saved a separate doorway revision.');
            });
        };
        this.exportMission.onclick = () => this.action(async () => {
            if (this.mission?.phase !== 'approved') return;
            const saved = await owner.call('worktop-mission-export', { id: this.mission.id });
            this.status.textContent = 'Saved verified worktop package to ' + saved.path;
        });
        this.openApproved.onclick = () => {
            const sceneId = this.selectedRow()?.sceneId;
            if (sceneId) return this.action(() => owner.open(sceneId));
        };
    }

    async fromChat(text) {
        const mode = worktopChatMode(text);
        if (!mode) return false;
        try {
            const active = this.owner.scene;
            const sceneId = this.owner.worldMode ? undefined : active?.id;
            const mission = await this.owner.call('worktop-mission-chat', { mode, text, sceneId });
            if (!mission.id) {
                if (mode === 'answer') return false;
                this.owner.announce('There is no saved worktop mission. Ask me to find a worktop position.');
            } else {
                await this.presentMission(mission);
                if (mission.phase === 'refused') this.owner.announce(mission.reason);
                else if (mission.phase === 'clarification') this.owner.announce(mission.question || 'Say “Resume worktop mission” to run the saved request.');
                else if (mission.phase === 'approved') this.owner.announce('The exact worktop approval was rechecked. You can open the approved scene.');
                else this.owner.announce('I checked the worktop options in ' + mission.source.title + '. Review the measurements and select the exact placement to approve.');
            }
        } catch (error) {
            this.owner.announce(errorMessage(error));
        }
        return true;
    }

    async presentMission(mission) {
        if (mission.source) {
            await this.owner.open(mission.source.id);
            this.root.parentElement.open = true;
            this.root.open = true;
        }
        this.showMission(mission);
    }

    clearMission() {
        this.mission = null;
        this.missionRequest.hidden = true;
        this.missionRequest.textContent = '';
    }

    showMission(mission) {
        this.mission = mission;
        this.missionRequest.textContent = 'Chat request · ' + mission.request;
        this.missionRequest.hidden = false;
        if (mission.phase === 'clarification') this.show({}, mission.question || 'Resume in Chat to test the saved request.');
        else if (mission.phase === 'refused') this.show({}, mission.reason);
        else if (mission.phase === 'approved') this.show(mission.review, 'Exact worktop placement approved. Saved a separate scene.');
        else this.show(mission.review);
    }

    action(work) {
        return this.owner.action(async () => {
            if (!this.id) return;
            try {
                await work(this.id);
            } catch (error) {
                this.show({}, errorMessage(error));
                throw error;
            }
        });
    }

    bind(scene) {
        this.clearMission();
        this.id = scene?.id;
        this.recipientCopy = Boolean(scene?.worktopOrigin);
        this.sender.querySelector(".spatial-file").hidden = this.recipientCopy;
        this.relocate.checked = false;
        this.floorMinimum.value = '';
        this.obstacleMinimum.value = '';
        this.relocate.onchange();
        this.selected = undefined;
        this.root.hidden = !scene;
        this.propose.hidden = !scene?.humanScaleHandoff;
        this.sender.hidden = !scene || Boolean(scene.humanScaleHandoff);
        this.show({}, '');
    }

    show(review, message) {
        this.rows = review.proposals ?? [];
        const approved = this.rows.filter(row => row.status === 'approved');
        const selected = this.selectedRow();
        if (!selected || selected.status === 'not-chosen')
            this.selected = approved.length === 1 ? approved[0].proposal.sha256 : undefined;
        this.status.textContent = message ?? (
            review.status === 'approved' ? 'Approved revision and retained alternatives rechecked.' :
            this.rows.length ? this.rows.length + (this.rows.length === 1 ? ' verified proposal. ' : ' verified proposals. ') +
                (this.rows.some(row => !row.approvalBlock) ? 'Select one to approve.' :
                    this.rows.every(row => row.after.nativeBlockers.includes('human-study-worktop')) ?
                        'The worktop blocks all alternatives.' : 'Every proposed passage is blocked.') :
            'No saved doorway proposals for this scene.'
        );
        const groups = new Map();
        const single = [];
        for (const entry of this.rows) {
            if (!entry.minimumMargins && entry.alternative?.floorMarginM === undefined) {
                single.push(entry);
                continue;
            }
            const requested = entry.alternative?.requestedXM ?? entry.worktop.toXM;
            const key = JSON.stringify([requested, entry.proposal.widthM,
                entry.minimumMargins?.floorM, entry.minimumMargins?.obstacleM]);
            if (!groups.has(key)) groups.set(key, []);
            groups.get(key).push(entry);
        }
        this.placements.replaceChildren(...Array.from(groups.values(), rows => this.placementGroup(rows)));
        this.placements.hidden = groups.size === 0;
        this.comparison.replaceChildren();
        this.table.hidden = !review.before || (groups.size > 0 && single.length === 0);
        if (!this.table.hidden) {
            this.addRow('Original', review.before);
            for (const row of single)
                this.addRow('Proposal', row.after, row);
        }
        this.updateActions();
    }

    choice(entry, title) {
        const digest = entry.proposal.sha256;
        const label = document.createElement('label');
        label.title = digest;
        if ((entry.status === 'pending' && !entry.approvalBlock) || entry.status === 'approved') {
            const input = document.createElement('input');
            input.type = 'radio';
            input.name = 'doorway-selection';
            input.value = digest;
            input.checked = digest === this.selected;
            const scope = entry.worktop ? ' with worktop at ' + size(entry.worktop.toXM) : '';
            const alternative = entry.alternative ? ', alternate for ' + size(entry.alternative.requestedXM) : '';
            input.setAttribute('aria-label', 'Select ' + size(entry.after.openingWidthM) + ' proposal' + scope + alternative);
            input.onchange = () => {
                this.selected = digest;
                this.updateActions();
            };
            label.append(input);
        }
        label.append(title);
        return label;
    }

    placementGroup(rows) {
        const group = document.createElement('fieldset');
        group.className = 'doorway-placement-group';
        const legend = document.createElement('legend');
        const {alternative, minimumMargins, worktop} = rows[0];
        const requestedXM = alternative?.requestedXM ?? worktop.toXM;
        legend.textContent = 'Requested X ' + size(requestedXM);
        if (alternative?.requestedShortfall) legend.textContent += ' · requested position below minimums';
        else if (alternative) legend.textContent += ' · occupied by ' + alternative.occupiedLabel;
        if (minimumMargins)
            legend.textContent += ' · minimum floor ' + gap(minimumMargins.floorM) +
                ' · minimum obstacle ' + gap(minimumMargins.obstacleM);
        group.append(legend);
        const cards = document.createElement('div');
        cards.className = 'doorway-placement-grid';
        for (const entry of [...rows].sort((a, b) => a.worktop.toXM - b.worktop.toXM)) {
            const card = document.createElement('div');
            card.className = 'doorway-placement';
            card.dataset.status = entry.status ?? 'offered';
            const heading = entry.alternative ? direction(entry) : 'Requested position';
            card.append(this.choice(entry, heading + ' · ' + size(entry.worktop.toXM)));
            const data = document.createElement('dl');
            const report = entry.after;
            const obstacle = entry.obstacleGap;
            const fields = [
                ['Adjustment', gap(Math.abs(entry.worktop.toXM - requestedXM))],
                ['Floor margin', gap(entry.floorMarginM ?? entry.alternative.floorMarginM)],
                ['Passage clearance', gap(report.sideClearanceM) + ' per side · ' + gap(report.headClearanceM) + ' overhead'],
                ['Doorway', size(report.openingWidthM) + ' wide · ' + report.status],
                ['Obstacle gap', '≥ ' + gap(obstacle.lowerBoundM) + ' · ' + obstacle.obstacleLabel + ' / ' + obstacle.partLabel]
            ];
            const search = entry.alternative;
            if (search?.searchChecks !== undefined) {
                const closer = search.nearestBelowMinimum;
                const count = search.searchChecks + (search.searchChecks === 1 ? ' position checked' : ' positions checked');
                fields.push(['Search', count + (closer ? ' · X ' + size(closer.xM) + ' missed minimums' : '')]);
            }
            fields.push(['Review', entry.approvalBlock ?? displayState[entry.status] ?? 'Verified for export']);
            for (const [name, value] of fields) {
                const term = document.createElement('dt');
                term.textContent = name;
                const description = document.createElement('dd');
                description.textContent = value;
                data.append(term, description);
            }
            card.append(data);
            cards.append(card);
        }
        group.append(cards);
        return group;
    }

    addRow(name, report, entry) {
        const row = this.comparison.insertRow();
        const header = document.createElement('th');
        header.scope = 'row';
        if (entry) {
            row.dataset.status = entry.status ?? 'offered';
            header.append(this.choice(entry, entry.proposal.sha256.slice(0, 12)));
        } else {
            header.textContent = name;
        }
        row.append(header);
        const blockers = report.nativeBlockers.map(key => blockerNames[key] ?? key).join(', ');
        const worktop = entry?.worktop ? size(entry.worktop.fromXM) + ' → ' + size(entry.worktop.toXM) :
            entry ? 'Unchanged' : 'Original';
        for (const text of [size(report.openingWidthM), report.status, gap(report.sideClearanceM), gap(report.headClearanceM)])
            row.insertCell().textContent = text;
        const placement = row.insertCell();
        placement.textContent = worktop;
        if (entry?.alternative) {
            const {requestedXM, occupiedLabel, candidatesChecked} = entry.alternative;
            const offset = entry.worktop.toXM - requestedXM;
            const reason = document.createElement('small');
            reason.textContent = 'Requested ' + size(requestedXM) + ' · hit ' + occupiedLabel +
                ' · ' + candidatesChecked + (candidatesChecked === 1 ? ' candidate checked' : ' candidates checked') +
                ' · ' + gap(Math.abs(offset)) + ' toward ' + direction(entry);
            placement.append(reason);
        }
        row.insertCell().textContent = blockers || 'None';
        row.insertCell().textContent = entry?.approvalBlock ?? displayState[entry?.status] ?? '';
    }

    selectedRow() {
        return this.rows.find(row => row.proposal.sha256 === this.selected);
    }

    updateActions() {
        const row = this.selectedRow();
        this.approve.disabled = row?.status !== 'pending' || Boolean(row.approvalBlock);
        this.openApproved.hidden = row?.status !== 'approved';
        this.exportMission.hidden = this.mission?.phase !== 'approved' || Boolean(this.mission.source?.worktopPackageSha256);
        this.sender.querySelector('#doorway-recheck').hidden = this.recipientCopy && !this.mission;
    }
}
