'use strict';

const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const {launch} = require('./calibration-integration.cjs');
const {study, request} = require('./worktop-mission-integration.cjs');

const sha = text => createHash('sha256').update(text).digest('hex');
const canonical = value => {
    if (Array.isArray(value)) return '['+value.map(canonical).join(',')+']';
    if (value && typeof value === 'object')
        return '{'+Object.keys(value).sort().map(key=>JSON.stringify(key)+':'+canonical(value[key])).join(',')+'}';
    return JSON.stringify(value);
};
function seal({sha256,...payload}) {
    return {...payload,sha256:sha(canonical(payload))};
}

async function main() {
    Object.assign(process.env,{FRAYNIX_UNIFIED_TEST:'1',FRAYNIX_WORKSPACE_NO_MODELS:'1',FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const output = path.resolve(process.argv[2] || 'build/worktop-archive');
    const sender = await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix worktop sender '));
    const recipient = await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix worktop recipient '));
    const flags = process.platform === 'linux' ? ['--no-sandbox','--disable-dev-shm-usage'] : [];
    const errors = [];
    let app,page;
    const archiveFile = path.join(output,'approved-worktop.fraynix-worktop-mission.json');
    const wait = (selector,text) => page.locator(selector).filter({hasText:text}).waitFor();
    const send = async text => {
        await page.locator('#goal').fill(text);
        await page.locator('#run').click();
    };
    const call = (route,args={}) => app.evaluate((_,input)=>
        global.workspaceTest.api('/api/spatial/'+input.route,input.args),{route,args});
    const replay = archive => call('worktop-mission-replay',archive ? {text:JSON.stringify(archive)} : {});
    const capture = async (file,selector) => {
        await page.locator(selector).evaluate(element=>element.scrollIntoView({block:'start'}));
        await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
        await fs.writeFile(path.join(output,file),Buffer.from(await app.evaluate(()=>global.workspaceTest.capture()),'base64'));
    };
    const restartedReport = async () => {
        await send('Replay saved worktop package');
        await wait('#worktop-archive-status','Native replay matched the recorded choice');
        return replay();
    };
    async function open(project) {
        if (app) await app.close();
        ({app,page} = await launch(project,flags));
        page.on('pageerror',error=>errors.push(error.message));
        assert((await app.evaluate(()=>global.workspaceTest.network())).enabled);
    }

    await fs.mkdir(output,{recursive:true});
    try {
        await open(sender);
        const baseline = await call('human-scale',{heightM:1.76,shouldersM:.4,armSpanM:1.76,pose:'arms-out',
            openingWidthM:.88,openingHeightM:1.8,worktopHeightM:.9,worktopInPath:true});
        const definition = await call('read',{id:baseline.sceneId});
        const scene = study(JSON.parse(definition.sourceText));
        scene.title = 'Staggered workshop handoff';
        const original = await call('import',{text:JSON.stringify(scene)});
        await send('Open Spatial.');
        await page.locator('#spatial-scenes').selectOption(original.id);
        await page.waitForFunction(id=>{
            const scenes=document.getElementById('spatial-scenes');
            return scenes.value===id && !scenes.disabled;
        },original.id);
        await send(request+'.');
        await wait('#doorway-status','minimum obstacle gap');
        await send('Obstacle gap 60 mm');
        await wait('#doorway-status','2 verified proposals.');
        const pending = await call('worktop-mission-latest');
        const exportPackage = () => call('worktop-mission-export',{id:pending.id});
        await assert.rejects(exportPackage(),/Approve and save/);
        assert(await page.locator('#doorway-mission-export').isHidden());
        await page.locator('#doorway-placements input[type=radio]').check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Exact worktop placement approved.');
        const approved = await call('worktop-mission-latest');
        const localChoice = approved.review.proposals.find(row=>row.status==='approved');
        await capture('worktop-package-sender.png','#human-scale-revision');
        await page.locator('#doorway-mission-export').click();
        const savedPrefix = 'Saved verified worktop package to ';
        await wait('#doorway-status',savedPrefix);
        const savedPath = (await page.locator('#doorway-status').textContent()).slice(savedPrefix.length);
        const exported = await fs.readFile(savedPath,'utf8');
        const repeated = await exportPackage();
        assert.equal(sha(exported),repeated.fileSha256);
        assert.equal(exported,repeated.text);
        await fs.writeFile(archiveFile,exported);
        const packageData = JSON.parse(exported);
        assert.equal(seal(packageData).sha256,packageData.sha256);
        assert.deepEqual(packageData.approval,approved.approval);
        assert.deepEqual(packageData.comparison,approved.comparison);
        assert.equal(packageData.handoff.sourceSceneId,original.id);
        assert.equal(packageData.revisedSceneId,localChoice.sceneId);
        assert.equal((await call('list')).scenes.length,3);

        await open(recipient);
        assert.deepEqual(await replay(),{});
        assert.deepEqual(await call('worktop-mission-latest'),{});
        assert.deepEqual((await call('list')).scenes,[]);
        await send('Open Spatial.');
        await page.locator('#human-scale-panel > summary').click();
        await page.locator('#worktop-archive > summary').click();
        const importFile = page.locator('#worktop-archive-file');
        await importFile.setInputFiles(archiveFile);
        await wait('#worktop-archive-status','Native replay matched the recorded choice');
        const report = await replay();
        assert.equal(report.packageSha256,packageData.sha256);
        assert.equal(report.revisedSceneId,localChoice.sceneId);
        assert.equal(report.revisedSourceSha256,localChoice.proposal.revisedSourceSha256);
        assert.equal(report.options.find(row=>row.chosen).worktopXM,2.35);
        assert.equal(report.options.find(row=>row.chosen).margins.obstacleGap.lowerBoundM,.064);
        assert.equal(report.options.find(row=>row.chosen).margins.floorM,.225);
        assert.deepEqual(report.measured,localChoice.proposal.measured);
        await capture('worktop-package-recipient.png','#worktop-archive');

        const badRequest=seal({...packageData,answers:['Obstacle gap 61 mm']});
        await assert.rejects(replay(badRequest),/request and answers differ/);
        const badChoice=seal({...packageData,approval:{...packageData.approval,sha256:
            packageData.comparison.proposals[0].sha256}});
        await assert.rejects(replay(badChoice),/fails the worktop approval checks/);
        const bogusHandoff=seal({...packageData.handoff,expected:{...packageData.handoff.expected,sideClearanceM:.011}});
        await assert.rejects(replay(seal({...packageData,handoff:bogusHandoff})),/Fresh native measurements differ/);
        const bogusRow=seal({...packageData.comparison.proposals[1],
            measuredMargins:{...packageData.comparison.proposals[1].measuredMargins,floorM:.226}});
        const bogusComparison=seal({...packageData.comparison,proposals:[packageData.comparison.proposals[0],bogusRow]});
        await assert.rejects(replay(seal({...packageData,comparison:bogusComparison})),/Fresh native replay differs/);
        await assert.rejects(replay({...packageData,sha256:'0'.repeat(64)}),/checksum differs/);
        await assert.rejects(replay(seal({...packageData,revisedSceneId:original.id})),/revised scene differs/);

        const refusedFile=path.join(recipient,'altered-package.json');
        await fs.writeFile(refusedFile,JSON.stringify(badRequest));
        await importFile.setInputFiles(refusedFile);
        await wait('#worktop-archive-status','request and answers differ');
        assert(await page.locator('#worktop-archive-options').isHidden());
        await capture('worktop-package-refused.png','#worktop-archive');
        assert.deepEqual(await replay(),report);

        await open(recipient);
        assert.deepEqual(await restartedReport(),report);
        assert.deepEqual(await call('worktop-mission-latest'),{});
        assert.deepEqual((await call('list')).scenes,[]);
        assert.deepEqual(errors,[]);
        await capture('worktop-package-restart.png','#worktop-archive');
        await fs.writeFile(path.join(output,'worktop-package-replay.json'),JSON.stringify({
            offline:true, model:false, recipientSceneCount:0, recipientLocalMission:false,
            exactRepeat:true, nativeReplayAfterRestart:true, unapprovedExportRefused:true,
            refusals:['request','ineligible choice','source measurements','comparison','checksum','revision identity'],
            report
        },null,2)+'\n');
        console.log('Approved mission exported, replayed in a clean offline project, refused six alterations and reopened from Chat after restart.');
    } finally {
        if (app) await app.close();
        await fs.rm(sender,{recursive:true,force:true});
        await fs.rm(recipient,{recursive:true,force:true});
    }
}

main().catch(error=>{console.error(error);process.exitCode=1;});
