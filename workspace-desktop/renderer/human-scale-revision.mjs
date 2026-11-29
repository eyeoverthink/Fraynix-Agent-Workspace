const size=value=>value.toFixed(2)+' m';
const gap=value=>(value*100).toFixed(1)+' cm';

export class HumanScaleRevisionPanel {
    constructor(owner, parent) {
        this.owner=owner;
        this.root=document.createElement('details');
        this.root.id='human-scale-revision';
        this.root.hidden=true;
        this.root.innerHTML=`
            <summary>Doorway width revision</summary>
            <form id="doorway-propose" class="spatial-task" hidden>
                <label>New clear width · m <input id="doorway-width" type="number" min="0.60" max="2.60" step="0.01"
                    value="2.00" required></label>
                <button type="submit">Test and export proposal</button>
            </form>
            <div id="doorway-sender" class="spatial-task" hidden>
                <label class="spatial-file">Import doorway proposal<input id="doorway-proposal-file" type="file"
                    accept=".json,application/json" aria-label="Import doorway proposal"></label>
                <button id="doorway-recheck" type="button">Recheck saved proposal</button>
                <button id="doorway-approve" type="button" class="primary" disabled>Approve and save revision</button>
                <button id="doorway-open-revision" type="button" hidden>Open approved scene</button>
            </div>
            <p id="doorway-status" class="spatial-note" role="status"></p>
            <ul id="doorway-comparison"></ul>`;
        parent.append(this.root);
        this.propose=this.root.querySelector('#doorway-propose');
        this.sender=this.root.querySelector('#doorway-sender');
        this.status=this.root.querySelector('#doorway-status');
        this.comparison=this.root.querySelector('#doorway-comparison');
        this.approve=this.root.querySelector('#doorway-approve');
        this.openApproved=this.root.querySelector('#doorway-open-revision');

        this.propose.onsubmit=event=>{
            event.preventDefault();
            const widthM=this.root.querySelector('#doorway-width').valueAsNumber;
            return this.action(async id=>{
                const result=await owner.call('human-scale-revision-offer',{id,widthM});
                this.show(result,'Saved doorway proposal to '+result.saved.path);
            });
        };
        const input=this.root.querySelector('#doorway-proposal-file');
        input.onchange=()=>{
            const file=input.files[0];
            input.value='';
            if (!file) return;
            return this.action(async id=>{
                if (file.size>16384) throw Error('Choose a doorway proposal up to 16 KiB.');
                this.show(await owner.call('human-scale-revision-import',{id,text:await file.text()}));
            });
        };
        this.root.querySelector('#doorway-recheck').onclick=()=>this.action(async id=>{
            this.show(await owner.call('human-scale-revision-review',{id}));
        });
        this.approve.onclick=()=>this.action(async id=>{
            if (this.review?.status!=='pending') return;
            this.show(await owner.call('human-scale-revision-approve',{id,sha256:this.review.proposal.sha256}));
        });
        this.openApproved.onclick=()=>this.action(async()=>{
            if (this.review?.status==='approved') await owner.open(this.review.sceneId);
        });
    }

    action(work) {
        return this.owner.action(async()=>{
            if (!this.id) return;
            try {
                await work(this.id);
            } catch(error) {
                this.show({status:'error'},error.message);
                throw error;
            }
        });
    }

    bind(scene) {
        this.id=scene?.id;
        this.root.hidden=!scene;
        this.propose.hidden=!scene?.humanScaleHandoff;
        this.sender.hidden=!scene||Boolean(scene.humanScaleHandoff);
        this.show({status:'empty'},'');
    }

    show(review,message) {
        this.review=review;
        const statuses={pending:'Proposal rechecked. Review both measurements before approval.',
            approved:'Approved. Saved a separate doorway revision.',empty:'No saved doorway proposal for this scene.'};
        this.status.textContent=message ?? statuses[review.status];
        this.approve.disabled=review.status!=='pending';
        this.openApproved.hidden=review.status!=='approved';
        this.comparison.replaceChildren();
        if (!review.proposal) return;
        for (const [name,report] of [['Original',review.before],['Proposed',review.after]]) {
            const line=document.createElement('li');
            line.textContent=name+' · '+size(report.openingWidthM)+' opening · '+report.status+
                ' · Side '+gap(report.sideClearanceM)+' · Head '+gap(report.headClearanceM)+
                ' · Blockers '+(report.nativeBlockers.join(', ')||'none');
            this.comparison.append(line);
        }
        const digest=document.createElement('li');
        digest.textContent='Proposal '+review.proposal.sha256.slice(0,12);
        digest.title=review.proposal.sha256;
        this.comparison.append(digest);
    }
}
