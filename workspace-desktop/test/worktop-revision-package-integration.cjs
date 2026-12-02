'use strict';

const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const {launch} = require('./calibration-integration.cjs');

const hash = text => createHash('sha256').update(text).digest('hex');
function canonical(value) {
    if (Array.isArray(value)) return '['+value.map(canonical).join(',')+']';
    if (value && typeof value === 'object')
        return '{'+Object.keys(value).sort().map(key=>JSON.stringify(key)+':'+canonical(value[key])).join(',')+'}';
    return JSON.stringify(value);
}
function reseal({sha256,...payload}) {
    return {...payload,sha256:hash(canonical(payload))};
}

async function main() {
    Object.assign(process.env,{FRAYNIX_UNIFIED_TEST:'1',FRAYNIX_WORKSPACE_NO_MODELS:'1',FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const output = path.resolve(process.argv[2]||'build/worktop-revision-handoff');
    const sample = path.resolve(process.argv[3]||'docs/readmes/302/approved-worktop.fraynix-worktop-mission.json');
    const original = JSON.parse(await fs.readFile(sample,'utf8'));
    const sender = await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix worktop revision sender '));
    const observer = await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix worktop revision observer '));
    const flags = process.platform==='linux'?['--no-sandbox','--disable-dev-shm-usage']:[];
    const errors = [];
    let app,page;
    const close = async () => {
        if (app) await app.close();
        app=null;
    };
    async function open(project) {
        await close();
        ({app,page}=await launch(project,flags));
        page.on('pageerror',error=>errors.push(error.message));
        assert((await app.evaluate(()=>global.workspaceTest.network())).enabled);
    }

    const send = async text => {
        await page.locator('#goal').fill(text);
        await page.locator('#run').click();
    };
    const call = (route,args={}) => app.evaluate((_,input)=>
        global.workspaceTest.api('/api/spatial/'+input.route,input.args),{route,args});
    const wait = (selector,text) => page.locator(selector).filter({hasText:text}).waitFor();
    const capture = async (name,selector) => {
        await page.locator(selector).evaluate(element=>element.scrollIntoView({block:'start'}));
        await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
        await fs.writeFile(path.join(output,name),Buffer.from(await app.evaluate(()=>global.workspaceTest.capture()),'base64'));
    };
    const count = async expected => assert.equal((await call('list')).scenes.length,expected);
    const exportPackage = id => call('worktop-revision-export',{id});
    const replayPackage = archive => call('worktop-revision-replay',archive?{text:JSON.stringify(archive)}:{});
    const latest = () => call('worktop-mission-latest');
    const ready = id => page.waitForFunction(id=>{
        const scenes=document.getElementById('spatial-scenes');
        return scenes.value===id && !scenes.disabled;
    },id);
    async function approveEdit(x,parent) {
        await send('Move the worktop to X '+x+' m. Doorway width 1.82 m, floor margin 12 cm, obstacle gap 6 cm.');
        await wait('#doorway-status','1 verified proposal.');
        const pending=await latest();
        assert.equal(pending.source.id,parent);
        assert.equal(pending.approval,undefined);
        await page.locator('#doorway-placements input[type=radio]').check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Exact worktop placement approved.');
        const approved=await latest();
        const option=approved.review.proposals.find(row=>row.status==='approved');
        assert.equal(option.worktop.toXM,x);
        await page.locator('#doorway-open-revision').click();
        await ready(option.sceneId);
        return {approved,option,id:option.sceneId};
    }

    await fs.mkdir(output,{recursive:true});
    try {
        await open(sender);
        await send('Open Spatial.');
        await page.locator('#human-scale-panel > summary').click();
        await page.locator('#worktop-archive > summary').click();
        await page.locator('#worktop-archive-file').setInputFiles(sample);
        await wait('#worktop-archive-status','Native replay matched the recorded choice');
        await page.locator('#worktop-archive-copy').click();
        await wait('#worktop-archive-status','Editable worktop copy opened');
        const [{id:rootId}]=(await call('list')).scenes;
        await assert.rejects(exportPackage(rootId),/Open a locally approved worktop revision/);
        assert(await page.locator('#worktop-origin-export').isHidden());
        const first=await approveEdit(2.45,rootId);
        const second=await approveEdit(2.40,first.id);
        await count(3);
        await open(sender);
        await send('Resume worktop mission');
        await wait('#doorway-status','Exact worktop placement approved.');
        await page.locator('#doorway-open-revision').click();
        await ready(second.id);
        await wait('#worktop-origin-label','Locally approved revision');
        await capture('worktop-revision-export.png','#worktop-origin');
        await page.locator('#worktop-origin-export').click();
        const prefix='Saved verified recipient revision to ';
        await wait('#worktop-revision-package-status',prefix);
        const savedPath=(await page.locator('#worktop-revision-package-status').textContent()).slice(prefix.length);
        const bytes=await fs.readFile(savedPath,'utf8');
        const exported=await exportPackage(second.id);
        assert.equal(JSON.parse((await exportPackage(first.id)).text).revisions.length,1);
        assert.equal(bytes,exported.text);
        assert.equal(hash(bytes),exported.fileSha256);
        const fixture=path.join(output,'workshop-recipient.fraynix-worktop-revision.json');
        await fs.writeFile(fixture,bytes);
        const pkg=JSON.parse(bytes);
        assert.deepEqual(pkg.original,original);
        assert.equal(pkg.sha256,reseal(pkg).sha256);
        assert.deepEqual(pkg.revisions.map(row=>row.parentId),[rootId,first.id]);
        assert.deepEqual(pkg.revisions.map(row=>row.revisedSceneId),[first.id,second.id]);
        assert.deepEqual(pkg.revisions.map(row=>row.approval),[first.approved.approval,second.approved.approval]);
        assert.deepEqual(pkg.revisions.map(row=>row.comparison),[first.approved.comparison,second.approved.comparison]);

        await open(observer);
        await count(0);
        assert.deepEqual(await replayPackage(),{});
        await send('Open Spatial.');
        await page.locator('#human-scale-panel > summary').click();
        await page.locator('#worktop-revision-package > summary').click();
        const input=page.locator('#worktop-revision-file');
        await input.setInputFiles(fixture);
        const verified='Native replay matched the original and 2 local approvals';
        await wait('#worktop-revision-package-status',verified);
        const report=await replayPackage();
        assert.equal(report.packageSha256,pkg.sha256);
        assert.equal(report.original.packageSha256,original.sha256);
        assert.equal(report.finalSceneId,second.id);
        assert.equal(report.finalSourceSha256,second.option.proposal.revisedSourceSha256);
        for (const [index,expected] of [first,second].entries()) {
            const actual=report.revisions[index];
            assert.deepEqual(actual.recordedApproval,expected.approved.approval);
            assert.deepEqual(actual.measured,expected.option.after);
            assert.deepEqual(actual.options.find(option=>option.chosen).margins,expected.option.proposal.measuredMargins);
        }
        assert.equal(await page.locator('#worktop-revision-steps li').count(),3);
        await capture('worktop-revision-independent.png','#worktop-revision-package');

        const reversed=reseal({...pkg,revisions:pkg.revisions.slice().reverse()});
        await assert.rejects(replayPackage(reversed),/Local revision 1 starts from a different worktop scene/);
        await assert.rejects(replayPackage(reseal({...pkg,revisions:[pkg.revisions[1]]})),/Local revision 1 starts from a different worktop scene/);
        const badOrigin=reseal({...pkg.original,approval:{...pkg.original.approval,sha256:pkg.original.comparison.proposals[0].sha256}});
        await assert.rejects(replayPackage(reseal({...pkg,original:badOrigin})),/recorded choice fails the worktop approval checks/);
        const updateSecond = fields => reseal({...pkg,revisions:[pkg.revisions[0],{...pkg.revisions[1],...fields}]});
        const reusedChoice=updateSecond({approval:{...pkg.revisions[1].approval,sha256:pkg.revisions[0].approval.sha256}});
        await assert.rejects(replayPackage(reusedChoice),/recorded choice is outside the verified comparison/);
        const changedRequest=updateSecond({request:pkg.revisions[1].request.replace('gap 6 cm','gap 7 cm')});
        await assert.rejects(replayPackage(changedRequest),/request and answers differ/);
        const secondComparison=pkg.revisions[1].comparison;
        const secondOption=secondComparison.proposals[0];
        const falseResult=reseal({...secondOption,measuredMargins:{...secondOption.measuredMargins,floorM:.176}});
        const forgedComparison=reseal({...secondComparison,proposals:[falseResult]});
        await assert.rejects(replayPackage(updateSecond({comparison:forgedComparison})),/Fresh native replay differs/);
        const alteredPath=path.join(observer,'altered-worktop-revision.json');
        await fs.writeFile(alteredPath,JSON.stringify(reversed));
        await input.setInputFiles(alteredPath);
        await wait('#worktop-revision-package-status','starts from a different worktop scene');
        assert(await page.locator('#worktop-revision-steps').isHidden());
        await capture('worktop-revision-refused.png','#worktop-revision-package');
        assert.deepEqual(await replayPackage(),report);
        assert.deepEqual(await call('worktop-mission-latest'),{});
        assert.deepEqual(await call('worktop-mission-replay'),{});
        await count(0);

        await open(observer);
        await send('Replay saved worktop revision package');
        await wait('#worktop-revision-package-status',verified);
        assert.deepEqual(await replayPackage(),report);
        await count(0);
        await capture('worktop-revision-restart.png','#worktop-revision-package');
        assert.deepEqual(errors,[]);
        await fs.writeFile(path.join(output,'worktop-revision-replay.json'),JSON.stringify({
            offline:true,exactRepeatedExport:true,senderRestart:true,observerRestart:true,observerScenes:0,
            refused:['reordered steps','missing predecessor','altered sender choice','reused local approval','changed request','false margin'],
            report
        },null,2)+'\n');
        console.log('Published sender choice and two local approvals replayed independently after offline restart; six altered packages refused.');
    } finally {
        await close();
        await fs.rm(sender,{recursive:true,force:true});
        await fs.rm(observer,{recursive:true,force:true});
    }
}

main().catch(error=>{console.error(error);process.exitCode=1;});
