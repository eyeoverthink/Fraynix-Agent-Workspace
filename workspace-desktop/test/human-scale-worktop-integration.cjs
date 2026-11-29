'use strict';

const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const {launch} = require('./calibration-integration.cjs');

const blocker = 'human-study-worktop';
const close = (actual, expected) => assert(Math.abs(actual - expected) < 1e-5, `${actual} differs from ${expected}`);
const canonical = value => Array.isArray(value) ? '[' + value.map(canonical).join(',') + ']' :
    value && typeof value === 'object' ? '{' + Object.keys(value).sort()
        .map(key => JSON.stringify(key) + ':' + canonical(value[key])).join(',') + '}' : JSON.stringify(value);

async function main() {
    Object.assign(process.env, {FRAYNIX_UNIFIED_TEST:'1', FRAYNIX_WORKSPACE_NO_MODELS:'1', FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const output = path.resolve(process.argv[2] || 'build/human-scale-worktop');
    const sender = await fs.mkdtemp(path.join(os.tmpdir(), 'Fraynix worktop sender '));
    const recipient = await fs.mkdtemp(path.join(os.tmpdir(), 'Fraynix worktop recipient '));
    const flags = process.platform === 'linux' ? ['--no-sandbox','--disable-dev-shm-usage'] : [];
    const noPreview = process.env.FRAYNIX_HUMAN_SCALE_NO_PREVIEW === '1';
    const errors = [];
    let app, page, previewAvailable;
    await fs.mkdir(output, {recursive:true});
    const call = (route, args = {}) => app.evaluate((_, data) =>
        global.workspaceTest.api('/api/spatial/' + data.route, data.args), {route,args});
    const wait = (selector, message) => page.locator(selector).filter({hasText:message}).waitFor();
    const file = name => path.join(output, name);
    const record = (name, json) => fs.writeFile(file(name), JSON.stringify(json, null, 2) + '\n');

    async function open(directory) {
        if (app) await app.close();
        ({app,page} = await launch(directory, flags));
        if (noPreview) {
            await page.addInitScript(() => {
                const getContext = HTMLCanvasElement.prototype.getContext;
                HTMLCanvasElement.prototype.getContext = function(context, ...args) {
                    return ['webgl','webgl2','experimental-webgl'].includes(context) ? null : getContext.call(this,context,...args);
                };
            });
            await page.reload();
        }
        page.on('pageerror', error => errors.push(error.message));
        assert.equal((await app.evaluate(() => global.workspaceTest.network())).enabled, true);
        await page.locator('#goal').fill('Open Spatial.');
        await page.locator('#run').click();
        await page.locator('#human-scale-panel > summary').click();
    }

    async function capture(name, target = '#human-scale-revision') {
        await page.locator(target).evaluate(el => el.scrollIntoView({block:'start'}));
        const canvas = page.locator('#spatial-stage canvas');
        await canvas.or(page.getByText('The 3D preview is unavailable on this display.', {exact:false})).waitFor();
        previewAvailable = await canvas.isVisible();
        await page.evaluate(() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve))));
        await fs.writeFile(file(name), Buffer.from(await app.evaluate(() => global.workspaceTest.capture()), 'base64'));
    }

    async function reviewScene(id) {
        const select = page.locator('#spatial-scenes');
        await select.locator('option[value="' + id + '"]').waitFor({state:'attached'});
        await select.selectOption(id);
        await page.waitForFunction(id => {
            const select = document.getElementById('spatial-scenes');
            return select.value === id && !select.disabled;
        }, id);
        const panel = page.locator('#human-scale-revision');
        if (!(await panel.evaluate(el => el.open))) await panel.locator('summary').click();
    }

    async function build(inPath, name) {
        const form = page.locator('#human-scale-form');
        const scenes = page.locator('#spatial-scenes');
        const previous = await scenes.inputValue();
        await form.locator('[name=pose]').selectOption('arms-out');
        await form.locator('[name=worktopInPath]').setChecked(inPath);
        await form.getByRole('button',{name:'Build scene and check clearance'}).click();
        await page.waitForFunction(id => {
            const select = document.getElementById('spatial-scenes');
            return select.value && select.value !== id && !select.disabled;
        }, previous);
        await wait('#human-scale-report','Passage blocked');
        const id = await scenes.inputValue();
        const saved = await call('read',{id});
        const bundle = await call('human-scale-export',{id});
        await fs.writeFile(file(name),bundle.text);
        return {id, saved, bundle:JSON.parse(bundle.text)};
    }

    try {
        await open(sender);
        const blocked = await build(true,'worktop-handoff.json');
        assert.deepEqual(blocked.bundle.expected.nativeBlockers,['human-study-left','human-study-right',blocker]);
        close(blocked.bundle.expected.sideClearanceM,-.44);
        await capture('worktop-scene.png','#human-scale-panel');
        const control = await build(false,'clear-handoff.json');
        assert.deepEqual(control.bundle.expected.nativeBlockers,['human-study-left','human-study-right']);
        const baseline = JSON.parse(blocked.saved.sourceText);
        const reference = JSON.parse(control.saved.sourceText);
        for (const item of baseline.objects) {
            const other = reference.objects.find(obj => obj.sourceId === item.sourceId);
            if ([blocker, 'human-study-pedestal','human-study-toolbox'].includes(item.sourceId)) {
                assert.notDeepEqual(item.position,other.position);
                item.position = other.position;
            }
        }
        baseline.title = reference.title;
        assert.deepEqual(baseline, reference);

        await open(recipient);
        await page.locator('#human-scale-import').setInputFiles(file('worktop-handoff.json'));
        await wait('#human-scale-handoff-status','Native replay matched the handoff');
        const imported = await page.locator('#spatial-scenes').inputValue();
        await page.locator('#human-scale-revision > summary').click();
        const exportPath = file('blocked-2.00m-proposal.json');
        await page.locator('#doorway-width').fill('2.00');
        await page.locator('#doorway-propose button').click();
        const prefix = 'Saved doorway proposal to ';
        await wait('#doorway-status',prefix);
        const savedPath = (await page.locator('#doorway-status').textContent()).slice(prefix.length);
        const firstText = await fs.readFile(savedPath,'utf8');
        await fs.writeFile(exportPath,firstText);
        const first = JSON.parse(firstText);
        const second = await call('human-scale-revision-offer',{id:imported,widthM:2.35});
        await fs.writeFile(file('blocked-2.35m-proposal.json'),second.download.text);
        for (const [width, measurement] of [[2,first.measured],[2.35,second.after]]) {
            close(measurement.openingWidthM,width);
            close(measurement.sideClearanceM,(width-1.76)/2);
            close(measurement.headClearanceM,.29);
            assert.equal(measurement.status,'blocked');
            assert.deepEqual(measurement.nativeBlockers,[blocker]);
        }
        const clear = await call('human-scale-import',{text:JSON.stringify(control.bundle)});
        const valid = await call('human-scale-revision-offer',{id:clear.sceneId,widthM:2});
        await fs.writeFile(file('clear-2.00m-proposal.json'),valid.download.text);
        assert.equal(valid.after.status,'clear');
        assert.deepEqual(valid.after.nativeBlockers,[]);
        close(valid.after.sideClearanceM,first.measured.sideClearanceM);
        close(valid.after.headClearanceM,first.measured.headClearanceM);

        await open(sender);
        await reviewScene(blocked.id);
        const stage = (id,text) => call('human-scale-revision-import',{id,text});
        const review = id => call('human-scale-revision-review',{id});
        const approve = (id,sha256) => call('human-scale-revision-approve',{id,sha256});
        const forged = {...first, measured:{...first.measured, nativeBlockers:[], status:'clear'}};
        delete forged.sha256;
        forged.sha256=createHash('sha256').update(canonical(forged)).digest('hex');
        await assert.rejects(stage(blocked.id,JSON.stringify(forged)),/fresh native replay differs/i);
        await assert.rejects(stage(control.id,firstText),/another handoff or scene/i);
        await page.locator('#doorway-proposal-file').setInputFiles(exportPath);
        await wait('#doorway-status','1 verified proposal.');
        await stage(blocked.id,second.download.text);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','2 verified proposals. The worktop blocks all alternatives.');
        assert.equal(await page.locator('#doorway-approve').isDisabled(),true);
        assert.equal(await page.locator('#doorway-comparison input[type=radio]').count(),0);
        assert.equal(await page.locator('#doorway-comparison tr').count(),3);
        const refused = await review(blocked.id);
        assert.deepEqual(refused.proposals.map(row => row.status),['pending','pending']);
        assert(refused.proposals.every(row => row.approvalBlock && !row.sceneId));
        for (const row of refused.proposals)
            await assert.rejects(approve(blocked.id,row.proposal.sha256),/Worktop still blocks the tested path/);
        assert.equal((await call('list')).scenes.length,2);
        await record('worktop-review.json',refused);
        await capture('worktop-comparison.png');

        await open(sender);
        await reviewScene(blocked.id);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','2 verified proposals. The worktop blocks all alternatives.');
        assert.deepEqual(await review(blocked.id),refused);
        assert.equal(await page.locator('#doorway-approve').isDisabled(),true);
        await assert.rejects(approve(blocked.id,first.sha256),/Worktop still blocks the tested path/);
        await capture('worktop-after-restart.png');
        await reviewScene(control.id);
        await stage(control.id,valid.download.text);
        await assert.rejects(approve(control.id,first.sha256),/exact retained doorway proposal/);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','Select one to approve.');
        assert.equal(await page.locator('#doorway-approve').isDisabled(),true);
        await page.getByRole('radio',{name:'Select 2.00 m proposal',exact:true}).check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Saved a separate doorway revision.');
        const approved = await review(control.id);
        const revision = approved.proposals[0];
        assert.equal(revision.status,'approved');
        assert.equal(revision.proposal.sha256,valid.proposal.sha256);
        assert.deepEqual(await approve(control.id,revision.proposal.sha256),approved);
        assert.equal((await call('list')).scenes.length,3);
        await record('clear-approved-review.json',approved);
        await capture('clear-approval.png');

        await open(sender);
        assert.deepEqual(await review(blocked.id),refused);
        assert.deepEqual(await review(control.id),approved);
        assert.deepEqual(await call('read',{id:blocked.id}),blocked.saved);
        assert.deepEqual(await call('read',{id:control.id}),control.saved);
        const replay = await call('human-scale-recheck',{id:revision.sceneId});
        assert.equal(replay.status,'clear');
        assert.deepEqual(replay.nativeBlockers,[]);
        close(replay.sideClearanceM,.12);
        const child = await call('read',{id:revision.sceneId});
        assert.deepEqual(child.humanScaleRevision,valid.proposal);
        for (const id of [blocker,'human-study-pedestal','human-study-toolbox','human-reference']) {
            const body = scene => JSON.parse(scene.sourceText).objects.find(item => item.sourceId === id);
            assert.deepEqual(body(child),body(control.saved));
        }
        assert.deepEqual(errors,[]);
        if (noPreview) assert.equal(previewAvailable,false);
        const result = {passed:true, platform:process.platform, previewAvailable,
            sameDoorGeometry:true, originalsUnchanged:true, forgedClearanceRefused:true, exactApproval:true,
            blockedOfflineReplay:true, approvedOfflineReplay:true, savedRevisions:1,
            original:blocked.bundle.expected, blockedReports:refused.proposals.map(row=>row.after),
            clearReport:revision.after};
        await record('worktop-result.json',result);
        console.log(JSON.stringify(result));
    } catch (error) {
        if (page && !page.isClosed()) await fs.writeFile(file('failure.txt'),await page.locator('body').innerText());
        throw error;
    } finally {
        await app?.close().catch(()=>{});
        await fs.rm(sender,{recursive:true,force:true});
        await fs.rm(recipient,{recursive:true,force:true});
    }
}

main().catch(error=>{console.error(error);process.exitCode=1;});
