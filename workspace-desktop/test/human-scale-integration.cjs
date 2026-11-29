'use strict';

const assert=require('node:assert/strict');
const {execFile}=require('node:child_process');
const fs=require('node:fs/promises');
const os=require('node:os');
const path=require('node:path');
const {promisify}=require('node:util');
const {findBlender}=require('../blender-exchange.cjs');
const {launch}=require('./calibration-integration.cjs');

const execute=promisify(execFile);
const design={heightM:1.76,shouldersM:.40,armSpanM:1.76,pose:'standing',
    openingWidthM:.88,openingHeightM:2.05,worktopHeightM:.90};
const close=(actual,expected,tolerance=.00001)=>{
    assert(Math.abs(actual-expected)<tolerance,`${actual} differs from ${expected}`);
};
const object=(scene,key)=>scene.objects.find(item=>item.sourceId===key);
const summary=(report)=>Object.fromEntries(Object.entries(report).filter(([field])=>
    !['sceneId','figureId','sourceSha256','meshSha256'].includes(field)));

async function main() {
    Object.assign(process.env,{FRAYNIX_UNIFIED_TEST:'1',FRAYNIX_WORKSPACE_NO_MODELS:'1',FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const native=process.env.FRAYNIX_HUMAN_SCALE_BLENDER==='1';
    const output=path.resolve(process.argv[2]||'build/human-scale');
    const project=await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix human scale '));
    await fs.mkdir(output,{recursive:true});
    const flags=process.platform==='linux'?['--no-sandbox','--disable-dev-shm-usage']:[];
    const errors=[];
    let app,page;
    const api=(route,args={})=>app.evaluate((_,value)=>global.workspaceTest.api('/api/spatial/'+value.route,value.args),
        {route,args});
    const report=()=>page.locator('#human-scale-report');
    const check=async text=>report().filter({hasText:text}).waitFor({timeout:20000});

    async function open() {
        ({app,page}=await launch(project,flags));
        page.on('pageerror',error=>errors.push(error.message));
        assert.equal((await app.evaluate(()=>global.workspaceTest.network())).enabled,true);
        await page.locator('#goal').fill('Open Spatial.');
        await page.locator('#run').click();
        await page.locator('#human-scale-panel summary').click();
    }

    async function capture(name) {
        await page.locator('#human-scale-panel').evaluate(node=>node.scrollIntoView({block:'start'}));
        await page.locator('#spatial-stage canvas').waitFor();
        await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
        const png=Buffer.from(await app.evaluate(()=>global.workspaceTest.capture()),'base64');
        await fs.writeFile(path.join(output,name+'.png'),png);
    }

    async function build(pose,label) {
        await page.locator('#human-scale-form select').selectOption(pose);
        await page.locator('#human-scale-form button[type=submit]').click();
        await check(label);
        const id=await page.locator('#spatial-scenes').inputValue();
        return {scene:await api('read',{id}),proof:await api('human-scale-recheck',{id})};
    }

    async function choose(kind,filename) {
        await app.evaluate(({dialog},value)=>{
            if(value.kind==='save') dialog.showSaveDialog=async()=>({canceled:false,filePath:value.filename});
            else dialog.showOpenDialog=async()=>({canceled:false,filePaths:[value.filename]});
        },{kind,filename});
    }

    async function select(id) {
        await page.locator('#spatial-scenes').selectOption(id);
        await check('Recheck the open scene');
        await page.locator('#human-scale-recheck').click();
    }

    try {
        await open();
        const standing=await build('standing','Clear passage');
        close(standing.proof.figureSizeM[1],1.76);
        close(standing.proof.headClearanceM,.29);
        close(standing.proof.openingWidthM,.88);
        close(standing.proof.worktopToStatureRatio,.9/1.76);
        assert(standing.proof.sideClearanceM>.08 && standing.proof.sideClearanceM<.11);
        assert.deepEqual(standing.proof.nativeBlockers,[]);
        await capture('standing-clearance');

        const arms=await build('arms-out','Passage blocked');
        close(arms.proof.figureSizeM[0],design.armSpanM);
        close(arms.proof.figureSizeM[1],design.heightM);
        close(arms.proof.sideClearanceM,-.44);
        assert.deepEqual(arms.proof.nativeBlockers,['human-study-left','human-study-right']);
        assert.notEqual(standing.proof.meshSha256,arms.proof.meshSha256);
        await capture('arms-out-blocked');

        const tall=await api('human-scale',{...design,heightM:1.97,shouldersM:.49,armSpanM:2.07,
            openingHeightM:1.85,worktopHeightM:1.10});
        assert.equal(tall.report.status,'blocked');
        close(tall.report.figureSizeM[1],1.97);
        close(tall.report.headClearanceM,-.12);
        assert.deepEqual(tall.report.nativeBlockers,['human-study-header']);
        const tight=await api('human-scale',{...design,openingHeightM:1.78});
        assert.equal(tight.report.status,'tight');
        close(tight.report.headClearanceM,.02);

        const wide=await api('human-scale',{...design,pose:'arms-out',heightM:1.52,shouldersM:.35,armSpanM:1.61,
            openingWidthM:1.82,openingHeightM:2.18,worktopHeightM:.72});
        assert.equal(wide.report.status,'clear');
        close(wide.report.figureSizeM[0],1.61);
        close(wide.report.worktopToStatureRatio,.72/1.52);
        const obstructed=JSON.parse(standing.scene.sourceText);
        obstructed.objects.push({...object(obstructed,'human-study-pedestal'),sourceId:'test-path-cart',label:'Cart in path',
            position:[0,.30,.50],size:[.4,.6,.4]});
        const obstructionScene=await api('import',{text:JSON.stringify(obstructed)});
        const obstruction=await api('human-scale-recheck',{id:obstructionScene.id});
        assert.equal(obstruction.status,'blocked');
        assert(obstruction.sideClearanceM>0 && obstruction.headClearanceM>0);
        assert.deepEqual(obstruction.nativeBlockers,['test-path-cart']);
        const invalid=JSON.parse(standing.scene.sourceText);
        object(invalid,'human-reference').size[0]+=.05;
        const changed=await api('import',{text:JSON.stringify(invalid)});
        await assert.rejects(api('human-scale-recheck',{id:changed.id}),/no longer matches its visual bounds/);
        const rotated=JSON.parse(standing.scene.sourceText);
        object(rotated,'human-study-right').rotation=[0,Math.sin(.15),0,Math.cos(.15)];
        const rotatedScene=await api('import',{text:JSON.stringify(rotated)});
        await assert.rejects(api('human-scale-recheck',{id:rotatedScene.id}),/axis-aligned doorway geometry/);
        await assert.rejects(api('human-scale',{...design,armSpanM:2.3}),/armSpanM/);
        await app.close();
        app=null;

        await open();
        await select(standing.scene.id);
        await check('Clear passage');
        assert.deepEqual(await api('human-scale-recheck',{id:standing.scene.id}),standing.proof);
        await select(arms.scene.id);
        await check('Passage blocked');
        assert.deepEqual(await api('human-scale-recheck',{id:arms.scene.id}),arms.proof);

        let roundtrip=null, blenderProof=null;
        if (native) {
            const blend=path.join(output,'human-scale.blend');
            const edited=path.join(output,'human-scale-widened.blend');
            const input=path.join(output,'source.json');
            await fs.writeFile(input,arms.scene.sourceText);
            await choose('save',blend);
            await page.locator('#spatial-export-blender').click();
            await fsWait(blend);
            const blender=await findBlender();
            const {stdout,stderr}=await execute(blender,['--background','--factory-startup','--disable-autoexec',
                blend,'--python-exit-code','21','--python',path.join(__dirname,'human-scale-blender.py'),'--',input,output],
                {windowsHide:true,timeout:90000,maxBuffer:500000});
            await fs.writeFile(path.join(output,'blender.log'),stdout+stderr);
            blenderProof=JSON.parse(await fs.readFile(path.join(output,'blender-proof.json'),'utf8'));
            assert.equal(blenderProof.passed,true);
            const freshId=await importBlender(blend);
            await page.locator('#human-scale-recheck').click();
            await check('Passage blocked');
            const fresh=await api('human-scale-recheck',{id:freshId});
            const freshScene=await api('read',{id:freshId});
            compareGeometry(arms.proof,fresh);
            const exportVertexDeltaM=compareMesh(arms.scene,freshScene);
            assert.notEqual(fresh.sceneId,arms.scene.id);

            const editId=await importBlender(edited);
            await page.locator('#human-scale-recheck').click();
            await check('Clear passage');
            const reopened=await api('human-scale-recheck',{id:editId});
            const editVertexDeltaM=compareMesh(freshScene,await api('read',{id:editId}));
            close(reopened.openingWidthM,2);
            close(reopened.sideClearanceM,.12);
            assert.deepEqual(reopened.nativeBlockers,[]);
            roundtrip={unchanged:summary(fresh),widened:summary(reopened),exportVertexDeltaM,editVertexDeltaM};
            await capture('blender-widened');
        }

        assert.deepEqual(errors,[]);
        const result={passed:true,platform:process.platform,offlineRestart:true,
            standing:summary(standing.proof),armsOut:summary(arms.proof),tall:summary(tall.report),tight:summary(tight.report),
            wide:summary(wide.report),obstruction:summary(obstruction),boundMismatchRefused:true,rotatedGeometryRefused:true,implausibleInputRefused:true,
            blenderProof,roundtrip};
        await fs.writeFile(path.join(output,'result.json'),JSON.stringify(result,null,2)+'\n');
        console.log(JSON.stringify(result,null,2));
    } catch(error) {
        if (page && !page.isClosed()) await fs.writeFile(path.join(output,'failure.txt'),await page.locator('body').innerText());
        throw error;
    } finally {
        if(app) await app.close();
        await fs.rm(project,{recursive:true,force:true});
    }

    async function importBlender(filename) {
        const selector=page.locator('#spatial-scenes');
        const count=await selector.locator('option').count();
        await choose('open',filename);
        await page.locator('#spatial-import-blender').click();
        await page.waitForFunction(previous=>{
            const select=document.querySelector('#spatial-scenes');
            return select.options.length===previous+1 && select.selectedIndex===previous && !select.disabled;
        },count,{timeout:30000});
        return selector.inputValue();
    }
}

async function fsWait(filename) {
    for(let retry=0;retry<300;retry++){
        const info=await fs.stat(filename).catch(error=>error.code==='ENOENT'?null:Promise.reject(error));
        if(info?.size>0) return;
        await new Promise(resolve=>setTimeout(resolve,100));
    }
    throw Error('The Blender export was not saved.');
}

function compareMesh(a,b) {
    const aBytes=Buffer.from(a.visualMeshes[object(a,'human-reference').visualMesh],'base64');
    const bBytes=Buffer.from(b.visualMeshes[object(b,'human-reference').visualMesh],'base64');
    assert(aBytes.subarray(0,8).equals(bBytes.subarray(0,8)));
    const indexOffset=8+12*aBytes.readUInt32LE(0);
    assert(aBytes.subarray(indexOffset).equals(bBytes.subarray(indexOffset)),'Triangle topology changed.');
    let maxDelta=0;
    for(let offset=8;offset<indexOffset;offset+=4)
        maxDelta=Math.max(maxDelta,Math.abs(aBytes.readFloatLE(offset)-bBytes.readFloatLE(offset)));
    assert(maxDelta<.000002,`Visual surface moved by ${maxDelta} m.`);
    return maxDelta;
}

function compareGeometry(expected,actual) {
    for(const field of ['openingWidthM','openingHeightM','worktopHeightM','headClearanceM','sideClearanceM'])
        close(actual[field],expected[field]);
    actual.figureSizeM.forEach((value,i)=>close(value,expected.figureSizeM[i]));
    assert.equal(actual.meshVertices,expected.meshVertices);
    assert.deepEqual(actual.nativeBlockers,expected.nativeBlockers);
}

main().catch(error=>{console.error(error);process.exitCode=1;});
