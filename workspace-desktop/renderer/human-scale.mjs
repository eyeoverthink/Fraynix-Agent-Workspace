import {WorktopRevisionPackagePanel} from './worktop-revision-package.mjs';
import {HumanScaleRevisionPanel} from './human-scale-revision.mjs';

const metre=value=>value.toFixed(2)+' m';
const centimetre=value=>(value*100).toFixed(1)+' cm';

export class HumanScalePanel {
    constructor(owner, stage) {
        this.owner=owner;
        this.root=document.createElement('details');
        this.root.className='spatial-detail';
        this.root.id='human-scale-panel';
        this.root.innerHTML=`
            <summary>Human scale and doorway clearance</summary>
            <form id="human-scale-form" aria-label="Build a new scale study">
                <p class="spatial-note">Dimensions for a new scene</p>
                <div class="spatial-task">
                    <label>Stature · m<input name="heightM" type="number" min="1.35" max="2.10" step="0.01" value="1.76" required></label>
                    <label>Shoulder joint spacing · m<input name="shouldersM" type="number" min="0.25" max="0.67" step="0.01" value="0.40" required></label>
                    <label>Arm span · m<input name="armSpanM" type="number" min="1.21" max="2.36" step="0.01" value="1.76" required></label>
                    <label>Pose<select name="pose"><option value="standing">Standing</option><option value="arms-out">Arms extended</option></select></label>
                </div>
                <div class="spatial-task">
                    <label>Door width · m<input name="openingWidthM" type="number" min="0.60" max="2.60" step="0.01" value="0.88" required></label>
                    <label>Door height · m<input name="openingHeightM" type="number" min="1.45" max="2.65" step="0.01" value="2.05" required></label>
                    <label>Work surface height · m<input name="worktopHeightM" type="number" min="0.60" max="1.25" step="0.01" value="0.90" required></label>
                </div>
                <p class="spatial-note"><label><input name="worktopInPath" type="checkbox"> Place the work surface in the tested path</label></p>
                <div class="spatial-task">
                    <button class="primary" type="submit">Build scene and check clearance</button>
                    <button id="human-scale-recheck" type="button" disabled>Recheck open scene</button>
                </div>
            </form>
            <p class="spatial-note">The check moves an upright collision box straight through the doorway. Measurements use the authored scene and figure.</p>
            <div id="human-scale-report" class="spatial-note" role="status" aria-live="polite"></div>
            <div class="spatial-task">
                <button id="human-scale-export" type="button" disabled>Export scene and measurements</button>
                <label class="spatial-file">Import and replay handoff<input id="human-scale-import" type="file"
                    accept=".json,application/json" aria-label="Import and replay human-scale handoff"></label>
                <button id="human-scale-receipt" type="button" disabled>Export replay receipt</button>
            </div>
            <p id="human-scale-handoff-status" class="spatial-note" role="status"></p>
            <div id="worktop-origin" class="spatial-task" hidden>
                <p id="worktop-origin-label" class="spatial-note"></p>
                <button id="worktop-origin-recheck" type="button">Recheck original worktop evidence</button>
            </div>
            <details id="worktop-archive">
                <summary>Approved worktop packages</summary>
                <div class="spatial-task">
                    <label class="spatial-file">Replay worktop package<input id="worktop-archive-file" type="file"
                        accept=".json,application/json" aria-label="Replay worktop package"></label>
                    <button id="worktop-archive-open" type="button">Recheck saved package</button>
                    <button id="worktop-archive-copy" type="button" class="primary" hidden>Make editable copy</button>
                </div>
                <p id="worktop-archive-status" class="spatial-note" role="status"></p>
                <p id="worktop-archive-request" class="spatial-note" hidden></p>
                <ul id="worktop-archive-options" hidden></ul>
            </details>
            <details id="human-scale-returns" hidden>
                <summary>Returned replay receipts</summary>
                <div class="spatial-task">
                    <label class="spatial-file">Import returned receipt<input id="human-scale-return-import" type="file"
                        accept=".json,application/json" aria-label="Import returned human-scale receipt"></label>
                    <button id="human-scale-return-review" type="button">Recheck saved returns</button>
                </div>
                <p id="human-scale-return-status" class="spatial-note" role="status"></p>
                <ol id="human-scale-return-records"></ol>
            </details>`;
        stage.before(this.root);
        this.revisions=new HumanScaleRevisionPanel(owner,this.root);
        const form=this.root.querySelector('form');
        this.report=this.root.querySelector('#human-scale-report');
        this.recheck=this.root.querySelector('#human-scale-recheck');
        this.bundleButton=this.root.querySelector('#human-scale-export');
        this.receiptButton=this.root.querySelector('#human-scale-receipt');
        this.handoffStatus=this.root.querySelector('#human-scale-handoff-status');
        this.returns=this.root.querySelector('#human-scale-returns');
        this.returnStatus=this.root.querySelector('#human-scale-return-status');
        this.returnRecords=this.root.querySelector('#human-scale-return-records');
        const upload=this.root.querySelector('#human-scale-import');
        upload.onchange=()=>{
            const file=upload.files[0];
            upload.value='';
            if (!file) return;
            return this.handoffAction(async()=>{
                if (file.size>262144) throw Error('Choose a human-scale handoff up to 256 KiB.');
                const result=await owner.call('human-scale-import',{text:await file.text()});
                await owner.open(result.sceneId);
                this.show(result.report);
            });
        };
        this.archive=this.root.querySelector('#worktop-archive');
        this.archiveStatus=this.archive.querySelector('#worktop-archive-status');
        this.archiveCopy=this.archive.querySelector('#worktop-archive-copy');
        this.origin=this.root.querySelector('#worktop-origin');
        this.originLabel=this.origin.querySelector('#worktop-origin-label');
        this.revisionPackage=new WorktopRevisionPackagePanel(owner,this.archive,this.origin);
        this.archiveCopy.onclick=()=>{
            const sha256=this.archiveHash;
            return this.owner.action(async()=>{
                try {
                    const copy=await owner.call('worktop-mission-fork',{sha256});
                    await owner.open(copy.id);
                    this.archiveCopy.hidden=true;
                    this.archiveStatus.textContent='Editable worktop copy opened. Ask Chat for a new worktop position to review.';
                } catch (error) {
                    this.archiveStatus.textContent=error.message.replace(/^Error invoking remote method '[^']+': (?:Error: )?/, '');
                }
            });
        };
        this.origin.querySelector('#worktop-origin-recheck').onclick=()=>{
            if (this.forwardedOrigin) return this.revisionPackage.replay(undefined,this.sceneId);
            this.archive.open=true;
            return this.replayArchive(undefined,this.sceneId);
        };
        const archiveFile=this.archive.querySelector('#worktop-archive-file');
        archiveFile.onchange=()=>{
            const file=archiveFile.files[0];
            archiveFile.value='';
            if (!file) return;
            return this.replayArchive(file);
        };
        this.archive.querySelector('#worktop-archive-open').onclick=()=>this.replayArchive();
        const returned=this.root.querySelector('#human-scale-return-import');
        returned.onchange=()=>{
            const file=returned.files[0];
            returned.value='';
            if (!file) return;
            return this.returnAction(async id=>{
                if (file.size>16384) throw Error('Choose a replay receipt up to 16 KiB.');
                const review=await owner.call('human-scale-return',{id,text:await file.text()});
                this.showReturns(review,review.duplicate?'Receipt already recorded':'Return verified and saved');
            });
        };
        this.root.querySelector('#human-scale-return-review').onclick=()=>this.returnAction(async id=>{
            this.showReturns(await owner.call('human-scale-return-history',{id}),'Saved returns rechecked');
        });
        this.bundleButton.onclick=()=>this.save('human-scale-export','Saved scene and measurements to ');
        this.receiptButton.onclick=()=>this.save('human-scale-receipt','Saved replay receipt to ');
        const create=form.querySelector('[type=submit]');
        form.onsubmit=event=>{
            event.preventDefault();
            const parameters=Object.fromEntries(Array.from(new FormData(form),([name,value])=>[name,name==='pose'?value:name==='worktopInPath'?true:Number(value)]));
            create.disabled=true;
            return owner.action(async()=>{
                try {
                    const result=await owner.call('human-scale',parameters);
                    await owner.open(result.sceneId);
                    this.show(result.report);
                    stage.scrollIntoView({block:'nearest'});
                } catch (error) {
                    this.report.textContent=error.message;
                    throw error;
                } finally {
                    create.disabled=false;
                }
            });
        };
        this.recheck.onclick=()=>owner.action(async()=>{
            if (!this.sceneId) return;
            try {
                this.show(await owner.call('human-scale-recheck',{id:this.sceneId}));
            } catch (error) {
                this.report.textContent=error.message;
                throw error;
            }
        });
    }

    async fromArchiveChat(text) {
        const match=/^(?:open|replay|recheck) (?:the )?(?:saved )?worktop (revision )?package[.!]?$/i.exec(text);
        if (!match) return false;
        await this.owner.open();
        this.root.open=true;
        if (match[1]) {
            await this.revisionPackage.replay();
            this.owner.announce(this.revisionPackage.status.textContent);
        } else {
            this.archive.open=true;
            await this.replayArchive();
            this.owner.announce(this.archiveStatus.textContent);
        }
        return true;
    }

    replayArchive(file, originId) {
        return this.owner.action(async()=>{
            const status=this.archiveStatus;
            const request=this.archive.querySelector('#worktop-archive-request');
            const options=this.archive.querySelector('#worktop-archive-options');
            request.hidden=options.hidden=this.archiveCopy.hidden=true;
            options.replaceChildren();
            status.textContent='Checking the scene, request and recorded choice…';
            try {
                if (file?.size>320*1024) throw Error('Choose an approved worktop package up to 320 KiB.');
                const args=file ? {text:await file.text()} : {};
                const result=originId ? await this.owner.call('worktop-mission-origin',{id:originId}) :
                    await this.owner.call('worktop-mission-replay',args);
                if (!result.packageSha256) {
                    status.textContent='Open a worktop package to verify it in this project.';
                    return;
                }
                status.textContent='Native replay matched the recorded choice · '+result.sourceTitle+' · '+result.packageSha256.slice(0,12);
                request.textContent=result.request+(result.answers.length ? ' · Follow-ups: '+result.answers.join(' · ') : '');
                this.archiveHash=result.packageSha256;
                this.archiveCopy.hidden=Boolean(originId);
                request.hidden=options.hidden=false;
                for (const row of result.options) {
                    const item=document.createElement('li');
                    item.textContent=(row.chosen ? 'Recorded choice · ' : 'Alternative · ')+'X '+metre(row.worktopXM)+
                        ' · Floor '+centimetre(row.margins.floorM)+' · Obstacles ≥ '+centimetre(row.margins.obstacleGap.lowerBoundM)+
                        ' · Passage '+row.after.status+(row.shortfall ? ' · '+row.shortfall : '');
                    options.append(item);
                }
            } catch (error) {
                status.textContent=error.message.replace(/^Error invoking remote method '[^']+': (?:Error: )?/, '');
            }
        });
    }

    handoffAction(work) {
        return this.owner.action(async()=>{
            try {
                await work();
            } catch (error) {
                this.handoffStatus.textContent=error.message;
                throw error;
            }
        });
    }

    returnAction(work) {
        return this.owner.action(async()=>{
            if (!this.sceneId || this.handoff) return;
            try {
                await work(this.sceneId);
            } catch (error) {
                this.returnStatus.textContent=error.message;
                throw error;
            }
        });
    }

    showReturns(review, message) {
        if (!review.returns.length) {
            this.returnStatus.textContent='No returned receipts saved for this scene.';
            this.returnRecords.replaceChildren();
            return;
        }
        this.returnStatus.textContent=message+' · '+review.returns.length+' saved · Handoff '+review.handoffSha256.slice(0,12);
        this.returnStatus.title=review.handoffSha256;
        this.returnRecords.replaceChildren(...review.returns.slice().reverse().map(({receipt})=>{
            const row=document.createElement('li');
            const {os,arch,java}=receipt.environment;
            const m=receipt.measured;
            row.textContent=os+' · '+arch+' · Java '+java+' · '+receipt.recheckedAt+' · '+m.status+
                ' · Side '+centimetre(m.sideClearanceM)+' · Head '+centimetre(m.headClearanceM)+
                ' · Receipt '+receipt.sha256.slice(0,12);
            row.title=receipt.sha256;
            return row;
        }));
    }

    save(command,prefix) {
        return this.handoffAction(async()=>{
            const id=this.sceneId;
            if (!id) return;
            const saved=await this.owner.call(command,{id});
            this.handoffStatus.textContent=prefix+saved.path;
        });
    }

    bind(scene) {
        this.sceneId=scene?.objects?.some(item=>item.sourceId==='human-reference')?scene.id:null;
        this.handoff=scene?.humanScaleHandoff;
        this.revisionPackage.bind(scene);
        const original=scene?.worktopOrigin;
        this.forwardedOrigin=Boolean(original?.forwarded);
        this.origin.hidden=!original;
        this.originLabel.textContent=original ?
            (scene.worktopLocalApproval ? 'Locally approved revision' : 'Editable recipient copy')+
                (this.forwardedOrigin ? ' · Forwarded package ' : ' · Original package ')+original.packageSha256.slice(0,12) : '';
        this.revisions.bind(this.sceneId?scene:null);
        this.recheck.disabled=!this.sceneId;
        this.bundleButton.disabled=!this.sceneId||Boolean(original);
        this.receiptButton.disabled=!this.handoff;
        this.returns.hidden=!this.sceneId||Boolean(this.handoff)||Boolean(original);
        this.returnRecords.replaceChildren();
        this.returnStatus.title='';
        this.returnStatus.textContent='';
        this.handoffStatus.textContent=this.handoff?'Saved handoff · '+this.handoff.sha256.slice(0,12):'';
        this.report.textContent=this.sceneId?'Recheck the open scene to measure its current figure and doorway.':'';
    }

    show(report) {
        const labels={clear:'Clear passage',tight:'Tight passage',blocked:'Passage blocked'};
        const [width,height,depth]=report.figureSizeM;
        const clearance=`Side ${centimetre(report.sideClearanceM)} · Head ${centimetre(report.headClearanceM)}`;
        this.report.replaceChildren();
        const headline=document.createElement('strong');
        headline.textContent=`${labels[report.status]} · ${clearance}`;
        const detail=document.createElement('div');
        detail.textContent=`Figure ${metre(height)} tall × ${metre(width)} wide × ${metre(depth)} deep · Door ${metre(report.openingWidthM)} wide × ${metre(report.openingHeightM)} high · Work surface ${metre(report.worktopHeightM)} (${Math.round(report.worktopToStatureRatio*100)}% of stature)`;
        const native=document.createElement('div');
        const names={'human-study-left':'left jamb','human-study-right':'right jamb','human-study-header':'door header','human-study-worktop':'worktop'};
        native.textContent=report.nativeBlockers.length
            ? 'Physics sweep hit '+report.nativeBlockers.map(key=>names[key]||key).join(', ')+'.'
            : 'Physics sweep found no obstruction.';
        this.report.append(headline,detail,native);
        if (this.handoff)
            this.handoffStatus.textContent='Native replay matched the handoff · '+this.handoff.sha256.slice(0,12);
    }
}
