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
const sha=value=>createHash('sha256').update(value).digest('hex');
const canonical=value=>Array.isArray(value)?'['+value.map(canonical).join(',')+']':
    value && typeof value==='object'?'{' + Object.keys(value).sort()
        .map(key=>JSON.stringify(key)+':'+canonical(value[key])).join(',')+'}':JSON.stringify(value);
const resave=value=>JSON.stringify({...value,sha256:sha(canonical(
    Object.fromEntries(Object.entries(value).filter(([key])=>key!=='sha256'))))});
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
    const recipient=await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix handoff recipient '));
    await fs.mkdir(output,{recursive:true});
    const flags=process.platform==='linux'?['--no-sandbox','--disable-dev-shm-usage']:[];
    const noPreview=process.env.FRAYNIX_HUMAN_SCALE_NO_PREVIEW==='1';
    const errors=[];
    let app,page;
    let previewAvailable;
    const api=(route,args={})=>app.evaluate((_,value)=>global.workspaceTest.api('/api/spatial/'+value.route,value.args),
        {route,args});
    const report=()=>page.locator('#human-scale-report');
    const check=async text=>report().filter({hasText:text}).waitFor({timeout:20000});

    async function open(directory=project) {
        ({app,page}=await launch(directory,flags));
        if (noPreview) {
            await page.addInitScript(()=>{
                const getContext=HTMLCanvasElement.prototype.getContext;
                HTMLCanvasElement.prototype.getContext=function(context,...args) {
                    if (context==='webgl'||context==='webgl2'||context==='experimental-webgl') return null;
                    return getContext.call(this,context,...args);
                };
            });
            await page.reload();
        }
        page.on('pageerror',error=>errors.push(error.message));
        assert.equal((await app.evaluate(()=>global.workspaceTest.network())).enabled,true);
        await page.locator('#goal').fill('Open Spatial.');
        await page.locator('#run').click();
        await page.locator('#human-scale-panel > summary').click();
    }

    async function capture(name,section='#human-scale-panel') {
        await page.locator(section).evaluate(node=>node.scrollIntoView({block:'start'}));
        const canvas=page.locator('#spatial-stage canvas');
        const fallback=page.locator('#spatial-stage').getByText(
            'The 3D preview is unavailable on this display. Spatial scenes, measurements and exports are available.',
            {exact:true});
        await canvas.or(fallback).waitFor();
        previewAvailable=await canvas.isVisible();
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
        const bundleFile=path.join(output,'sender.fraynix-human-scale.json');
        const sendStatus=page.locator('#human-scale-handoff-status');
        await capture('sender-handoff');
        await page.locator('#human-scale-export').click();
        const savedPrefix='Saved scene and measurements to ';
        await sendStatus.filter({hasText:savedPrefix}).waitFor();
        const exportedBytes=await fs.readFile((await sendStatus.textContent()).slice(savedPrefix.length));
        const bundle=JSON.parse(exportedBytes);
        assert.equal(bundle.sourceSceneId,arms.scene.id);
        assert.equal(bundle.sourceSha256,sha(bundle.sceneText));
        assert.equal(bundle.sceneText,arms.scene.sourceText);
        assert.equal(bundle.expected.status,'blocked');
        assert.equal(sha(canonical(Object.fromEntries(Object.entries(bundle).filter(([key])=>key!=='sha256')))),bundle.sha256);
        await fs.writeFile(bundleFile,exportedBytes);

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

        await app.close();
        app=null;
        await open(recipient);
        assert.deepEqual((await api('list')).scenes,[]);
        const fileInput=page.locator('#human-scale-import');
        const status=page.locator('#human-scale-handoff-status');
        const attempt=text=>api('human-scale-import',{text});
        await assert.rejects(attempt(JSON.stringify({...bundle,sceneText:bundle.sceneText+' '})),/checksum differs/);
        await assert.rejects(attempt(JSON.stringify({...bundle,expected:{...bundle.expected,status:'clear'}})),/checksum differs/);
        await assert.rejects(attempt(resave({...bundle,expected:{...bundle.expected,nativeBlockers:[]}})),/native replay differs/i);
        await assert.rejects(attempt(resave({...bundle,expected:{...bundle.expected,headClearanceM:.09}})),/native replay differs/i);
        const widenedSource=JSON.parse(bundle.sceneText);
        object(widenedSource,'human-study-left').position[0]=-1.2;
        object(widenedSource,'human-study-right').position[0]=1.2;
        object(widenedSource,'human-study-header').size[0]=2.8;
        const widenedText=JSON.stringify(widenedSource);
        await assert.rejects(attempt(resave({...bundle,sceneText:widenedText,sourceSha256:sha(widenedText)})),
            /native replay differs/i);
        const unbounded=JSON.stringify(bundle).replace(/"sideClearanceM":-?[0-9.]+/,'"sideClearanceM":1e-41');
        await assert.rejects(attempt(unbounded),/invalid measurement number/);
        assert.deepEqual((await api('list')).scenes,[]);
        await fileInput.setInputFiles(bundleFile);
        await status.filter({hasText:'Native replay matched the handoff'}).waitFor();
        const recipientId=await page.locator('#spatial-scenes').inputValue();
        assert.notEqual(recipientId,bundle.sourceSceneId);
        const read=await api('read',{id:recipientId});
        assert.equal(read.sourceText,bundle.sceneText);
        assert.equal(read.humanScaleHandoff.sha256,bundle.sha256);
        assert.deepEqual(summary(await api('human-scale-recheck',{id:recipientId})),summary(arms.proof));
        assert.equal((await attempt(exportedBytes.toString('utf8'))).sceneId,recipientId);
        assert.equal((await api('list')).scenes.length,1);
        await capture('recipient-replay');

        const published=path.join(__dirname,'fixtures','human-scale-windows.fraynix-human-scale.json');
        const fixture=await fs.readFile(published,'utf8');
        const windows=JSON.parse(fixture);
        const checked=await attempt(fixture);
        assert.equal(checked.report.status,'blocked');
        assert.deepEqual(checked.report.nativeBlockers,['human-study-left','human-study-right']);
        close(checked.report.sideClearanceM,-.44);
        const windowsFixtureReplay={handoffSha256:windows.sha256,recipientSceneId:checked.sceneId};

        await app.close();
        app=null;
        await open(recipient);
        const previous=page.locator('#spatial-scenes');
        await page.waitForFunction(()=>{
            const scenes=document.getElementById('spatial-scenes');
            return scenes.options.length===2 && !scenes.disabled;
        });
        if (await previous.inputValue()!==recipientId) await select(recipientId);
        else await page.locator('#human-scale-recheck').click();
        const exactMatch='Native replay matched the handoff · '+bundle.sha256.slice(0,12);
        await page.locator('#human-scale-handoff-status').filter({hasText:exactMatch}).waitFor();
        assert.equal(await previous.inputValue(),recipientId);
        await check('Passage blocked');
        const stable=await api('read',{id:recipientId});
        assert.equal(stable.humanScaleHandoff.sha256,bundle.sha256);
        assert.deepEqual(summary(await api('human-scale-recheck',{id:recipientId})),summary(arms.proof));
        await capture('recipient-restart');
        await previous.selectOption(checked.sceneId);
        const alternate='Saved handoff · '+windows.sha256.slice(0,12);
        await page.locator('#human-scale-handoff-status').filter({hasText:alternate}).waitFor();
        // Queue a scene change and export in the same turn to prove binding follows the selection.
        await page.evaluate(id=>{
            const scenes=document.getElementById('spatial-scenes');
            scenes.value=id;
            scenes.dispatchEvent(new Event('change',{bubbles:true}));
            document.getElementById('human-scale-receipt').click();
        },recipientId);
        const receiptPrefix='Saved replay receipt to ';
        const receiptStatus=page.locator('#human-scale-handoff-status');
        await receiptStatus.filter({hasText:receiptPrefix}).waitFor();
        const receiptBytes=await fs.readFile((await receiptStatus.textContent()).slice(receiptPrefix.length));
        const receipt=JSON.parse(receiptBytes);
        assert.equal(receipt.handoffSha256,bundle.sha256);
        assert.equal(receipt.recipientSceneId,recipientId);
        assert.equal(receipt.sourceSceneId,bundle.sourceSceneId);
        assert.equal(receipt.sourceSha256,bundle.sourceSha256);
        assert.deepEqual(receipt.measured,bundle.expected);
        assert.equal(sha(canonical(Object.fromEntries(Object.entries(receipt).filter(([key])=>key!=='sha256')))),receipt.sha256);
        assert.deepEqual(await api('human-scale-export',{id:recipientId}),{
            text:exportedBytes.toString('utf8'),fileSha256:sha(exportedBytes),recordSha256:bundle.sha256
        });
        await fs.writeFile(path.join(output,'recipient.fraynix-human-replay.json'),receiptBytes);

        const foreign=await api('human-scale-receipt',{id:checked.sceneId});
        const second=await api('human-scale-receipt',{id:recipientId});
        const secondReceipt=JSON.parse(second.text);
        assert.notEqual(secondReceipt.sha256,receipt.sha256);
        assert.equal(secondReceipt.handoffSha256,bundle.sha256);
        await assert.rejects(api('human-scale-return',{id:recipientId,text:second.text}),/original sender scene/);
        await assert.rejects(api('human-scale-revision-offer',{id:recipientId,widthM:.88}),/different doorway width/);
        await assert.rejects(api('human-scale-revision-offer',{id:recipientId,widthM:2.7}),/widthM/);
        const shorter=await api('human-scale-revision-offer',{id:recipientId,widthM:1.70});
        assert.equal(shorter.after.status,'blocked');
        close(shorter.after.sideClearanceM,-.03);
        const alternateOffer=await api('human-scale-revision-offer',{id:recipientId,widthM:1.90});
        assert.equal(alternateOffer.after.status,'clear');
        close(alternateOffer.after.sideClearanceM,.07);
        await fs.writeFile(path.join(output,'recipient-doorway-1.70.json'),shorter.download.text);
        await fs.writeFile(path.join(output,'recipient-doorway-1.90.json'),alternateOffer.download.text);
        await page.locator('#human-scale-revision > summary').click();
        assert.equal(await page.locator('#doorway-sender').isVisible(),false);
        await page.locator('#doorway-width').fill('2.00');
        await page.getByRole('button',{name:'Test and export proposal',exact:true}).click();
        const proposalPrefix='Saved doorway proposal to ';
        const offer=page.locator('#doorway-status').filter({hasText:proposalPrefix});
        await offer.waitFor();
        const proposalBytes=await fs.readFile((await offer.textContent()).slice(proposalPrefix.length));
        const proposal=JSON.parse(proposalBytes);
        assert.equal(proposal.handoffSha256,bundle.sha256);
        assert.equal(proposal.measured.status,'clear');
        close(proposal.measured.sideClearanceM,.12);
        close(proposal.measured.headClearanceM,.29);
        assert.deepEqual(proposal.measured.nativeBlockers,[]);
        assert.equal((await api('list')).scenes.length,2);
        const proposalPath=path.join(output,'recipient-doorway-proposal.json');
        await fs.writeFile(proposalPath,proposalBytes);
        // Frame the actual comparison without exposing the temporary export path in the capture.
        await app.close();
        app=null;
        await open(project);
        const senderSelect=page.locator('#spatial-scenes');
        await senderSelect.locator('option[value="'+arms.scene.id+'"]').waitFor({state:'attached'});
        await senderSelect.selectOption(arms.scene.id);
        const returns=page.locator('#human-scale-returns');
        await returns.locator('summary').click();
        const returnedStatus=page.locator('#human-scale-return-status');
        const returnedFile=page.locator('#human-scale-return-import');
        const senderImport=text=>api('human-scale-return',{id:arms.scene.id,text});
        const history=()=>api('human-scale-return-history',{id:arms.scene.id});
        const waitReturn=text=>returnedStatus.filter({hasText:text}).waitFor();
        assert.deepEqual((await history()).returns,[]);
        await assert.rejects(senderImport(foreign.text),/different sender handoff or recipient scene/);
        await assert.rejects(senderImport(JSON.stringify({...receipt,measured:{...receipt.measured,status:'clear'}})),
            /receipt checksum differs/);
        await assert.rejects(senderImport(resave({...receipt,measured:{...receipt.measured,nativeBlockers:[]}})),
            /returned measurements differ/i);
        await assert.rejects(senderImport(resave({...receipt,recipientSceneId:arms.scene.id})),
            /different sender handoff or recipient scene/);
        await assert.rejects(api('human-scale-return',{id:standing.scene.id,text:receiptBytes.toString('utf8')}),
            /different sender handoff or recipient scene/);
        assert.deepEqual((await history()).returns,[]);
        const originalScene=await api('read',{id:arms.scene.id});

        const returnedPath=path.join(output,'recipient.fraynix-human-replay.json');
        await returnedFile.setInputFiles(returnedPath);
        await waitReturn('Return verified and saved · 1 saved');
        await capture('sender-first-return');
        await returnedFile.setInputFiles(returnedPath);
        await waitReturn('Receipt already recorded · 1 saved');
        assert.deepEqual((await history()).returns.map(row=>row.receipt.sha256),[receipt.sha256]);
        assert.equal((await senderImport(JSON.stringify(receipt,null,2))).duplicate,true);

        const secondPath=path.join(output,'recipient-second.fraynix-human-replay.json');
        await fs.writeFile(secondPath,second.text);
        await returnedFile.setInputFiles(secondPath);
        await waitReturn('Return verified and saved · 2 saved');
        const accepted=await history();
        assert.equal(accepted.handoffSha256,bundle.sha256);
        assert.deepEqual(accepted.returns.map(row=>row.receipt),[receipt,secondReceipt]);
        assert.deepEqual(await api('read',{id:arms.scene.id}),originalScene);
        await app.close();
        app=null;

        await open(project);
        const restored=page.locator('#spatial-scenes');
        await restored.locator('option[value="'+arms.scene.id+'"]').waitFor({state:'attached'});
        await restored.selectOption(arms.scene.id);
        await page.locator('#human-scale-returns summary').click();
        await page.locator('#human-scale-return-review').click();
        await page.locator('#human-scale-return-status').filter({hasText:'Saved returns rechecked · 2 saved'}).waitFor();
        assert.deepEqual(await history(),accepted);
        const entries=page.locator('#human-scale-return-records li');
        assert.equal(await entries.count(),2);
        assert((await entries.first().textContent()).includes(secondReceipt.environment.os));
        assert((await entries.first().textContent()).includes('Side -44.0 cm'));
        await capture('sender-returns-restart');
        await fs.writeFile(path.join(output,'sender-return-history.json'),JSON.stringify(accepted,null,2)+'\n');

        const stored=path.join(project,'spatial','human-scale-returns',arms.scene.id+'.json');
        const originalLedger=await fs.readFile(stored,'utf8');
        const ledger=JSON.parse(originalLedger);
        ledger.data.returns[0].receipt=JSON.parse(resave({...receipt,measured:{...receipt.measured,headClearanceM:.1}}));
        await fs.writeFile(stored,JSON.stringify(ledger));
        await assert.rejects(history(),/checkpoint integrity mismatch/i);
        ledger.sha256=sha(canonical(ledger.data));
        await fs.writeFile(stored,JSON.stringify(ledger));
        await assert.rejects(history(),/returned measurements differ/i);
        await fs.writeFile(stored,originalLedger);
        assert.deepEqual(await history(),accepted);

        const senderId=arms.scene.id;
        const sendApproval=sha256=>api('human-scale-revision-approve',{id:senderId,sha256});
        const stageRevision=text=>api('human-scale-revision-import',{id:senderId,text});
        const readRevision=()=>api('human-scale-revision-review',{id:senderId});
        assert.deepEqual(await readRevision(),{status:'empty',proposals:[]});
        await assert.rejects(sendApproval(proposal.sha256),/Import and review/);
        await assert.rejects(api('human-scale-revision-offer',{id:senderId,widthM:2}),/verified recipient handoff/);
        await assert.rejects(api('human-scale-revision-import',{id:standing.scene.id,text:proposalBytes.toString('utf8')}),
            /another handoff or scene/);
        await assert.rejects(stageRevision(JSON.stringify({...proposal,widthM:2.1})),/checksum differs/);
        await assert.rejects(stageRevision(resave({...proposal,measured:{...proposal.measured,sideClearanceM:.11}})),
            /fresh native replay differs/i);
        await assert.rejects(stageRevision(resave({...proposal,revisedSourceSha256:'f'.repeat(64)})),
            /fresh native replay differs/i);
        await assert.rejects(stageRevision(resave({...proposal,edits:['change the floor']})),/Unsupported spatial field/);
        assert.deepEqual(await readRevision(),{status:'empty',proposals:[]});
        const sceneCount=(await api('list')).scenes.length;
        const proposalFile=path.join(project,'spatial','human-scale-reviews',senderId+'.json');
        const checkpoint=data=>JSON.stringify({format:'java-agent-042-v1',sha256:sha(canonical(data)),data});
        const legacy=checkpoint(shorter.proposal);
        await fs.mkdir(path.dirname(proposalFile),{recursive:true});
        await fs.writeFile(proposalFile,legacy);
        const first=await readRevision();
        assert.equal(first.status,'pending');
        assert.deepEqual(first.proposals.map(row=>row.proposal),[shorter.proposal]);
        assert.equal(await fs.readFile(proposalFile,'utf8'),legacy);
        const stageResult=await stageRevision(alternateOffer.download.text);
        assert.equal(stageResult.duplicate,false);
        assert.equal(stageResult.proposals.length,2);

        await page.locator('#human-scale-revision > summary').click();
        await page.locator('#doorway-proposal-file').setInputFiles(proposalPath);
        await page.locator('#doorway-status').filter({hasText:'3 verified proposals. Select one to approve.'}).waitFor();
        const pending=await readRevision();
        assert.equal(pending.status,'pending');
        assert.equal(pending.before.status,'blocked');
        assert.deepEqual(pending.before.nativeBlockers,['human-study-left','human-study-right']);
        const candidates=[shorter.proposal,alternateOffer.proposal,proposal];
        assert.deepEqual(pending.proposals.map(row=>row.proposal),candidates);
        assert.deepEqual(pending.proposals.map(row=>row.after),candidates.map(item=>item.measured));
        assert.deepEqual(pending.proposals.map(row=>row.status),['pending','pending','pending']);
        assert.equal(await page.locator('#doorway-comparison tr').count(),4);
        assert.equal(await page.locator('#doorway-approve').isDisabled(),true);
        assert.equal(await page.locator('#doorway-comparison input:checked').count(),0);
        const storedProposals=await fs.readFile(proposalFile,'utf8');
        assert.equal(JSON.parse(storedProposals).data.format,'fraynix.human-scale-review-v1');
        assert.equal((await stageRevision(JSON.stringify(alternateOffer.proposal,null,2))).duplicate,true);
        assert.equal(await fs.readFile(proposalFile,'utf8'),storedProposals);
        await assert.rejects(sendApproval('e'.repeat(64)),/Approve an exact retained doorway proposal/);
        const forged=JSON.parse(storedProposals);
        forged.data.proposals[1]=JSON.parse(resave({...alternateOffer.proposal,
            measured:{...alternateOffer.proposal.measured,sideClearanceM:.08}}));
        await fs.writeFile(proposalFile,JSON.stringify(forged));
        await assert.rejects(readRevision(),/checkpoint integrity mismatch/i);
        await fs.writeFile(proposalFile,checkpoint(forged.data));
        await assert.rejects(readRevision(),/fresh native replay differs/i);
        await fs.writeFile(proposalFile,storedProposals);
        assert.equal((await api('list')).scenes.length,sceneCount);
        assert.equal(await page.locator('#doorway-propose').isVisible(),false);
        await capture('sender-revision-pending','#human-scale-revision');
        await fs.writeFile(path.join(output,'pending-doorway-review.json'),JSON.stringify(pending,null,2)+'\n');
        await app.close();
        app=null;

        await open(project);
        const central=page.locator('#spatial-scenes');
        await central.locator('option[value="'+senderId+'"]').waitFor({state:'attached'});
        await central.selectOption(senderId);
        await page.locator('#human-scale-revision > summary').click();
        await page.locator('#doorway-recheck').click();
        await page.locator('#doorway-status').filter({hasText:'3 verified proposals. Select one to approve.'}).waitFor();
        assert.deepEqual(await readRevision(),pending);
        assert.equal(await page.locator('#doorway-approve').isDisabled(),true);
        const chooseWidth=width=>page.getByRole('radio',{name:'Select '+width+' m proposal',exact:true});
        await chooseWidth('1.90').check();
        assert.equal(await page.locator('#doorway-approve').isEnabled(),true);
        await chooseWidth('2.00').check();
        assert.equal(await chooseWidth('1.90').isChecked(),false);
        await page.locator('#doorway-approve').click();
        await page.locator('#doorway-status').filter({hasText:'Saved a separate doorway revision'}).waitFor();
        const approved=await readRevision();
        const selected=approved.proposals.find(row=>row.status==='approved');
        const revisionId=selected.sceneId;
        assert.equal(selected.proposal.sha256,proposal.sha256);
        assert.equal(approved.status,'approved');
        assert.deepEqual(approved.proposals.map(row=>row.status),['not-chosen','not-chosen','approved']);
        assert(approved.proposals.slice(0,-1).every(row=>!row.sceneId));
        await assert.rejects(sendApproval(alternateOffer.proposal.sha256),/already has an approved doorway revision/);
        assert.notEqual(revisionId,senderId);
        assert.deepEqual(await sendApproval(proposal.sha256),approved);
        assert.equal((await api('list')).scenes.length,sceneCount+1);
        assert.deepEqual(await api('read',{id:senderId}),originalScene);
        const revised=await api('read',{id:revisionId});
        assert.equal(revised.sourceSha256,proposal.revisedSourceSha256);
        assert.deepEqual(revised.humanScaleRevision,proposal);
        const sourceBefore=JSON.parse(originalScene.sourceText);
        const sourceAfter=JSON.parse(revised.sourceText);
        const allowedChanges={
            'human-study-left':['position',-1.2],
            'human-study-right':['position',1.2],
            'human-study-header':['size',2.8],
        };
        const afterBodies=sourceAfter.objects;
        sourceBefore.title=sourceAfter.title;
        for(const body of sourceBefore.objects) {
            const permitted=allowedChanges[body.sourceId];
            if (permitted) {
                const [field,expected]=permitted;
                const next=afterBodies.find(item=>item.sourceId===body.sourceId);
                close(next[field][0],expected);
                body[field][0]=next[field][0];
            }
        }
        assert.deepEqual(sourceAfter,sourceBefore);
        await capture('sender-revision-approved','#human-scale-revision');
        await page.locator('#doorway-open-revision').click();
        await central.locator('option[value="'+revisionId+'"]').waitFor({state:'attached'});
        await page.waitForFunction(id=>{
            const select=document.getElementById('spatial-scenes');
            return select.value===id&&!select.disabled;
        },revisionId);
        await page.locator('#human-scale-recheck').click();
        await check('Clear passage');
        await capture('sender-revision-scene');
        await app.close();
        app=null;

        await open(project);
        assert.deepEqual(await readRevision(),approved);
        await assert.rejects(sendApproval(shorter.proposal.sha256),/already has an approved doorway revision/);
        assert.equal((await api('list')).scenes.length,sceneCount+1);
        assert.deepEqual(await api('read',{id:revisionId}),revised);
        assert.deepEqual(await history(),accepted);
        assert.deepEqual(await api('human-scale-recheck',{id:revisionId}),{
            ...proposal.measured,sceneId:revisionId,sourceSha256:revised.sourceSha256,
            figureId:object(revised,'human-reference').id});

        assert.deepEqual(errors,[]);
        if (noPreview) assert.equal(previewAvailable,false);
        const handoff={senderSceneId:bundle.sourceSceneId,recipientSceneId:recipientId,
            handoffSha256:bundle.sha256,proofSha256:receipt.sha256,portableBytesSha256:sha(exportedBytes),
            replayReceiptBytesSha256:sha(receiptBytes),refusals:6,reopenedOffline:true,reissuedAfterImmediateSelection:true,duplicateUsesSameScene:true,windowsFixtureReplay};
        const returned={handoffSha256:accepted.handoffSha256,receipts:accepted.returns.length,
            receiptDigests:accepted.returns.map(row=>row.receipt.sha256),unchangedSource:true,
            wrongReturnRefusals:6,deduplicated:true,recheckedAfterRestart:true,tamperedLedgerRefused:true};
        const revision={proposalSha256:proposal.sha256,sourceSceneId:senderId,approvedSceneId:revisionId,
            sourceUnchanged:true,affectedObjects:Object.keys(allowedChanges),pendingAfterRestart:true,
            approvedAfterRestart:true,repeatedApprovalSameScene:true,refusals:14,before:approved.before,after:selected.after,
            proposalCount:approved.proposals.length,legacyRecovered:true,duplicateDidNotWrite:true,
            rehashedFalseMeasurementRefused:true,otherApprovalRefused:true,
            alternatives:approved.proposals.filter(row=>row.status==='not-chosen').map(row=>row.after)};
        await fs.writeFile(path.join(output,'approved-doorway-review.json'),JSON.stringify(approved,null,2)+'\n');
        const result={passed:true,platform:process.platform,offlineRestart:true,previewAvailable,handoff,returned,revision,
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
        await fs.rm(recipient,{recursive:true,force:true});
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
