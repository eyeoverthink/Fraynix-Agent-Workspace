'use strict';

const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const {launch} = require('./calibration-integration.cjs');

const xOf = scene => scene.objects.find(object=>object.sourceId==='human-study-worktop').position[0];
function canonical(value) {
    if (Array.isArray(value)) return '['+value.map(canonical).join(',')+']';
    if (value && typeof value === 'object')
        return '{'+Object.keys(value).sort().map(key=>JSON.stringify(key)+':'+canonical(value[key])).join(',')+'}';
    return JSON.stringify(value);
}
function reseal({sha256,...payload}) {
    return {...payload,sha256:createHash('sha256').update(canonical(payload)).digest('hex')};
}

async function main() {
    Object.assign(process.env,{FRAYNIX_UNIFIED_TEST:'1',FRAYNIX_WORKSPACE_NO_MODELS:'1',FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const output=path.resolve(process.argv[2]||'build/worktop-forwarded-copy');
    const sample=path.resolve(process.argv[3]||'docs/readmes/304/workshop-recipient.fraynix-worktop-revision.json');
    const firstPackage=JSON.parse(await fs.readFile(sample,'utf8'));
    const folders=await Promise.all(['recipient','next recipient','observer'].map(role=>
        fs.mkdtemp(path.join(os.tmpdir(),'Fraynix '+role+' '))));
    const [recipient, nextRecipient, observer] = folders;
    const flags=process.platform==='linux'?['--no-sandbox','--disable-dev-shm-usage']:[];
    const errors=[];
    let app,page;
    const close=async()=>{
        if(app)await app.close();
        app=null;
    };
    async function open(project) {
        await close();
        ({app,page}=await launch(project,flags));
        page.on('pageerror',error=>errors.push(error.message));
        assert((await app.evaluate(()=>global.workspaceTest.network())).enabled);
    }
    const send=async text=>{
        await page.locator('#goal').fill(text);
        await page.locator('#run').click();
    };
    const call=(route,args={})=>app.evaluate((_,input)=>
        global.workspaceTest.api('/api/spatial/'+input.route,input.args),{route,args});
    const wait=(selector,text)=>page.locator(selector).filter({hasText:text}).waitFor();
    const count=async expected=>assert.equal((await call('list')).scenes.length,expected);
    const copy=sha256=>call('worktop-revision-copy',{sha256});
    const replay=input=>call('worktop-revision-replay',input?{text:JSON.stringify(input)}:{});
    const savedOrigin=id=>call('worktop-revision-origin',{id});
    const latest=()=>call('worktop-mission-latest');
    const approve=(mission,sha256)=>call('worktop-mission-approve',{id:mission.id,sha256});
    const ready=id=>page.waitForFunction(id=>{
        const scenes=document.getElementById('spatial-scenes');
        return scenes.value===id && !scenes.disabled;
    },id);
    const capture=async (file,selector)=>{
        await page.locator(selector).evaluate(element=>element.scrollIntoView({block:'start'}));
        await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
        await fs.writeFile(path.join(output,file),Buffer.from(await app.evaluate(()=>global.workspaceTest.capture()),'base64'));
    };
    async function reviewFile(file, approvals) {
        await page.locator('#worktop-revision-file').setInputFiles(file);
        await wait('#worktop-revision-package-status','Native replay matched the original and '+approvals+' local approvals');
        return replay();
    }
    async function copyScene(pkg,report,x) {
        await count(0);
        await page.locator('#worktop-revision-copy').click();
        await wait('#worktop-revision-package-status','Editable copy opened at the verified final position');
        const [{id}]=(await call('list')).scenes;
        const scene=await call('read',{id});
        assert(scene.worktopOrigin.forwarded);
        assert.equal(scene.worktopOrigin.packageSha256,pkg.sha256);
        assert.equal(scene.worktopOrigin.originalSceneId,report.finalSceneId);
        assert.equal(scene.sourceSha256,report.finalSourceSha256);
        assert.notEqual(scene.id,report.finalSceneId);
        assert.equal(xOf(scene),x);
        assert.deepEqual(scene.worktopOrigin.recordedApproval,pkg.revisions.at(-1).approval);
        assert.equal(scene.worktopLocalApproval,undefined);
        assert.equal(scene.humanScaleRevision,undefined);
        assert(await page.locator('#worktop-origin-export').isHidden());
        return scene;
    }
    async function startEdit(x,scene) {
        await send('Move the worktop to X '+x+' m. Doorway width 1.82 m, floor margin 12 cm, obstacle gap 6 cm.');
        await wait('#doorway-status','1 verified proposal.');
        const pending=await latest();
        assert.equal(pending.source.id,scene.id);
        assert.equal(pending.source.worktopPackageSha256,scene.worktopOrigin.packageSha256);
        assert.equal(pending.approval,undefined);
        assert.equal(pending.review.proposals[0].worktop.toXM,x);
        await count(1);
        return pending;
    }
    async function approveAndOpen(base,pending,x) {
        await page.locator('#doorway-placements input[type=radio]').check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Exact worktop placement approved.');
        const approved=await latest();
        assert.equal(approved.id,pending.id);
        assert.notEqual(approved.approval.sha256,base.worktopOrigin.recordedApproval.sha256);
        const [{sceneId}]=approved.review.proposals;
        await page.locator('#doorway-open-revision').click();
        await ready(sceneId);
        const scene=await call('read',{id:sceneId});
        assert.equal(xOf(scene),x);
        assert.deepEqual(scene.worktopOrigin,base.worktopOrigin);
        assert.deepEqual(scene.worktopLocalApproval,{...approved.approval,missionId:pending.id});
        assert.deepEqual(await call('read',{id:base.id}),base);
        await count(2);
        return scene;
    }
    async function exportPackage(sceneId,name,viaUI=false) {
        const data=await call('worktop-revision-export',{id:sceneId});
        const file=path.join(output,name);
        if(viaUI){
            await page.locator('#worktop-origin-export').click();
            const prefix='Saved verified recipient revision to ';
            await wait('#worktop-revision-package-status',prefix);
            const saved=(await page.locator('#worktop-revision-package-status').textContent()).slice(prefix.length);
            assert.equal(await fs.readFile(saved,'utf8'),data.text);
        }
        await fs.writeFile(file,data.text);
        return {file,data:JSON.parse(data.text)};
    }
    function assertForwarding(base,forwarded,parent,scene) {
        assert.equal(forwarded.format,'fraynix.worktop-recipient-revision-v2');
        assert.equal(reseal(forwarded).sha256,forwarded.sha256);
        assert.deepEqual(forwarded.original,base.original);
        assert.deepEqual(forwarded.revisions.slice(0,-1),base.revisions);
        assert.deepEqual(forwarded.checkouts,[...(base.checkouts||[]),
            {afterStep:base.revisions.length,packageSha256:base.sha256}]);
        assert.equal(forwarded.revisions.at(-1).parentId,parent.id);
        assert.equal(forwarded.revisions.at(-1).parentSha256,parent.sourceSha256);
        assert.equal(forwarded.revisions.at(-1).approval.sha256,scene.worktopLocalApproval.sha256);
    }

    await fs.mkdir(output,{recursive:true});
    try {
        await open(recipient);
        await assert.rejects(copy(firstPackage.sha256),/Replay a forwarded worktop package/);
        await page.locator('#workspace-tools-open').click();
        await page.locator('#workspace-tool-search').fill('forwarded worktop');
        const discovered=page.locator('.workspace-tool[data-capability=worktop-handoffs]');
        await discovered.waitFor();
        await capture('forwarded-copy-workspace-tools.png','#workspace-tools');
        await discovered.click();
        const originalReport=await reviewFile(sample,2);
        await assert.rejects(copy('0'.repeat(64)),/saved worktop revision package changed/);
        const root=await copyScene(firstPackage,originalReport,2.40);
        assert.deepEqual(await copy(firstPackage.sha256),root);
        await assert.rejects(call('worktop-revision-export',{id:root.id}),/Open a locally approved worktop revision/);
        const pending=await startEdit(2.43,root);
        await assert.rejects(approve(pending,root.worktopOrigin.recordedApproval.sha256),/Approve an exact option/);
        await capture('forwarded-copy-local-review.png','#human-scale-revision');

        await close();
        const evidence=path.join(recipient,'spatial','worktop-revision-replay','sources',firstPackage.sha256+'.json');
        const protectedBytes=await fs.readFile(evidence);
        const damaged=JSON.parse(protectedBytes);
        damaged.data.revisions.pop();
        await fs.writeFile(evidence,JSON.stringify(damaged));
        await open(recipient);
        await assert.rejects(approve(pending,pending.review.proposals[0].proposal.sha256),/forwarded worktop package is unavailable or changed/);
        await count(1);
        await close();
        await fs.writeFile(evidence,protectedBytes);
        await open(recipient);
        await send('Resume worktop mission');
        await wait('#doorway-status','1 verified proposal.');
        assert.deepEqual(await latest(),pending);
        const first=await approveAndOpen(root,pending,2.43);
        await page.locator('#worktop-origin-recheck').click();
        await wait('#worktop-revision-package-status',firstPackage.sha256.slice(0,12));
        assert.deepEqual(await savedOrigin(first.id),originalReport);
        await capture('forwarded-copy-approved-evidence.png','#worktop-origin');
        const handoff=await exportPackage(first.id,'first-forwarded.fraynix-worktop-revision.json',true);
        assertForwarding(firstPackage,handoff.data,root,first);

        await open(nextRecipient);
        await send('Could you open the worktop handoffs?');
        const firstReport=await reviewFile(handoff.file,3);
        const secondRoot=await copyScene(handoff.data,firstReport,2.43);
        const next=await startEdit(2.42,secondRoot);
        await assert.rejects(approve(next,first.worktopLocalApproval.sha256),/Approve an exact option/);
        const second=await approveAndOpen(secondRoot,next,2.42);
        const onward=await exportPackage(second.id,'workshop-forwarded-twice.fraynix-worktop-revision.json',true);
        assertForwarding(handoff.data,onward.data,secondRoot,second);

        await open(observer);
        await send('Open worktop handoffs.');
        const finalReport=await reviewFile(onward.file,4);
        assert.equal(finalReport.finalSceneId,second.id);
        assert.equal(finalReport.finalSourceSha256,second.sourceSha256);
        assert.deepEqual(finalReport.revisions.filter(step=>step.checkout).map(step=>step.checkout),onward.data.checkouts);
        assert.deepEqual(finalReport.revisions.map(step=>step.recordedApproval),onward.data.revisions.map(step=>step.approval));
        assert.equal(finalReport.revisions.at(-1).measured.status,'clear');
        await count(0);
        const wrong=reseal({...onward.data,checkouts:[{...onward.data.checkouts[0],packageSha256:'0'.repeat(64)},onward.data.checkouts[1]]});
        await assert.rejects(replay(wrong),/checkout differs from its verified forwarded package/);
        const missing=reseal({...onward.data,checkouts:onward.data.checkouts.slice(1)});
        await assert.rejects(replay(missing),/starts from a different worktop scene/);

        await open(observer);
        await send('Please replay saved worktop revision package.');
        await wait('#worktop-revision-package-status','Native replay matched the original and 4 local approvals');
        assert.deepEqual(await replay(),finalReport);
        assert.deepEqual(await latest(),{});
        await count(0);
        await capture('forwarded-copy-clean-replay.png','#worktop-revision-package');
        assert.deepEqual(errors,[]);
        await fs.writeFile(path.join(output,'forwarded-copy-result.json'),JSON.stringify({
            offline:true, toolsDiscovery:true, restartedRecipient:true, restartedObserver:true,
            forwardedCopies:[root.id,secondRoot.id], freshApprovals:[first.worktopLocalApproval,second.worktopLocalApproval],
            refused:['stale copy choice','upstream approval reuse','damaged pinned package','changed checkout digest','missing checkout'],
            finalReport
        },null,2)+'\n');
        console.log('Two forwarded copies earned fresh approvals; the complete chain replayed after offline restart.');
    } finally {
        await close();
        await Promise.all(folders.map(folder=>fs.rm(folder,{recursive:true,force:true})));
    }
}

main().catch(error=>{console.error(error);process.exitCode=1;});
