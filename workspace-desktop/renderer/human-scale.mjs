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
            <p id="human-scale-handoff-status" class="spatial-note" role="status"></p>`;
        stage.before(this.root);
        const form=this.root.querySelector('form');
        this.report=this.root.querySelector('#human-scale-report');
        this.recheck=this.root.querySelector('#human-scale-recheck');
        this.bundleButton=this.root.querySelector('#human-scale-export');
        this.receiptButton=this.root.querySelector('#human-scale-receipt');
        this.handoffStatus=this.root.querySelector('#human-scale-handoff-status');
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
        this.bundleButton.onclick=()=>this.save('human-scale-export','Saved scene and measurements to ');
        this.receiptButton.onclick=()=>this.save('human-scale-receipt','Saved replay receipt to ');
        const create=form.querySelector('[type=submit]');
        form.onsubmit=event=>{
            event.preventDefault();
            const parameters=Object.fromEntries(Array.from(new FormData(form),([name,value])=>[name,name==='pose'?value:Number(value)]));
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
        this.recheck.disabled=!this.sceneId;
        this.bundleButton.disabled=!this.sceneId;
        this.receiptButton.disabled=!this.handoff;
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
        const names={'human-study-left':'left jamb','human-study-right':'right jamb','human-study-header':'door header'};
        native.textContent=report.nativeBlockers.length
            ? 'Physics sweep hit '+report.nativeBlockers.map(key=>names[key]||key).join(', ')+'.'
            : 'Physics sweep found no obstruction.';
        this.report.append(headline,detail,native);
        if (this.handoff)
            this.handoffStatus.textContent='Native replay matched the handoff · '+this.handoff.sha256.slice(0,12);
    }
}
