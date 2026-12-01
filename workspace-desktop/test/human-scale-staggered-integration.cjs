'use strict';

const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const {launch} = require('./calibration-integration.cjs');

const requestX = 1.85;
const widthM = 1.82;
const worktop = 'human-study-worktop';
const assembly = [worktop, 'human-study-pedestal', 'human-study-toolbox'];
const obstacles = [
    {id:'rear-bracket', label:'Rear shelf bracket', position:[1.77,.85,-.88], size:[.08,.10,.10]},
    {id:'lower-post', label:'Lower support post', position:[1.85,.40,-.65], size:[.12,.80,.22]},
    {id:'upper-rail', label:'Offset upper rail', position:[1.99,.98,-.58], size:[.08,.12,.08]},
];
const grid = [
    [1.95,'Rear shelf bracket'], [1.75,'Rear shelf bracket'],
    [2.05,'Rear shelf bracket'], [1.65,'Rear shelf bracket'],
    [2.15,'Offset upper rail'], [1.55,'Rear shelf bracket'],
    [2.25,'clear'], [1.45,'Rear shelf bracket'],
    [2.35,'outside floor'], [1.35,'clear'],
];
const choices = [
    {x:1.35, offset:.50, floor:.630, checks:5, gap:.054, witness:obstacles[0]},
    {x:2.25, offset:.40, floor:.075, checks:4, gap:.014, witness:obstacles[1]},
];
const near = (actual, expected) => assert(Math.abs(actual - expected) < 1e-5, `${actual} differs from ${expected}`);
const byId = (source, id) => source.objects.find(body => body.sourceId === id);
const cms = value => (100*value).toFixed(1) + ' cm';
const shortfall = 'Below required margins · floor 7.5 cm (minimum 12 cm) · obstacle 1.4 cm (minimum 3 cm).';
const refusal = /No position meets the required floor and obstacle margins/;

const canonical = value => Array.isArray(value) ? '[' + value.map(canonical).join(',') + ']' :
    value && typeof value === 'object' ? '{' + Object.keys(value).sort()
        .map(key => JSON.stringify(key) + ':' + canonical(value[key])).join(',') + '}' : JSON.stringify(value);

function reseal({sha256, ...fields}) {
    return {...fields,sha256:createHash('sha256').update(canonical(fields)).digest('hex')};
}

function lobby(source) {
    source.title = 'Tight passage with staggered shelf brackets';
    const floor = byId(source, 'floor');
    floor.position[0] = .65;
    floor.size[0] = 4;
    floor.size[2] = 3.16;
    const post = byId(source, 'human-study-pedestal');
    for (const item of obstacles) source.objects.push({...post, sourceId:item.id, label:item.label,
        position:item.position, size:item.size});
    return source;
}

function checkPlacementShape(original, revision, chosen) {
    const before = JSON.parse(original.sourceText);
    const after = JSON.parse(revision.sourceText);
    const shift = chosen - byId(before, worktop).position[0];
    before.title = after.title;
    for (const body of before.objects) {
        const edited = byId(after, body.sourceId);
        if (assembly.includes(body.sourceId)) {
            near(edited.position[0] - body.position[0], shift);
            body.position[0] = edited.position[0];
        }
        if (body.sourceId === 'human-study-left' || body.sourceId === 'human-study-right')
            body.position[0] = edited.position[0];
        if (body.sourceId === 'human-study-header') body.size[0] = edited.size[0];
    }
    assert.deepEqual(before, after);
}

async function main() {
    Object.assign(process.env, {FRAYNIX_UNIFIED_TEST:'1', FRAYNIX_WORKSPACE_NO_MODELS:'1', FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const noPreview = process.env.FRAYNIX_HUMAN_SCALE_NO_PREVIEW === '1';
    const minimums = process.argv.includes('--minimums') ? {floorM:.12, obstacleM:.03} : null;
    const output = path.resolve(process.argv[2] || 'build/staggered-worktop');
    const sender = await fs.mkdtemp(path.join(os.tmpdir(), 'Fraynix staggered source '));
    const recipient = await fs.mkdtemp(path.join(os.tmpdir(), 'Fraynix staggered recipient '));
    const flags = process.platform === 'linux' ? ['--no-sandbox','--disable-dev-shm-usage'] : [];
    await fs.mkdir(output, {recursive:true});
    let app, page, previewAvailable;
    const errors = [];
    const file = name => path.join(output, name);
    const write = (name, data) => fs.writeFile(file(name), JSON.stringify(data,null,2)+'\n');
    const call = (name, args = {}) => app.evaluate((_, input) =>
        global.workspaceTest.api('/api/spatial/'+input.name,input.args),{name,args});
    const wait = (selector, text) => page.locator(selector).filter({hasText:text}).waitFor();
    const showComparison = async () => {
        const panel = page.locator('#human-scale-revision');
        if (!await panel.evaluate(el=>el.open)) await panel.locator('summary').click();
    };

    async function open(project) {
        if (app) await app.close();
        ({app,page} = await launch(project, flags));
        if (noPreview) {
            await page.addInitScript(() => {
                const getContext = HTMLCanvasElement.prototype.getContext;
                HTMLCanvasElement.prototype.getContext = function(context,...args) {
                    return ['webgl','webgl2','experimental-webgl'].includes(context) ? null : getContext.call(this,context,...args);
                };
            });
            await page.reload();
        }
        page.on('pageerror', error => errors.push(error.message));
        assert((await app.evaluate(()=>global.workspaceTest.network())).enabled);
        await page.locator('#goal').fill('Open Spatial.');
        await page.locator('#run').click();
        await page.locator('#human-scale-panel > summary').click();
    }

    async function select(id) {
        const scenes = page.locator('#spatial-scenes');
        await scenes.locator('option[value="'+id+'"]').waitFor({state:'attached'});
        await scenes.selectOption(id);
        await sceneReady(id);
        await wait('#human-scale-report','Recheck the open scene');
        await showComparison();
    }

    function sceneReady(id) {
        return page.waitForFunction(id => {
            const scenes = document.getElementById('spatial-scenes');
            return scenes.value === id && !scenes.disabled;
        }, id);
    }

    async function capture(name, panel) {
        await page.locator(panel).evaluate(el=>el.scrollIntoView({block:'start'}));
        const canvas = page.locator('#spatial-stage canvas');
        await canvas.or(page.getByText('The 3D preview is unavailable on this display.',{exact:false})).waitFor();
        previewAvailable = await canvas.isVisible();
        await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
        await fs.writeFile(file(name),Buffer.from(await app.evaluate(()=>global.workspaceTest.capture()),'base64'));
    }

    async function verifyCards(states) {
        const cards = page.locator('.doorway-placement');
        assert.equal(await cards.count(),2);
        for (const [i, choice] of choices.entries()) {
            const card = cards.nth(i);
            const heading = card.locator('label');
            assert.equal(await heading.textContent(),(i===0?'lower':'higher')+' X · '+choice.x+' m');
            assert.deepEqual(await card.locator('dd').allTextContents(),[
                cms(choice.offset), cms(choice.floor), '3.0 cm per side · 4.0 cm overhead', '1.82 m wide · clear',
                '≥ '+cms(choice.gap)+' · '+choice.witness.label+' / Work surface', states[i],
            ]);
        }
        const [left,right] = await cards.evaluateAll(nodes=>nodes.map(node=>{
            const {x,y} = node.getBoundingClientRect();
            return {x,y};
        }));
        assert.equal(left.y,right.y);
        assert(left.x<right.x);
    }

    async function verifyGrid(id) {
        const offer = (x,width = widthM,extra = {}) =>
            call('human-scale-revision-offer',{id,widthM:width,worktopXM:x,...extra});
        await assert.rejects(offer(requestX),/intersects Rear shelf bracket/);
        const trials = [];
        for (const [x, outcome] of grid) {
            const trial = {x,outcome};
            if (outcome === 'clear') {
                const result = await offer(x);
                assert.equal(result.after.status,'clear');
                assert.deepEqual(result.after.nativeBlockers,[]);
                near(result.after.sideClearanceM,.03);
                near(result.after.headClearanceM,.04);
                trial.measured = result.after;
            } else {
                const reason = outcome === 'outside floor' ? /floor footprint/ : new RegExp('intersects '+outcome);
                await assert.rejects(offer(x),reason,`X ${x}`);
            }
            trials.push(trial);
        }
        const tight = await offer(choices[0].x,1.78);
        assert.equal(tight.after.status,'tight');
        assert.deepEqual(tight.after.nativeBlockers,[]);
        near(tight.after.sideClearanceM,.01);
        await assert.rejects(offer(requestX,1.78,{compareAlternatives:true}),
            /No clear lateral alternative within 0.50 m after 10 checks/);
        const nearest = await offer(requestX,widthM,{findAlternative:true});
        assert.equal(nearest.proposal.worktopXM,choices[1].x);
        return {trials, tight:tight.after, nearest:nearest.proposal.worktopXM};
    }

    async function verifyMinimumCases(id) {
        const propose = (limits, x = requestX, compareAlternatives = true) => call('human-scale-revision-offer',{
            id,widthM,worktopXM:x,compareAlternatives,minimumMargins:limits,
        });
        const boundary = await propose({floorM:.075,obstacleM:.014});
        assert.deepEqual(boundary.proposals.map(row=>row.approvalBlock),[undefined,undefined]);
        const floorOnly = await propose({floorM:.12,obstacleM:0});
        assert.equal(floorOnly.proposals[1].approvalBlock,
            'Below required margins · floor 7.5 cm (minimum 12 cm).');
        const obstacleOnly = await propose({floorM:0,obstacleM:.03});
        assert.equal(obstacleOnly.proposals[1].approvalBlock,
            'Below required margins · obstacle 1.4 cm (minimum 3 cm).');
        await assert.rejects(propose({floorM:.631,obstacleM:0}),refusal);
        await assert.rejects(propose({floorM:0,obstacleM:.055}),refusal);
        await assert.rejects(propose({floorM:.631,obstacleM:0},choices[0].x),refusal);
        await assert.rejects(propose({floorM:.12,obstacleM:.03},choices[0].x,false),/Use the worktop comparison/);
        for (const bad of [-.001,.0123,'0.02',40.001])
            await assert.rejects(propose({floorM:bad,obstacleM:0}),/floorM|whole millimetres/);
        const exact = await propose({floorM:.63,obstacleM:.054},choices[0].x);
        assert(exact.comparison);
        assert.equal(exact.proposals.length,1);
        assert.equal(exact.proposals[0].proposal.worktopXM,choices[0].x);
        assert.equal(exact.proposals[0].approvalBlock,undefined);
        assert.deepEqual(exact.proposals[0].minimumMargins,{floorM:.63,obstacleM:.054});
        return exact.download.text;
    }

    try {
        await open(sender);
        const initial = await call('human-scale',{heightM:1.76,shouldersM:.4,armSpanM:1.76,pose:'arms-out',
            openingWidthM:.88,openingHeightM:1.8,worktopHeightM:.9,worktopInPath:true});
        const baseline = await call('read',{id:initial.sceneId});
        const original = await call('import',{text:JSON.stringify(lobby(JSON.parse(baseline.sourceText)))});
        const id = original.id;
        const handoff = await call('human-scale-export',{id});
        await fs.writeFile(file('staggered-handoff.json'),handoff.text);
        await open(recipient);
        const replay = await call('human-scale-import',{text:handoff.text});
        const gridEvidence = await verifyGrid(replay.sceneId);
        const exact = minimums && await verifyMinimumCases(replay.sceneId);
        await page.locator('#human-scale-import').setInputFiles(file('staggered-handoff.json'));
        await wait('#human-scale-handoff-status','Native replay matched the handoff');
        await sceneReady(replay.sceneId);
        await showComparison();
        await page.locator('#doorway-relocate').check();
        await page.locator('#doorway-width').fill('1.82');
        await page.locator('#doorway-worktop-x').fill('1.85');
        if (minimums) {
            const exports = () => fs.readdir(path.join(recipient,'exports')).catch(error=>{
                if (error.code==='ENOENT') return [];
                throw error;
            });
            const earlier = await exports();
            await page.locator('#doorway-floor-minimum').fill('64');
            await page.locator('#doorway-obstacle-minimum').fill('3');
            assert(await page.locator('#doorway-single').isDisabled());
            await page.locator('#doorway-compare').click();
            await wait('#doorway-status',refusal);
            assert.deepEqual(await exports(),earlier);
            await capture('staggered-refused.png','#human-scale-revision');
            await page.locator('#doorway-floor-minimum').fill('12');
        }
        await page.locator('#doorway-compare').click();
        const prefix = 'Saved worktop comparison to ';
        await wait('#doorway-status',prefix);
        await verifyCards(['Verified for export',minimums ? shortfall : 'Verified for export']);
        const saved = (await page.locator('#doorway-status').textContent()).slice(prefix.length);
        const text = await fs.readFile(saved,'utf8');
        await fs.writeFile(file('staggered-comparison.json'),text);
        const bundle = JSON.parse(text);
        assert.equal(bundle.format,'fraynix.human-scale-worktop-comparison-v'+(minimums ? '2' : '1'));
        assert.equal(bundle.proposals.length,2);
        const [chosen, other] = bundle.proposals;
        assert.notEqual(chosen.sha256,other.sha256);
        for (const [i, proposal] of bundle.proposals.entries()) {
            const fixture = choices[i];
            assert.equal(proposal.worktopXM,fixture.x);
            assert.deepEqual(proposal.alternative,{requestedXM:requestX,occupiedBy:'rear-bracket',occupiedLabel:'Rear shelf bracket',
                candidatesChecked:fixture.checks,floorMarginM:fixture.floor});
            near(proposal.measured.sideClearanceM,.03);
            near(proposal.measured.headClearanceM,.04);
            assert.deepEqual(proposal.measured.nativeBlockers,[]);
            if (minimums) {
                assert.equal(proposal.format,'fraynix.human-scale-revision-v5');
                assert.deepEqual(proposal.minimumMargins,minimums);
                assert.equal(proposal.measuredMargins.floorM,fixture.floor);
                assert.equal(proposal.measuredMargins.obstacleGap.lowerBoundM,fixture.gap);
            }
        }

        const review = () => call('human-scale-revision-review',{id});
        const approve = sha256 => call('human-scale-revision-approve',{id,sha256});
        await open(sender);
        const count = (await call('list')).scenes.length;
        await select(id);
        if (minimums) {
            const stage = text => call('human-scale-revision-import',{id,text});
            await assert.rejects(stage(JSON.stringify(chosen)),/full worktop comparison/);
            await assert.rejects(stage(JSON.stringify(reseal({...bundle,proposals:[chosen]}))),/full worktop comparison/);
            const changed = reseal({...other,minimumMargins:{...minimums,obstacleM:0}});
            await assert.rejects(stage(JSON.stringify(reseal({...bundle,proposals:[chosen,changed]}))),/full worktop comparison/);
            const changedGap = reseal({...other,measuredMargins:{...other.measuredMargins,
                obstacleGap:{...other.measuredMargins.obstacleGap,lowerBoundM:.06}}});
            await assert.rejects(stage(JSON.stringify(reseal({...bundle,proposals:[chosen,changedGap]}))),/full worktop comparison/);
            assert.deepEqual((await review()).proposals,[]);
        }
        await page.locator('#doorway-proposal-file').setInputFiles(file('staggered-comparison.json'));
        await wait('#doorway-status','2 verified proposals. Select one to approve.');
        const pending = await review();
        assert.deepEqual(pending.proposals.map(row=>row.proposal),bundle.proposals);
        if (minimums) {
            assert.deepEqual(pending.proposals.map(row=>row.approvalBlock),[undefined,shortfall]);
            await assert.rejects(approve(other.sha256),/Below required margins/);
        }
        assert.deepEqual(pending.proposals.map(row=>row.obstacleGap),choices.map(choice=>({
            lowerBoundM:choice.gap, partId:worktop, partLabel:'Work surface',
            obstacleId:choice.witness.id, obstacleLabel:choice.witness.label,
        })));
        assert.equal((await call('list')).scenes.length,count);
        await open(sender);
        await select(id);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','2 verified proposals. Select one to approve.');
        assert.deepEqual(await review(),pending);
        assert(await page.locator('#doorway-approve').isDisabled());
        await verifyCards(['Awaiting choice',minimums ? shortfall : 'Awaiting choice']);
        if (minimums) {
            assert.equal(await page.locator('#doorway-placements input[type=radio]').count(),1);
            assert.deepEqual((await review()).proposals.map(row=>row.minimumMargins),[minimums,minimums]);
        }
        await capture('staggered-review.png','#human-scale-revision');
        await page.getByRole('radio',{name:'Select 1.82 m proposal with worktop at 1.35 m, alternate for 1.85 m',exact:true}).check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Saved a separate doorway revision.');
        await verifyCards(['Approved',minimums ? shortfall : 'Not chosen']);
        await capture('staggered-approval.png','#human-scale-revision');
        const approved = await review();
        assert.deepEqual(approved.proposals.map(row=>[row.status,row.proposal.sha256]),
            [['approved',chosen.sha256],['not-chosen',other.sha256]]);
        await assert.rejects(approve(other.sha256),/already has an approved doorway revision/);
        assert.equal((await call('list')).scenes.length,count+1);

        await open(sender);
        await select(id);
        await page.locator('#doorway-recheck').click();
        await wait('#doorway-status','Approved revision and retained alternatives rechecked.');
        assert.deepEqual(await review(),approved);
        assert.deepEqual(await call('read',{id}),original);
        await capture('staggered-offline-replay.png','#human-scale-revision');
        await page.locator('#doorway-open-revision').click();
        const revisionId = approved.proposals[0].sceneId;
        await sceneReady(revisionId);
        const revision = await call('read',{id:revisionId});
        assert.deepEqual(revision.humanScaleRevision,chosen);
        checkPlacementShape(original,revision,chosen.worktopXM);
        await page.locator('#human-scale-recheck').click();
        await wait('#human-scale-report','Clear passage');
        await capture('staggered-approved-scene.png','#human-scale-panel');
        if (minimums) {
            const one = await call('human-scale-revision-import',{id,text:exact});
            assert.equal(one.proposals.length,3);
            assert.equal(one.proposals[2].proposal.worktopXM,choices[0].x);
            assert.notEqual(one.proposals[2].proposal.sha256,chosen.sha256);
            assert.equal(one.proposals[2].status,'not-chosen');
        }
        if (noPreview) assert.equal(previewAvailable,false);
        assert.deepEqual(errors,[]);
        await write('staggered-approved.json',approved);
        await write('staggered-result.json',{passed:true,platform:process.platform,previewAvailable,requestX,widthM,
            ...gridEvidence,choices,obstacles,selected:chosen.worktopXM,approvedSha256:chosen.sha256,
            obstacleGaps:approved.proposals.map(row=>row.obstacleGap),
            ...(minimums && {minimums,belowMinimum:approved.proposals[1].approvalBlock,
                refusalWroteNoExport:true,unqualifiedApprovalRefused:true,rehashedChangesRefused:true,
                equalityChecked:true,exactPositionChecked:true}),
            originalUnchanged:true,nonTargetGeometryUnchanged:true,oneRevision:true,offlineBeforeAndAfter:true});
    } catch (error) {
        if (page && !page.isClosed())
            await page.locator('body').innerText().then(text=>fs.writeFile(file('failure.txt'),text)).catch(()=>{});
        throw error;
    } finally {
        await app?.close().catch(()=>{});
        await fs.rm(sender,{recursive:true,force:true});
        await fs.rm(recipient,{recursive:true,force:true});
    }
}

main().catch(error=>{console.error(error);process.exitCode=1;});
