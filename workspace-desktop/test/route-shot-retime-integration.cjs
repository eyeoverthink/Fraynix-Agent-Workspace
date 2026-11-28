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
const expected=[[15,128],[20,29]];

async function run() {
    Object.assign(process.env,{FRAYNIX_UNIFIED_TEST:'1',FRAYNIX_WORKSPACE_NO_MODELS:'1',FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const output=path.resolve(process.argv[2]||'build/blender-retime');
    const input=path.resolve(process.argv[3]||'build/edition281-final');
    const portable=path.join(input,'recipient.fraynix-shot.json');
    const bundle=JSON.parse(await fs.readFile(portable,'utf8'));
    const base=bundle.shot;
    await fs.mkdir(output,{recursive:true});
    const project=await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix Blender retime '));
    const flags=process.platform==='linux'?['--no-sandbox','--disable-dev-shm-usage']:[];
    const errors=[];
    let app,page,blender;
    const shot=(command,args={})=>app.evaluate((_,v)=>global.workspaceTest.api('/api/spatial/shot-'+v.command,v.args),{command,args});
    const status=text=>page.locator('#shot-status').filter({hasText:text}).waitFor({timeout:90000});
    const native=process.env.FRAYNIX_ROUTE_SHOT_BLENDER==='1';

    async function launchRecipient() {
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

    async function pick(kind,file) {
        await app.evaluate(({dialog},v)=>{
            if (v.kind==='open') dialog.showOpenDialog=async()=>({canceled:false,filePaths:[v.file]});
            else dialog.showSaveDialog=async()=>({canceled:false,filePath:v.file});
        },{kind,file});
    }

    async function snapshot(name,selector) {
        await page.locator(selector).evaluate(node=>node.scrollIntoView({block:'start'}));
        await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
        await fs.writeFile(path.join(output,name+'.png'),Buffer.from(await app.evaluate(()=>global.workspaceTest.capture()),'base64'));
    }

    async function blenderRun(file,script,...args) {
        const result=await execute(blender,['--background','--factory-startup','--disable-autoexec',file,
            '--python-exit-code','21','--python',path.join(__dirname,script),'--',...args],
        {windowsHide:true,timeout:90000,maxBuffer:500_000});
        await fs.appendFile(path.join(output,'blender.log'),result.stdout+result.stderr);
    }

    async function activeWorldEmpty() {
        const state=await app.evaluate(()=>global.workspaceTest.api('/api/spatial/list',{}));
        assert.deepEqual(state.scenes,[]);
        assert.deepEqual(await app.evaluate(()=>global.workspaceTest.api('/api/spatial/aisle-latest',{})),{});
    }

    try {
        await launchRecipient();
        await activeWorldEmpty();
        await page.locator('#shot-import').setInputFiles(portable);
        await status('Imported and verified the portable shot');
        assert.deepEqual(await shot('latest'),base);
        const changes=base.definition.overlays.labels.map((row,i)=>({
            labelId:row.id,firstFrame:expected[i][0],endExclusive:expected[i][1],
        }));
        const nativeRefusals=[];
        let fileSha;
        if (native) {
            blender=await findBlender();
            const originalBlend=path.join(input,'recipient-shot.blend');
            const sourceData=path.join(input,'recipient-blender-source.json');
            await blenderRun(originalBlend,'route-shot-retime-blender.py',sourceData,output);
            for (const [name,reason] of [
                ['rejected-camera.blend','changed protected object Primary camera'],
                ['rejected-mesh.blend','changed protected object Dispatch shelf'],
                ['rejected-reserved.blend','reserved camera has a conflicting timing edit'],
            ]) {
                await pick('open',path.join(output,name));
                await page.locator('#shot-import-blender-timing').click();
                await status(reason);
                assert.deepEqual(await shot('timing-latest'),{});
                assert.deepEqual(await shot('latest'),base);
                nativeRefusals.push({file:name,reason});
            }
            const edited=path.join(output,'edited-timing.blend');
            fileSha=sha(await fs.readFile(edited));
            await pick('open',edited);
            await page.locator('#shot-import-blender-timing').click();
            await status('Blender timing changes are ready for approval');
        } else {
            const protocolFixture={baseId:base.id,blenderVersion:'Hosted Java review fixture',blenderSha256:sha(await fs.readFile(portable)),changes};
            fileSha=protocolFixture.blenderSha256;
            await shot('timing-review',protocolFixture);
        }
        const pending=await shot('timing-latest');
        assert.equal(pending.status,'review');
        assert.equal(pending.review.baseId,base.id);
        assert.equal(pending.review.blenderSha256,fileSha);
        assert.deepEqual(pending.review.changes,changes);
        assert.equal(pending.review.routeEvidenceSha256,base.definition.routeEvidenceSha256);
        const id=pending.id;
        await assert.rejects(shot('timing-apply',{id,approvalSha256:'f'.repeat(64)}),/exact Blender timing changes/);
        assert.deepEqual(await shot('latest'),base);
        await activeWorldEmpty();
        await close();

        await launchRecipient();
        await page.locator('#shot-timing-resume').click();
        await status('Blender timing changes are ready for approval');
        assert.deepEqual(await shot('timing-latest'),pending);
        assert.equal(await page.locator('#shot-timing-changes li').count(),2);
        await snapshot('timing-review','#route-shot-panel > summary');
        await page.locator('#shot-timing-approve').click();
        await status('Verified the approved timing revision and original clean take');
        const approved=await shot('timing-latest');
        assert.equal(approved.id,id);
        assert.equal(approved.status,'applied');
        const result=approved.result;
        const definition=structuredClone(base.definition);
        definition.overlays.labels.forEach((row,i)=>Object.assign(row,{firstFrame:expected[i][0],endExclusive:expected[i][1]}));
        assert.deepEqual(result.definition,definition);
        assert.equal(result.id,pending.review.expectedRevisionId);
        assert.deepEqual(result.takes.clean,base.takes.clean);
        assert.notDeepEqual(result.takes.annotated,base.takes.annotated);
        const changedFrames=[];
        for (const frame of result.audit.frames) {
            const prior=base.audit.frames[frame.frame];
            assert.equal(frame.cleanJpegSha256,prior.cleanJpegSha256);
            assert.deepEqual(frame.cameraPositionM,prior.cameraPositionM);
            assert.deepEqual(frame.cratePositionM,prior.cratePositionM);
            frame.labels.forEach((row,i)=>{
                assert.equal(row.active,frame.frame>=expected[i][0]&&frame.frame<expected[i][1]);
                if (!row.active) assert.equal(row.pixels,0);
                assert.deepEqual(row.anchorM,prior.labels[i].anchorM);
            });
            if (frame.annotatedJpegSha256!==prior.annotatedJpegSha256) {
                assert(frame.labels.some((row,i)=>row.active!==prior.labels[i].active));
                changedFrames.push(frame.frame);
            }
        }
        assert(changedFrames.length>0);
        assert(base.audit.frames[29].labels[1].pixels>0 && result.audit.frames[29].labels[1].pixels===0);
        assert(changedFrames.includes(29));
        assert.deepEqual(await shot('open',{id:base.id}),base);
        assert.deepEqual(await shot('timing-apply',{id,approvalSha256:id}),approved);
        await activeWorldEmpty();
        await fs.writeFile(path.join(output,'approval.json'),json({
            id,status:approved.status,review:approved.review,revisionId:result.id,takes:result.takes,changedFrames,
        }));
        await close();

        await launchRecipient();
        await page.locator('#shot-timing-resume').click();
        await status('Verified the approved timing revision and original clean take');
        await page.locator('#shot-timing-open').click();
        await status('Opened the verified Blender timing revision');
        assert.deepEqual(await shot('timing-latest'),approved);
        await page.locator('#shot-replay').click();
        await status('matched all 144 frames in each take');
        const chosen=result.audit.frames.find(row=>changedFrames.includes(row.frame)&&row.labels[0].centerVisible);
        assert(chosen);
        await page.locator('#shot-scrub').evaluate((input,index)=>{
            input.value=index;
            input.dispatchEvent(new Event('input',{bubbles:true}));
        },chosen.frame);
        await page.waitForFunction(index=>{
            const image=document.querySelector('#shot-preview');
            return Number(image.dataset.frame)===index&&image.complete&&image.naturalWidth===640;
        },chosen.frame);
        await snapshot('timing-replayed','#shot-editor');

        const exchange=await shot('blender-source',{id:result.id});
        await fs.writeFile(path.join(output,'approved-exchange.json'),json(exchange));
        let blenderProof=null,blendSha256;
        if (native) {
            const target=path.join(output,'approved-retiming.blend');
            await pick('save',target);
            await page.locator('#shot-export-blender').click();
            await status('Saved editable Blender shot');
            await blenderRun(target,'route-shot-blender.py',path.join(output,'approved-exchange.json'),output);
            blenderProof=JSON.parse(await fs.readFile(path.join(output,'blender-proof.json'),'utf8'));
            assert.equal(blenderProof.shotId,result.id);
            assert(blenderProof.views.every(view=>view.frames===144&&
                Object.values(view.labels).map(row=>row.activeFrames).join(',')==='113,9'));
            blendSha256=sha(await fs.readFile(target));
        }
        await page.locator('#shot-export-bundle').click();
        await status('Saved portable shot to ');
        const file=(await page.locator('#shot-status').textContent()).replace('Saved portable shot to ','');
        const bytes=await fs.readFile(file);
        assert.deepEqual(JSON.parse(bytes).shot,result);
        await fs.writeFile(path.join(output,'approved-retiming.fraynix-shot.json'),bytes);
        await activeWorldEmpty();
        assert.deepEqual(errors,[]);
        const report={passed:true,platform:process.platform,nativeBlender:native,originalId:base.id,revisionId:result.id,
            reviewedFileSha256:fileSha,approvalId:id,expected,wrongApprovalRefused:true,changedFrames,
            reservedRevealFrames:exchange.reserved.shelfRevealFrames,packageSha256:sha(bytes),blendSha256,nativeRefusals,
            restarts:2,originalCleanSha256:base.takes.clean.sha256,newCleanSha256:result.takes.clean.sha256,blenderProof};
        await fs.writeFile(path.join(output,'result.json'),json(report));
        console.log(json(report));
    } catch(error) {
        if (page && !page.isClosed()) await fs.writeFile(path.join(output,'failure.txt'),await page.locator('body').innerText());
        throw error;
    } finally {
        await close();
        await fs.rm(project,{recursive:true,force:true});
    }
}

run().catch(error=>{console.error(error);process.exitCode=1;});
