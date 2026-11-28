const JPEG='data:image/jpeg;base64,';

export class RouteCameraReviewPanel {
    constructor(owner) {
        this.owner=owner;
        this.root=document.createElement('details');
        this.root.id='shot-camera-review';
        this.root.className='spatial-detail';
        this.root.hidden=true;
        this.root.innerHTML=`
            <summary>Blender camera review</summary>
            <p id="shot-camera-evidence" class="spatial-note"></p>
            <p id="shot-camera-source" class="spatial-note"></p>
            <div class="shot-camera-comparison">
              <figure class="route-shot-viewport"><img id="shot-camera-before" width="640" height="360" alt="Original shot at the review frame"><figcaption>Original shot</figcaption></figure>
              <figure class="route-shot-viewport"><img id="shot-camera-after" width="640" height="360" alt="Proposed camera at the same frame"><figcaption>Proposed camera</figcaption></figure>
            </div>
            <ul id="shot-camera-labels"></ul>
            <details id="shot-sequence-proof" hidden>
                <summary>Exact camera switches and route continuity</summary>
                <p id="shot-sequence-continuity" class="spatial-note"></p>
                <ol id="shot-sequence-cuts"></ol>
                <div class="shot-camera-comparison">
                    <figure class="route-shot-viewport"><img id="shot-sequence-before" width="640" height="360" alt="Frame before the first camera switch"><figcaption>Before first switch</figcaption></figure>
                    <figure class="route-shot-viewport"><img id="shot-sequence-after" width="640" height="360" alt="First frame after the camera switch"><figcaption>At first switch</figcaption></figure>
                </div>
            </details>
            <div class="spatial-task">
              <button id="shot-camera-approve" class="primary">Approve exact camera cut</button>
              <button id="shot-camera-open" hidden>Open approved camera cut</button>
            </div>`;
        owner.find('editor').before(this.root);
        owner.find('import-blender-camera').onclick=()=>owner.handle(async()=>{
            owner.stop();
            owner.status('Checking Blender camera samples, label visibility and the native route…');
            const record=await owner.parent.call('shot-import-blender-camera',{id:owner.record.id});
            if (record) this.show(record);
            else owner.status('Camera review cancelled.');
        });
        owner.find('camera-resume').onclick=()=>owner.handle(async()=>{
            const record=await owner.parent.call('shot-camera-latest');
            if (!record.id) throw Error('There is no saved Blender camera review.');
            this.show(record);
        });
        owner.find('camera-approve').onclick=()=>owner.handle(async()=>{
            const id=this.record.id;
            owner.status('Replaying the candidate route and both takes before approval…');
            const result=await owner.parent.call('shot-camera-apply',{id,approvalSha256:id});
            await owner.present(result.result);
            this.show(result);
        });
        owner.find('camera-open').onclick=()=>owner.handle(async()=>{
            await owner.present(this.record.result);
            owner.status('Opened the approved Blender camera cut.');
        });
    }

    show(record) {
        this.record=record;
        const owner=this.owner, {review}=record, {comparison,reserved}=review, route=reserved.routeProof;
        owner.find('camera-evidence').textContent=route.legs+' route legs verified · '+route.aisleWidthM+' m aisle · '+
            route.shelves+' protected shelves · Reserved angle '+reserved.minimumAngleDeg.toFixed(1)+'°';
        owner.find('camera-source').textContent='Blender '+review.blenderVersion+' · '+comparison.cameraFramesChanged+
            ' camera frames changed · Comparison frame '+comparison.witnessFrame+' · Source shot '+review.baseId.slice(0,12)+
            ' · File SHA-256 '+review.blenderSha256;
        owner.find('camera-before').src=JPEG+record.beforeJpeg;
        owner.find('camera-after').src=JPEG+record.afterJpeg;
        owner.find('camera-labels').replaceChildren(...comparison.labels.map(label=>{
            const row=document.createElement('li');
            row.textContent=label.text+' · visible centers '+label.before+' → '+label.after+
                ' · '+label.gained+' gained · '+label.lost+' lost';
            return row;
        }));
        const sequence=owner.find('sequence-proof');
        sequence.hidden=!comparison.cuts;
        if (comparison.cuts) {
            sequence.open=true;
            owner.find('sequence-continuity').textContent='Crate motion matched the approved route on all '+
                comparison.routeContinuousFrames+' frames. The images bracket the first switch.';
            const names=new Map(comparison.labels.map(label=>[label.id,label.text]));
            const visible=ids=>ids.map(id=>names.get(id)).join(', ')||'none';
            owner.find('sequence-cuts').replaceChildren(...comparison.cuts.map(cut=>{
                const line=document.createElement('li');
                line.textContent='Frame '+cut.frame+' (Blender '+cut.blenderFrame+') · '+cut.from.toUpperCase()+' → '+
                    cut.to.toUpperCase()+' · Route step '+cut.routeStepM.toFixed(3)+' m · Visible centers '+
                    visible(cut.visibleBefore)+' → '+visible(cut.visibleAfter);
                return line;
            }));
            owner.find('sequence-before').src=JPEG+record.cutBeforeJpeg;
            owner.find('sequence-after').src=JPEG+record.cutAfterJpeg;
        }
        const applied=record.status==='applied';
        owner.find('camera-approve').hidden=applied;
        owner.find('camera-open').hidden=!applied;
        this.root.hidden=false;
        this.root.open=true;
        owner.status(applied?'Verified the approved Blender camera cut.':'Camera and route verified. Review the cut before approval.');
        this.root.scrollIntoView({block:'start'});
    }
}
