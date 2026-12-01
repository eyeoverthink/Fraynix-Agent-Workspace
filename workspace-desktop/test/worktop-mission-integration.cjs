'use strict';

const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const {launch} = require('./calibration-integration.cjs');

const request = 'Find a worktop position near X 1.85 m. Keep the 1.82 m doorway clear, with at least 12 cm to the floor edge';
const missing = 'Give one value with units for minimum obstacle gap.';
const byId = (scene, id) => scene.objects.find(object => object.sourceId === id);

function study(scene) {
    scene.title = 'Workshop with staggered brackets';
    const floor = byId(scene, 'floor');
    floor.position[0] = .775;
    floor.size[0] = 4.25;
    floor.size[2] = 3.16;
    const post = byId(scene, 'human-study-pedestal');
    for (const [sourceId, label, position, size] of [
        ['rear-bracket', 'Rear shelf bracket', [1.77,.85,-.88], [.08,.10,.10]],
        ['lower-post', 'Lower support post', [1.85,.40,-.65], [.12,.80,.22]],
        ['upper-rail', 'Offset upper rail', [1.99,1.025,-.58], [.08,.12,.08]],
    ]) scene.objects.push({...post, sourceId, label, position, size});
    return scene;
}

async function main() {
    Object.assign(process.env, {FRAYNIX_UNIFIED_TEST:'1', FRAYNIX_WORKSPACE_NO_MODELS:'1', FRAYNIX_WORKSPACE_PERSISTENT:'0'});
    const output = path.resolve(process.argv[2] || 'build/worktop-mission');
    const project = await fs.mkdtemp(path.join(os.tmpdir(), 'Fraynix worktop mission '));
    const flags = process.platform === 'linux' ? ['--no-sandbox','--disable-dev-shm-usage'] : [];
    const errors = [];
    const stateFile = path.join(project,'spatial','state.json');
    const exports = async () => fs.readdir(path.join(project,'exports')).catch(error => {
        if (error.code === 'ENOENT') return [];
        throw error;
    });
    await fs.mkdir(output,{recursive:true});
    let app, page;
    const close = async () => {
        if (app) await app.close();
        app = null;
    };
    const call = (route, args = {}) => app.evaluate((_,input) =>
        global.workspaceTest.api('/api/spatial/'+input.route,input.args),{route,args});
    const latest = () => call('worktop-mission-latest');
    const wait = (selector, value) => page.locator(selector).filter({hasText:value}).waitFor();
    const send = async text => {
        await page.locator('#goal').fill(text);
        await page.locator('#run').click();
    };
    const ready = id => page.waitForFunction(id => {
        const selector = document.getElementById('spatial-scenes');
        return selector.value === id && !selector.disabled;
    },id);
    const select = async id => {
        await page.locator('#spatial-scenes').selectOption(id);
        await ready(id);
    };
    const capture = async file => {
        await page.locator('#human-scale-revision').evaluate(el=>el.scrollIntoView({block:'start'}));
        await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
        await fs.writeFile(path.join(output,file),Buffer.from(await app.evaluate(()=>global.workspaceTest.capture()),'base64'));
    };

    async function open() {
        await close();
        ({app,page} = await launch(project,flags));
        if (process.env.FRAYNIX_HUMAN_SCALE_NO_PREVIEW === '1') {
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
    }

    try {
        await open();
        const baseline = await call('human-scale',{heightM:1.76,shouldersM:.4,armSpanM:1.76,pose:'arms-out',
            openingWidthM:.88,openingHeightM:1.8,worktopHeightM:.9,worktopInPath:true});
        const definition = await call('read',{id:baseline.sceneId});
        const original = await call('import',{text:JSON.stringify(study(JSON.parse(definition.sourceText)))});
        const before = await exports();

        await send(request+' and 6.5 cm to nearby obstacles.');
        await page.getByText('Select the original human-scale scene in Spatial.',{exact:true}).filter({visible:true}).first().waitFor();
        const unbound = await latest();
        assert.equal(unbound.phase,'clarification');
        assert.equal(unbound.source,undefined);
        await send('Open Spatial.');
        await select(original.id);
        await send('Resume worktop mission');
        await wait('#doorway-status',/No position meets the required floor and obstacle margins/);
        const refused = await latest();
        assert.equal(refused.id,unbound.id);
        assert.equal(refused.phase,'refused');
        assert.equal(refused.parameters.obstacleM,.065);
        assert.equal((await call('list')).scenes.length,2);
        assert.deepEqual(await exports(),before);
        await capture('worktop-refused.png');

        await send(request+'.');
        await wait('#doorway-status',missing);
        const pendingInput = await latest();
        assert.equal(pendingInput.source.id,original.id);
        assert.equal(pendingInput.phase,'clarification');
        assert.deepEqual(pendingInput.parameters,{worktopXM:1.85,widthM:1.82,floorM:.12});
        await capture('worktop-clarification.png');
        await open();
        await send('Resume worktop mission');
        await wait('#doorway-status',missing);
        assert.deepEqual(await latest(),pendingInput);
        await select(baseline.sceneId);
        await send('Obstacle gap 6 cm or 7 cm');
        await page.locator('#doorway-mission-request').filter({hasText:request}).waitFor();
        const ambiguous = await latest();
        assert.equal(ambiguous.source.id,original.id);
        assert.equal(ambiguous.parameters.obstacleM,undefined);
        assert.deepEqual(ambiguous.answers,['Obstacle gap 6 cm or 7 cm']);

        await send('Obstacle gap 60 mm');
        await wait('#doorway-status','2 verified proposals.');
        await ready(original.id);
        const review = await latest();
        const [rejected, choice] = review.review.proposals;
        assert.equal(review.phase,'review');
        assert.equal(review.source.sourceSha256,original.sourceSha256);
        assert.equal(review.parameters.obstacleM,.06);
        assert.equal(rejected.worktop.toXM,1.35);
        assert.equal(rejected.obstacleGap.lowerBoundM,.054);
        assert.match(rejected.approvalBlock,/Below required margins/);
        assert.equal(choice.worktop.toXM,2.35);
        assert.equal(choice.floorMarginM,.225);
        assert.equal(choice.obstacleGap.lowerBoundM,.064);
        assert.equal(choice.after.status,'clear');
        assert.equal(choice.approvalBlock,undefined);
        assert.equal(choice.alternative.searchChecks,5);
        assert.equal(await page.locator('#doorway-placements input[type=radio]').count(),1);
        assert(await page.locator('#doorway-approve').isDisabled());
        const approve = sha256 => call('worktop-mission-approve',{id:review.id,sha256});
        await assert.rejects(approve('0'.repeat(64)),/Approve an exact option/);
        await assert.rejects(approve(rejected.proposal.sha256),/Below required margins/);
        assert.equal((await call('list')).scenes.length,2);
        assert.deepEqual(await exports(),before);
        await capture('worktop-pending.png');

        await close();
        const originalState = await fs.readFile(stateFile,'utf8');
        const alteredState = JSON.parse(originalState);
        const changed = alteredState.scenes.find(scene=>scene.id===original.id);
        const source = JSON.parse(changed.sourceText);
        changed.title = source.title = 'Workshop source changed between review and approval';
        changed.sourceText = JSON.stringify(source);
        changed.sourceSha256 = createHash('sha256').update(changed.sourceText).digest('hex');
        await fs.writeFile(stateFile,JSON.stringify(alteredState));
        await open();
        assert.equal((await call('read',{id:original.id})).title,changed.title);
        await assert.rejects(latest(),/selected scene changed/);
        await assert.rejects(approve(choice.proposal.sha256),/selected scene changed/);
        assert.equal((await call('list')).scenes.length,2);
        await close();
        await fs.writeFile(stateFile,originalState);

        await open();
        await send('Resume worktop mission');
        await wait('#doorway-status','2 verified proposals.');
        assert.deepEqual(await latest(),review);
        await page.locator('#doorway-placements input[type=radio]').check();
        await page.locator('#doorway-approve').click();
        await wait('#doorway-status','Exact worktop placement approved.');
        const approved = await latest();
        const chosen = approved.review.proposals.find(row=>row.status==='approved');
        assert.equal(approved.phase,'approved');
        assert.equal(approved.approval.sha256,choice.proposal.sha256);
        assert.equal((await call('list')).scenes.length,3);
        assert.deepEqual(await call('read',{id:original.id}),original);
        assert.deepEqual(await approve(choice.proposal.sha256),approved);
        assert.equal((await call('list')).scenes.length,3);

        await open();
        await send('Resume worktop mission');
        await wait('#doorway-status','Exact worktop placement approved.');
        assert.deepEqual(await latest(),approved);
        assert.deepEqual(await call('worktop-mission-latest',{id:refused.id}),refused);
        await capture('worktop-approved-restart.png');
        await page.locator('#doorway-open-revision').click();
        await ready(chosen.sceneId);
        const revision = await call('read',{id:chosen.sceneId});
        assert.equal(revision.humanScaleRevision.sha256,choice.proposal.sha256);
        assert.equal(byId(JSON.parse(revision.sourceText),'human-study-worktop').position[0],2.35);
        const rechecked = await call('human-scale-recheck',{id:chosen.sceneId});
        assert.equal(rechecked.status,'clear');
        assert.deepEqual(await exports(),before);
        assert.deepEqual(errors,[]);
        const report = {offline:true, model:false, clarificationAfterRestart:true, conflictingAnswerRefused:true,
            sourceChangeRefused:true, wrongApprovalRefused:true, lowerMarginRefused:true, approvalIdempotent:true,
            originalUnchanged:true, originalSceneCount:2, finalSceneCount:3,
            refusal:refused.reason, approved, previewAvailable:await page.locator('#spatial-stage canvas').isVisible()};
        await fs.writeFile(path.join(output,'worktop-mission.json'),JSON.stringify(report,null,2)+'\n');
        console.log('Offline Chat worktop mission verified clarification, source refusal and exact approval across four desktop restarts.');
    } finally {
        await close();
        await fs.rm(project,{recursive:true,force:true});
    }
}

module.exports = {study, request};
if (require.main === module) main().catch(error=>{console.error(error);process.exitCode=1;});
