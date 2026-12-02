'use strict';

const assert=require('node:assert/strict');
const {createHash}=require('node:crypto');
const {execFile}=require('node:child_process');
const fs=require('node:fs/promises');
const os=require('node:os');
const path=require('node:path');
const {promisify}=require('node:util');
const {findBlender}=require('../blender-exchange.cjs');
const {launch}=require('./calibration-integration.cjs');
const execute=promisify(execFile);
const sha=bytes=>createHash('sha256').update(bytes).digest('hex');
const json=value=>JSON.stringify(value,null,2)+'\n';
const switches=[{frame:0,angle:'a'},{frame:48,angle:'b'},{frame:104,angle:'a'}];
const adjustedBlenderFrames=[41,113];
const adjustedSwitches=[switches[0],...adjustedBlenderFrames.map((frame,i)=>({frame:frame-1,angle:switches[i+1].angle}))];
const compared='Cut changes verified. Compare visibility and route before approval.';
const cross=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];
const unit=v=>v.map(x=>x/Math.hypot(...v));

function sequence(shot) {
    function poses(lift) {
        return shot.audit.frames.map(row=>{
            const sample={frame:row.frame,positionM:row.cameraPositionM,forward:row.cameraForwardM,right:row.cameraRightM,
                up:row.cameraUpM,fovDeg:row.cameraFovDeg};
            if (lift) {
                sample.positionM=sample.positionM.map((n,i)=>n+(i===1?2:0));
                sample.forward=unit(row.cratePositionM.map((n,i)=>n-sample.positionM[i]+(i===1?.17:0)));
                sample.right=unit(cross(sample.forward,[0,1,0]));
                sample.up=cross(sample.right,sample.forward);
                sample.fovDeg=Math.atan(.525)*360/Math.PI;
            }
            return sample;
        });
    }
    return {angles:[{id:'a',name:'Primary camera',poses:poses(false)},{id:'b',name:'Shelf camera',poses:poses(true)}],cuts:switches};
}

async function main() {
    Object.assign(process.env,{FRAYNIX_UNIFIED_TEST:'1',FRAYNIX_WORKSPACE_NO_MODELS:'1',FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const output=path.resolve(process.argv[2]||'build/blender-sequence');
    const source=path.resolve(process.argv[3]||'build/edition283-certified');
    const packageFile=path.join(source,'approved-camera.fraynix-shot.json');
    const bytes=await fs.readFile(packageFile);
    const original=JSON.parse(bytes).shot;
    await fs.mkdir(output,{recursive:true});
    const project=await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix two-camera review '));
    const native=process.env.FRAYNIX_ROUTE_SHOT_BLENDER==='1';
    const flags=process.platform==='linux'?['--no-sandbox','--disable-dev-shm-usage']:[];
    const errors=[];
    let app,page,blender;
    const api=(route,args={})=>app.evaluate((_,v)=>global.workspaceTest.api(v.route,v.args),{route,args});
    const shot=(command,args={})=>api('/api/spatial/shot-'+command,args);
    const status=text=>page.locator('#shot-status').filter({hasText:text}).waitFor({timeout:90000});

    async function ask(text) {
        await page.locator('#goal').fill(text);
        await page.locator('#run').click();
    }

    async function open() {
        ({app,page}=await launch(project,flags));
        page.on('pageerror',error=>errors.push(error.message));
        assert.equal((await app.evaluate(()=>global.workspaceTest.network())).enabled,true);
        await page.locator('#goal').fill('Open Spatial.');
        await page.locator('#run').click();
        const panel=page.locator('#route-shot-panel');
        await panel.waitFor();
        if (!await panel.evaluate(node=>node.open)) await panel.locator('summary').first().click();
    }

    async function close() {
        if (!app) return;
        await app.close();
        app=null;
    }

    async function choose(kind,file) {
        await app.evaluate(({dialog},value)=>{
            if (value.kind==='open') dialog.showOpenDialog=async()=>({canceled:false,filePaths:[value.file]});
            else dialog.showSaveDialog=async()=>({canceled:false,filePath:value.file});
        },{kind,file});
    }

    async function capture(name,selector) {
        await page.locator(selector).evaluate(node=>node.scrollIntoView({block:'start'}));
        await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
        await fs.writeFile(path.join(output,name+'.png'),Buffer.from(await app.evaluate(()=>global.workspaceTest.capture()),'base64'));
    }

    async function runBlender(file,script,...args) {
        const {stdout,stderr}=await execute(blender,['--background','--factory-startup','--disable-autoexec',file,
            '--python-exit-code','21','--python',path.join(__dirname,script),'--',...args],
        {windowsHide:true,timeout:90000,maxBuffer:500000});
        await fs.appendFile(path.join(output,'blender.log'),stdout+stderr);
    }

    try {
        await open();
        await ask('Open verified handoffs.');
        const chooser=page.locator('#verified-handoff-file');
        await chooser.setInputFiles({name:'broken.json',mimeType:'application/json',buffer:Buffer.from('not json')});
        await page.locator('#verified-handoff-status').filter({hasText:'contains invalid JSON'}).waitFor();
        assert.deepEqual(await shot('latest'),{});
        await chooser.setInputFiles({name:'different-collision-archive.json',mimeType:'application/json',buffer:bytes});
        await status('Imported and verified the portable shot');
        await page.locator('#verified-handoff-status').filter({hasText:'Portable shot verified'}).waitFor();
        await page.locator('#notice').filter({hasText:'Portable shot verified'}).waitFor();
        assert.deepEqual(await shot('latest'),original);
        await capture('handoff-portable-shot','#verified-handoffs');
        const fields={baseId:original.id,blenderVersion:'Hosted Java sequence fixture',blenderSha256:sha(bytes)};
        const invalid=sequence(original);
        await assert.rejects(shot('camera-review',{...fields,cameraSequence:{...invalid,cuts:switches.slice(1)}}),
            /bind frame zero/);
        await assert.rejects(shot('camera-review',{...fields,cameraSequence:{...invalid,cuts:[
            ...switches.slice(0,2),{frame:48,angle:'a'}
        ]}}),/distinct increasing whole frames/);

        const controls=[];
        let sourceSha=fields.blenderSha256;
        if (native) {
            blender=await findBlender();
            await runBlender(path.join(source,'approved-camera.blend'),'route-shot-sequence-blender.py',output);
            for (const [filename,reason] of [
                ['sequence-duplicate-marker.blend','Camera markers must alternate on distinct increasing frames'],
                ['sequence-mesh-change.blend','changed protected object Dispatch shelf'],
            ]) {
                await choose('open',path.join(output,filename));
                await page.locator('#handoff-blender-file').click();
                await status(reason);
                assert.deepEqual(await shot('camera-latest'),{});
                assert.deepEqual(await shot('latest'),original);
                controls.push(reason);
            }
            const input=path.join(output,'two-camera-sequence.blend');
            sourceSha=sha(await fs.readFile(input));
            await choose('open',input);
            await page.locator('#handoff-blender-file').click();
            await status('Camera and route verified. Review the cut before approval.');
        } else {
            await shot('camera-review',{...fields,cameraSequence:sequence(original)});
        }
        const pending=await shot('camera-latest');
        const {id,review}=pending;
        assert.equal(pending.status,'review');
        assert.equal(review.blenderSha256,sourceSha);
        assert.equal(review.comparison.routeContinuousFrames,144);
        assert.equal(review.comparison.cameraFramesChanged,56);
        assert.deepEqual(review.comparison.cuts.map(cut=>[cut.frame,cut.blenderFrame,cut.from,cut.to]),
            [[48,49,'a','b'],[104,105,'b','a']]);
        const first=original.definition.overlays.labels[0].id;
        const [enter,exit]=review.comparison.cuts;
        assert.deepEqual([enter.visibleBefore,enter.visibleAfter,exit.visibleBefore,exit.visibleAfter],[[],[first],[first],[]]);
        assert(review.comparison.labels[0].gained>20 && review.comparison.labels[0].lost===0);
        assert.deepEqual(review.reserved.routeProof,{legs:11,aisleWidthM:1,shelves:2,
            routeEvidenceSha256:original.definition.routeEvidenceSha256});
        for (const cut of review.comparison.cuts) {
            const after=original.audit.frames[cut.frame].cratePositionM;
            const before=original.audit.frames[cut.frame-1].cratePositionM;
            assert(Math.abs(cut.routeStepM-Math.hypot(...after.map((value,i)=>value-before[i])))<1e-12);
        }
        assert.notEqual(pending.cutBeforeJpeg,pending.cutAfterJpeg);
        await assert.rejects(shot('camera-apply',{id,approvalSha256:'0'.repeat(64)}),/exact camera-review digest/);
        assert.deepEqual(await shot('latest'),original);
        await close();

        await open();
        await ask('Please resume the saved Blender camera review.');
        await status('Camera and route verified. Review the cut before approval.');
        assert.deepEqual(await shot('camera-latest'),pending);
        await page.waitForFunction(()=>['shot-sequence-before','shot-sequence-after']
            .every(id=>document.getElementById(id).naturalWidth===640));
        assert.equal(await page.locator('#shot-sequence-cuts li').count(),2);
        const frameInputs=page.locator('#shot-sequence-inputs input');
        const verify=page.locator('#shot-sequence-verify');
        const approve=page.locator('#shot-camera-approve');
        assert.deepEqual(await frameInputs.evaluateAll(nodes=>nodes.map(node=>node.valueAsNumber)),[49,105]);
        assert.equal(await verify.isDisabled(),true);
        for (const [frames,reason] of [
            [[49,105],/Move at least one/],
            [[1,105],/distinct, increasing whole Blender frames/],
            [[49.5,105],/distinct, increasing whole Blender frames/],
            [[105,105],/distinct, increasing whole Blender frames/],
            [[105,49],/distinct, increasing whole Blender frames/],
            [[105,145],/distinct, increasing whole Blender frames/],
            [[49],/one frame for each/],
            [['49',105],/numeric Blender frames/],
        ]) {
            await assert.rejects(shot('camera-retime',{id,blenderFrames:frames}),reason);
        }
        assert.deepEqual(await shot('camera-latest'),pending);
        await frameInputs.nth(0).fill('105');
        assert.equal(await verify.isDisabled(),true);
        assert.equal(await approve.isDisabled(),true);
        await frameInputs.nth(0).fill(String(adjustedBlenderFrames[0]));
        await frameInputs.nth(1).fill(String(adjustedBlenderFrames[1]));
        assert.equal(await verify.isEnabled(),true);
        assert.equal(await approve.isDisabled(),true);
        await capture('cut-editor','#shot-camera-review');
        await verify.click();
        await status(compared);
        const adjusted=await shot('camera-latest');
        const editId=adjusted.id, editReview=adjusted.review;
        assert.notEqual(editId,id);
        assert.equal(editReview.previousReviewId,id);
        assert.equal(editReview.baseId,review.candidateId);
        assert.equal(editReview.blenderSha256,sourceSha);
        assert.equal(editReview.comparison.routeContinuousFrames,144);
        assert.deepEqual(editReview.reserved.routeProof,review.reserved.routeProof);
        assert.deepEqual(editReview.comparison.cuts.map(cut=>[cut.frame,cut.blenderFrame,cut.from,cut.to]),
            [[40,41,'a','b'],[112,113,'b','a']]);
        assert.equal(editReview.comparison.cameraFramesChanged,16);
        const imported=await shot('open',{id:review.candidateId});
        const candidate=await shot('open',{id:editReview.candidateId});
        assert.deepEqual(candidate.definition.cameraSequence.angles,imported.definition.cameraSequence.angles);
        assert.deepEqual(candidate.definition.overlays,imported.definition.overlays);
        assert.deepEqual(candidate.audit.frames.map(row=>row.cratePositionM),imported.audit.frames.map(row=>row.cratePositionM));
        const flags=rows=>rows.map(row=>row.labels[0].centerVisible);
        const previous=flags(imported.audit.frames), next=flags(candidate.audit.frames);
        const label=editReview.comparison.labels[0];
        assert.deepEqual([label.before,label.after,label.gained,label.lost],[
            previous.filter(Boolean).length,next.filter(Boolean).length,
            next.filter((visible,i)=>visible&&!previous[i]).length,previous.filter((visible,i)=>visible&&!next[i]).length]);
        assert(label.gained+label.lost>0,'The timing fixture should change measured visibility.');
        await assert.rejects(shot('camera-apply',{id:editId,approvalSha256:id}),/exact camera-review digest/);
        await assert.rejects(shot('camera-apply',{id,approvalSha256:id}),/Resume the latest camera review/);
        await assert.rejects(shot('camera-retime',{id,blenderFrames:[45,110]}),/Resume the latest camera review/);
        assert.deepEqual(await shot('latest'),original);
        await capture('cut-comparison','#shot-camera-review');
        await capture('cut-continuity','#shot-sequence-proof');
        await close();

        await open();
        await ask('Please resume the saved Blender camera review.');
        await status(compared);
        assert.deepEqual(await shot('camera-latest'),adjusted);
        assert.deepEqual(await page.locator('#shot-sequence-inputs input').evaluateAll(nodes=>nodes.map(node=>node.valueAsNumber)),adjustedBlenderFrames);
        await page.locator('#shot-camera-approve').click();
        await status('Verified the approved Blender camera cut.');
        const applied=await shot('camera-latest'),result=applied.result;
        assert.equal(applied.status,'applied');
        assert.equal(result.id,editReview.candidateId);
        assert.equal(result.definition.format,'fraynix.loading-route-shot-v5');
        assert.deepEqual(result.definition.cameraSequence.cuts,adjustedSwitches);
        assert.deepEqual(result.definition.cameraSequence.angles.map(angle=>angle.name),['Primary camera','Shelf camera']);
        assert.deepEqual(result.definition.overlays,original.definition.overlays);
        for (const frame of result.audit.frames) {
            const angle=frame.frame>=40&&frame.frame<112?1:0;
            assert.equal(frame.angleId,angle?'b':'a');
            assert.deepEqual(frame.cameraPositionM,result.definition.cameraSequence.angles[angle].poses[frame.frame].positionM);
            assert.deepEqual(frame.cratePositionM,original.audit.frames[frame.frame].cratePositionM);
        }
        assert.deepEqual(await shot('latest'),result);
        await close();

        await open();
        await ask('Please resume the saved Blender camera review.');
        await status('Verified the approved Blender camera cut.');
        assert.deepEqual(await shot('camera-latest'),applied);
        await capture('handoff-blender-resumed','#shot-camera-review');
        await page.locator('#shot-camera-open').click();
        await status('Opened the approved Blender camera cut.');
        await page.locator('#shot-replay').click();
        await status('matched all 144 frames in each take');
        assert.deepEqual(await shot('open',{id:original.id}),original);
        assert.deepEqual((await api('/api/spatial/list')).scenes,[]);
        const exchange=await shot('blender-source',{id:result.id});
        const exchangeFile=path.join(output,'approved-sequence-exchange.json');
        await fs.writeFile(exchangeFile,json(exchange));
        let blenderProof=null,blendSha256;
        if (native) {
            const exported=path.join(output,'approved-sequence.blend');
            await choose('save',exported);
            await page.locator('#shot-export-blender').click();
            await status('Saved editable Blender shot');
            await runBlender(exported,'route-shot-blender.py',exchangeFile,output);
            blenderProof=JSON.parse(await fs.readFile(path.join(output,'blender-proof.json'),'utf8'));
            assert.equal(blenderProof.shotId,result.id);
            assert.deepEqual(blenderProof.views.find(view=>view.role==='primary').cutFrames,[40,112]);
            assert(blenderProof.views.every(view=>view.frames===144));
            assert.deepEqual(blenderProof.renders.slice(-2).map(row=>row.frame),[39,40]);
            blendSha256=sha(await fs.readFile(exported));
        }
        await page.locator('#shot-export-bundle').click();
        const prefix='Saved portable shot to ';
        await status(prefix);
        const outputBytes=await fs.readFile((await page.locator('#shot-status').textContent()).slice(prefix.length));
        const reopened=JSON.parse(outputBytes);
        assert.deepEqual(reopened.shot,result);
        assert.deepEqual(await shot('import',{bundle:reopened}),result);
        assert.deepEqual(errors,[]);
        await fs.writeFile(path.join(output,'approved-sequence.fraynix-shot.json'),outputBytes);
        await fs.writeFile(path.join(output,'sequence-approval.json'),json({id:editId,status:applied.status,review:editReview,takes:result.takes}));
        const summary={passed:true,handoffsByFormat:true,resumedFromChat:true,nativeBlender:native,platform:process.platform,baseId:original.id,approvedId:result.id,
            reviewId:editId,importReviewId:id,nativeSourceSha256:sourceSha,controls,importComparison:review.comparison,
            comparison:editReview.comparison,route:editReview.reserved.routeProof,invalidEditRefusals:8,staleApprovalRefused:true,
            wrongApprovalRefused:true,restarts:3,portableReimportMatched:true,packageSha256:sha(outputBytes),blendSha256,blenderProof};
        await fs.writeFile(path.join(output,'result.json'),json(summary));
        console.log(json(summary));
    } catch(error) {
        if (page && !page.isClosed()) await fs.writeFile(path.join(output,'failure.txt'),await page.locator('body').innerText());
        throw error;
    } finally {
        await close();
        await fs.rm(project,{recursive:true,force:true});
    }
}

main().catch(error=>{console.error(error);process.exitCode=1;});
