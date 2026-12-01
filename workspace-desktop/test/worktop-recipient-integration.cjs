'use strict';

const assert = require('node:assert/strict');
const {createHash,randomUUID} = require('node:crypto');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const {launch} = require('./calibration-integration.cjs');

const worktopX = scene => scene.objects.find(object=>object.sourceId==='human-study-worktop').position[0];
const canonical = value => {
    if (Array.isArray(value)) return '['+value.map(canonical).join(',')+']';
    if (value && typeof value === 'object')
        return '{'+Object.keys(value).sort().map(key=>JSON.stringify(key)+':'+canonical(value[key])).join(',')+'}';
    return JSON.stringify(value);
};
function reseal({sha256,...payload}) {
    return {...payload,sha256:createHash('sha256').update(canonical(payload)).digest('hex')};
}

async function main() {
    Object.assign(process.env,{FRAYNIX_UNIFIED_TEST:'1',FRAYNIX_WORKSPACE_NO_MODELS:'1',FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const output = path.resolve(process.argv[2]||'build/worktop-recipient');
    const supplied = path.resolve(process.argv[3]||'docs/readmes/302/approved-worktop.fraynix-worktop-mission.json');
    const originalText = await fs.readFile(supplied,'utf8');
    const original = JSON.parse(originalText);
    const recipient = await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix editable worktop '));
    const flags = process.platform==='linux'?['--no-sandbox','--disable-dev-shm-usage']:[];
    const errors = [];
    let app,page;
    const close = async () => {
        if (app) await app.close();
        app=null;
    };
    async function open() {
        await close();
        ({app,page}=await launch(recipient,flags));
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
    const latest = () => call('worktop-mission-latest');
    const count = async expected => assert.equal((await call('list')).scenes.length,expected);
    const approve = (id,sha256) => call('worktop-mission-approve',{id,sha256});
    const fork = sha256 => call('worktop-mission-fork',{sha256});
    const ready = id => page.waitForFunction(id=>{
        const scenes=document.getElementById('spatial-scenes');
        return scenes.value===id && !scenes.disabled;
    },id);
    const askEdit = async (x,countBefore) => {
        await send('Move the worktop to X '+x+' m. Doorway width 1.82 m, floor margin 12 cm, obstacle gap 6 cm.');
        await wait('#doorway-status','1 verified proposal.');
        const pending = await latest();
        assert.equal(pending.phase,'review');
        assert.equal(pending.approval,undefined);
        assert.equal(pending.source.worktopPackageSha256,original.sha256);
        assert.equal(pending.review.proposals[0].worktop.toXM,x);
        await count(countBefore);
        return pending;
    };

    await fs.mkdir(output,{recursive:true});
    try {
        await open();
        await count(0);
        await assert.rejects(fork(original.sha256),/Replay an approved worktop package/);
        await send('Open Spatial.');
        await page.locator('#human-scale-panel > summary').click();
        await page.locator('#worktop-archive > summary').click();
        await page.locator('#worktop-archive-file').setInputFiles(supplied);
        await wait('#worktop-archive-status','Native replay matched the recorded choice');
        await count(0);
        await assert.rejects(fork('0'.repeat(64)),/saved worktop package changed/);
        await page.locator('#worktop-archive-copy').click();
        await wait('#worktop-archive-status','Editable worktop copy opened');
        const [entry]=(await call('list')).scenes;
        assert(entry);
        const root=await call('read',{id:entry.id});
        assert.notEqual(root.id,original.revisedSceneId);
        assert.equal(worktopX(root),2.35);
        assert.equal(root.worktopOrigin.packageSha256,original.sha256);
        assert.equal(root.worktopOrigin.originalSceneId,original.revisedSceneId);
        assert.deepEqual(root.worktopOrigin.recordedApproval,original.approval);
        assert.equal(root.sourceSha256,original.comparison.proposals[1].revisedSourceSha256);
        assert.equal(root.worktopLocalApproval,undefined);
        assert.equal(root.humanScaleRevision,undefined);
        assert.deepEqual(await latest(),{});
        assert.deepEqual(await fork(original.sha256),root);
        await count(1);
        await wait('#worktop-origin-label','Editable recipient copy');
        await capture('recipient-editable-copy.png','#worktop-origin');

        const other=reseal({...original,missionId:randomUUID()});
        await call('worktop-mission-replay',{text:JSON.stringify(other)});
        await assert.rejects(fork(original.sha256),/saved worktop package changed/);
        await page.locator('#worktop-origin-recheck').click();
        await wait('#worktop-archive-status',original.sha256.slice(0,12));
        const originReport=await call('worktop-mission-origin',{id:root.id});
        assert.equal(originReport.packageSha256,original.sha256);
        assert.equal((await call('worktop-mission-replay')).packageSha256,other.sha256);
        await assert.rejects(call('human-scale-revision-import',{id:root.id,text:JSON.stringify(original.comparison)}),/approve it locally/);
        await assert.rejects(call('human-scale-revision-approve',{id:root.id,sha256:original.approval.sha256}),/approve it locally/);

        const pending=await askEdit(2.45,1);
        assert.equal(pending.source.id,root.id);
        await assert.rejects(approve(pending.id,original.approval.sha256),/Approve an exact option/);
        await capture('recipient-fresh-review.png','#human-scale-revision');

        await close();
        const pinned=path.join(recipient,'spatial','worktop-mission-replay','sources',original.sha256+'.json');
        const pinnedBytes=await fs.readFile(pinned);
        const damaged=JSON.parse(pinnedBytes);
        damaged.data.request='Changed attached evidence';
        await fs.writeFile(pinned,JSON.stringify(damaged));
        await open();
        await assert.rejects(call('read',{id:root.id}),/original worktop package is unavailable or changed/);
        await assert.rejects(approve(pending.id,pending.review.proposals[0].proposal.sha256),/original worktop package is unavailable or changed/);
        await count(1);
        await send('Resume worktop mission');
        await page.getByText('The original worktop package is unavailable or changed.',{exact:true}).filter({visible:true}).waitFor();
        await capture('recipient-altered-evidence.png','#workspace-home');
        await close();
        await fs.writeFile(pinned,pinnedBytes);

        await open();
        await send('Resume worktop mission');
        await wait('#doorway-status','1 verified proposal.');
        assert.deepEqual(await latest(),pending);
        await page.locator('#doorway-placements input[type=radio]').check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Exact worktop placement approved.');
        const approved=await latest();
        const choice=approved.review.proposals[0];
        const child=await call('read',{id:choice.sceneId});
        assert.equal(choice.status,'approved');
        assert.equal(worktopX(child),2.45);
        assert.deepEqual(child.worktopOrigin,root.worktopOrigin);
        assert.deepEqual(child.worktopLocalApproval,{...approved.approval,missionId:pending.id});
        assert.notEqual(child.worktopLocalApproval.sha256,original.approval.sha256);
        assert.deepEqual(await call('read',{id:root.id}),root);
        assert.deepEqual(await approve(pending.id,choice.proposal.sha256),approved);
        await count(2);
        await capture('recipient-local-approved.png','#human-scale-revision');

        await open();
        await send('Resume worktop mission');
        await wait('#doorway-status','Exact worktop placement approved.');
        assert.deepEqual(await latest(),approved);
        await page.locator('#doorway-open-revision').click();
        await ready(child.id);
        await page.getByText('Spatial scene · '+child.title,{exact:true}).waitFor();
        await wait('#worktop-origin-label','Locally approved revision');
        await page.locator('#worktop-origin-recheck').click();
        await wait('#worktop-archive-status',original.sha256.slice(0,12));
        assert.deepEqual(await call('worktop-mission-origin',{id:child.id}),originReport);
        assert.equal((await call('human-scale-recheck',{id:child.id})).status,'clear');
        assert.deepEqual(await call('read',{id:child.id}),child);
        assert.deepEqual(await call('read',{id:root.id}),root);
        await capture('recipient-restart-evidence.png','#worktop-origin');
        await page.locator('#spatial-scenes').selectOption(root.id);
        await ready(root.id);
        const duplicate=await askEdit(2.45,2);
        assert.equal(duplicate.review.proposals[0].proposal.sha256,choice.proposal.sha256);
        await assert.rejects(approve(duplicate.id,choice.proposal.sha256),/already approved in another local worktop mission/);
        await page.locator('#spatial-scenes').selectOption(child.id);
        await ready(child.id);
        const next=await askEdit(2.40,2);
        assert.equal(next.source.id,child.id);
        await assert.rejects(approve(next.id,choice.proposal.sha256),/Approve an exact option/);
        assert.deepEqual(await call('read',{id:child.id}),child);
        assert.deepEqual(errors,[]);
        await fs.writeFile(path.join(output,'recipient-worktop-result.json'),JSON.stringify({
            offline:true, archiveSha256:original.sha256, senderChoiceSha256:original.approval.sha256,
            rootId:root.id, rootSourceSha256:root.sourceSha256, rootX:worktopX(root),
            selectedXM:worktopX(child), revisionSceneId:child.id, localApproval:child.worktopLocalApproval,
            verifiedMargins:choice.proposal.measuredMargins, clearance:choice.after, sceneCount:2,
            originalEvidenceMatchedAfterRestart:true, staleOrMissingEvidenceRefused:true, senderApprovalRefused:true,
            localApprovalReplayed:true, copyIdempotent:true, nextReviewBoundToApprovedChild:true
        },null,2)+'\n');
        console.log('Editable copy, fresh local approval, tamper refusal and original evidence verified across three offline desktop restarts.');
    } finally {
        await close();
        await fs.rm(recipient,{recursive:true,force:true});
    }
}

main().catch(error=>{console.error(error);process.exitCode=1;});
