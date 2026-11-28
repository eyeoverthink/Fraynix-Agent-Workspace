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
const cross=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];
const unit=v=>v.map(x=>x/Math.hypot(...v));

function samples(shot,mode) {
    return shot.audit.frames.map(row=>{
        const out={frame:row.frame,positionM:row.cameraPositionM,forward:row.cameraForwardM,right:row.cameraRightM,
            up:row.cameraUpM,fovDeg:row.cameraFovDeg};
        if (mode==='out-of-view') {
            out.forward=out.forward.map(x=>-x);
            out.right=out.right.map(x=>-x);
        } else if (mode==='cut'&&row.frame>=48&&row.frame<104) {
            out.positionM=out.positionM.map((n,i)=>n+(i===1?2.1:0));
            out.forward=unit(row.cratePositionM.map((n,i)=>n-out.positionM[i]+(i===1?.17:0)));
            out.right=unit(cross(out.forward,[0,1,0]));
            out.up=cross(out.right,out.forward);
            out.fovDeg=Math.atan(.525)*360/Math.PI;
        }
        return out;
    });
}

async function main() {
    Object.assign(process.env,{FRAYNIX_UNIFIED_TEST:'1',FRAYNIX_WORKSPACE_NO_MODELS:'1',FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const source=path.resolve(process.argv[3]||'build/edition282-final');
    const output=path.resolve(process.argv[2]||'build/blender-camera-cut');
    await fs.mkdir(output,{recursive:true});
    const packageFile=path.join(source,'approved-retiming.fraynix-shot.json');
    const sourceBytes=await fs.readFile(packageFile);
    const original=JSON.parse(sourceBytes).shot;
    const project=await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix Blender camera '));
    const flags=process.platform==='linux'?['--no-sandbox','--disable-dev-shm-usage']:[];
    const native=process.env.FRAYNIX_ROUTE_SHOT_BLENDER==='1';
    const errors=[];
    let app,page,blender;
    const api=(route,args={})=>app.evaluate((_,v)=>global.workspaceTest.api(v.route,v.args),{route,args});
    const shot=(command,args={})=>api('/api/spatial/shot-'+command,args);
    const status=text=>page.locator('#shot-status').filter({hasText:text}).waitFor({timeout:90000});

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

    async function emptyWorld() {
        assert.deepEqual((await api('/api/spatial/list')).scenes,[]);
        assert.deepEqual(await api('/api/spatial/aisle-latest'),{});
    }

    try {
        await open();
        await page.locator('#shot-import').setInputFiles(packageFile);
        await status('Imported and verified the portable shot');
        assert.deepEqual(await shot('latest'),original);
        const common={baseId:original.id,blenderVersion:'Hosted Java camera fixture',blenderSha256:sha(sourceBytes)};
        const controls=[];
        let fileSha=common.blenderSha256;
        if (native) {
            blender=await findBlender();
            await runBlender(path.join(source,'approved-retiming.blend'),'route-shot-camera-blender.py',output);
            for (const [name,reason] of [
                ['camera-with-mesh-change.blend','changed protected object Dispatch shelf'],
                ['camera-with-reserved-change.blend','changed protected object Reserved camera'],
            ]) {
                await choose('open',path.join(output,name));
                await page.locator('#shot-import-blender-camera').click();
                await status(reason);
                assert.deepEqual(await shot('camera-latest'),{});
                assert.deepEqual(await shot('latest'),original);
                controls.push(reason);
            }
        }
        await assert.rejects(shot('camera-review',{...common,cameraSamples:samples(original,'out-of-view')}),
            /invisible for its entire cue/);
        await assert.rejects(shot('camera-review',{...common,cameraSamples:samples(original,'same')}),
            /no material camera change/);
        assert.deepEqual(await shot('camera-latest'),{});
        if (native) {
            const cut=path.join(output,'camera-cut.blend');
            fileSha=sha(await fs.readFile(cut));
            await choose('open',cut);
            await page.locator('#shot-import-blender-camera').click();
            await status('Camera and route verified. Review the cut before approval.');
        } else {
            await shot('camera-review',{...common,cameraSamples:samples(original,'cut')});
        }
        const pending=await shot('camera-latest');
        const {id,review}=pending;
        assert.equal(pending.status,'review');
        assert.equal(review.baseId,original.id);
        assert.equal(review.blenderSha256,fileSha);
        assert.equal(review.comparison.frames,144);
        assert.equal(review.comparison.cameraFramesChanged,56);
        assert.deepEqual(review.reserved.routeProof,{legs:11,aisleWidthM:1,shelves:2,
            routeEvidenceSha256:original.definition.routeEvidenceSha256});
        assert(review.reserved.minimumAngleDeg>50);
        assert(review.comparison.labels[0].gained>15);
        assert.equal(review.comparison.labels[0].lost,0);
        assert.equal(review.comparison.labels[1].before,review.comparison.labels[1].after);
        assert.notEqual(pending.beforeJpeg,pending.afterJpeg);
        await assert.rejects(shot('camera-apply',{id,approvalSha256:'0'.repeat(64)}),/exact camera-review digest/);
        assert.deepEqual(await shot('latest'),original);
        await emptyWorld();
        await close();

        await open();
        await page.locator('#shot-camera-resume').click();
        await status('Camera and route verified. Review the cut before approval.');
        await page.waitForFunction(()=>['shot-camera-before','shot-camera-after'].every(id=>document.getElementById(id).naturalWidth===640));
        assert.deepEqual(await shot('camera-latest'),pending);
        await capture('camera-review','#route-shot-panel > summary');
        await page.locator('#shot-camera-approve').click();
        await status('Verified the approved Blender camera cut.');
        const applied=await shot('camera-latest'), result=applied.result;
        assert.equal(applied.status,'applied');
        assert.equal(result.id,review.candidateId);
        assert.equal(result.definition.format,'fraynix.loading-route-shot-v4');
        assert.equal(result.definition.cameraSamples.length,144);
        assert.deepEqual(result.definition.overlays,original.definition.overlays);
        assert.notDeepEqual(result.takes.clean,original.takes.clean);
        assert.deepEqual(await shot('latest'),result);
        await emptyWorld();
        await close();

        await open();
        await page.locator('#shot-camera-resume').click();
        await status('Verified the approved Blender camera cut.');
        assert.deepEqual(await shot('camera-latest'),applied);
        await page.locator('#shot-camera-open').click();
        await status('Opened the approved Blender camera cut.');
        await page.locator('#shot-replay').click();
        await status('matched all 144 frames in each take');
        assert.deepEqual(await shot('open',{id:original.id}),original);
        const witness=review.comparison.witnessFrame;
        assert.equal(original.audit.frames[witness].labels[0].centerVisible,false);
        assert.equal(result.audit.frames[witness].labels[0].centerVisible,true);
        await page.locator('#shot-scrub').evaluate((slider,frame)=>{
            slider.value=frame;
            slider.dispatchEvent(new Event('input',{bubbles:true}));
        },witness);
        await page.waitForFunction(frame=>{
            const node=document.querySelector('#shot-preview');
            return Number(node.dataset.frame)===frame&&node.complete&&node.naturalWidth===640;
        },witness);
        await capture('camera-replayed','#shot-editor');

        const exchange=await shot('blender-source',{id:result.id});
        const exchangeFile=path.join(output,'approved-camera-exchange.json');
        await fs.writeFile(exchangeFile,json(exchange));
        let blenderProof=null,blendSha256;
        if (native) {
            const outputBlend=path.join(output,'approved-camera.blend');
            await choose('save',outputBlend);
            await page.locator('#shot-export-blender').click();
            await status('Saved editable Blender shot');
            await runBlender(outputBlend,'route-shot-blender.py',exchangeFile,output);
            blenderProof=JSON.parse(await fs.readFile(path.join(output,'blender-proof.json'),'utf8'));
            assert.equal(blenderProof.shotId,result.id);
            assert(blenderProof.views.every(view=>view.frames===144));
            blendSha256=sha(await fs.readFile(outputBlend));
        }
        await page.locator('#shot-export-bundle').click();
        const prefix='Saved portable shot to ';
        await status(prefix);
        const bytes=await fs.readFile((await page.locator('#shot-status').textContent()).slice(prefix.length));
        const saved=JSON.parse(bytes);
        assert.deepEqual(saved.shot,result);
        assert.deepEqual(await shot('import',{bundle:saved}),result);
        await fs.writeFile(path.join(output,'approved-camera.fraynix-shot.json'),bytes);
        await emptyWorld();
        assert.deepEqual(errors,[]);
        await fs.writeFile(path.join(output,'camera-approval.json'),json({id,status:applied.status,review,takes:result.takes}));
        const summary={passed:true,platform:process.platform,nativeBlender:native,baseId:original.id,approvedId:result.id,
            reviewId:id,reviewedFileSha256:fileSha,packageSha256:sha(bytes),blendSha256,comparison:review.comparison,
            route:review.reserved.routeProof,reservedMinimumDeg:review.reserved.minimumAngleDeg,restarts:2,controls,
            wrongApprovalRefused:true,lostCueRefused:true,noOpRefused:true,portableReimportMatched:true,blenderProof};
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
