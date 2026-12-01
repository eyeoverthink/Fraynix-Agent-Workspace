'use strict';

const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const {launch} = require('./calibration-integration.cjs');

const blocker = 'human-study-worktop';
const worktopParts = [blocker, 'human-study-pedestal','human-study-toolbox'];

// Outcomes in distance order: higher X, then lower X at each 10 cm increment.
// The exact placements below are tested separately from the automatic search.
const placements = [
    {key:'lower-x', title:'Lower X only', request:-1.85, obstacle:[-1.65,.26], target:-2.15,
        outcomes:['occupied','occupied','occupied','occupied','occupied','clear','occupied','clear','occupied','clear']},
    {key:'near-edge', title:'Near the right floor edge', request:2.17, obstacle:[2.02,.22], target:2.47,
        outcomes:['occupied','occupied','occupied','occupied','clear','occupied','floor','occupied','floor','occupied']},
    {key:'edge-inward', title:'Right floor edge forces an inward move', request:2.4, obstacle:[2.6,.22], target:2.1,
        outcomes:['floor','occupied','floor','occupied','floor','clear','floor','clear','floor','clear']},
    {key:'tie', title:'Equal-distance clear positions', request:1.95, obstacle:[1.95,.08], target:2.35,
        outcomes:['occupied','occupied','occupied','occupied','occupied','occupied','clear','clear','clear','clear']},
    {key:'limit', title:'Clear only at the search limit', request:-1.8, obstacle:[-1.65,.54], target:-2.3,
        outcomes:['occupied','occupied','occupied','occupied','occupied','occupied','occupied','occupied','occupied','clear']},
    {key:'no-route', title:'Clear placement still blocks the passage', request:1.5, obstacle:[1.56,.24], floorWidth:3.7,
        outcomes:['floor','occupied','floor','occupied','floor','occupied','floor','passage-blocked','floor','passage-blocked'],
        blockedBy:{1.1:[blocker],1:[blocker,'human-study-toolbox']}},
];

function reseal(proposal) {
    const copy = {...proposal};
    delete copy.sha256;
    return JSON.stringify({...copy,sha256:createHash('sha256').update(canonical(copy)).digest('hex')});
}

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
    const exportProposal = () => page.getByRole('button',{name:'Test and export proposal',exact:true}).click();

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

    async function importPlacementCases(sourceText, scenes = placements) {
        const cases = [];
        for (const fixture of scenes) {
            const source = JSON.parse(sourceText);
            const floor = source.objects.find(body=>body.sourceId==='floor');
            if (fixture.floorWidth) floor.size[0] = fixture.floorWidth;
            const top = source.objects.find(body=>body.sourceId===blocker);
            const [x,width] = fixture.obstacle;
            const pedestal = source.objects.find(body=>body.sourceId==='human-study-pedestal');
            source.objects.push({...pedestal, sourceId:'placement-obstacle', label:'Placement obstacle',
                position:[x,.525,top.position[2]],size:[width,1.05,pedestal.size[2]]});
            source.title = fixture.title;
            const original = await call('import',{text:JSON.stringify(source)});
            const handoff = await call('human-scale-export',{id:original.id});
            cases.push({...fixture, original, handoff:handoff.text,
                floorEdge:floor.position[0]+floor.size[0]/2,worktopHalfWidth:top.size[0]/2});
        }
        return cases;
    }

    async function checkPlacementCases(cases) {
        const refusal = {occupied:/intersects Placement obstacle/,floor:/floor footprint/};
        for (const fixture of cases) {
            const received = await call('human-scale-import',{text:fixture.handoff});
            const offer = (worktopXM,findAlternative = false) =>
                call('human-scale-revision-offer',{id:received.sceneId,widthM:2,worktopXM,findAlternative});
            await assert.rejects(offer(fixture.request),refusal.occupied,fixture.title);
            const checks = [];
            for (const [index,outcome] of fixture.outcomes.entries()) {
                const distance = (Math.floor(index/2)+1)/10;
                const x = Number((fixture.request+(index%2===0 ? distance : -distance)).toFixed(2));
                const evidence = {x,outcome};
                if (outcome in refusal) {
                    await assert.rejects(offer(x),refusal[outcome],fixture.title+' at '+x);
                } else {
                    const checked = await offer(x);
                    evidence.nativeBlockers = checked.after.nativeBlockers;
                    if (outcome==='clear') {
                        assert.equal(checked.after.status,'clear',fixture.title+' at '+x);
                        assert.deepEqual(evidence.nativeBlockers,[]);
                    } else {
                        assert.equal(checked.after.status,'blocked',fixture.title+' at '+x);
                        assert.deepEqual(evidence.nativeBlockers,fixture.blockedBy[x],fixture.title+' at '+x);
                    }
                }
                checks.push(evidence);
            }
            fixture.checks = checks;
            if (fixture.target===undefined) {
                await assert.rejects(offer(fixture.request,true),/No clear lateral alternative within 0.50 m after 10 checks/);
                continue;
            }
            const result = await offer(fixture.request,true);
            assert.equal(result.proposal.worktopXM,fixture.target,fixture.title);
            assert.equal(result.proposal.format,'fraynix.human-scale-revision-v3');
            assert.deepEqual(result.proposal.alternative,{requestedXM:fixture.request,occupiedBy:'placement-obstacle',
                occupiedLabel:'Placement obstacle',candidatesChecked:checks.findIndex(entry=>entry.outcome==='clear')+1});
            close(result.after.sideClearanceM,.12);
            close(result.after.headClearanceM,.29);
            fixture.result = result;
        }
    }

    async function exportComparison(fixture, singleSide, exhausted, clear) {
        const offer = (id, worktopXM, extra = {}) =>
            call('human-scale-revision-offer',{id,widthM:2,worktopXM,compareAlternatives:true,...extra});
        const single = await call('human-scale-import',{text:singleSide.handoff});
        const sole = await offer(single.sceneId,singleSide.request);
        assert.deepEqual(sole.proposals.map(entry=>entry.proposal.worktopXM),[singleSide.target]);
        assert(sole.comparison);
        assert.equal(JSON.parse(sole.download.text).proposals.length,1);
        fixture.single = {original:singleSide.original, offer:sole};
        await assert.rejects(offer(exhausted,1.85),/No clear lateral alternative within 0.50 m after 10 checks/);
        await assert.rejects(offer(clear,undefined),/Set a worktop target/);
        await assert.rejects(offer(clear,1.85,{findAlternative:true}),/either the nearest position or compare/);
        const exact = await offer(clear,1.85);
        assert(!exact.comparison);
        assert.equal(JSON.parse(exact.download.text).format,'fraynix.human-scale-revision-v2');
        assert.equal(exact.proposals[0].proposal.worktopXM,1.85);

        await fs.writeFile(file('comparison-handoff.json'),fixture.handoff);
        const recipient = await call('human-scale-import',{text:fixture.handoff});
        await page.locator('#human-scale-import').setInputFiles(file('comparison-handoff.json'));
        await wait('#human-scale-handoff-status','Native replay matched the handoff');
        await page.waitForFunction(id=>document.getElementById('spatial-scenes')?.value===id,recipient.sceneId);
        const panel = page.locator('#human-scale-revision');
        if (!(await panel.evaluate(el=>el.open))) await panel.locator('summary').click();
        await page.locator('#doorway-relocate').check();
        await page.locator('#doorway-width').fill('2.00');
        await page.locator('#doorway-worktop-x').fill('1.95');
        await page.locator('#doorway-compare').click();
        const prefix = 'Saved worktop comparison to ';
        await wait('#doorway-status',prefix);
        const saved = (await page.locator('#doorway-status').textContent()).slice(prefix.length);
        const text = await fs.readFile(saved,'utf8');
        await fs.writeFile(file('worktop-comparison.json'),text);
        const bundle = JSON.parse(text);
        assert.equal(bundle.format,'fraynix.human-scale-worktop-comparison-v1');
        assert.deepEqual(bundle.proposals.map(option=>option.worktopXM),[1.55,2.35]);
        for (const [index,option] of bundle.proposals.entries()) {
            assert.equal(option.format,'fraynix.human-scale-revision-v4');
            assert.deepEqual(option.alternative,{requestedXM:1.95,occupiedBy:'placement-obstacle',
                occupiedLabel:'Placement obstacle',candidatesChecked:4,floorMarginM:[.925,.125][index]});
            assert.equal(option.measured.status,'clear');
            assert.deepEqual(option.measured.nativeBlockers,[]);
            close(option.measured.sideClearanceM,.12);
            close(option.measured.headClearanceM,.29);
        }
        assert.notEqual(bundle.proposals[0].sha256,bundle.proposals[1].sha256);
        await assertComparisonCards();
        return bundle;
    }

    async function assertComparisonCards() {
        const cards = page.locator('.doorway-placement');
        assert.equal(await cards.count(),2);
        await wait('.doorway-placement','lower X · 1.55 m');
        await wait('.doorway-placement','higher X · 2.35 m');
        for (const [index,margin] of ['92.5 cm','12.5 cm'].entries()) {
            const card = cards.nth(index);
            assert.deepEqual((await card.locator('dd').allTextContents()).slice(0,4),
                ['40.0 cm',margin,'12.0 cm per side · 29.0 cm overhead','2.00 m wide · clear']);
        }
        const positions = await cards.evaluateAll(nodes=>nodes.map(node=>{
            const box=node.getBoundingClientRect();
            return {x:box.x,y:box.y};
        }));
        assert.equal(positions[0].y,positions[1].y);
        assert(positions[0].x<positions[1].x);
    }

    async function approveComparison(fixture, bundle, stage, review, approve) {
        const id = fixture.original.id;
        const [left,right] = bundle.proposals;
        const count = (await call('list')).scenes.length;
        const forged = JSON.parse(reseal({...left,alternative:{...left.alternative,floorMarginM:1}}));
        await assert.rejects(stage(id,JSON.stringify(left)),/Import the full worktop comparison/);
        await assert.rejects(stage(id,reseal({...bundle,proposals:[left]})),/full worktop comparison/);
        await assert.rejects(stage(id,reseal({...bundle,proposals:[forged,right]})),/full worktop comparison/);
        await assert.rejects(stage(id,reseal({...bundle,proposals:[right,left]})),/full worktop comparison/);
        await assert.rejects(stage(fixture.single.original.id,JSON.stringify(bundle)),/another handoff or scene/);
        assert.deepEqual((await review(id)).proposals,[]);
        const sole = await stage(fixture.single.original.id,fixture.single.offer.download.text);
        assert(sole.proposals.some(entry=>entry.proposal.sha256===fixture.single.offer.proposals[0].proposal.sha256));
        assert.equal((await call('list')).scenes.length,count);

        await reviewScene(id);
        await page.locator('#doorway-proposal-file').setInputFiles(file('worktop-comparison.json'));
        await wait('#doorway-status','2 verified proposals. Select one to approve.');
        const retained = await review(id);
        assert.deepEqual(retained.proposals.map(row=>row.proposal),bundle.proposals);
        assert((await stage(id,JSON.stringify(bundle))).duplicate);
        assert.equal((await call('list')).scenes.length,count);
        await open(sender);
        await reviewScene(id);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','2 verified proposals. Select one to approve.');
        await assertComparisonCards();
        assert.deepEqual(await review(id),retained);
        assert(await page.locator('#doorway-approve').isDisabled());
        await capture('worktop-comparison-review.png','#doorway-placements');
        await page.getByRole('radio',{name:'Select 2.00 m proposal with worktop at 1.55 m, alternate for 1.95 m',exact:true}).check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Saved a separate doorway revision.');
        const approved = await review(id);
        assert.deepEqual(approved.proposals.map(row=>row.status),['approved','not-chosen']);
        assert.deepEqual(approved.proposals.map(row=>row.proposal),bundle.proposals);
        assert.equal((await call('list')).scenes.length,count+1);
        await assert.rejects(approve(id,right.sha256),/already has an approved doorway revision/);
        await capture('worktop-comparison-approved.png','#doorway-placements');
        await open(sender);
        await reviewScene(id);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','Approved revision and retained alternatives rechecked.');
        assert.deepEqual(await review(id),approved);
        assert.deepEqual(await call('read',{id}),fixture.original);
        await assertComparisonCards();
        await capture('worktop-comparison-restart.png','#doorway-placements');
        await page.locator('#doorway-open-revision').click();
        const savedId = approved.proposals[0].sceneId;
        await page.waitForFunction(id=>document.getElementById('spatial-scenes')?.value===id,savedId);
        assert.deepEqual((await call('read',{id:savedId})).humanScaleRevision,left);
        await page.locator('#human-scale-recheck').click();
        await wait('#human-scale-report','Clear passage');
        await capture('worktop-comparison-scene.png','#human-scale-panel');
        assert.equal((await call('list')).scenes.length,count+1);
        await record('worktop-comparison-approved.json',approved);
        await record('worktop-comparison-result.json',{passed:true,platform:process.platform,previewAvailable,
            atomicImport:true,discardedOptionRetained:true,duplicateIgnored:true,forgedComparisonsRefused:5,
            paired:bundle.proposals.map(option=>({xM:option.worktopXM,checks:option.alternative.candidatesChecked,
                floorMarginM:option.alternative.floorMarginM,sideM:option.measured.sideClearanceM,
                headM:option.measured.headClearanceM,sha256:option.sha256})),
            soleCandidate:fixture.single.offer.proposals[0].proposal.worktopXM,
            exactApproval:true,selected:left.sha256,offlineBeforeAndAfter:true,originalUnchanged:true});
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

        const obstacleFixture = JSON.parse(blocked.saved.sourceText);
        obstacleFixture.objects.push({
            ...obstacleFixture.objects.find(body=>body.sourceId==='human-study-pedestal'),
            sourceId:'relocation-obstacle', label:'Relocation obstacle', position:[1.85,.4,-.65]
        });
        const occupied = await call('import',{text:JSON.stringify(obstacleFixture)});
        const occupiedHandoff = await call('human-scale-export',{id:occupied.id});
        await fs.writeFile(file('occupied-handoff.json'),occupiedHandoff.text);
        const exhaustedFixture = structuredClone(obstacleFixture);
        exhaustedFixture.objects.at(-1).size = [1.03,.8,.35];
        const exhausted = await call('import',{text:JSON.stringify(exhaustedFixture)});
        const exhaustedHandoff = await call('human-scale-export',{id:exhausted.id});
        const placementCases = await importPlacementCases(blocked.saved.sourceText);
        const [comparisonCase] = await importPlacementCases(blocked.saved.sourceText,
            [{...placements.find(fixture=>fixture.key==='tie'),title:'Two directions at the same offset'}]);
        const sourceCount = (await call('list')).scenes.length;

        await open(recipient);
        await page.locator('#human-scale-import').setInputFiles(file('worktop-handoff.json'));
        await wait('#human-scale-handoff-status','Native replay matched the handoff');
        const imported = await page.locator('#spatial-scenes').inputValue();
        await page.locator('#human-scale-revision > summary').click();
        const exportPath = file('blocked-2.00m-proposal.json');
        await page.locator('#doorway-width').fill('2.00');
        await exportProposal();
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
        await assert.rejects(call('human-scale-revision-offer',{id:imported,widthM:2,worktopXM:4}),/floor footprint/);
        const occupiedRecipient = await call('human-scale-import',{text:occupiedHandoff.text});
        await assert.rejects(call('human-scale-revision-offer',{
            id:occupiedRecipient.sceneId,widthM:2,worktopXM:1.85}),/intersects Relocation obstacle/);
        const moveOnly = await call('human-scale-revision-offer',{id:imported,widthM:.88,worktopXM:1.85});
        assert.deepEqual(moveOnly.after.nativeBlockers,['human-study-left','human-study-right']);
        await fs.writeFile(file('move-only-proposal.json'),moveOnly.download.text);

        const combinedPath = file('combined-proposal.json');
        await page.locator('#doorway-relocate').check();
        await page.locator('#doorway-worktop-x').fill('1.85');
        await capture('relocation-offer.png');
        await exportProposal();
        await page.waitForFunction(previous=>{
            const status=document.getElementById('doorway-status')?.textContent;
            return status?.startsWith(previous.prefix) && status.slice(previous.prefix.length)!==previous.path;
        },{prefix,path:savedPath});
        const combinedText = await fs.readFile((await page.locator('#doorway-status').textContent()).slice(prefix.length),'utf8');
        await fs.writeFile(combinedPath,combinedText);
        const combined = JSON.parse(combinedText);
        assert.equal(first.format,'fraynix.human-scale-revision-v1');
        assert.equal(combined.format,'fraynix.human-scale-revision-v2');
        assert.equal(combined.worktopXM,1.85);
        assert.equal(combined.measured.status,'clear');
        assert.deepEqual(combined.measured.nativeBlockers,[]);
        close(combined.measured.sideClearanceM,first.measured.sideClearanceM);
        close(combined.measured.headClearanceM,first.measured.headClearanceM);

        const clear = await call('human-scale-import',{text:JSON.stringify(control.bundle)});
        const valid = await call('human-scale-revision-offer',{id:clear.sceneId,widthM:2});
        assert.deepEqual(valid.after,combined.measured);
        const exhaustedRecipient = await call('human-scale-import',{text:exhaustedHandoff.text});
        await assert.rejects(call('human-scale-revision-offer',{
            id:exhaustedRecipient.sceneId,widthM:2,worktopXM:1.85,findAlternative:true
        }),/No clear lateral alternative within 0.50 m after 10 checks/);
        await assert.rejects(call('human-scale-revision-offer',{id:imported,widthM:2,findAlternative:true}),/Set a worktop target/);
        const exactOptIn = await call('human-scale-revision-offer',{id:imported,widthM:2,worktopXM:1.85,findAlternative:true});
        assert.deepEqual(exactOptIn.proposal,combined);

        await page.locator('#human-scale-import').setInputFiles(file('occupied-handoff.json'));
        await wait('#human-scale-handoff-status','Native replay matched the handoff');
        await page.waitForFunction(id=>document.getElementById('spatial-scenes')?.value===id,occupiedRecipient.sceneId);
        const proposalPanel = page.locator('#human-scale-revision');
        if (!(await proposalPanel.evaluate(el=>el.open))) await proposalPanel.locator('summary').click();
        await page.locator('#doorway-relocate').check();
        await page.locator('#doorway-worktop-x').fill('1.85');
        await page.locator('#doorway-alternative').check();
        await capture('alternative-request.png');
        await exportProposal();
        await wait('#doorway-status',prefix);
        const alternatePath = file('nearby-proposal.json');
        const alternateText = await fs.readFile((await page.locator('#doorway-status').textContent()).slice(prefix.length),'utf8');
        await fs.writeFile(alternatePath,alternateText);
        const alternate = JSON.parse(alternateText);
        assert.equal(alternate.format,'fraynix.human-scale-revision-v3');
        assert.equal(alternate.worktopXM,2.15);
        assert.deepEqual(alternate.alternative,{requestedXM:1.85,occupiedBy:'relocation-obstacle',
            occupiedLabel:'Relocation obstacle',candidatesChecked:5});
        assert.equal(alternate.measured.status,'clear');
        assert.deepEqual(alternate.measured.nativeBlockers,[]);
        close(alternate.measured.sideClearanceM,.12);
        const direct = await call('human-scale-revision-offer',{id:occupiedRecipient.sceneId,widthM:2,worktopXM:2.15});
        assert.equal(direct.proposal.revisedSourceSha256,alternate.revisedSourceSha256);
        assert.notEqual(direct.proposal.sha256,alternate.sha256);
        await checkPlacementCases(placementCases);
        const comparison = await exportComparison(comparisonCase,placementCases[0],exhaustedRecipient.sceneId,imported);

        await open(sender);
        await reviewScene(blocked.id);
        const stage = (id,text) => call('human-scale-revision-import',{id,text});
        const review = id => call('human-scale-revision-review',{id});
        const approve = (id,sha256) => call('human-scale-revision-approve',{id,sha256});
        const forged = {...first, measured:{...first.measured, nativeBlockers:[], status:'clear'}};
        await assert.rejects(stage(blocked.id,reseal(forged)),/fresh native replay differs/i);
        await assert.rejects(stage(control.id,combinedText),/another handoff or scene/i);
        await assert.rejects(stage(blocked.id,reseal({...combined,worktopXM:1.95})),/fresh native replay differs/i);
        await assert.rejects(stage(blocked.id,reseal({...combined,format:first.format})),/format differs from.*scope/);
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
        assert.equal((await call('list')).scenes.length,sourceCount);
        await capture('width-only-blocked.png');
        await stage(blocked.id,moveOnly.download.text);
        await page.locator('#doorway-proposal-file').setInputFiles(combinedPath);
        await wait('#doorway-status','4 verified proposals. Select one to approve.');
        const pending = await review(blocked.id);
        assert.deepEqual(pending.proposals.map(row=>row.proposal.sha256),
            [first.sha256,second.proposal.sha256,moveOnly.proposal.sha256,combined.sha256]);
        assert.equal(pending.proposals[2].approvalBlock,'The revised passage is still blocked.');
        assert.equal(pending.proposals[3].approvalBlock,undefined);
        close(pending.proposals[3].worktop.fromXM,1.11);
        close(pending.proposals[3].worktop.toXM,1.85);
        assert.equal((await call('list')).scenes.length,sourceCount);
        await record('relocation-reviewed.json',pending);

        await open(sender);
        await reviewScene(blocked.id);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','4 verified proposals. Select one to approve.');
        assert.deepEqual(await review(blocked.id),pending);
        assert.equal(await page.locator('#doorway-approve').isDisabled(),true);
        await assert.rejects(approve(blocked.id,first.sha256),/Worktop still blocks the tested path/);
        await assert.rejects(approve(blocked.id,moveOnly.proposal.sha256),/revised passage is still blocked/);
        await assert.rejects(approve(blocked.id,valid.proposal.sha256),/exact retained doorway proposal/);
        await capture('relocation-after-restart.png');
        await page.getByRole('radio',{name:'Select 2.00 m proposal with worktop at 1.85 m',exact:true}).check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Saved a separate doorway revision.');
        const approved = await review(blocked.id);
        const revision = approved.proposals[3];
        assert.deepEqual(approved.proposals.map(row=>row.status),['not-chosen','not-chosen','not-chosen','approved']);
        assert.equal(revision.proposal.sha256,combined.sha256);
        assert.deepEqual(await approve(blocked.id,combined.sha256),approved);
        assert.equal((await call('list')).scenes.length,sourceCount+1);
        await record('relocation-approved-review.json',approved);
        await capture('relocation-approval.png');

        await open(sender);
        assert.deepEqual(await review(blocked.id),approved);
        assert.deepEqual(await call('read',{id:blocked.id}),blocked.saved);
        assert.deepEqual(await call('read',{id:control.id}),control.saved);
        const replay = await call('human-scale-recheck',{id:revision.sceneId});
        assert.equal(replay.status,'clear');
        assert.deepEqual(replay.nativeBlockers,[]);
        close(replay.sideClearanceM,.12);
        const child = await call('read',{id:revision.sceneId});
        assert.deepEqual(child.humanScaleRevision,combined);
        const before = JSON.parse(blocked.saved.sourceText);
        const after = JSON.parse(child.sourceText);
        before.title = after.title;
        for (const object of before.objects) {
            const edited = after.objects.find(body=>body.sourceId===object.sourceId);
            if (worktopParts.includes(object.sourceId)) {
                close(edited.position[0]-object.position[0],1.85-1.11);
                object.position[0]=edited.position[0];
            }
            if (['human-study-left','human-study-right'].includes(object.sourceId))
                object.position[0]=edited.position[0];
            if (object.sourceId==='human-study-header') object.size[0]=edited.size[0];
        }
        assert.deepEqual(before,after);
        await reviewScene(blocked.id);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','Approved revision and retained alternatives rechecked.');
        await page.locator('#doorway-open-revision').click();
        await page.waitForFunction(id=>document.getElementById('spatial-scenes')?.value===id,revision.sceneId);
        await page.locator('#human-scale-recheck').click();
        await wait('#human-scale-report','Clear passage');
        await capture('relocated-worktop-scene.png','#human-scale-panel');
        await reviewScene(occupied.id);
        await assert.rejects(stage(occupied.id,reseal({...alternate,worktopXM:2.25})),/fresh native replay differs/i);
        await assert.rejects(stage(occupied.id,reseal({...alternate,
            alternative:{...alternate.alternative,requestedXM:2.15}})),/Invalid worktop alternative scope/i);
        await assert.rejects(stage(occupied.id,reseal({...alternate,
            alternative:{...alternate.alternative,requestedXM:2.25}})),/fresh native replay differs/i);
        await stage(occupied.id,direct.download.text);
        await page.locator('#doorway-proposal-file').setInputFiles(alternatePath);
        await wait('#doorway-status','2 verified proposals. Select one to approve.');
        assert.equal(await page.locator('#doorway-approve').isDisabled(),true);
        const alternateReview = await review(occupied.id);
        assert.deepEqual(alternateReview.proposals[1].alternative,alternate.alternative);
        assert.equal((await call('list')).scenes.length,sourceCount+1);
        await open(sender);
        await reviewScene(occupied.id);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','2 verified proposals. Select one to approve.');
        await wait('#doorway-comparison','Requested 1.85 m · hit Relocation obstacle · 5 candidates checked');
        assert.deepEqual(await review(occupied.id),alternateReview);
        await record('nearby-review.json',alternateReview);
        await capture('alternative-after-restart.png');
        await page.getByRole('radio',{name:'Select 2.00 m proposal with worktop at 2.15 m, alternate for 1.85 m',exact:true}).check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Saved a separate doorway revision.');
        const alternativeApproved = await review(occupied.id);
        const preferred = alternativeApproved.proposals[1];
        assert.deepEqual(alternativeApproved.proposals.map(row=>row.status),['not-chosen','approved']);
        assert.equal(preferred.proposal.sha256,alternate.sha256);
        assert.equal((await call('list')).scenes.length,sourceCount+2);
        await assert.rejects(approve(occupied.id,direct.proposal.sha256),/already has an approved doorway revision/);
        await record('nearby-approved.json',alternativeApproved);
        await capture('alternative-approved.png');
        await open(sender);
        assert.deepEqual(await review(occupied.id),alternativeApproved);
        assert.deepEqual(await call('read',{id:occupied.id}),occupied);
        const restarted = await call('read',{id:preferred.sceneId});
        assert.deepEqual(restarted.humanScaleRevision,alternate);
        assert.equal((await call('human-scale-recheck',{id:preferred.sceneId})).status,'clear');
        await reviewScene(occupied.id);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','Approved revision and retained alternatives rechecked.');
        await page.locator('#doorway-open-revision').click();
        await page.waitForFunction(id=>document.getElementById('spatial-scenes')?.value===id,preferred.sceneId);
        await page.locator('#human-scale-recheck').click();
        await wait('#human-scale-report','Clear passage');
        await capture('alternative-scene.png','#human-scale-panel');

        const supported = placementCases.filter(fixture=>fixture.result);
        for (const fixture of supported) {
            await stage(fixture.original.id,fixture.result.download.text);
            fixture.pending = await review(fixture.original.id);
            assert.deepEqual(fixture.pending.proposals.map(entry=>entry.status),['pending']);
            assert.deepEqual(fixture.pending.proposals[0].proposal,fixture.result.proposal);
        }
        assert.equal((await call('list')).scenes.length,sourceCount+2);
        const [lower,nearEdge] = supported;
        close(nearEdge.floorEdge-nearEdge.worktopHalfWidth-nearEdge.target,.005);
        await assert.rejects(stage(nearEdge.original.id,lower.result.download.text),/another handoff or scene/);
        await open(sender);
        for (const fixture of supported) {
            assert.deepEqual(await review(fixture.original.id),fixture.pending);
            if (fixture===lower || fixture===nearEdge) {
                await reviewScene(fixture.original.id);
                await page.locator('#doorway-recheck').click();
                await wait('#doorway-status','1 verified proposal');
                const direction = fixture===lower ? 'lower X' : 'higher X';
                await wait('#doorway-comparison','30.0 cm toward '+direction);
                assert.equal(await page.locator('#doorway-approve').isDisabled(),true);
                await capture(fixture.key+'-review.png');
                await page.getByRole('radio',{name:'Select 2.00 m proposal with worktop at '+fixture.target.toFixed(2) +
                    ' m, alternate for '+fixture.request.toFixed(2)+' m',exact:true}).check();
                await page.locator('#doorway-approve').click();
                await wait('#doorway-status','Saved a separate doorway revision.');
            } else {
                await approve(fixture.original.id,fixture.result.proposal.sha256);
            }
            fixture.approved = await review(fixture.original.id);
            assert.deepEqual(fixture.approved.proposals.map(entry=>entry.status),['approved']);
            assert.deepEqual(fixture.approved.proposals[0].proposal,fixture.result.proposal);
        }
        assert.equal((await call('list')).scenes.length,sourceCount+2+supported.length);
        await open(sender);
        for (const fixture of placementCases) {
            assert.deepEqual(await call('read',{id:fixture.original.id}),fixture.original);
            if (!fixture.result) {
                assert.deepEqual((await review(fixture.original.id)).proposals,[]);
                continue;
            }
            assert.deepEqual(await review(fixture.original.id),fixture.approved);
            const revisedId = fixture.approved.proposals[0].sceneId;
            assert.deepEqual((await call('read',{id:revisedId})).humanScaleRevision,fixture.result.proposal);
            const fresh = await call('human-scale-recheck',{id:revisedId});
            assert.equal(fresh.status,'clear');
            assert.deepEqual(fresh.nativeBlockers,[]);
            if (fixture!==lower && fixture!==nearEdge) continue;
            await fs.writeFile(file(fixture.key+'-handoff.json'),fixture.handoff);
            await fs.writeFile(file(fixture.key+'-proposal.json'),fixture.result.download.text);
            await record(fixture.key+'-approved.json',fixture.approved);
            await reviewScene(fixture.original.id);
            await page.locator('#doorway-recheck').click();
            await wait('#doorway-status','Approved revision and retained alternatives rechecked.');
            await page.locator('#doorway-open-revision').click();
            await page.waitForFunction(id=>document.getElementById('spatial-scenes')?.value===id,revisedId);
            await page.locator('#human-scale-recheck').click();
            await wait('#human-scale-report','Clear passage');
            await capture(fixture.key+'-reopened.png','#human-scale-panel');
        }
        assert.deepEqual(errors,[]);
        if (noPreview) assert.equal(previewAvailable,false);
        await record('placement-matrix.json',{passed:true,platform:process.platform,previewAvailable,
            directCandidates:placementCases.reduce((count,fixture)=>count+fixture.checks.length,0),
            exactApprovalAfterRestart:true,offlineReplay:true,originalsUnchanged:true,
            approved:supported.length,
            cases:placementCases.map(fixture=>({
                title:fixture.title,key:fixture.key,requestedXM:fixture.request,candidates:fixture.checks,
                selectedXM:fixture.target??null,checksUntilDecision:fixture.result?.proposal.alternative.candidatesChecked??10,
                measurement:fixture.result?.after??null,
                rightEdgeMarginM:fixture.target===undefined ? null :
                    Number((fixture.floorEdge-fixture.worktopHalfWidth-fixture.target).toFixed(5))
            }))});
        await approveComparison(comparisonCase,comparison,stage,review,approve);
        assert.deepEqual(errors,[]);
        await record('nearby-result.json',{passed:true,platform:process.platform,previewAvailable,
            choice:preferred.worktop, search:preferred.alternative, measured:preferred.after,
            exactApproval:true, offlineBeforeAndAfter:true, forgedScopeRefused:true, requestedPositionRefused:true,
            exactRequestKeptWhenClear:true, exhaustedAfter:10, originalUnchanged:true, savedRevisions:1});
        const result = {passed:true, platform:process.platform, previewAvailable,
            sameDoorGeometry:true, originalsUnchanged:true, forgedClearanceRefused:true, exactApproval:true,
            blockedOfflineReplay:true, approvedOfflineReplay:true, savedRevisions:1,
            rejectedOccupiedDestination:true, rejectedOffFloorDestination:true, rejectedChangedScope:true,
            worktop:revision.worktop, movedParts:worktopParts,
            original:blocked.bundle.expected, blockedReports:refused.proposals.map(row=>row.after),
            moveOnly:moveOnly.after, clearReport:revision.after};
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
