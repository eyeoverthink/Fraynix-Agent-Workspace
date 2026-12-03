'use strict';
require('./process-stdio.cjs').guardClosedConsole(process.stdout,process.stderr);
const {app,BrowserWindow,dialog,ipcMain,Menu,shell}=require('electron');
const {spawn}=require('node:child_process');
const fs=require('node:fs');const fsp=require('node:fs/promises');const path=require('node:path');const {createHash,randomBytes,randomUUID}=require('node:crypto');const readline=require('node:readline');
const {Surface}=require('./surfaces.cjs');
const {exportBlend,importBlend,importGameLayout,importShotTiming,importShotCamera}=require('./blender-exchange.cjs');
const {characterRigs}=require('./character-rigs.cjs');
const {observeRamp, rampPath, rampRequest, localWorkflowRequest}=require('./ramp-mission.cjs');const {catalog,command,planTools}=require('./policy.cjs');
const {failureClass,performControlled,observeProgress,trainController}=require('./controller.cjs');
const {replay,rehearse}=require('./controller-replay.cjs');
const {NetworkPolicy}=require('./network-policy.cjs');
const {verifyRendererSources}=require('./source-integrity.cjs');
const {connectRuntime042}=require('./runtime-connection042.cjs');
const {budget:javaBudget082,checkEffective:checkJavaBudget082}=require('./java-budget082.cjs');
const {Inputs100}=require('./inputs100.cjs');
const {openHistoryResult}=require('./history113.cjs');
const {chartFollowup}=require('./chart-followup.cjs');
const {createAgency043}=require('./agency043.cjs');const {AsyncLocalStorage}=require('node:async_hooks');const agencyScope043=new AsyncLocalStorage();let agency043;let pendingAgency043=0,agencyLaunchGeneration043=0;
const {createEventStreamV2}=require('./event-stream-v2.cjs');let eventStreamV2;
const {createAgent042}=require('./agent042.cjs');let agent042,runtimeConnection042;
const {NativeExports}=require('./exports.cjs');
const {createTileEvidence}=require('./tile-evidence.cjs');
const {createAvatarLevelRunner}=require('./avatar-level-run.cjs');
const {createEnvironmentEvidence}=require('./environment-evidence.cjs');
const {javaExecutable,gameJvmFlags}=require('./java-launch.cjs');
const {bodyReport}=require('./body-result.cjs');
const {createGoals}=require('./goals.cjs');
const {createCreation}=require('./creation.cjs');
const {createWorkflows}=require('./workflows.cjs');
const reportCosts164=require('./report-cost164.cjs').createReportCosts164();
const {auditSmall161}=require('./small161.cjs');
const {auditAccuracy160}=require('./accuracy160.cjs');
const {BrowserPerception}=require('./browser-perception.cjs');
const {createTracking}=require('./tracking.cjs');
const {createObservations}=require('./observations.cjs');
const {createTabletop}=require('./tabletop.cjs');
const {ResearchWorker}=require('./research-worker.cjs');
const {createKnowledge}=require('./knowledge.cjs');
const {createRuntime040}=require('./spatial-runtime040.cjs');let runtime040;
const {createAlignment041}=require('./alignment041.cjs');let alignment041;
let knowledgeBridge,researchWorker,selfRegistered=false;const selfHostSession=randomUUID();
let tabletopBridge;
let observationBridge;
let currentPose,currentPersistentWorld;
let goalBridge,perceptionBridge,trackingBridge,creationBridge,workflowBridge;
const networkPolicy=new NetworkPolicy(process.env.FRAYNIX_WORKSPACE_OFFLINE==='1');
if(networkPolicy.enabled){app.commandLine.appendSwitch('disable-background-networking');app.commandLine.appendSwitch('disable-quic');}
const repo=path.resolve(__dirname,'..');
const project=path.resolve(process.env.FRAYNIX_WORKSPACE_PROJECT||path.join(app.getPath('home'),'.fraynix-agent-workspace','projects','default'));
const nativeExports=new NativeExports(project);
const characterRig=characterRigs(project,api,nativeExports);
const inputs100=new Inputs100(api,path.join(project,'input-selection100.json'));
fs.mkdirSync(path.join(project,'desktop-profile'),{recursive:true});
app.setPath('userData',path.join(project,'desktop-profile'));app.setName('Fraynix Agent Workspace');
let engine,origin,token,window,browser,canvas,currentArtifact,state,run=null,gameProcess,closing=false,manualBusy=false;
let captureContext=null,learningJob=null;
let currentScene=null;
let currentDataset=null;
let currentSpatial=null;let currentPushPusher=null;
const pushSelection=()=>currentSpatial&&currentPushPusher?{...currentSpatial,pusherId:currentPushPusher}:null;
let currentMapSelection=null;
let currentObserverId=null;
let surfacesVisible={browser:true,canvas:true};const log=[];
function emit(type,value){if(window&&!window.isDestroyed())window.webContents.send('workspace:event',{type,value});}
function activity(kind,text,data={}){const value={at:new Date().toISOString(),kind,text,data};log.push(value);if(log.length>150)log.shift();emit('activity',value);return value;}
async function updateSelfHost(){
 if(!selfRegistered)return;
 let cameraActive=false;if(window&&!window.isDestroyed())try{cameraActive=await Promise.race([window.webContents.executeJavaScript('Boolean(window.tabletopView?.stream||window.metricView?.stream)'),new Promise(resolve=>setTimeout(()=>resolve(false),500))]);}catch{}
 const spatialState=await api('/api/runtime040/state',{}),alignmentState=await api('/api/alignment041/state',{});
 await api('/api/self/host',{alignmentRegistrationId:alignmentState.selectedRegistrationId||'',alignmentTrialId:alignmentState.selectedTrialId||'',spatialSource:spatialState.binding||{},spatialSelectedId:spatialState.selectedId||'',sessionId:selfHostSession,offline:networkPolicy.enabled,browserReady:!!browser&&!browser.view.webContents.isDestroyed()&&!browser.pending,canvasReady:!!canvas&&!canvas.view.webContents.isDestroyed()&&!canvas.pending,cameraActive,selectedObjectId:knowledgeBridge?.selected()?.id||'',agentActive:!!run||!!pendingAgency043||!!agency043?.busy()});
}
async function api(route,input){
  const agencyAuthority043=agencyScope043.getStore();
  const response=await fetch(origin+route,{method:input===undefined?'GET':'POST',headers:{Authorization:`Bearer ${token}`,'Content-Type':'application/json','X-Fraynix-Interface':selfHostSession,...(agencyAuthority043?{'X-Fraynix-Task':agencyAuthority043.taskId,'X-Fraynix-Effect':agencyAuthority043.nonce}:{})},body:input===undefined?undefined:JSON.stringify(input)});
  const data=await response.json();if(!response.ok)throw Error(data.error||`Engine HTTP ${response.status}`);return data;
}
const measureEnvironment=args=>window.webContents.executeJavaScript('window.environmentEvidence('+JSON.stringify(args)+')');
const environmentEvidence=createEnvironmentEvidence({api,measure:measureEnvironment});
const tileRuntimeSource=fs.readFileSync(path.join(__dirname,'renderer','media-tile-play.js'));
const tileRendererSha256=createHash('sha256').update(tileRuntimeSource).digest('hex');
const legacyTileRuntime=fs.readFileSync(path.join(__dirname,'renderer','media-tile-play-legacy.js'));
const legacyTileHash=createHash('sha256').update(legacyTileRuntime).digest('hex');
const rasterSource=legacyTileRuntime.toString('utf8').replace(/\r\n/g,'\n')
  .split('export function mountTileGame')[0].replace(",'inputDirection'","");
const rasterSha256=createHash('sha256').update(rasterSource).digest('hex');
const tileEvidence=createTileEvidence({
  rendererSha256:tileRendererSha256,
  legacyRendererSha256:legacyTileHash,
  legacyRaster:rasterSha256==='35eab96d8fa510a940cf25b70790f515af2b1dc02ee12ad0aa138d250e1fe6e0',
  api,
  surface:(method,args)=>window.webContents.executeJavaScript('window.tileEvidence['+JSON.stringify(method)+']('+JSON.stringify(args??null)+')'),
  save:(...args)=>nativeExports.save(...args)
});
const tileRendererCall=(method,inputs)=>window.webContents.executeJavaScript(
  'window.tileEvidence['+JSON.stringify(method)+']('+JSON.stringify(inputs)+')');
const avatarLevelRunner=createAvatarLevelRunner({api,rendererSha256:tileRendererSha256,
  replay:(level,inputs)=>tileRendererCall('replay',{level,inputs}),
  render:(level,row)=>tileRendererCall('render',{level,row}),
  progress:status=>emit('avatarLevelProgress',status)
});
async function refresh(){state={...await api('/api/state'),network:networkPolicy.status()};emit('state',state);return state;}
async function engineStart(){
  if(process.env.FRAYNIX_WORKSPACE_PERSISTENT==='1'||(!process.env.FRAYNIX_WORKSPACE_TEST&&process.env.FRAYNIX_WORKSPACE_PERSISTENT!=='0')){runtimeConnection042=await connectRuntime042({repo,project,sessionId:selfHostSession,onState:value=>emit('agent042',value),onError:e=>activity('error',e.message)});origin=runtimeConnection042.origin;token=runtimeConnection042.token;return;}
  await fsp.mkdir(project,{recursive:true});token=randomBytes(32).toString('hex');
  const java=javaExecutable();
  const lib=path.join(repo,'workspace-engine','build','install','workspace-engine','lib','*');
  const engineLog=fs.openSync(path.join(project,'engine.log'),'a');
  const budget082=javaBudget082();
  engine=spawn(java,[...budget082.args,'-cp',lib,'fraymus.workspace.WorkspaceServer'],{cwd:repo,windowsHide:true,env:{...process.env,FRAYNIX_WORKSPACE_PROJECT:project,FRAYNIX_WORKSPACE_TOKEN:token},stdio:['pipe','pipe',engineLog]});
  engine.on('error',e=>activity('error',e.message));
  engine.on('exit',code=>{if(!closing)activity('error',`Java engine stopped (${code})`);});
  await new Promise((resolve,reject)=>{
    const deadline=setTimeout(()=>reject(Error('Java engine did not start within 30 seconds. Build workspace-engine first.')),30000);
    const lines=readline.createInterface({input:engine.stdout});lines.on('line',line=>{fs.appendFileSync(path.join(project,'engine.log'),line+'\n');try{const event=JSON.parse(line);if(event.event==='workspace-ready'){origin=`http://127.0.0.1:${event.port}`;clearTimeout(deadline);resolve();}}catch{}});
    engine.once('error',reject);engine.once('exit',code=>{clearTimeout(deadline);reject(Error(`Engine exited before startup (${code})`));});
  });
  if(budget082.explicit)checkJavaBudget082(budget082,await api('/api/resources082/state',{}));
}
async function openArtifact(artifact){currentArtifact=artifact;if(run)run.created=true;emit('artifact',artifact);await refresh();await canvas.navigate(`${origin}/artifact/${artifact.id}/${artifact.version}/index.html`);return {id:artifact.id,title:artifact.title,version:artifact.version,files:artifact.files,url:canvas.view.webContents.getURL()};}
function calibrationView(job){
  const result=Object.fromEntries(['id','status','phase','reason','completedNativeOperations','selection','evaluation','application','bindingsCurrent','canApply','canRollback'].filter(k=>k in job).map(k=>[k,structuredClone(job[k])]));
  for(const key of ['baselineTraining','fittedTraining','validationBaseline','validationFitted'])if(job[key]){result[key]=structuredClone(job[key]);delete result[key].points;}
  result.definition=structuredClone(job.definition);
  for(const key of ['trainingScene','validationScene']){delete result.definition[key].objects;delete result.definition[key].entityIds;}
  result.trialCount=job.trials.length;
  return result;
}
async function observerSurface(method,value){
  if(!window||window.isDestroyed())throw Error('The native view is unavailable');
  for(let i=0;i<30;i++){if(await window.webContents.executeJavaScript('Boolean(window.nativeObserver)'))break;await new Promise(resolve=>setTimeout(resolve,50));}
  return window.webContents.executeJavaScript('window.nativeObserver['+JSON.stringify(method)+']('+JSON.stringify(value??null)+')',true);
}
async function observeNative(id){
  const viewport=await observerSurface('viewport');const packet=await api('/api/observer/observe',{id,...viewport});await observerSurface('show',packet);return packet;
}
function observerSummary(packet){
  const {id,observer,viewport,visibleEntities,world,worldSha256,origin,readOnly,visibilityMethod}=packet;
  return {id,observer,viewport,visibleEntities,worldSha256,origin,readOnly,visibilityMethod,world:{sceneId:world.sceneId,sceneVersion:world.sceneVersion,authoredVersion:world.authoredVersion,runId:world.runId,tick:world.tick,timeS:world.timeS,source:world.source,status:world.status,grip:world.grip,actuatorRevision:world.actuatorRevision,knownEntities:world.objects.map(o=>({id:o.id,label:o.label,position:o.position}))}};
}
async function executeRaw(tool,args={}){
  if(['browser.navigate','browser.click','browser.type'].includes(tool)){const active=(await api('/api/goals/list',{})).goals.find(g=>['running','waiting-host'].includes(g.status));if(active?.procedure==='browser-perception-v1')throw Error('The Java perception goal owns the browser. Stop it before navigating or acting.');}
  if((run?.needsObserver||run?.needsBody)&&tool.startsWith('observer.')&&run.ownedObserverId){if(tool==='observer.open')throw Error('This task already owns an observer; continue its actions');if(args.id!==run.ownedObserverId)throw Error('Continue the observer owned by this task');}
  if(run?.needsCalibration&&tool.startsWith('calibration.')&&run.ownedCalibrationId){
    if(tool==='calibration.start')throw Error('This task already owns a calibration; continue its actual lifecycle');
    if(args.id!==run.ownedCalibrationId)throw Error('Continue the calibration owned by this task');
  }
  let result;
  switch(tool){
    case 'environment.read':case 'environment.probe':
      result=await environmentEvidence(tool,args);break;
    case 'tile.level':case 'tile.ticks':case 'tile.image':case 'tile.pixels':case 'tile.replay':case 'tile.comparison':
      result=await tileEvidence.read(tool,args);break;
    case 'screen.read':case 'screen.report':result=await agency043.action(tool,args);break;
    case 'agent.report':if((await api('/api/goals/list',{})).goals.some(g=>['running','waiting-host'].includes(g.status))||(await api('/api/workflows/list',{})).workflows.some(g=>['running','waiting-host','queued'].includes(g.status)))throw Error('Finish or stop the active goal before opening another canvas report');
    case 'agent.read':result=await agent042.action(tool,args,captureContext||{});break;
    case 'alignment.read':case 'alignment.report':result=await alignment041.action(tool,args,captureContext||{});break;
    case 'runtime.read':case 'runtime.project':case 'runtime.report':result=await runtime040.action(tool,args,captureContext||{});break;
    case 'self.read':case 'object.read':case 'object.research':case 'object.wait':case 'object.report':await updateSelfHost();result=await knowledgeBridge.action(tool,args,captureContext||{});break;
    case 'tabletop.read':case 'tabletop.answer':case 'tabletop.report':result=await tabletopBridge.action(tool,args,captureContext);break;
    case 'observations.read':case 'observations.start':case 'observations.wait':case 'observations.report':result=await observationBridge.action(tool,args,captureContext);break;
    case 'tracking.read':case 'tracking.start':case 'tracking.wait':case 'tracking.report':case 'tracking.rollback':result=await trackingBridge.action(tool,args,captureContext);break;
    case 'experiment.rehearse':case 'construction.start':case 'creation.start':case 'world.observe':case 'world.arrange':case 'pose.compare':case 'pose.study':case 'pose.read':case 'pose.start':case 'contact.compare':case 'contact.read':case 'force.read':case 'force.start':case 'push.read':case 'push.start':case 'map.read':case 'map.start':case 'space.start':case 'space.export':case 'perception.read':case 'perception.select':case 'perception.start':case 'spatial.read':case 'spatial.start':case 'data.read':case 'data.start':case 'world.model':case 'goal.start':case 'goal.read':case 'goal.cancel':case 'goal.resume':case 'procedures.list':case 'procedure.save':case 'procedure.run':result=await goalBridge.execute(tool,args,captureContext);break;
    case 'workflow.start':case 'workflow.reuse':result=await workflowBridge.execute(tool,args,captureContext);break;
    case 'body.capture':{if(!run?.needsBody||!run.ownedObserverId)throw Error('Body capture requires an owned native body task');result=await executeRaw('observer.capture',{id:run.ownedObserverId});break;}
    case 'body.grab':case 'body.move':case 'body.release':case 'body.cancel':{
      if(run?.needsBody){
        if(!run.ownedObserverId)throw Error('Open the task observer first');
        const allowed=tool==='body.grab'?['entityId']:tool==='body.move'?['target']:[];
        if(Object.keys(args).some(k=>!allowed.includes(k)))throw Error('Send only semantic body fields; the host owns observer/run/grip identifiers');
        const packet=await observeNative(run.ownedObserverId);args={...args,id:run.ownedObserverId};
        if(tool!=='body.cancel')args.observationId=packet.id;
        if(tool!=='body.grab'){args.runId=run.bodyGrab.runId;if(tool!=='body.cancel')args.gripId=run.bodyGrab.id;}
      }
      let receipt=await api('/api/body/action',{...args,action:tool.split('.')[1],operationId:randomUUID()});
      if(run)run.ownedBodyRunId=receipt.runId;
      const deadline=Date.now()+12000;
      while(receipt.status==='pending'){
        if(Date.now()>deadline)throw Error('Native motion did not settle within its time budget; cancel the owned run');
        await new Promise(r=>setTimeout(r,60));receipt=await api('/api/body/operation',{operationId:receipt.id});
      }
      emit('experiment',await api('/api/scene/snapshot',{}));
      if(receipt.status!=='completed')throw Error('Body operation '+receipt.status+': '+(receipt.error||'native operation did not complete'));
      const packet=await observeNative(args.id);result={...observerSummary(packet),receipt};
      if(run){run.observerEvidence=observerSummary(packet);if(tool==='body.grab')run.bodyGrab=receipt;if(tool==='body.move')run.bodyMove=receipt;if(tool==='body.release')run.bodyRelease=receipt;}break;
    }
    case 'scene.export':{const file=await api('/api/scene/export',args);result={package:file,file:await nativeExports.scene(file)};if(run)run.transferEvidence=result.file;emit('nativeExport',result.file);break;}
    case 'scene.import':case 'scene.clone':{
      const input=tool==='scene.clone'?{package:await api('/api/scene/export',args)}:args;
      result=await api('/api/scene/import',input);currentScene=result.scene;emit('scene',currentScene);if(run)run.transferEvidence=result.receipt;await refresh();break;
    }
    case 'run.export':case 'run.csv':case 'run.video':{
      const file=await api('/api/experiment/export',args);
      if(tool==='run.video'){const rendered=await observerSurface('video',file.run);result=await nativeExports.video(file,rendered);emit('nativeVideo',{base64:rendered.base64,mime:rendered.mime});}else result=tool==='run.export'?await nativeExports.run(file):await nativeExports.csv(file);
      if(run)run.transferEvidence=result;emit('nativeExport',result);break;
    }
    case 'observer.open':{
      const observer=await api('/api/observer/open',args);currentObserverId=observer.id;currentScene=await api('/api/scene/read',{id:observer.sceneId});
      await observerSurface('openScene',currentScene);const packet=await observeNative(observer.id);result=observerSummary(packet);if(run){run.observerEvidence=result;run.ownedObserverId=observer.id;}await refresh();break;
    }
    case 'observer.observe':{
      const packet=await observeNative(args.id);currentObserverId=args.id;result=observerSummary(packet);if(run)run.observerEvidence=result;break;
    }
    case 'observer.move':case 'observer.look':case 'observer.focus':case 'observer.inspect':case 'observer.fov':{
      const applied=await api('/api/observer/action',{...args,action:tool.split('.')[1],operationId:randomUUID()});
      const packet=await observeNative(args.id);result={...observerSummary(packet),receipt:applied.receipt};
      if(run){run.observerEvidence=observerSummary(packet);if(tool==='observer.move')run.observerMoved=true;if(tool==='observer.inspect')run.observerInspected=true;}break;
    }
    case 'observer.capture':{
      const packet=await observeNative(args.id);const pixels=await observerSurface('capture',packet);
      if(pixels.observationId!==packet.id||pixels.worldSha256!==packet.worldSha256)throw Error('Native renderer returned a different source');
      const capture=await api('/api/observer/capture',{...pixels,operationId:randomUUID()});emit('observerCapture',{capture,pngBase64:pixels.pngBase64});
      result={id:capture.id,observerId:capture.observerId,observerVersion:capture.observerVersion,pngSha256:capture.pngSha256,bytes:capture.bytes,packet:observerSummary(packet)};
      if(run){run.observerEvidence=observerSummary(packet);run.observerCapture=result;}break;
    }
    case 'observer.history':result=await api('/api/observer/history',args);break;
    case 'observer.replay':{
      const replay=await api('/api/observer/replay',args);currentScene=await api('/api/scene/read',{id:replay.packet.world.sceneId});await observerSurface('openScene',currentScene);await observerSurface('show',replay.packet);emit('observerCapture',replay);
      result={captureId:replay.capture.id,pngSha256:replay.capture.pngSha256,packet:observerSummary(replay.packet)};break;
    }
    case 'calibration.start':{
      const job=await api('/api/calibration/start',args);if(run){run.ownedCalibrationId=job.id;run.calibrationEvidence=job;}result=calibrationView(job);await refresh();break;
    }
    case 'calibration.read':{
      let job=await api('/api/calibration/read',args);
      if(['running','queued'].includes(job.status)){await new Promise(resolve=>setTimeout(resolve,800));job=await api('/api/calibration/read',args);}
      if(run)run.calibrationEvidence=job;result=calibrationView(job);break;
    }
    case 'calibration.cancel':case 'calibration.resume':case 'calibration.apply':case 'calibration.rollback':{
      const action=tool.split('.')[1];const job=await api('/api/calibration/'+action,args);
      if(run){run.calibrationEvidence=job;if(action==='resume')run.ownedCalibrationId=job.id;}
      if(['apply','rollback'].includes(action)){currentScene=await api('/api/scene/read',{id:job.definition.trainingScene.id});emit('scene',currentScene);}
      result=calibrationView(job);await refresh();break;
    }
    case 'calibration.report':{
      const job=await api('/api/calibration/read',args);await openArtifact(await api('/api/calibration/report',args));emit('view','preview');
      const receipt=await execute('canvas.test',{steps:[{selector:'#verdict',expectText:job.evaluation.accepted?'Accepted by declared gates':'Rejected by declared gates'},{selector:'svg',expectCount:2},{selector:'tbody tr',expectCount:job.trials.length}]});
      if(run){run.calibrationEvidence=job;run.calibrationReportId=job.id;}result={id:currentArtifact.id,version:currentArtifact.version,calibrationId:job.id,reportTest:receipt};break;
    }
    case 'dataset.import':{const d=await api('/api/measurement/import',args);result={...d};delete result.csv;delete result.rows;await refresh();break;}
    case 'dataset.read':{const d=await api('/api/measurement/read',args);result={...d,rowCount:d.rows.length,rows:d.rows.slice(0,12)};delete result.csv;break;}
    case 'experiment.compare':{result=await api('/api/measurement/compare',args);if(run)run.comparisonEvidence={id:result.id,runId:result.runId,sceneId:result.sceneId,sceneVersion:result.sceneVersion,passed:result.passed};delete result.points;delete result.definition;await refresh();break;}
    case 'comparison.report':{
      const comparison=await api('/api/measurement/comparison',args);await openArtifact(await api('/api/measurement/report',args));emit('view','preview');
      const receipt=await execute('canvas.test',{steps:[{selector:'#comparison-result',expectText:comparison.passed?'Within declared tolerance':'Outside declared tolerance'},{selector:'#comparison-rows tr',expectCount:comparison.count},{selector:'#source-kind',expectText:comparison.sourceKind}]});
      if(run)run.reportComparisonId=comparison.id;result={id:currentArtifact.id,version:currentArtifact.version,comparisonId:comparison.id,reportTest:receipt};break;
    }
    case 'scene.create':result=await api('/api/scene/save',args);currentScene=result;emit('scene',result);await refresh();break;
    case 'scene.read':result=await api('/api/scene/read',args);currentScene=result;emit('scene',result);break;
    case 'scene.update':result=await api('/api/scene/save',args);currentScene=result;if(run)run.sceneEvidence=null;emit('scene',result);await refresh();break;
    case 'experiment.run':{
      const receipt=await api('/api/experiment/run',args);result={id:receipt.id,sceneId:receipt.sceneId,sceneVersion:receipt.sceneVersion,status:receipt.status,backend:receipt.backend,dt:receipt.dt,final:receipt.final,evaluation:receipt.evaluation};
      if(run)run.sceneEvidence=result;emit('experiment',await api('/api/scene/snapshot',{}));break;
    }
    case 'experiment.reset':result=await api('/api/experiment/control',{action:'reset'});if(run)run.sceneEvidence=null;emit('experiment',result);break;
    case 'localRamp.read':
      if(!agencyScope043.getStore()) throw Error('Start this experiment in chat');
      result=await observeRamp(browser,origin,args.path);
      break;
    case 'blenderRepair.check':
    case 'relayDashboard.check':
    case 'localRamp.check': {
      if(!agencyScope043.getStore()) throw Error('The report check needs its Java mission');
      const report=await api('/api/artifact/read',{id:args.artifact.id});
      if(report.version!==args.artifact.version)throw Error('The saved report revision changed');
      await openArtifact(report);
      emit('view','preview');
      result=await execute('canvas.test',{steps:args.steps});
      break;
    }
    case 'browser.navigate':result=await browser.navigate(args.url);break;
    case 'browser.observe':result=await browser.observe();break;
    case 'browser.click':result=await browser.act(args,'click');break;
    case 'browser.type':result=await browser.act(args,'type');break;
    case 'canvas.write':result=await openArtifact(await api('/api/artifact/write',args));break;
    case 'canvas.read':result=await api('/api/artifact/read',args);break;
    case 'canvas.open':result=await openArtifact(await api('/api/artifact/read',args));break;
    case 'canvas.observe':if(!currentArtifact)throw Error('Create or open an artifact first');result=await canvas.observe();break;
    case 'canvas.test':{
      if(!currentArtifact)throw Error('Open an artifact first');
      await canvas.navigate(`${origin}/artifact/${currentArtifact.id}/${currentArtifact.version}/index.html`);
      const checks=await canvas.test(args.steps,agencyScope043.getStore()?agency043.onTestStep:undefined);
      result=await api('/api/artifact/test',{id:currentArtifact.id,version:currentArtifact.version,steps:args.steps,checks});currentArtifact.test=result;emit('artifact',currentArtifact);break;
    }
    case 'artifacts.list':result=(await refresh()).artifacts;break;
    case 'skills.list':result=(await refresh()).skills;break;
    case 'skill.save':if(!currentArtifact)throw Error('Open an artifact first');result=await api('/api/skill/save',{...args,id:currentArtifact.id});await refresh();break;
    case 'skill.run':{
      const skill=await api('/api/skill/read',args);await execute('canvas.write',{title:skill.title+' · '+new Date().toLocaleTimeString(),files:skill.files,sources:skill.sources});
      result=await execute('canvas.test',{steps:skill.tests});break;
    }
    case 'memory.search':result=await api('/api/host/skill',{name:'memory.search',args});break;
    default:throw Error(`Unknown executable tool: ${tool}`);
  }
  activity('tool',tool,{args:tool==='canvas.write'?{title:args.title,files:Object.keys(args.files)}:tool==='dataset.import'?{title:args.title,filename:args.filename,sourceKind:args.sourceKind}:args,result:JSON.stringify(result).slice(0,1400)});
  const recordedArgs=tool==='canvas.write'?{...args,files:Object.keys(args.files)}:tool==='dataset.import'?{title:args.title,filename:args.filename,sourceKind:args.sourceKind,sourceSha256:result.sourceSha256}:args;
  const recordedResult=tool==='canvas.read'?{id:result.id,title:result.title,version:result.version,files:result.files,test:result.test}:result;
  await api('/api/event',{kind:'tool_completed',data:{tool,args:recordedArgs,result:recordedResult}});
  return result;
}
async function episodeStep(context,step){if(context?.episodeStarted)await api('/api/learning/step',{id:context.id,step});}
async function execute(tool,args={}){
  const context=captureContext,started=Date.now();let result;
  try{result=await executeRaw(tool,args);}
  catch(error){if(selfRegistered)await api('/api/self/receipt',{tool,ok:false,reason:error.message}).catch(()=>{});await episodeStep(context,{tool,ok:false,failure:failureClass(error),elapsedMs:Date.now()-started});throw error;}
  const repeated=observeProgress(context,tool,result);
  const step={tool,ok:true,failure:tool==='canvas.test'&&!result.passed?'test-failed':repeated&&context?.needsArtifact&&!context.created?'repeated-observation':'none',elapsedMs:Date.now()-started};
  if(result?.observation){step.observationId=result.observation;step.controlCount=result.controls?.length||0;}
  if(tool==='canvas.write'||tool==='canvas.read'){step.artifactId=result.id;step.artifactVersion=result.version;}
  if(tool==='canvas.test'){step.artifactId=currentArtifact.id;step.artifactVersion=currentArtifact.version;step.testPassed=result.passed;}
  if(context?.transition&&context.transition!=='none')step.transition=context.transition;
  if(selfRegistered)await api('/api/self/receipt',{tool,ok:true,reason:'Actual host execution returned'}).catch(()=>{});
  await episodeStep(context,step);return result;
}
// Retained manual controller rehearsal/test seam. Chat decisions are owned by Java.
async function controlledExecute(next,policy){
 const result=await performControlled(next,policy,browser.latest,async(tool,args,transition)=>{if(captureContext)captureContext.transition=transition;return execute(tool,args);});
 if(result.decision.transition!=='none')activity('learning','Learned controller requested a fresh observation',{policyVersion:policy.version,transition:result.decision.transition});
 return result;
}
async function learnFromEpisodes({proof=false,automatic=false}={}){
  if(run||learningJob)throw Error('Finish the current task before evaluating learning');
  const controller=new AbortController();learningJob=controller;
  const checkStop=()=>{if(controller.signal.aborted)throw Error('Learning cancelled');};
  let proofEpisode,candidateId;
  try{
    if(proof){
      emit('run',{active:true,phase:'Recording a real controller failure'});
      proofEpisode=randomUUID();await api('/api/learning/begin',{id:proofEpisode,taskKind:'controller-rehearsal',goal:'Independent stale control rehearsal'});
      const failed=await rehearse(controller.signal);checkStop();
      if(failed.passed||failureClass(failed.error)!=='stale-observation')throw Error('Rehearsal did not produce the expected actual stale-reference rejection');
      await api('/api/learning/step',{id:proofEpisode,step:{tool:'browser.click',ok:false,failure:'stale-observation'}});
      await api('/api/learning/end',{id:proofEpisode,status:'failed'});proofEpisode=null;
      activity('learning','Recorded a real rejected stale browser action in a separate fixture');
    }
    const snapshot=(await refresh()).learning;
    if(!snapshot.episodes.some(e=>e.status!=='running'&&e.steps.some(s=>['stale-observation','repeated-observation'].includes(s.failure))))return {unchanged:true};
    emit('run',{active:true,phase:'Learning from recorded outcomes'});
    const summaries=snapshot.episodes.map(e=>({id:e.id,status:e.status,steps:e.steps.filter(s=>['stale-observation','repeated-observation'].includes(s.failure)).slice(-16).map(s=>({tool:s.tool,failure:s.failure}))}));
    const learned=await trainController({activePolicy:snapshot.activePolicy,controllerMemory:snapshot.controllerMemory,episodes:summaries},{signal:controller.signal});checkStop();
    if(!learned.proposal){if(!automatic)activity('learning','Current controller already covers the recorded failures');return {unchanged:true};}
    if(snapshot.candidates.some(c=>c.parentGeneration===snapshot.generation&&c.policy.refreshStale===learned.proposal.policy.refreshStale&&c.policy.observationLimit===learned.proposal.policy.observationLimit&&['promoted','rejected'].includes(c.status))){if(!automatic)activity('learning','This candidate was already evaluated for the active parent; no duplicate replay');return {unchanged:true};}
    const candidate=await api('/api/learning/propose',{parentVersion:snapshot.activePolicy.version,parentGeneration:snapshot.generation,...learned.proposal});
    candidateId=candidate.id;
    activity('learning',`Candidate controller v${candidate.policy.version} proposed from ${candidate.episodes.length} recorded episode(s)`,{candidateId:candidate.id,policy:candidate.policy,prototypeUpdates:candidate.controllerMemory?.totalUpdates});await refresh();checkStop();
    const report=await replay(snapshot.activePolicy,candidate.policy,{signal:controller.signal,onProgress:id=>{emit('run',{active:true,phase:'Independent replay: '+id});activity('replay',id);}});checkStop();
    const result=await api('/api/learning/evaluate',{candidateId:candidate.id,...report});
    candidateId=null;
    activity('learning',result.accepted?`Promoted controller v${candidate.policy.version}: ${result.baselinePassed}/8 â†’ ${result.candidatePassed}/8 replay cases passed`:'Candidate rejected: no verified gain or a regression',{evaluationId:result.id,baselineFailures:result.baselineFailures,candidateFailures:result.candidateFailures,regression:result.regression});
    return result;
  }catch(error){if(controller.signal.aborted)throw Error('Learning cancelled');throw error;}
  finally{
    if(candidateId)await api('/api/learning/cancel',{id:candidateId,status:controller.signal.aborted?'cancelled':'failed'}).catch(()=>{});
    if(proofEpisode)await api('/api/learning/end',{id:proofEpisode,status:controller.signal.aborted?'cancelled':'failed'}).catch(()=>{});
    learningJob=null;emit('run',{active:false});if(!closing)await refresh();
  }
}
// Presentation of Java-owned facts only. Never selects a tool, goal stage or skill.
async function mission044(id){
 const g=await api('/api/agency043/read',{id}),c=g.context044||{},task={};
 for(const k of ['id','goal','model','mode','family044','status','reason','turn','failures','resumes','generation','createdAt','finishedAt','outcome','savedRecipe','usedRecipe','summary','timing052','diagnostics052','refusal106'])if(g[k]!==undefined)task[k]=g[k];
 if(g.chainRecommendation){
  task.recommendedChain={model:g.model, choice:g.recommendedChain?.choice, question:g.chainRecommendationQuestion};
 }
 if(g.localWorkflow){
  task.localWorkflow=true;
  task.workflowSelection=g.history.find(row=>row.kind==='local-workflow-selected')?.detail;
  if(g.localWorkflowQuestion)task.localWorkflowQuestion=g.localWorkflowQuestion;
  if(g.localWorkflowReview&&!g.selectedLocalWorkflow)task.localWorkflowReview=g.localWorkflowReview;
 }
 if(g.rampTraceChain){
  task.rampTraceChain={approved:!!g.rampTraceChainApproved, pause:!!g.rampTraceChain.pauseAfterComparison,
   comparisonVerified:!!c.rampVerified, summaryStarted:!!c.ownedWorkflowId, winner:c.chainHandoff?.winner,
   traceRows:c.chainHandoff?.traceRows};
 }
 if(g.relayClearanceChain){
  task.relayClearanceChain={approved:!!g.relayClearanceChainApproved, course:g.relayClearanceChain.course,
   manifest:g.relaySource.manifestSha256, pause:!!g.relayClearanceChain.pauseAfterPlaytest,
   comparisonVerified:!!c.chainHandoff, summaryStarted:!!c.relayDashboard,
   input:c.chainHandoff?.report, crossings:c.chainHandoff?.audit?.crossings};
 }
 task.frames=g.frames?.length||0;task.history=(g.history||[]).slice(-12).map(r=>({kind:r.kind,at:r.at,sha256:r.sha256,tool:r.detail?.tool,reason:r.detail?.reason,verified:r.detail?.verified}));
 const reviewRoute=g.selectedLocalWorkflow||g.localWorkflowReview||g.localWorkflow?.quickProcedure;
 const quickScope=Boolean(g.localWorkflow?.routingPolicy);
 const reviewed=g.rampTraceChain||g.relayClearanceChain||g.chainRecommendation;
 const shownBindings=reviewed?{}:quickScope?(reviewRoute==='input-summary-workflow-104-v1'&&g.localWorkflow.dataset?{dataset:g.bindings044.dataset}:{}):(g.bindings044||{});
 const sources=Object.entries(shownBindings).map(([kind,b])=>({kind,...(Array.isArray(b)?{ids:b}:{...Object.fromEntries(['id','datasetId','sceneId','worldId','objectId','pusherId','mapId','referenceId','sourceArtifactId','sourceVersion','sourceFile','version','expectedVersion','expectedRevision','expectedHash','sourceSha256','title','sourceKind'].filter(k=>b?.[k]!==undefined).map(k=>[k,b[k]]))})}));
 if(g.initialArtifact&&!quickScope&&!reviewed)sources.push({kind:'initial artifact',...g.initialArtifact});
 if(g.rampSource&&(!g.chainRecommendation||g.rampTraceChain)&&(!quickScope||reviewRoute==='local-ramp-comparison-v1'))sources.push({kind:g.rampSource.csvSha256?'local ramp CSV':'local ramp input',id:g.rampSource.id,version:g.rampSource.version});
 const chainComparison=g.rampTraceChain&&c.rampVerified&&c.ownedRampMission?c.ownedRampMission:null;
 const chainPlaytest=g.relayClearanceChain&&c.chainHandoff?c.ownedGameTask115:null;
 let child=null;
 if(g.rampTraceChain&&c.ownedWorkflowId)child=await api('/api/workflows/read',{id:c.ownedWorkflowId});
 else if(c.ownedRampMission)child=await api('/api/ramp-mission/read',{id:c.ownedRampMission});
 else if(c.ownedGoalId)child=await api('/api/goals/read',{id:c.ownedGoalId});
 else if(c.ownedWorkflowId)child=await api('/api/workflows/read',{id:c.ownedWorkflowId});
 else if(c.ownedGameTask115)child=await api('/api/game-tasks115/read',{id:c.ownedGameTask115});
 const result=g.report044?.artifact||g.completion044?.relayDashboard||g.completion044?.javaGoal?.report||g.completion044?.javaWorkflow?.report||g.report||g.artifact||(g.relayClearanceChain&&!chainPlaytest?null:child?.report)||null;
 const finishedRelay=task.relayClearanceChain&&g.status==='completed';
 return{task,sources,chainComparison,chainPlaytest,evidence:g.completion044||{},child:child&&!finishedRelay?Object.fromEntries(['id','status','step','stage','reason','procedure','metrics','audit','diagnosis','lesson','trials','repairs','counterfactual045','savedSkill','draftNumber','resumes','attempt','report','currentChild','implementation103','profile101','qualification104','qualification105','activeWorkflow105','cost105','auditHistory','graph','graphSha256','stages','diagnostics','worldBinding','inputFormat'].filter(k=>child[k]!==undefined).map(k=>[k,child[k]])):null,result,skill:g.savedRecipe||g.usedRecipe||g.completion044?.javaGoal?.savedSkill||g.completion044?.javaWorkflow?.savedSkill||child?.savedSkill||null,scope:'Actual retained Java task and source selections. A past result is not a new camera observation or proof of improved model weights.'};
}
async function openMissionResult(mission) {
  const {child, result} = mission;
  const relay = child?.procedure === 'relay-playtest-v1'
    ? await api('/api/game-tasks115/verify', {id: child.id}) : null;
  if (child?.procedure === 'blender-gap-repair-v1') await api('/api/game-tasks115/verify', {id: child.id});
  if(['local-ramp-experiment-v1','local-ramp-comparison-v1'].includes(child?.procedure))await api('/api/ramp-mission/verify',{id:child.id});
  const artifact = await api('/api/artifact/read', {id: result.id});
  if (artifact.version !== result.version) {
    throw Error('The saved result has a later revision; this task retains its original version reference');
  }
  const opened = await openArtifact(artifact);
  emit('view', 'preview');
  if (relay) {
    const receipt = await execute('canvas.test', {steps: [
      {selector: 'h1', expectText: relay.audit.title},
      {selector: 'tbody tr', expectCount: relay.audit.crossings},
      {selector: 'a[href="playtest.json"]', expectCount: 1}
    ]});
    if (!receipt.passed) throw Error('The Relay report failed its display checks');
  }
  return opened;
}
function creationSelection(){return inputs100.binding();}
let currentObservation158=null,currentCalibrated159=null,currentRecorded162=null;
function bindings044(){const b={scene:currentScene,dataset:currentDataset,spatial:currentSpatial,pose:currentPose,world:currentPersistentWorld,push:pushSelection(),mapping:currentMapSelection,creation:creationSelection(),knowledge:knowledgeBridge?.selected(),tabletop:tabletopBridge?.selected(),observations:observationBridge?.selection(),metric:observationBridge?.metricSelection?.(),tracking:trackingBridge?.selected(),verifiedObservation:currentObservation158,calibratedObservation:currentCalibrated159,recordedSmall:currentRecorded162};return Object.fromEntries(Object.entries(b).filter(([,v])=>v!=null));}
async function startAgent(goal,model,extra={},plainOnly=false){
 if(run||learningJob||manualBusy||pendingAgency043)throw Error('Finish or stop the current operation first');if(typeof goal!=='string'||!goal.trim()||goal.length>8000)throw Error('Enter a request up to8000characters');
 const requiresRamp=!extra.chainRecommendation&&rampRequest(goal);
 const knownRampBinding=requiresRamp||extra.chainRecommendation||localWorkflowRequest(goal);
 const visibleRamp=rampPath(browser.view.webContents.getURL(),origin);
 if(requiresRamp&&!visibleRamp)throw Error('Open a saved ramp input in the local browser first');
 const generation=agencyLaunchGeneration043;
 pendingAgency043++;
 emit('run',{active:true,goal,model,phase:'Java is admitting and routing the request'});
 try {
  const plain=!knownRampBinding&&!extra.family&&goal.length<=1200
   ?await api('/api/requests/plain-workflow-intent',{request:goal}):null;
  if(generation!==agencyLaunchGeneration043)return {stopped:true};
  if(plainOnly&&!plain?.matched)throw Error('What should I do? Ask how far an object moved in the selected recording, which saved ramp goes farther, or to turn a CSV into JSON. Select a local model for other requests.');
  const sourcePath=knownRampBinding||plain?.needsRampInput?visibleRamp:'';
  await inputs100.beforeStart();
  const settings=await window.webContents.executeJavaScript('window.agency043View?.settings()||({visionModel:""})');
  if(generation!==agencyLaunchGeneration043)return {stopped:true};
  await updateSelfHost();
  if(generation!==agencyLaunchGeneration043)return {stopped:true};
  if(plain?.matched)delete extra.browserContract126;
  return await agency043.begin({goal,model,visionModel:settings.visionModel||'',artifactId:currentArtifact?.id||'',
   bindings:{...bindings044(),...(sourcePath?{rampInput:{path:sourcePath}}:{})},...extra});
 } finally {
  pendingAgency043--;
  if(!agency043.busy())emit('run',{active:false});
 }
}
function startCreationAgent(goal,model,options={}){return startAgent(goal,model,{family:'creation',options});}
function startWorkflowAgent(goal,model,options={}){return startAgent(goal,model,{family:'workflow',options});}
async function stopAgent(){agencyLaunchGeneration043++;if(pendingAgency043||agency043?.busy()){await agency043.cancel();emit('run',{active:false});return{stopped:true};}if(learningJob){learningJob.abort();activity('stopped','Learning evaluation cancelled; unfinished candidates remain unpromoted');}if(!run)return;run.cancelled=true;await knowledgeBridge?.cancelOwned(run);browser.cancelPending();canvas.cancelPending();const active=run.requestId;if(active)await api('/api/cancel',{requestId:active});if(run.ownedBodyRunId)await api('/api/body/cancel',{id:run.ownedObserverId,runId:run.ownedBodyRunId});if(run.ownedCalibrationId)await api('/api/calibration/cancel',{id:run.ownedCalibrationId});if(run.ownedWorkflowId)await workflowBridge.execute('workflow.cancel',{id:run.ownedWorkflowId});if(run.ownedGoalId)await goalBridge.cancelGeneration(run.ownedGoalId);if(run.ownedGoalId)await api('/api/goals/cancel',{id:run.ownedGoalId});if(run.observationRunId)await api('/api/observations/stop',{id:run.observationRunId}).catch(()=>{});if(run.trackingJobId)await api('/api/tracking/cancel',{id:run.trackingJobId});activity('stopped','Takeover requested; no further agent actions will run');}
const starter=`<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><style>body{background:#edf6f2;color:#173a35;font:18px system-ui;display:grid;place-items:center;min-height:90vh}main{background:white;padding:36px;border:1px solid #b9d1c7;border-radius:20px;max-width:540px}h1{font-size:36px}output{font-size:64px;display:block;margin:20px 0}button{font:inherit;padding:12px 18px;border:0;border-radius:10px;background:#165e4d;color:white;margin-right:8px}p{line-height:1.5}</style></head><body><main><p>FRAYNIX / LIVE CREATION CANVAS</p><h1>Your first working artifact</h1><p>This is an actual interactive application. Change its source, ask the agent to improve it, or test its behavior.</p><output id="count">0</output><button id="add">Add one</button><button id="reset">Reset</button><script>let count=0;document.querySelector('#add').onclick=()=>document.querySelector('#count').textContent=String(++count);document.querySelector('#reset').onclick=()=>{count=0;document.querySelector('#count').textContent='0'};</script></main></body></html>`;
async function guidedProofRaw(){
  if(run)throw Error('Stop the agent before running the guided proof');
  await execute('browser.navigate',{url:origin+'/welcome'});let observation=await execute('browser.observe');
  const input=observation.controls.find(c=>c.label.startsWith('Experiment name'));
  observation=await execute('browser.type',{observation:observation.observation,ref:input.ref,text:'Verified workspace'});
  const button=observation.controls.find(c=>c.label==='Record experiment');
  const changed=await execute('browser.click',{observation:observation.observation,ref:button.ref});
  if(!changed.text.includes('Recorded: Verified workspace'))throw Error('The live browser did not reflect the action');
  await execute('canvas.write',{title:'Verified counter',files:{'index.html':starter},sources:[origin+'/welcome']});
  const proof=await execute('canvas.test',{steps:[{selector:'#count',expectText:'0'},{selector:'#add',action:'click'},{selector:'#count',expectText:'1'},{selector:'#reset',action:'click'},{selector:'#count',expectText:'0'}]});
  if(!proof.passed)throw Error('Canvas proof failed');
  await execute('skill.save',{name:'interactive-counter',description:'Create and verify a counter with Add and Reset controls.'});
  activity('complete','Browser interaction, runnable artifact, five checks and reusable skill verified.');return proof;
}
async function guidedProof(){
  const context={id:randomUUID(),episodeStarted:false,observed:0,needsArtifact:false};
  await api('/api/learning/begin',{id:context.id,taskKind:'artifact-task',goal:'Guided browser/canvas proof'});context.episodeStarted=true;captureContext=context;let status='failed';
  try{const result=await guidedProofRaw();status='verified';return result;}
  finally{captureContext=null;await api('/api/learning/end',{id:context.id,status});await refresh();}
}
function validSender(event){if(!window||event.sender!==window.webContents||event.senderFrame!==window.webContents.mainFrame)throw Error('This surface has no workspace capability');}
async function launchGame(){
  if(gameProcess&&gameProcess.exitCode===null)return {launched:true,pid:gameProcess.pid,alreadyRunning:true};
  const gameLib=path.join(repo,'build','install','Fraynix-Studio','lib','*');
  if(!fs.existsSync(path.dirname(gameLib)))throw Error('Build the preserved Game Lab with gradlew installDist');
  const java=javaExecutable();
  const logPath=path.join(project,'game-lab.log'),gameLog=fs.openSync(logPath,'a');
  const args=[...gameJvmFlags(),'--enable-native-access=ALL-UNNAMED',`-Dfraynix.studio.workspace=${path.join(project,'game-lab')}`,'-Dfraynix.windowTitle=Fraynix Workspace | Game Lab'];
  if(process.env.FRAYNIX_WORKSPACE_TEST)args.push(`-Dfraynix.captureOnStartup=${path.join(project,'game-lab-start.png')}`);
  args.push('-cp',gameLib,'Main','--mario');
  gameProcess=spawn(java,args,{cwd:path.join(repo,'build','install','Fraynix-Studio'),windowsHide:true,stdio:['ignore',gameLog,gameLog]});
  await new Promise((resolve,reject)=>{gameProcess.once('error',reject);setTimeout(()=>gameProcess.exitCode===null?resolve():reject(Error('Game Lab failed to start; inspect '+logPath)),1200);});
  activity('game','Game Lab started in separate project storage',{pid:gameProcess.pid});return {launched:true,pid:gameProcess.pid,log:logPath};
}
function layout(input){for(const kind of ['browser','canvas']){const rect=input[kind];if(!rect)continue;const [w,h]=window.getContentSize();const x=Math.max(0,Math.min(w,Math.round(rect.x))),y=Math.max(0,Math.min(h,Math.round(rect.y)));const width=Math.max(1,Math.min(w-x,Math.round(rect.width))),height=Math.max(1,Math.min(h-y,Math.round(rect.height)));const surface=kind==='browser'?browser:canvas;surface.view.setBounds(kind==='canvas'&&rect.visible===false?{x:0,y:0,width:640,height:480}:{x,y,width,height});surface.view.setVisible(rect.visible!==false);surfacesVisible[kind]=rect.visible!==false;}}
// Faithful application export: the shell and child WebContents have separate compositor surfaces.
async function captureComposite(){
  const shell=await window.capturePage(),size=window.getContentSize();
  const layers=[];for(const kind of ['browser','canvas'])if(surfacesVisible[kind]){const surface=kind==='browser'?browser:canvas;layers.push({bounds:surface.view.getBounds(),image:(await surface.view.webContents.capturePage()).toDataURL()});}
  const input={shell:shell.toDataURL(),layers,sx:shell.getSize().width/size[0],sy:shell.getSize().height/size[1]};
  return window.webContents.executeJavaScript(`(async()=>{const data=${JSON.stringify(input)};const load=src=>new Promise((resolve,reject)=>{const i=new Image();i.onload=()=>resolve(i);i.onerror=reject;i.src=src});const base=await load(data.shell),c=document.createElement('canvas');c.width=base.naturalWidth;c.height=base.naturalHeight;const ctx=c.getContext('2d');ctx.drawImage(base,0,0);for(const layer of data.layers){const image=await load(layer.image),r=layer.bounds;ctx.drawImage(image,r.x*data.sx,r.y*data.sy,r.width*data.sx,r.height*data.sy);}return c.toDataURL('image/png').split(',')[1];})()`);
}
async function buildWorkbenchFray(args) {
  const {pauseAfterFirst=false,...confirmation}=args;
  if(typeof pauseAfterFirst!=='boolean')throw Error('Choose whether to pause after the first conversion');
  const prepared=await api('/api/requests/fray-prepare',confirmation);
  let proof=prepared;
  if(prepared.commitReady){
    const saveStarted=performance.now();
    proof=await api('/api/requests/fray-chain-resume-save',confirmation);
    activity('request-recovery','Finished interrupted Fray artifact save',{
      reviewId:confirmation.id,saveMs:Math.round(performance.now()-saveStarted)
    });
  }else if(prepared.dataCommitReady){
    proof=await api('/api/requests/fray-finish',{...confirmation,htmlSha256:prepared.htmlSha256});
  }else if(prepared.preview){
    const previous=canvas.view.webContents.getURL();
    try{
      const rebuildStarted=performance.now();
      const url=origin+prepared.preview;
      const response=await fetch(url,{redirect:'error'});
      if(!response.ok||createHash('sha256')
        .update(Buffer.from(await response.arrayBuffer())).digest('hex')!==prepared.htmlSha256)
        throw Error('The reviewed browser program changed');
      emit('view','preview');
      await canvas.navigate(url);
      const checks=await canvas.test(prepared.steps);
      const bound={...confirmation,htmlSha256:prepared.htmlSha256};
      if(prepared.chain){
        const next=await api('/api/requests/fray-chain-advance',{...bound,checks});
        if(pauseAfterFirst){
          const task=await api('/api/requests/read',{id:confirmation.id});
          return {paused:true,task};
        }
        const secondStarted=performance.now();
        const result=await canvas.test(next.steps);
        proof=await api('/api/requests/fray-chain-finish',{...bound,handoff:next.handoff,checks:result});
        if(prepared.resuming){
          activity('request-recovery','Recovered Fray handoff verified',{
            reviewId:confirmation.id,rebuildMs:Math.round(secondStarted-rebuildStarted),
            secondStepMs:Math.round(performance.now()-secondStarted)
          });
        }
      }else{
        proof=await api('/api/requests/fray-finish',{...bound,checks});
      }
    }catch(error){
      await canvas.navigate(previous.startsWith(origin+'/')?previous:origin+'/welcome').catch(()=>{});
      throw error;
    }
  }
  return proof;
}

async function runClassificationPlan({id,decisionSha256,pauseAfterNext=false}) {
  if(typeof pauseAfterNext!=='boolean')throw Error('Choose whether to pause after the next procedure');
  if(decisionSha256)await api('/api/requests/routing-confirm',{id,decisionSha256});
  for(let count=0;count<6;count++){
    const {plan,child}=await api('/api/requests/routing-next',{id});
    if(!child)return plan;
    await buildWorkbenchFray({id:child.id,reviewSha256:child.reviewSha256});
    const last=await api('/api/requests/routing-accept',{id,childId:child.id});
    if(last.status==='verified'||pauseAfterNext)return last;
  }
  throw Error('Routing plan exceeded the procedure limit');
}

async function openRoutedDashboard({verifyOnly=false,compare=false,pair,keyColumn,exportCsv=false}) {
  if(typeof verifyOnly!=='boolean'||typeof compare!=='boolean')throw Error('Choose a routed report to build or recheck');
  if(keyColumn!==undefined&&(!compare||typeof keyColumn!=='string'||!keyColumn.trim()))
    throw Error('Choose an original key column for the comparison');
  if(typeof exportCsv!=='boolean'||exportCsv&&(!verifyOnly||!compare||!pair||keyColumn===undefined))
    throw Error('Recheck a saved matched comparison before exporting');
  if(keyColumn!==undefined&&verifyOnly&&!pair)throw Error('Build a matched routed CSV comparison first');
  let sources;
  if(compare&&verifyOnly&&pair){
    if(typeof pair.earlier!=='string'||typeof pair.later!=='string')throw Error('Choose the original two export IDs');
    const [baseline,file]=await Promise.all([nativeExports.routedCsv(pair.earlier),nativeExports.routedCsv(pair.later)]);
    sources={baseline,file};
  }else sources=compare?await nativeExports.routedCsvPair():{file:await nativeExports.routedCsv()};
  const retained=async()=>({
    file:await nativeExports.routedCsv(sources.file.exportId),
    ...(sources.baseline?{baseline:await nativeExports.routedCsv(sources.baseline.exportId)}:{}),
    ...(keyColumn!==undefined?{keyColumn}:{})
  });
  if(keyColumn!==undefined)sources.keyColumn=keyColumn;
  return openRoutedReport(sources,retained,{verifyOnly,exportCsv});
}

async function comparisonSources(id) {
  const comparisonImport = await nativeExports.comparisonCsv(id);
  const {earlier,later,keyColumn} = comparisonImport.receipt.source;
  const [baseline,file] = await Promise.all([
    nativeExports.routedCsv(earlier.exportId), nativeExports.routedCsv(later.exportId),
  ]);
  return {comparisonImport,baseline,file,keyColumn};
}

async function comparisonChartRequest({request, lastSummary}) {
  const intent=await api('/api/requests/comparison-chart-intent',{request});
  if(!intent.matched)return intent;
  let plan=intent.plan;
  const exportId=plan?.exportId||intent.exportId||(intent.action==='name'?lastSummary:null);
  if(!exportId)throw Error('Summarize the comparison CSV you want to name first.');
  const readSources=()=>comparisonSources(exportId).catch(error=>{
    throw new Error('Unable to open the named comparison evidence. '+error.message,{cause:error});
  });
  const sources=await readSources();
  if(!plan)plan=await api('/api/requests/comparison-chart-pin',{request,...sources});
  if(intent.action==='name')return{matched:true,action:'name',...plan};
  const flags={comparisonChartId:plan.comparisonChartId};
  const chart=await openRoutedReport({...sources,...flags},async()=>({...await readSources(),...flags}),{verifyOnly:plan.verifyOnly});
  return{matched:true,action:'chart',...chart};
}

function displayedArtifact() {
  if (currentArtifact && canvas.view.webContents.getURL() ===
      origin + '/artifact/' + currentArtifact.id + '/' + currentArtifact.version + '/index.html') {
    return {canvas: {id: currentArtifact.id, version: currentArtifact.version}};
  }
  return {};
}

async function chartBriefingRequest({request}) {
  const followup = {request, ...displayedArtifact()};
  const intent=await api('/api/requests/chart-briefing-intent',followup);
  if(!intent.matched||intent.message)return intent;
  let plan=intent.plan;
  const exportId=plan?.exportId||intent.exportId;
  const retained=()=>comparisonSources(exportId).catch(error=>{
    throw new Error('Unable to recheck the briefing’s original comparison. '+error.message,{cause:error});
  });
  const sources=await retained();
  if(!plan)plan=await api('/api/requests/chart-briefing-pin',{...followup,...sources});
  const flags={chartBriefingId:plan.chartBriefingId};
  const proof=await openRoutedReport({...sources,...flags},async()=>({...await retained(),...flags}),{verifyOnly:plan.verifyOnly});
  return {matched:true,...proof};
}

function explanationSources(exportId) {
  return comparisonSources(exportId).catch(error => {
    throw new Error('Unable to recheck the original briefing evidence. ' + error.message, {cause: error});
  });
}

async function openExplanationAudit(plan) {
  const sources = async () => ({...await explanationSources(plan.exportId), explanationAuditId: plan.id});
  return openRoutedReport(await sources(), sources, {verifyOnly: plan.verifyOnly});
}

async function explanationAuditChat({request}) {
  const followup = {request, ...displayedArtifact()};
  const intent = await api('/api/requests/explanation-audit-intent', followup);
  if (!intent.matched) return intent;
  const plan = intent.plan ?? await api('/api/requests/explanation-audit-start',
    {...followup, ...await explanationSources(intent.exportId)});
  return plan.status === 'ready' ? {matched: true, ...await openExplanationAudit(plan)} : {matched: true, plan};
}

async function showHypothesisReport(experiment) {
  const ref = experiment.artifact;
  const artifact = await api('/api/artifact/read',{id:ref.id});
  if (artifact.version !== ref.version) throw Error('The saved experiment artifact revision changed.');
  await openArtifact(artifact);
  emit('view','preview');
  const checks = await canvas.test(experiment.steps);
  const checked = await api('/api/requests/hypothesis-browser-checks',{id:experiment.id,version:ref.version,checks});
  currentArtifact = await api('/api/artifact/read',{id:ref.id});
  emit('artifact',currentArtifact);
  return checked;
}

async function explanationAuditSubmit(input) {
  const plan = await api('/api/requests/explanation-audit-submit', input);
  return plan.status === 'ready' ? openExplanationAudit(plan) : {plan};
}

async function summarizeRoutedComparison({verifyOnly=false,exportId,explorer=false,story=false,exportStory=false,explorerLesson,briefingId}={}) {
  if(typeof verifyOnly!=='boolean'||typeof explorer!=='boolean'||typeof story!=='boolean'||
      (verifyOnly||explorer||story)&&typeof exportId!=='string')
    throw Error('Summarize a comparison CSV first');
  if(typeof exportStory!=='boolean'||exportStory&&(!verifyOnly||!story))
    throw Error('Recheck a saved change story before exporting');
  const readSources=async id=>({
    ...await comparisonSources(id),...(explorer?{explorer:true}:{}),...(story?{story:true}:{}),
    ...(explorerLesson!==undefined?{explorerLesson}:{}),...(briefingId!==undefined?{briefingId}:{})
  });
  const sources=await readSources(exportId);
  const result=await openRoutedReport(sources,()=>readSources(sources.comparisonImport.receipt.id),{verifyOnly});
  if(!exportStory)return result;
  const artifact=await checkedRoutedDashboard(result);
  const source={comparisonExportId:result.comparisonExportId,artifact:result.artifact,htmlSha256:result.htmlSha256};
  if (briefingId!==undefined) source.briefingId=briefingId;
  return nativeExports.save(briefingId===undefined?'comparison-change-story':'comparison-briefing',
    'html',artifact.contents['index.html'],source,result.htmlSha256);
}

async function pairedComparisonSources(ids) {
  if(!Array.isArray(ids)||ids.length!==2||ids.some(id=>typeof id!=='string')||ids[0]===ids[1])
    throw Error('Choose two distinct verified comparison exports');
  const [first,secondSource]=await Promise.all(ids.map((id,index)=>comparisonSources(id).catch(error=>{
    throw new Error('Source '+(index+1)+': '+error.message,{cause:error});
  })));
  return {...first,secondSource};
}

async function comparisonBriefingCatalog({cursor=0}={}) {
  if (!Number.isSafeInteger(cursor)||cursor<0) throw Error('Invalid comparison catalog position');
  const distinct = new Set();
  for await (const entry of nativeExports.comparisonEntries()) distinct.add(entry.id);
  const ids = [...distinct].reverse();
  const end = cursor+24;
  const {sources} = await api('/api/requests/comparison-briefing-catalog',{exportIds:ids.slice(cursor,end)});
  return {sources,nextCursor:end<ids.length?end:null};
}

async function comparisonBriefing(command,args) {
  if (command==='briefing-catalog') return comparisonBriefingCatalog(args);
  if (command==='briefing-review') {
    if (args.exportIds===undefined&&typeof args.exportId!=='string') throw Error('Summarize a comparison CSV first');
    const sources=args.exportIds===undefined?await comparisonSources(args.exportId):await pairedComparisonSources(args.exportIds);
    const selection = args.sourceSections===undefined ? {sections:args.sections} : {sourceSections:args.sourceSections};
    return api('/api/requests/comparison-briefing-review',{...sources,...selection});
  }
  const review = await api('/api/requests/comparison-briefing-read',{id:args.id});
  if (command==='briefing-read') return review;
  const exportStory = command==='briefing-export';
  const verifyOnly = exportStory || command==='briefing-recheck';
  if (review.sources) {
    const ids=review.sources.map(source=>source.exportId);
    const sourceFiles=await pairedComparisonSources(ids);
    if (!verifyOnly) {
      await api('/api/requests/comparison-briefing-approve',{id:review.id,reviewSha256:args.reviewSha256,...sourceFiles});
    }
    const flags={story:true,briefingId:review.id};
    const retained=async()=>({...await pairedComparisonSources(ids),...flags});
    const result=await openRoutedReport({...sourceFiles,...flags},retained,{verifyOnly});
    if(!exportStory)return result;
    const artifact=await checkedRoutedDashboard(result);
    return nativeExports.save('paired-comparison-briefing','html',artifact.contents['index.html'],
      {comparisonSources:result.comparisonSources,briefingId:review.id,artifact:result.artifact},result.htmlSha256);
  }
  if (!verifyOnly) {
    await api('/api/requests/comparison-briefing-approve',{id:args.id,reviewSha256:args.reviewSha256});
  }
  return summarizeRoutedComparison({verifyOnly,story:true,exportStory,exportId:review.exportId,briefingId:review.id});
}

async function teachComparisonExplorer({name,exportId}) {
  if(typeof name!=='string'||!name.trim())throw Error('Choose a comparison explorer lesson name');
  const teacher=await summarizeRoutedComparison({exportId,explorer:true,verifyOnly:true});
  return api('/api/requests/routing-explorer-lesson-teach',{id:teacher.id,name});
}

async function runComparisonExplorerLesson({name,exportId,verifyOnly=false}) {
  if(typeof name!=='string'||!name.trim())throw Error('Choose a comparison explorer lesson name');
  if(typeof verifyOnly!=='boolean'||verifyOnly&&typeof exportId!=='string')
    throw Error('Apply this comparison explorer lesson first');
  const source=await nativeExports.comparisonCsv(exportId);
  const attached=source.receipt.id;
  if(!verifyOnly){
    await api('/api/requests/routing-explorer-lesson-qualify',{name,receipt:source.receipt});
    await summarizeRoutedComparison({exportId:attached});
  }
  return summarizeRoutedComparison({exportId:attached,explorer:true,explorerLesson:name,verifyOnly});
}

async function openRoutedReport(sources,retained,{verifyOnly,exportCsv=false}) {
  let result=await api('/api/requests/routing-dashboard-prepare',{...sources,verifyOnly});
  if(verifyOnly){
    await showRoutedDashboard(result);
    const checks=await canvas.test(result.steps);
    const verified=await api('/api/requests/routing-dashboard-finish',
      {id:result.id,...await retained(),htmlSha256:result.htmlSha256,checks,...(exportCsv?{exportCsv:true}:{})});
    return exportCsv?nativeExports.matchedComparison(verified):verified;
  }
  if(!result.artifact){
    const previous=canvas.view.webContents.getURL();
    try{
      const confirmation={id:result.id,htmlSha256:result.htmlSha256};
      if(result.preview){
        const url=origin+result.preview;
        const response=await fetch(url,{redirect:'error'});
        if(!response.ok||createHash('sha256').update(Buffer.from(await response.arrayBuffer())).digest('hex')!==result.htmlSha256)
          throw Error('The reviewed dashboard preview changed');
        emit('view','preview');
        await canvas.navigate(url);
        confirmation.checks=await canvas.test(result.steps);
      }
      result=await api('/api/requests/routing-dashboard-finish',{...confirmation,...await retained()});
    }catch(error){
      await canvas.navigate(previous.startsWith(origin+'/')?previous:origin+'/welcome').catch(()=>{});
      throw error;
    }
  }
  await showRoutedDashboard(result);
  return result;
}

async function checkedRoutedDashboard(result) {
  const artifact=await api('/api/artifact/read',{id:result.artifact.id});
  if(artifact.version!==result.artifact.version)throw Error('The verified dashboard revision changed');
  if(createHash('sha256').update(artifact.contents['index.html'],'utf8').digest('hex')!==result.htmlSha256)
    throw Error('The verified dashboard HTML changed');
  return artifact;
}

async function showRoutedDashboard(result) {
  await openArtifact(await checkedRoutedDashboard(result));
  emit('view','preview');
}

ipcMain.handle('workspace:request',async(event,input)=>{
  validSender(event);
  // A view switch may still be finishing when the user submits the prepared chat.
  // Wait for that operation, then apply the same ownership checks before admission.
  if(input.operation==='agent'&&manualBusy&&!learningJob){
    const deadline=Date.now()+20000;
    while(manualBusy&&!learningJob&&Date.now()<deadline)await new Promise(r=>setTimeout(r,100));
  }
  if((['brain','gameRuntime','memory'].includes(input.operation))&&!['state','read','frame','context','cancel'].includes(input.command)&&(run||learningJob||manualBusy))throw Error('Wait for the current operation, or take over from the agent first');
  const manual=(input.operation==='avatar-level'&&['start','advance'].includes(input.command))||(input.operation==='requestWorkbench')||(input.operation==='chartFollowup'&&input.command!=='state')||(input.operation==='history113')||(input.operation==='inputs100'&&input.command!=='state')||(input.operation==='agency043'&&['report','mission-open','mission-open-comparison','mission-open-playtest','archive','verify'].includes(input.command))||(input.operation==='agent042'&&['report','stop'].includes(input.command))||(input.operation==='alignment041'&&!['state','trial','capture','view','image','frame','stop','finish'].includes(input.command))||(input.operation==='runtime040'&&!['state','read','view','raster','summary'].includes(input.command))||(input.operation==='knowledge'&&['bind','report','open-source'].includes(input.command))||(input.operation==='tabletop'&&!['state','read','image','understanding','frame','stop'].includes(input.command))||(input.operation==='metrics'&&!['state','view'].includes(input.command))||(input.operation==='observations'&&!['state','read','frame','native'].includes(input.command))||(input.operation==='persistentWorld'&&!['list','read','observe','visibility','run','suite','counter-start','counter-status','rehearsal-goals','rehearsal-start','rehearsal-list','rehearsal-read','rehearsal-replay'].includes(input.command))||(input.operation==='pose'&&!['snapshot','run','observe'].includes(input.command))||(input.operation==='poseStudy'&&!['state','suite','read','run','live','goal'].includes(input.command))||(input.operation==='contactStudy'&&!['state','suite','read','run','live','goal'].includes(input.command))||(input.operation==='forceLearning'&&!['state','suite','read','run','live','goal'].includes(input.command))||(input.operation==='tracking'&&!['state','read','dataset','frame'].includes(input.command))||(input.operation==='perception'&&!['catalog','state','models','read','frame-preview'].includes(input.command))||(input.operation==='maps'&&!['select','snapshot','reference','read','list','dungeons','example','reference-cases','reference-example','inspect-image','run'].includes(input.command))||(input.operation==='spatial'&&!['snapshot','read','list','example','observe','run','blueprint-list'].includes(input.command))||(input.operation==='data'&&!['list','inspect'].includes(input.command))||(input.operation==='javaGoal'&&!['goal.read','procedures.list'].includes(input.command))||(input.operation==='body'&&input.command!=='cancel')||input.operation==='transfer'||input.operation==='rampInput'||['tool','new','sourceSave','proof','back','forward','learningProof','learningEvaluate','learningRollback'].includes(input.operation)||(input.operation==='scene'&&!['snapshot','read','runs'].includes(input.command))||(input.operation==='measurement'&&!['read','list','comparison'].includes(input.command))||(input.operation==='calibration'&&!['read','list'].includes(input.command))||(input.operation==='observer'&&!['observe','history'].includes(input.command));
  if(manual&&workflowBridge?.reserved()&&!(input.operation==='javaGoal'&&['workflow.cancel','workflow.resume'].includes(input.command)))throw Error('Resume or Stop the evidence workflow before changing its workspace');
  if(manual&&goalBridge?.latest()?.procedure==='creation-web-v1'&&['running','waiting-host'].includes(goalBridge.latest().status)&&!(input.operation==='javaGoal'&&input.command==='goal.cancel'))throw Error('The creation goal owns the canvas; stop it before editing or starting another operation');
  if(manual&&(run||learningJob||manualBusy||pendingAgency043||agency043?.busy()))throw Error('Wait for the current operation, or take over from the agent first');
  if(input.operation==='agent'&&(manualBusy||learningJob))throw Error('Wait for the current manual operation');
  if(manual)manualBusy=true;
  try {
  switch(input.operation){
    case 'inputs100':{
      await inputs100.ready();
      if(input.command==='select')await inputs100.select(input.args);
      else if(input.command==='clear')await inputs100.clear();
      else if(input.command!=='state')throw Error('Unknown task input operation');
      const value={...inputs100.snapshot(),dataset:currentDataset,artifact:currentArtifact?{id:currentArtifact.id,version:currentArtifact.version,files:currentArtifact.files.filter(f=>f.endsWith('.csv'))}:null};
      if(input.command!=='state')emit('inputs100',value);return value;
    }
    case 'procedureLifecycle127':{if(!['catalog','read','change'].includes(input.command))throw Error('Unknown procedure lifecycle operation');const result=await api('/api/procedures127/'+input.command,input.args||{});if(input.command==='change')await refresh();return result;}
    case 'history113':{if(input.command!=='open')throw Error('Unknown history operation');return openHistoryResult(input.args,{api,openArtifact,showPreview:()=>emit('view','preview')});}
    case 'agency043':{if(input.command==='mission')return mission044(input.args.id);if(input.command==='mission-open'){const m=await mission044(input.args.id);if(!m.result)throw Error('This task has no saved canvas result');if((m.task.rampTraceChain||m.task.relayClearanceChain)&&m.task.status==='completed')await api('/api/agency043/verify',{id:input.args.id});return openMissionResult(m);}if(input.command==='mission-open-playtest'){
 const m=await mission044(input.args.id);
 if(!m.chainPlaytest)throw Error('The playtest must pass its original checks');
 const run=await api('/api/game-tasks115/verify',{id:m.chainPlaytest});
 return openMissionResult({result:run.report,child:run});
 }if(input.command==='mission-open-comparison'){const m=await mission044(input.args.id);if(!m.chainComparison)throw Error('The comparison must pass its original checks');const run=await api('/api/ramp-mission/verify',{id:m.chainComparison});return openMissionResult({result:run.report});}if(input.command==='start'){if(run||learningJob||manualBusy)throw Error('Finish the current operation first');return agency043.begin({...input.args,artifactId:currentArtifact?.id||''});}if(input.command==='report')return agency043.report(input.args.id);if(!['state','read','models','image','control','history','archive','verify'].includes(input.command))throw Error('Unknown Java task operation');const value=await api('/api/agency043/'+input.command,input.args||{});if(['control','archive'].includes(input.command))await agency043.poll();return value;}
    case 'agent042':{if(input.command==='state')return api('/api/agent042/state',{});if(input.command==='control')return api('/api/agent042/control',input.args);if(input.command==='report')return execute('agent.report',{});if(input.command==='stop'){if(!runtimeConnection042)throw Error('This test session owns an ephemeral Java process');const stopped=await runtimeConnection042.stop();setTimeout(()=>app.quit(),100);return stopped;}throw Error('Unknown continuing agent operation');}
    case 'workflow':{if(['history','archive','verify-archive','read','child-history','archive-children','verify-child','child-read'].includes(input.command)){const result=await api('/api/workflows/'+input.command,input.args||{});if(['archive','archive-children'].includes(input.command))await refresh();return result;}if(input.command==='catalog')return api('/api/workflows/catalog',{});if(input.command==='start')return startWorkflowAgent(input.args.request,input.args.modelName,input.args);throw Error('Unknown workflow operation');}
    case 'chartFollowup':return await chartFollowup(input.command,input.args||{},{api,canvas,origin,openArtifact,showPreview:()=>emit('view','preview')});
    case 'requestWorkbench': {
      const {command,args}=input;
      if(command==='run-routing')return runClassificationPlan(args);
      if(command==='routing-dashboard')return openRoutedDashboard(args);
      if(command==='routing-summary')return summarizeRoutedComparison(args);
      if(command==='comparison-chart')return comparisonChartRequest(args);
      if(command==='chart-briefing')return chartBriefingRequest(args);
      if(command==='explanation-audit-chat')return explanationAuditChat(args);
      if(command==='hypothesis-chat') {
        const result = await api('/api/requests/hypothesis-intent',args);
        if (result.experiment?.artifact) result.experiment = await showHypothesisReport(result.experiment);
        return result;
      }
      if(command==='hypothesis-propose') return api('/api/requests/hypothesis-propose',args);
      if(command==='hypothesis-approve') {
        const result = await api('/api/requests/hypothesis-approve',args);
        return showHypothesisReport(result);
      }
      if(command==='explanation-audit-submit')return explanationAuditSubmit(args);
      if(['briefing-catalog','briefing-review','briefing-read','briefing-build','briefing-recheck','briefing-export'].includes(command))
        return comparisonBriefing(command,args);
      if(command==='teach-comparison-explorer')return teachComparisonExplorer(args);
      if(command==='run-comparison-explorer-lesson')return runComparisonExplorerLesson(args);
      if(command==='export-routing'){
        const {csv,sha256,...source}=await api('/api/requests/routing-export',{id:args.id});
        const bytes=Buffer.from(csv,'utf8');
        if(createHash('sha256').update(bytes).digest('hex')!==sha256)throw Error('The verified CSV bytes changed');
        return nativeExports.save('verified-routed-results','csv',bytes,{...source,reportSha256:sha256});
      }
      if(command==='open-routing-result'){
        const plan=await api('/api/requests/routing-read',{id:args.id});
        const result=plan.steps?.find(step=>step.result?.childId===args.childId)?.result;
        if(!result)throw Error('This routing plan has no matching verified result');
        emit('view','preview');
        return openArtifact(await api('/api/artifact/read',{id:result.artifact.id}));
      }
      if(command==='execute'||command==='build-fray'){
        const proof=command==='build-fray'?await buildWorkbenchFray(args):await api('/api/requests/execute',args);
        if(proof.paused)return proof;
        await openArtifact(await api('/api/artifact/read',{id:proof.artifact.id}));
        emit('view','preview');
        return proof;
      }
      if(command==='open'||command==='export'){
        const proof=await api('/api/requests/verify',args);
        const file=await api('/api/artifact/read',{id:proof.artifact.id});
        if(file.version!==proof.artifact.version)throw Error('The verified output changed');
        if(command==='export'){
          const [name,ext]=proof.output.split('.');
          const exportKind=ext==='html'?file.title.toLowerCase().replace(/[^a-z0-9]+/g,'-'):name;
          return nativeExports.save(exportKind,ext,file.contents[proof.output],{source:args.id,sha256:proof.artifact.sha256});
        }
        emit('view','preview');
        return openArtifact(file);
      }
      if(!['chat','suggest','attach','attach-rules','choose','read','brief','learn','recover-chain','pending-chains','routing-start','routing-attach','routing-read'].includes(command))throw Error('Unknown request workbench action');
      return api('/api/requests/'+command,args);
    }
    case 'creation':{if(input.command==='preview')return (await inputs100.resolve(input.args)).preview;if(input.command==='start')return startCreationAgent(input.args.request,input.model,{definition:input.args.definition,source:input.args.source});throw Error('Unknown creation operation');}
    case 'tracking':{
      if(input.command==='select')return trackingBridge.select(input.args.datasetIds);
      if(input.command==='import')return trackingBridge.importPack(input.args.pack);
      if(input.command==='open'){await api('/api/tracking/dataset',{id:input.args.id});await execute('browser.navigate',{url:origin+'/tracking-page/'+input.args.id});return perceptionBridge.catalog();}
      if(input.command==='report')return trackingBridge.action('tracking.report',input.args||{});
      if(input.command==='export'){const r=await api('/api/tracking/read',{id:input.args.id});return nativeExports.save('tracking-comparison','json',JSON.stringify(r,null,2)+'\n',{id:r.id});}
      if(input.command==='start')return trackingBridge.action('tracking.start',input.args||{});
      if(!['state','read','dataset','frame','promote','rollback','cancel'].includes(input.command))throw Error('Unknown tracking lab operation');return api('/api/tracking/'+input.command,input.args||{});
    }
    case 'perception':{
      if(input.command==='catalog')return perceptionBridge.catalog();
      if(input.command==='select')return perceptionBridge.select(input.args.ref);
      if(input.command==='inspect')return perceptionBridge.capture();
      if(input.command==='start')return goalBridge.execute('perception.start',input.args||{});
      if(input.command==='demo'){await execute('browser.navigate',{url:origin+'/perception-assets/demo.html'});return perceptionBridge.catalog();}
      if(input.command==='frame-preview'){const r=await api('/api/perception/frame-preview',{id:input.args.id});return {...r.frame,preview:'data:image/png;base64,'+r.png};}
      if(input.command==='export'){const r=await api('/api/perception/read',{id:input.args.id});return nativeExports.save('browser-perception','json',JSON.stringify(r,null,2)+'\n',{runId:r.id,initialFrameId:r.initialFrameId});}
      if(input.command==='clear'){await perceptionBridge.clear();return true;}
      if(!['state','models','read','teach'].includes(input.command))throw Error('Unknown perception command');return api('/api/perception/'+input.command,input.args||{});
    }
    case 'tabletop':{
      if(input.command==='select')return tabletopBridge.select(input.args.id);
      if(input.command==='report'){await tabletopBridge.select(input.args.id);return tabletopBridge.action('tabletop.report',{});}
      if(input.command==='export'){const result=await api('/api/tabletop/export',input.args);return nativeExports.save('private-tabletop','json',JSON.stringify(result),{runId:input.args.id});}
      if(!['state','check','start','frame','read','image','understanding','stop','finish','resume','analyse'].includes(input.command))throw Error('Unknown tabletop operation');return api('/api/tabletop/'+input.command,input.args||{});
    }
    case 'metrics':{
      if(input.command==='select')return observationBridge.metricSelect(input.args);
      if(input.command==='report'){const result=await api('/api/metrics/report',input.args);emit('view','preview');await openArtifact(result.artifact);return result.artifact;}
      if(input.command==='export'){const result=await api('/api/metrics/export',input.args);return nativeExports.save('metric-world','json',JSON.stringify(result),{runId:input.args.runId});}
      if(!['state','clock','geometry','view','fit','evaluate','source-frame','accuracy130','accuracy-read130'].includes(input.command))throw Error('Unknown metric operation');return api('/api/metrics/'+input.command,input.args||{});
    }
    case 'appearances135':{
      if(input.command==='export'){const record=await api('/api/appearances135/retain',input.args);return nativeExports.save('verified-appearances-135','json',JSON.stringify(record,null,2),{evidenceId:record.id});}
      if(!['retain','read','retain-start150'].includes(input.command))throw Error('Unknown appearance evidence operation');return api('/api/appearances135/'+input.command,input.args||{});
    }
    case 'association134':{
      if(input.command==='export'||input.command==='audit-export'){const record=await api('/api/association134/'+(input.command==='export'?'read':'audit-read'),input.args);return nativeExports.save('association-134','json',JSON.stringify(record,null,2),{evidenceId:record.id});}
      if(!['state','save','import','read','audit','audit-read','verified-read151','diagnose151','search152','search152-read','search152-start','search152-status','search153','search153-read','search153-start','search153-status','continuity154','continuity154-read','continuity154-start','continuity154-status','continuity155','continuity155-read','continuity155-start','continuity155-status','continuity156','continuity156-read','continuity156-start','continuity156-status','continuity157','continuity157-read','continuity157-start','continuity157-status'].includes(input.command))throw Error('Unknown association operation');return api('/api/association134/'+input.command,input.args||{});
    }
    case 'contact133':{
      if(input.command==='export'){const record=await api('/api/contact133/read',input.args);return nativeExports.save('visual-support-133','json',JSON.stringify(record,null,2),{auditId:record.id});}
      if(!['state','audit','read'].includes(input.command))throw Error('Unknown contact operation');return api('/api/contact133/'+input.command,input.args||{});
    }
    case 'labels132':{
      if(input.command==='export'){const record=await api('/api/labels132/read',input.args);return nativeExports.save('source-labels-132','json',JSON.stringify(record,null,2),{labelId:record.id});}
      if(!['state','source','save','import','read','audit','audit-read'].includes(input.command))throw Error('Unknown source-label operation');return api('/api/labels132/'+input.command,input.args||{});
    }
    case 'observations':{
      if(input.command==='import')return observationBridge.importPack(input.args.pack);
      if(input.command==='select')return observationBridge.select(input.args);
      if(input.command==='native')return api('/api/world/observe',input.args||{});
      if(input.command==='start'){const selected=observationBridge.selection();if(!selected)throw Error('Confirm the saved world and footage first');return api('/api/observations/start',selected);}
      if(input.command==='report'){const selected=observationBridge.selection();if(!selected)throw Error('Confirm the world and footage first');return observationBridge.action('observations.report',{}, {observationSelection:selected,observationEvidence:{id:input.args.id}});}
      if(input.command==='export'){const result=await api('/api/observations/export',input.args);return nativeExports.save('observed-world','json',JSON.stringify(result),{runId:input.args.id});}
      if(!['state','read','frame','stop','resume','cost136','references137'].includes(input.command))throw Error('Unknown observation operation');return api('/api/observations/'+input.command,input.args||{});
    }
    case 'persistentWorld':{
      if(input.command==='upgrade')return api('/api/construction051/upgrade',input.args);
      if(input.command==='procedures077-export'){const data=await api('/api/procedures077/export',input.args);return nativeExports.save('verified-procedures-077','json',JSON.stringify(data),{studyId:input.args.id,caseId:input.args.caseId});}
      if(input.command==='procedures087-history')return api('/api/procedures087/history',input.args||{});
      if(['procedures086-preview','procedures086-review','procedures086-history'].includes(input.command))return api('/api/procedures086/'+input.command.slice(14),input.args||{});
      if(['procedures080-calibration','procedures080-pairs','procedures080-fit'].includes(input.command))return api('/api/procedures080/'+input.command.slice(14),input.args||{});
      if(input.command==='procedures079-export'){const data=await api('/api/procedures079/export',input.args);return nativeExports.save('world-procedure-079','json',JSON.stringify(data),{goalId:input.args.id});}
      if(input.command==='procedures079-memories'||input.command==='procedures079-protocol')return api('/api/procedures079/'+input.command.slice(14),{});
      if(input.command==='procedures078-export'){const data=await api('/api/procedures078/export',input.args);return nativeExports.save('verified-procedures-078','json',JSON.stringify(data),{studyId:input.args.id,caseId:input.args.caseId});}
      if(input.command?.startsWith('procedures077-')){const op=input.command.slice(14);if(!['protocol','list','start','read','resume','stop','trace','audit'].includes(op))throw Error('Unknown procedure study operation');return api('/api/procedures077/'+op,input.args);}
      if(input.command?.startsWith('procedures078-')){const op=input.command.slice(14);if(!['protocol','list','start','read','resume','stop','trace','audit'].includes(op))throw Error('Unknown procedure study operation');return api('/api/procedures078/'+op,input.args);}
      if(input.command==='procedures076-export'){const data=await api('/api/procedures076/export',input.args);return nativeExports.save('verified-procedures-076','json',JSON.stringify(data),{studyId:input.args.id,caseId:input.args.caseId});}
      if(input.command?.startsWith('procedures076-')){const op=input.command.slice(14);if(!['protocol','list','start','read','resume','stop','trace','audit'].includes(op))throw Error('Unknown procedure study operation');return api('/api/procedures076/'+op,input.args);}
      if(input.command==='memory075-export'){const data=await api('/api/memory075/export',input.args);return nativeExports.save('certified-memory-comparison','json',JSON.stringify(data),{studyId:input.args.id,caseId:input.args.caseId});}
      if(input.command?.startsWith('memory075-')){const op=input.command.slice(10);if(!['protocol','list','start','read','resume','recheck','stop','trace','audit'].includes(op))throw Error('Unknown memory comparison operation');return api('/api/memory075/'+op,input.args||{});}
      if(input.command==='memory074-export'){const data=await api('/api/memory074/export',input.args);return nativeExports.save('memory-comparison','json',JSON.stringify(data),{studyId:input.args.id,caseId:input.args.caseId});}
      if(input.command?.startsWith('memory074-')){const op=input.command.slice(10);if(!['protocol','list','start','read','resume','stop','trace','audit'].includes(op))throw Error('Unknown memory comparison operation');return api('/api/memory074/'+op,input.args||{});}

      if(input.command==='rehearsal-goals')return api('/api/goals/list',{});
      if(input.command==='rehearsal-start'){const a=input.args||{};if(!/^[A-Za-z0-9_.-]{1,80}$/.test(a.sourceId)||!['friction','massKg'].includes(a.property)||!Number.isFinite(a.value)||a.episodeId&&!/^[0-9a-f-]{36}$/.test(a.episodeId))throw Error('Choose a source role and one numeric component change');return startAgent('Rehearse experiment '+(a.episodeId||'')+', change '+a.sourceId+' '+a.property+' to '+a.value+'. '+(a.review?'Review before executing.':'Execute and verify the variant world.'),await window.webContents.executeJavaScript('document.querySelector("#model").value'));}
      if(['rehearsal-list','rehearsal-read','rehearsal-remember','rehearsal-replay'].includes(input.command))return api('/api/rehearsal073/'+input.command.slice(10),input.args||{});
      if(input.command==='rehearsal-export'){const data=await api('/api/rehearsal073/replay',input.args);return nativeExports.save('experiment-memory','json',JSON.stringify(data),{goalId:input.args.goalId});}
      if(input.command==='counter-start'){const name=input.args?.saveSkillName||'';if(name&&!/^[A-Za-z0-9][A-Za-z0-9_-]{1,63}$/.test(name))throw Error('Use a simple saved-skill name');return startAgent('Compare alternative plans in this persistent world, execute the best verified candidate and check predicted versus actual motion.'+(input.args?.reviewCounterfactual045?' Review before executing.':'')+(name?' Save the skill as '+name+'.':''),await window.webContents.executeJavaScript('document.querySelector("#model").value'));}
      if(input.command==='counter-status')return api('/api/agency043/read',{id:input.args.id});

      if(input.command==='counter-export'){const data=await api('/api/world/counter045/export',input.args);return nativeExports.save('counterfactual-world','json',JSON.stringify(data),{studyId:input.args.id});}

      if(input.command==='select'){const args=input.args||{};const {selectiveMemory079,memoryMode079,procedureReceipt085,...preview}=args;const plan=await api('/api/world/preview',preview);if(!plan.passed)throw Error(plan.reason);currentPersistentWorld={...args};return currentPersistentWorld;}
      if(input.command==='start'){
        const {expectedWorldId,expectedHash,...options}=input.args||{};
        if((expectedWorldId!==undefined||expectedHash!==undefined)&&
          (expectedWorldId!==currentPersistentWorld?.worldId||expectedHash!==currentPersistentWorld?.expectedHash)){
          throw Error('The selected practice world changed. Confirm the practice targets again.');
        }
        return goalBridge.execute('world.arrange',options);
      }
      if(input.command==='export'){const output=await api('/api/world/export',input.args||{});return nativeExports.save('persistent-world','json',output.text,{worldId:input.args.worldId});}
      if(input.command==='export-run'){const output=await api('/api/world/export-run',input.args||{});return nativeExports.save('persistent-world-run','json',output.text,{id:input.args.id});}
      if(!['create','list','read','observe','visibility','preview','restore','run','suite'].includes(input.command))throw Error('Unknown persistent world operation');return api('/api/world/'+input.command,input.args||{});
    }
    case 'skillMemory': {
      if(!['state','teach','recall'].includes(input.command))throw Error('Unknown skill memory command');
      return api('/api/brain/skill-memory-'+input.command,input.args||{});
    }
    case 'construction051': {
      const args=input.args||{};
      if(input.command==='ready')return {ready:!manualBusy};
      if(input.command==='select'){const observed=await api('/api/world/observe',{worldId:args.worldId});currentPersistentWorld={worldId:observed.worldId,expectedRevision:observed.expectedRevision,expectedHash:observed.expectedHash};return observed;}
      if(input.command==='start')return goalBridge.execute('construction.start',args);
      if(input.command==='envelope-export'){const data=await api('/api/construction056/load-export',args);return nativeExports.save('measured-load-redesign','json',JSON.stringify(data),{id:args.id});}
      if(input.command==='redesign-export'){const data=await api('/api/construction058/payload-export',args);return nativeExports.payloadStudy(data,{id:args.id,edition:data.originals?.manifest?.edition});}
      if(input.command==='payload-export'){const data=await api('/api/construction057/payload-export',args);return nativeExports.payloadStudy(data,{id:args.id});}
      if(input.command==='load-export'){const data=await api('/api/construction055/load-export',args);return nativeExports.save('load-experiments','json',JSON.stringify(data,null,2),{id:args.id});}
      if(input.command==='design-export'){const data=await api('/api/world/counter045/export',args);return nativeExports.save('assembly-design','json',JSON.stringify(data),{studyId:args.id});}
      if(input.command==='report'){const g=await api('/api/goals/read',args);if((g.status!=='completed'&&!(g.payloadDesign058&&g.counterfactual045View?.passed))||!g.design053||!g.report)throw Error('Choose a completed verified assembly design');const a=await api('/api/artifact/read',{id:g.report.id});if(a.version!==g.report.version)throw Error('Saved design report changed; this goal retains its original checked version');emit('view','preview');return openArtifact(a);}
      if(input.command==='export'){const output=await api('/api/world/export',args);return nativeExports.save('assembled-world','json',output.text,{worldId:args.worldId});}
      const routes={configurations:'/api/construction054/configurations',restore:'/api/world/restore',create:'/api/construction051/create',upgrade:'/api/construction051/upgrade',list:'/api/world/list',observe:'/api/world/observe',read:'/api/goals/read',goals:'/api/goals/list',stop:'/api/goals/cancel',resume:'/api/goals/resume'};
      if(!routes[input.command])throw Error('Unknown construction operation');return api(routes[input.command],args);
    }
    case 'workshop050': {
      if(input.command==='export'){const data=await api('/api/workshop050/trial',input.args||{});return nativeExports.save('construction-trial','json',JSON.stringify(data,null,2),{id:data.id});}
      const routes={start:'/api/workshop050/start',trial:'/api/workshop050/trial',read:'/api/goals/read',list:'/api/goals/list',stop:'/api/goals/cancel',resume:'/api/goals/resume',reuse:'/api/procedures/run'};
      if(!routes[input.command])throw Error('Unknown construction operation');return api(routes[input.command],input.args||{});
    }
    case 'evidence049': {
      if(input.command==='save-export'){
        const data=await api('/api/evidence049/export',input.args||{});
        return nativeExports.save('observation-evidence','json',data.text,{id:data.id});
      }
      if(!['list','import','read','export'].includes(input.command))throw Error('Unknown observation evidence operation');
      return api('/api/evidence049/'+input.command,input.args||{});
    }
    case 'pose':{
      if(input.command==='select'){const args=input.args||{},scene=await api('/api/spatial/read',{id:args.sceneId});await api('/api/pose/preview',args);currentPose={sceneId:scene.id,targets:args.targets,forceLimitN:args.forceLimitN??60,torqueLimitNm:args.torqueLimitNm??4};return currentPose;}
      if(input.command==='start')return goalBridge.execute('pose.start',input.args||{});
      if(input.command==='export'){const r=await api('/api/pose/export',input.args);return nativeExports.save('native-pose-run','json',r.text,{id:input.args.id});}
      if(!['preview','snapshot','run','pause','observe'].includes(input.command))throw Error('Unknown native pose operation');return api('/api/pose/'+input.command,input.args||{});
    }
    case 'poseStudy':{
      if(input.command==='goal')return api('/api/goals/read',input.args||{});
      if(input.command==='start')return goalBridge.execute('pose.compare',{});
      if(input.command==='export'){const r=await api('/api/pose-study/export',input.args);return nativeExports.poseComparison(r.text,{goalId:input.args.goalId});}
      if(!['state','suite','read','run','live'].includes(input.command))throw Error('Unknown pose comparison operation');return api('/api/pose-study/'+input.command,input.args||{});
    }
    case 'contactStudy':{
      if(input.command==='goal')return api('/api/goals/read',input.args||{});
      if(input.command==='start')return goalBridge.execute('contact.compare',{});
      if(input.command==='export'){const r=await api('/api/contact-study/export',input.args);return nativeExports.save('native-contact-experience','json',r.text,{goalId:input.args.goalId});}
      if(!['state','suite','read','run','live','promote','rollback'].includes(input.command))throw Error('Unknown native contact-study operation');return api('/api/contact-study/'+input.command,input.args||{});
    }
    case 'forceLearning':{
      if(input.command==='goal')return api('/api/goals/read',input.args||{});
      if(input.command==='start')return goalBridge.execute('force.start',{});
      if(input.command==='export'){const r=await api('/api/push-learning/export',input.args);return nativeExports.save('native-force-experience','json',r.text,{goalId:input.args.goalId});}
      if(!['state','suite','read','run','live','promote','rollback'].includes(input.command))throw Error('Unknown native force-learning operation');return api('/api/push-learning/'+input.command,input.args||{});
    }
    case 'push':{
      if(input.command==='select'){const args=input.args||{},scene=await api('/api/spatial/read',{id:args.sceneId}),a=scene.objects.find(o=>o.id===args.objectId&&o.massKg>0),b=scene.objects.find(o=>o.id===args.pusherId&&o.massKg>0);if(!a||!b||a.id===b.id)throw Error('Select distinct actual crate/pusher roles');currentSpatial={sceneId:scene.id,objectId:a.id};currentPushPusher=b.id;return pushSelection();}
      if(input.command==='start')return goalBridge.execute('push.start',input.args||{});
      if(input.command==='export-run'){const r=await api('/api/push/export-run',{id:input.args.id});return nativeExports.save('native-push-run','json',r.text,{id:input.args.id});}
      if(!['example','list','snapshot','scene-state','run','pause','preview','observe'].includes(input.command))throw Error('Unknown pushing operation');return api('/api/push/'+input.command,input.args||{});
    }
    case 'maps':{
      if(input.command==='select'){const args=input.args||{};if(Boolean(args.referenceId)===Boolean(args.mapId))throw Error('Select one map source');if(args.referenceId)await api('/api/maps/reference',{id:args.referenceId});else await api('/api/maps/read',{id:args.mapId});currentMapSelection=args.referenceId?{referenceId:args.referenceId}:{mapId:args.mapId};return currentMapSelection;}
      if(input.command==='export-run'){const result=await api('/api/maps/export-run',{id:input.args.id});return nativeExports.save('native-map-run','json',result.text,{id:input.args.id});}
      if(input.command==='export'){const result=await api('/api/maps/export',{id:input.args.id});return nativeExports.save('playable-map','json',result.text,{id:input.args.id});}
      if(!['example','reference-cases','reference-example','dungeons','inspect-image','import-image','reference','list','read','run','snapshot','manual','control','stop','pause','resume','from-procedural','import-package'].includes(input.command))throw Error('Unknown map operation');return api('/api/maps/'+input.command,input.args||{});
    }
    case 'creative': {
      const result=await api('/api/creative',{command:input.command,args:input.args||{}});
      if (input.command==='locate-share') shell.showItemInFolder(result.path);
      return result;
    }
    case 'timeline': {
      const args=input.args||{};
      const command=input.command;
      if (['assets','import','attach','attach-shot','render','latest','open','frame'].includes(command)) {
        const result=await api('/api/timeline/'+command,args);
        if (command==='render') activity('media','Verified a timeline revision',{id:result.id,frames:result.metrics.frames});
        return result;
      }
      if (command==='preview-audio') return api('/api/timeline/export',{id:args.id,format:'wav'});
      if (command!=='export' || !['avi','wav','png','json'].includes(args.format)) throw Error('Choose a supported timeline export.');
      const data=await api('/api/timeline/export',args);
      return nativeExports.save('verified-timeline',args.format,Buffer.from(data.base64,'base64'),
        {id:args.id},data.sha256);
    }
    case 'motion-media': {
      const args=input.args||{};
      const command=input.command;
      if (['sources','latest','open','build'].includes(command)) {
        const result=await api('/api/motion-media/'+command,args);
        if (command==='build') activity('media','Verified motion media from a native recording',{id:result.id,source:result.source});
        return result;
      }
      if (command==='preview-audio') return api('/api/motion-media/export',{id:args.id,format:'wav'});
      if (command!=='export' || !['png','wav','avi','json'].includes(args.format)) throw Error('Choose a supported motion media export.');
      const data=await api('/api/motion-media/export',args);
      return nativeExports.save('verified-motion-media',args.format,Buffer.from(data.base64,'base64'),
        {id:args.id,...data.source},data.sha256);
    }
    case 'environment-evidence':
      if (!['environment.read','environment.probe'].includes(input.tool)) throw Error('Unknown environment evidence tool.');
      return execute(input.tool,input.args||{});
    case 'environment':
      if(input.command==='desk-export') {
        const {id,format}=input.args||{};
        if(!['avi','ics'].includes(format))throw Error('Choose the AVI or calendar draft.');
        const data=await api('/api/environment/desk-artifact',{id,format});
        return nativeExports.save('desk-recording-'+format,format,Buffer.from(data.base64,'base64'),{missionId:id},data.sha256);
      }
      if (input.command==='height-export') {
        const data=await api('/api/environment/height-read',{auditId:input.args?.auditId});
        return nativeExports.save('height-layer-audit','json',JSON.stringify(data,null,2)+'\n',
          {id:data.sourceId,auditId:data.auditId});
      }
      if (input.command==='export-plan') {
        const {format,...args}=input.args||{};
        if (!['svg','json','glb'].includes(format)) throw Error('Choose SVG, JSON or GLB.');
        if (format==='glb') {
          const data=await api('/api/environment/open',{id:args.id});
          return nativeExports.save('floor-plan-model','glb',Buffer.from(data.base64,'base64'),{id:data.id},data.id);
        }
        const data=await api('/api/environment/floor-plan-section',args);
        return nativeExports.save('floor-plan-section',format,format==='svg'?data.svg:JSON.stringify(data.plan,null,2)+'\n',
          {id:data.id,heightM:data.heightM,cellM:data.plan.grid.cellM});
      }
      if (input.command==='export-inventory') {
        const {id}=input.args||{};
        if (typeof id!=='string'||!/^[a-f0-9]{64}$/.test(id)) throw Error('Choose the loaded environment.');
        const {nodes,...asset}=await api('/api/environment/read',{id});
        const inventory=await measureEnvironment({id,inventory:true});
        if (nodes.length!==inventory.length || nodes.some((node,i)=>node.index!==inventory[i]?.index))
          throw Error('The measured hierarchy differs from its retained source.');
        return nativeExports.save('environment-inventory','json',JSON.stringify({...asset,nodes:inventory},null,2),{id});
      }
      if (!['import','open','activate','select','floor-plan-build','floor-plan-section','height-audit','height-read','height-rebuild','desk-prepare','desk-read','desk-advance','desk-artifact'].includes(input.command)) throw Error('Unknown environment operation.');
      return api('/api/environment/'+input.command,input.args||{});
    case 'tile-evidence':
      if (!['tile.level','tile.ticks','tile.image','tile.pixels','tile.replay','tile.comparison'].includes(input.tool)) throw Error('Unknown tile evidence tool.');
      return execute(input.tool,input.args||{});
    case 'media-tiles': {
      if (input.command === 'save-run')
        return api('/api/media-tiles/save-run',{...input.args,rendererSha256:tileRendererSha256});
      if (input.command === 'export-comparison') {
        const report=await api('/api/media-tiles/read-comparison',input.args||{});
        if (!report.id) throw Error('Run a playtest comparison before exporting.');
        return nativeExports.save('tile-playtest-comparison','json',JSON.stringify(report),{id:report.id,levelId:report.levelId});
      }
      if (input.command === 'export-run') {
        const recording=await api('/api/media-tiles/export-run',input.args||{});
        if (!recording.id) throw Error('Play a tile level before exporting.');
        return nativeExports.save('tile-playtest','json',JSON.stringify(recording),{id:recording.id,levelId:recording.levelId});
      }
      if (input.command === 'pick') {
        if (!surfacesVisible.browser) throw Error('Show the in-app browser to pick a graphic.');
        return api('/api/media-tiles/add', {source:await browser.pickGraphic()});
      }
      if (['add', 'library', 'sprite', 'list', 'open', 'save', 'import', 'import-nexus', 'read-run', 'read-comparison'].includes(input.command))
        return api('/api/media-tiles/' + input.command, input.args || {});
      if (input.command !== 'export') throw Error('Unknown tile editor command.');
      const {id, format} = input.args;
      const kinds = {png:'media-library-sprite', json:'media-tile-level', html:'media-tile-playable'};
      if (!Object.hasOwn(kinds, format)) throw Error('Choose PNG, editable level, or playable HTML.');
      const data = await api('/api/media-tiles/export', {id, format});
      return nativeExports.save(kinds[format], format, Buffer.from(data.base64, 'base64'),
        {id, assets:data.assets}, data.sha256);
    }
    case 'avatar-level': {
      if (input.command==='start'||input.command==='read')
        return api('/api/avatar-level/'+input.command,input.args||{});
      if (input.command==='advance') return avatarLevelRunner.advance(input.args||{});
      if (input.command==='reveal') {
        const mission=await api('/api/avatar-level/read',{id:input.args.id});
        if (mission.stage!=='exported') throw Error('Export the verified level first.');
        const checked=await api('/api/avatar-level/finish',{id:mission.id});
        shell.showItemInFolder(checked.files.html.path);
        return checked.files;
      }
      throw Error('Unknown avatar level command.');
    }
    case 'character-rig':
      return characterRig(input.command, input.args || {});
    case 'avatar': {
      if (['save','open','library','tile','player','import'].includes(input.command))
        return api('/api/avatar/'+input.command,input.args||{});
      if (input.command !== 'export') throw Error('Unknown avatar command.');
      const {id, kind} = input.args;
      const formats = {sprite:'png',walk:'png',portrait:'png',manifest:'json',project:'avatar.json',avi:'avi'};
      if (!Object.hasOwn(formats,kind)) throw Error('Unknown avatar export.');
      const data = await api('/api/avatar/export',{id,kind});
      return nativeExports.save('avatar-'+kind,formats[kind],Buffer.from(data.base64,'base64'),
        {id,sourceSha256:data.sourceSha256},data.sha256);
    }
    case 'media': {
      if (input.command === 'pick') {
        if (!surfacesVisible.browser) throw Error('Show the in-app browser to pick a graphic.');
        const source = await browser.pickGraphic();
        return {source, sprite: await api('/api/media/isolate', {source})};
      }
      if (['isolate', 'save', 'latest', 'import'].includes(input.command))
        return api('/api/media/' + input.command, input.args || {});
      if (input.command !== 'export') throw Error('Unknown media command.');
      const {id, format} = input.args;
      const kinds = {png:'media-sprite', json:'media-editable-level', html:'media-playable-level'};
      if (!Object.hasOwn(kinds, format)) throw Error('Choose PNG, editable level, or playable HTML.');
      const data = await api('/api/media/export', {id, format});
      return nativeExports.save(kinds[format], format, Buffer.from(data.base64, 'base64'),
        {id, sourceSha256:data.sourceSha256, spriteSha256:data.spriteSha256}, data.sha256);
    }
    case 'spatial':{
      if(input.command==='aisle-intent'){
        const {sceneId, request}=input.args;
        const objectId=currentSpatial?.sceneId===sceneId ? currentSpatial.objectId : '';
        return api('/api/spatial/aisle-intent',{sceneId,objectId,request});
      }
      if(input.command==='aisle-review'){
        if(!currentSpatial)throw Error('Select the intended dynamic crate in Spatial first.');
        return api('/api/spatial/aisle-review',{request:input.args.request,...currentSpatial});
      }
      if(['shot-build','shot-latest','shot-open','shot-frame','shot-playback','shot-replay','shot-overlay-defaults','shot-label-targets','shot-angle','shot-timing-latest','shot-timing-apply','shot-camera-latest','shot-camera-retime','shot-camera-apply'].includes(input.command))
        return api('/api/spatial/'+input.command,input.args||{});
      if(input.command==='shot-import'){
        const text=input.args?.text;
        if(typeof text!=='string' || Buffer.byteLength(text,'utf8')>10_000_000)
          throw Error('Choose a portable shot no larger than 10 MB.');
        return api('/api/spatial/shot-import',{bundle:JSON.parse(text)});
      }
      if(['shot-import-blender-timing','shot-import-blender-camera'].includes(input.command)){
        const isCamera=input.command.endsWith('camera');
        const picked=await dialog.showOpenDialog(window,{properties:['openFile'],filters:[{name:'Blender scene',extensions:['blend']}]});
        if(picked.canceled)return null;
        const expected=await api('/api/spatial/shot-blender-source',{id:input.args.id});
        const source=await (isCamera?importShotCamera:importShotTiming)(picked.filePaths[0],expected);
        if(source.baseId!==input.args.id)throw Error('The Blender file is bound to another shot.');
        return api(isCamera?'/api/spatial/shot-camera-review':'/api/spatial/shot-timing-review',source);
      }
      if(input.command==='shot-export-blender') {
        const picked=await dialog.showSaveDialog(window,{defaultPath:'fraynix-route-shot.blend',
          filters:[{name:'Blender scene',extensions:['blend']}]});
        if(picked.canceled)return null;
        const exchange=await api('/api/spatial/shot-blender-source',{id:input.args.id});
        return exportBlend(JSON.stringify(exchange),picked.filePath,'export-shot');
      }
      if(input.command==='shot-export') {
        const {id,take}=input.args||{};
        if(!['clean','annotated','json','bundle'].includes(take))throw Error('Choose a supported route-shot export.');
        const data=await api('/api/spatial/shot-export',{id,take});
        const ext={clean:'avi',annotated:'avi',json:'json',bundle:'fraynix-shot.json'}[take];
        return nativeExports.save('verified-route-shot-'+take,ext,
          Buffer.from(data.base64,'base64'),data.source,data.sha256);
      }
      if(input.command==='aisle-export'){
        const data=await api('/api/spatial/aisle-export',input.args||{});
        return nativeExports.save('verified-loading-aisle','json',Buffer.from(data.base64,'base64'),
          {id:input.args.id,sceneId:data.sceneId},data.sha256);
      }
      if(['aisle-fixture','aisle-bay','aisle-choose','aisle-approve','aisle-replay','aisle-latest','aisle-read'].includes(input.command))
        return api('/api/spatial/'+input.command,input.args||{});
      if(['height-example','height-review','height-approve','height-read','height-latest','height-collider'].includes(input.command)){
        const result=await api('/api/spatial/'+input.command,input.args||{});
        if(input.command==='height-collider'){currentSpatial=null;await refresh();}
        return result;
      }
      if(['carry-review','carry-read','carry-latest','carry-approve'].includes(input.command)){
        return api('/api/spatial/'+input.command,input.args);
      }
      if(input.command==='placement-review'||input.command==='placement-level-review'){
        if(!currentSpatial)throw Error('Select a verified reconstructed prop in Spatial first.');
        const {goal,destinationId,floorId,targetM,yawDeg,aisle,expectedSource}=input.args;
        if(expectedSource && (expectedSource.sceneId!==currentSpatial.sceneId || expectedSource.objectId!==currentSpatial.objectId))
          throw Error('The selected source changed. Reopen its placement setup.');
        const level=input.command==='placement-level-review'?{destinationId,floorId,targetM,yawDeg,aisle}:{};
        return api('/api/spatial/'+input.command,{goal,...level,...currentSpatial});
      }
      if(['placement-latest','placement-approve','placement-replay','placement-exchange-open',
        'placement-exchange-latest','recipient-evidence','placement-exchange-replay','placement-exchange-compare',
        'placement-exchange-sweep','recipient-edit-latest',
        'recipient-edit-review','recipient-edit-compare','recipient-edit-approve','recipient-mission-start',
        'recipient-mission-latest','recipient-mission-export','recipient-route','recipient-route-latest'].includes(input.command))
        return api('/api/spatial/'+input.command,input.args||{});
      if(['placement-run','placement-exchange-fork','recipient-edit-run'].includes(input.command)){
        const result=await api('/api/spatial/'+input.command,input.args);
        await refresh();
        return result;
      }
      if(input.command==='recipient-edit-export'){
        const data=await api('/api/spatial/recipient-edit-export',input.args);
        const source={sceneId:data.sceneId,originalArchiveSha256:data.originalArchiveSha256};
        if (data.parentArchiveSha256) source.parentArchiveSha256=data.parentArchiveSha256;
        return nativeExports.save('verified-recipient-revision','fraynix-recipient.json',
          Buffer.from(data.base64,'base64'),source,data.sha256);
      }
      if(input.command==='placement-export'){
        const data=await api('/api/spatial/placement-export',input.args);
        const source={sceneId:data.sceneId,evidenceSha256:data.evidenceSha256};
        if(input.args.kind==='play') return nativeExports.save('verified-spatial-level','html',
          Buffer.from(data.base64,'base64'),source,data.sha256);
        if(input.args.kind==='glb') return nativeExports.save('verified-spatial-level-glb','glb',
          Buffer.from(data.base64,'base64'),source,data.sha256);
        if(input.args.kind==='evidence') return nativeExports.save('verified-spatial-level-evidence','fraynix-level.json',
          Buffer.from(data.base64,'base64'),source,data.sha256);
        return nativeExports.save('verified-spatial-placement','fraynix-placement.json',
          Buffer.from(data.base64,'base64'),{...source,glbSha256:data.glbSha256},data.sha256);
      }
      if(input.command==='prop-review'){
        if(!currentSpatial)throw Error('Select a dynamic detailed prop in Spatial.');
        return api('/api/spatial/prop-review',{...input.args,...currentSpatial});
      }
      if(input.command==='prop-copy'){
        const {review,approvalSha256}=input.args;
        if(currentSpatial?.sceneId!==review.source.sceneId||currentSpatial?.objectId!==review.objectId)
          throw Error('The selected prop changed. Review the copy again.');
        const {label,offsetM,yawDeg}=review;
        const copy=await api('/api/spatial/prop-copy',{args:{...currentSpatial,label,offsetM,yawDeg},approvalSha256});
        await refresh();
        return copy;
      }
      if(input.command==='library-sprites')return api('/api/media-tiles/library',{});
      if(['image-assembly-assets','image-assembly-replay'].includes(input.command))
        return api('/api/spatial/'+input.command,input.args||{});
      if(input.command==='blueprint-list')return (await api('/api/maps/list',{})).references;
      if(['blueprint','image-assembly','library-views','import-glb','animation-save','mesh-save','mesh-undo','mesh-qualify','reconstruct','reconstruct-example','reconstruct-depth-example','reconstruct-opposed-example','reconstruct-side-example'].includes(input.command)){
        const scene=await api('/api/spatial/'+input.command,input.args||{});
        currentSpatial=null;
        await refresh();
        return scene;
      }
      if(input.command==='pick-browser-view'){
        if(!surfacesVisible.browser)throw Error('Show the in-app browser to pick a graphic.');
        return browser.pickGraphic();
      }
      if(input.command==='browser-placement-latest') return api('/api/spatial/browser-placement-latest',{});
      if(input.command==='trace-browser-views'){
        const {widthM,views,heldOutElevationDeg=0,forPlacement=false}=input.args;
        const extended=Boolean(views.top)||heldOutElevationDeg!==0;
        const source=JSON.stringify(extended?
          {format:'fraynix.browser-registered-views-v3',widthM,views,heldOutElevationDeg}:
          {format:'fraynix.browser-registered-views-v2',widthM,views});
        const route=forPlacement===true?'browser-placement-source':'browser-trace';
        const result=await api('/api/spatial/'+route,{source});
        currentSpatial=null;
        await refresh();
        return result;
      }
      if(input.command==='trace-browser'){
        if(!surfacesVisible.browser)throw Error('Show the in-app browser before capturing a graphic.');
        const {selector,widthM,thicknessM}=input.args;
        const crop=await browser.captureGraphic(selector);
        const source=JSON.stringify({format:'fraynix.browser-graphic-v1',...crop,widthM,thicknessM});
        const scene=await api('/api/spatial/browser-trace',{source});
        currentSpatial=null;
        await refresh();
        return scene;
      }
      if(input.command==='mesh-stl'){
        const data=await api('/api/spatial/mesh-stl',input.args||{});
        return nativeExports.save('spatial-visual-shell','stl',Buffer.from(data.base64,'base64'),
          {id:input.args.id,objectId:input.args.objectId,meshSha256:data.meshSha256,units:data.units,up:data.up},data.sha256);
      }
      if(input.command==='export-glb'){
        const data=await api('/api/spatial/export-glb',{id:input.args.id});
        return nativeExports.save('spatial-scene','glb',Buffer.from(data.base64,'base64'),
          {id:input.args.id,sourceSha256:data.sourceSha256},data.sha256);
      }
      if(input.command==='import-blender'){
        const picked=await dialog.showOpenDialog(window,{properties:['openFile'],filters:[{name:'Blender scene',extensions:['blend']}]});
        if(picked.canceled)return null;
        const converted=await importBlend(picked.filePaths[0]);
        const scene=await api('/api/spatial/import',{text:converted.text});
        currentSpatial=null;
        await refresh();
        return scene;
      }
      if(input.command==='export-blender'){
        const scene=await api('/api/spatial/read',{id:input.args.id});
        const picked=await dialog.showSaveDialog(window,{defaultPath:'fraynix-scene.blend',
          filters:[{name:'Blender scene',extensions:['blend']}]});
        return picked.canceled?null:exportBlend(scene.sourceText,picked.filePath);
      }
      if(input.command==='start')return goalBridge.execute('spatial.start',input.args||{});
      if(input.command==='select'){const s=await api('/api/spatial/read',{id:input.args.sceneId});const o=s.objects.find(o=>o.id===input.args.objectId);if(!o)throw Error('Select an actual spatial object');currentSpatial=o.massKg>0?{sceneId:s.id,objectId:o.id}:null;currentPushPusher=currentSpatial?s.objects.find(b=>b.massKg>0&&b.id!==o.id)?.id||null:null;return currentSpatial;}
      if(input.command==='export'){const kind=input.args.kind;let bytes;if(kind==='scene'){const s=await api('/api/spatial/read',{id:input.args.id});bytes=s.sourceText;}else if(kind==='run')bytes=JSON.stringify(await api('/api/spatial/run',{id:input.args.id}),null,2)+'\n';else throw Error('Choose scene or run export');return nativeExports.save('spatial-'+kind,'json',bytes,{id:input.args.id,kind});}
      if(input.command==='human-scale-export'||input.command==='human-scale-receipt'){
        const data=await api('/api/spatial/'+input.command,input.args);
        const extension=input.command==='human-scale-export'?'fraynix-human-scale.json':'fraynix-human-replay.json';
        return nativeExports.save(input.command,extension,data.text,
          {sceneId:input.args.id,recordSha256:data.recordSha256},data.fileSha256);
      }
      if(input.command==='worktop-revision-export'){
        const data=await api('/api/spatial/worktop-revision-export',input.args);
        return nativeExports.save(input.command,'fraynix-worktop-revision.json',data.text,
          {sceneId:input.args.id,recordSha256:data.recordSha256},data.fileSha256);
      }
      if(input.command==='worktop-mission-export'){
        const data=await api('/api/spatial/worktop-mission-export',input.args);
        return nativeExports.save(input.command,'fraynix-worktop-mission.json',data.text,
          {missionId:input.args.id,recordSha256:data.recordSha256},data.fileSha256);
      }
      if(input.command==='human-scale-revision-offer'){
        const result=await api('/api/spatial/'+input.command,input.args);
        const {download,...review}=result;
        const extension = result.comparison ? 'fraynix-worktop-comparison.json' : 'fraynix-doorway-revision.json';
        review.saved=await nativeExports.save(input.command,extension,download.text,
          {sceneId:input.args.id,recordSha256:download.recordSha256},download.fileSha256);
        return review;
      }
      if(['human-scale-return','human-scale-return-history','human-scale-revision-import','human-scale-revision-review',
          'human-scale-revision-approve','worktop-mission-chat','worktop-mission-latest','worktop-mission-approve','worktop-mission-replay',
          'worktop-mission-fork','worktop-mission-origin','worktop-revision-replay',
          'worktop-revision-copy','worktop-revision-origin'].includes(input.command))
        return api('/api/spatial/'+input.command,input.args);
      if(['human-scale','human-scale-recheck','human-scale-import'].includes(input.command)){
        const result=await api('/api/spatial/'+input.command,input.args||{});
        if(input.command!=='human-scale-recheck'){currentSpatial=null;await refresh();}
        return result;
      }
      if(!['example','import','read','list','snapshot','preview','observe','run','animation-preview','mesh-preview'].includes(input.command))throw Error('Unknown spatial command');const result=await api('/api/spatial/'+input.command,input.args||{});if(input.command==='import'){currentSpatial=null;await refresh();}return result;
    }
    case 'data':{
      if(input.command==='start')return goalBridge.execute('data.start',input.args||{});
      if(input.command==='list')return {datasets:(await refresh()).datasets,selected:currentDataset};
      if(input.command==='inspect')return api('/api/measurement/inspect',input.args||{});
      if(!['import','select'].includes(input.command))throw Error('Unknown data operation');
      const d=await api(input.command==='import'?'/api/measurement/import':'/api/measurement/read',input.args||{});currentDataset={datasetId:d.datasetId,version:d.version,title:d.title,sourceKind:d.sourceKind,rowCount:d.rows.length,sourceSha256:d.sourceSha256};emit('dataset',currentDataset);await refresh();return currentDataset;
    }
    case 'javaGoal':{if(input.command.startsWith('workflow.'))return workflowBridge.execute(input.command,input.args||{});if(!['map.start','map.read','space.start','space.import','space.export','goal.start','goal.read','goal.cancel','goal.resume','procedures.list','procedure.save','procedure.run'].includes(input.command))throw Error('Unknown Java goal command');return goalBridge.execute(input.command,input.args||{});}
    case 'alignment041':{
      const args=input.args||{};
      if(input.command==='export'){const data=await api('/api/alignment041/export',args);return nativeExports.save('measured-mat-alignment','json',JSON.stringify(data,null,2),{snapshotHash:args.snapshotHash});}
      if(input.command==='report')return alignment041.action('alignment.report',{}, {alignmentHash:args.snapshotHash});
      if(!['state','register','select','trial','start','frame','mark','finish','stop','evaluate','image','capture','view'].includes(input.command))throw Error('Unknown measured alignment command');return api('/api/alignment041/'+input.command,args);
    }
    case 'runtime040':{
      const args=input.args||{};
      if(input.command==='game-open'){await api('/api/game/open',{});return api('/api/runtime040/bind',{kind:'game'});}
      if(input.command==='game-step'){const selected=await api('/api/runtime040/state',{});if(selected.binding?.kind!=='game')throw Error('Link the open game first');await api('/api/game/command',args);return api('/api/runtime040/read',{});}
      if(input.command==='example'){const suite=await api('/api/world/suite',{}),c=suite.cases.find(c=>c.id==='dev035-three-body-chain');const scene=await api('/api/spatial/import',{text:JSON.stringify(c.source)});const world=await api('/api/world/create',{sceneId:scene.id,title:'Labelled040 shared-view world'});return api('/api/runtime040/bind',{kind:'world',worldId:world.id});}
      if(input.command==='export'){const data=await api('/api/runtime040/export',args);return nativeExports.save('shared-spatial-snapshot','json',JSON.stringify(data,null,2),{snapshotHash:args.snapshotHash});}
      if(input.command==='report')return runtime040.action('runtime.report',{}, {runtimeHash:args.snapshotHash});
      if(!['state','bind','read','view','pick','select','config','raster','summary'].includes(input.command))throw Error('Unknown shared runtime command');return api('/api/runtime040/'+input.command,args);
    }
    case 'knowledge':{
      const args=input.args||{};switch(input.command){
       case 'self':await updateSelfHost();return api('/api/self/read',args);
       case 'state':return api('/api/knowledge/state',{});
       case 'bind':{const value=await api('/api/knowledge/bind',args);await knowledgeBridge.select(value.id);return value;}
       case 'select':return knowledgeBridge.select(args.id);
       case 'object':return api('/api/knowledge/object',args);
       case 'job':return api('/api/knowledge/job',args);
       case 'research':return api('/api/knowledge/start',args);
       case 'cancel':{const value=await api('/api/knowledge/cancel',args);researchWorker.abort(args.id);return value;}
       case 'resume':return api('/api/knowledge/resume',args);
       case 'report':{const job=await api('/api/knowledge/job',{id:args.id});return knowledgeBridge.action('object.report',{}, {knowledgeSelection:{id:job.objectId},researchJobId:job.id});}
       case 'open-source':{const source=await api('/api/knowledge/source',args);return browser.navigate(source.finalUrl);}
       default:throw Error('Unknown knowledge operation');
      }
    }
    case 'brain':{if(!['useful-trace','uncertain-trace','later-trace','adaptive-trace','calibration-trace','recovery-trace','temporal-trace','decision-plan','decision-trace','contact-predict','contact-trace','stopping-predict','stopping-trace','residual-predict','outcome-predict','state','start','read','cancel','rollback','run','feedback-start','feedback-kick','feedback-cancel','feedback-rollback','world-prepare','world-preview','world-kick','world-cancel','world-rollback'].includes(input.command))throw Error('Unknown brain command');const value=await api('/api/brain/'+input.command,input.args||{});if(['run','feedback-start','feedback-kick','feedback-cancel','world-prepare','world-kick','world-cancel'].includes(input.command)){emit('experiment',await api('/api/scene/snapshot',{}));activity('brain',{'run':'Java controller completed a native impulse run','feedback-start':'Live feedback run started','feedback-kick':'Native disturbance applied','feedback-cancel':'Feedback run cancelled','world-prepare':'World-model run prepared without physical actuation','world-kick':'Native world disturbance applied','world-cancel':'World-model run cancelled'}[input.command],{runId:value.id||input.args?.runId,tick:value.tick,deltaVelocityMps:value.deltaVelocityMps,controller:value.controller,goalEvaluation:value.goalEvaluation});}return value;}
    case 'gameTasks115':{if(!['read','list','verify','review','review-latest','review-verify'].includes(input.command))throw Error('Unknown level task read');return api('/api/game-tasks115/'+input.command,input.args||{});}
    case 'gameRuntime':{
      if(input.command==='courier-recovery-export'){
        const proof=await api('/api/game/courier-recovery-read',input.args||{});
        return nativeExports.save('courier-delivery-recovery','json',JSON.stringify(proof,null,2)+'\n',{id:proof.id});
      }
      if(['courier-recovery-run','courier-recovery-replay','courier-recovery-latest'].includes(input.command))
        return api('/api/game/'+input.command,input.args||{});
      if(input.command==='courier-target-export'){
        const proof=await api('/api/game/courier-target-read',input.args||{});
        return nativeExports.save('courier-target-delivery','json',JSON.stringify(proof,null,2)+'\n',{id:proof.id});
      }
      if(['courier-target-run','courier-target-replay','courier-target-latest'].includes(input.command))
        return api('/api/game/'+input.command,input.args||{});
      if(input.command==='courier-export'){
        const proof=await api('/api/game/courier-read',input.args||{});
        return nativeExports.save('courier-crate-trial','json',JSON.stringify(proof,null,2)+'\n',{id:proof.id});
      }
      if(['courier-open','courier-test','courier-replay','courier-latest'].includes(input.command))
        return api('/api/game/'+input.command,input.args||{});
      if(input.command==='blender-import'){
        const picked=await dialog.showOpenDialog(window,{properties:['openFile'],filters:[{name:'Blender scene',extensions:['blend']}]});
        if(picked.canceled)return null;
        return api('/api/game/blender-import',await importGameLayout(picked.filePaths[0]));
      }
      if(input.command==='blender-evidence'){
        const checked=await api('/api/game/blender-verify',input.args||{});
        return nativeExports.save('blender-game-playtest','json',JSON.stringify(checked,null,2),{id:input.args.id});
      }
      if(input.command==='export-blender'){
        const picked=await dialog.showSaveDialog(window,{defaultPath:'fraynix-game-layout.blend',
          filters:[{name:'Blender scene',extensions:['blend']}]});
        if(picked.canceled)return null;
        const result=await api('/api/game/export-layout',{});
        const saved=await exportBlend(result.text,picked.filePath,'export-game');
        const quads=JSON.parse(result.text).frame.entities.filter(entity=>entity.shape==='quad').length;
        return {...saved,snapshotHash:result.snapshotHash,tick:result.tick,quads};
      }
      if(!['open','open-relay','open-course','frame','command','state','close','analyze-levels','levels','create-level','open-level','import-reference','blender-list','blender-open','blender-start','blender-state','blender-verify','blender-teach','blender-lessons'].includes(input.command))throw Error('Unknown game command');return api('/api/game/'+input.command,input.args||{});}
    case 'memory':{if(!['remember','context'].includes(input.command))throw Error('Unknown memory command');return api('/api/memory/'+input.command,input.args||{});}
    case 'body':{if(!['grab','move','release','cancel'].includes(input.command))throw Error('Unknown body command');return execute('body.'+input.command,input.args||{});}
    case 'transfer':{
      if(input.command==='reveal'){if(!nativeExports.latest)throw Error('Export a file first');shell.showItemInFolder(nativeExports.latest.path);return nativeExports.latest;}
      const routes={scene:'scene.export',clone:'scene.clone',import:'scene.import',run:'run.export',csv:'run.csv',video:'run.video'};
      if(!routes[input.command])throw Error('Unknown transfer command');return execute(routes[input.command],input.args||{});
    }
    case 'observer':{
      const args=input.args||{};
      if(input.command==='observe')return observerSummary(await observeNative(args.id));
      if(input.command==='history')return api('/api/observer/history',args);
      if(input.command==='action')return execute('observer.'+args.action,Object.fromEntries(Object.entries(args).filter(([key])=>key!=='action')));
      if(!['open','capture','replay'].includes(input.command))throw Error('Unknown observer command');
      return execute('observer.'+input.command,args);
    }
    case 'calibration':{
      if(!['start','read','list','cancel','resume','apply','rollback','report'].includes(input.command))throw Error('Unknown calibration command');
      if(input.command==='report')return execute('calibration.report',input.args||{});
      const result=await api('/api/calibration/'+input.command,input.args||{});
      if(['apply','rollback'].includes(input.command)){currentScene=await api('/api/scene/read',{id:result.definition.trainingScene.id});emit('scene',currentScene);}
      if(!['read','list'].includes(input.command)){activity('calibration',input.command,{id:result.id,status:result.status});await refresh();}return result;
    }
    case 'measurement':{
      const routes={inspect:'/api/measurement/inspect',import:'/api/measurement/import',read:'/api/measurement/read',compare:'/api/measurement/compare',comparison:'/api/measurement/comparison',repeat:'/api/measurement/repeat',list:'/api/measurement/list'};
      if(input.command==='report')return execute('comparison.report',input.args||{});
      if(!routes[input.command])throw Error('Unknown measurement command');const result=await api(routes[input.command],input.args||{});
      if(['import','compare','repeat'].includes(input.command)){activity('measurement',input.command,{id:result.id,version:result.version,sourceKind:result.sourceKind,passed:result.passed});await refresh();}if(input.command==='repeat')emit('experiment',await api('/api/scene/snapshot',{}));return result;
    }
    case 'scene':{
      const routes={save:'/api/scene/save',read:'/api/scene/read',snapshot:'/api/scene/snapshot',control:'/api/experiment/control',run:'/api/experiment/run',replay:'/api/experiment/replay',record:'/api/experiment/read',runs:'/api/experiment/list'};
      if(!routes[input.command])throw Error('Unknown scene command');const result=await api(routes[input.command],input.args||{});
      if(input.command==='save'){currentScene=result;emit('scene',result);await refresh();}
      if(input.command==='read')currentScene=result;
      if(!['snapshot','read','runs','record'].includes(input.command))activity('scene',input.command,{id:result.id,status:result.status,evaluation:result.evaluation});return result;
    }
    case 'state':return {...await refresh(),currentArtifact,origin,log,run:run?{active:true,goal:run.goal}:null};
    case 'rampInput': {
      const path=rampPath(browser.view.webContents.getURL(),origin);
      if(input.command==='read') {
        if(!path)return null;
        return api('/api/ramp-mission/bind',{path}).catch(error=>{
          if(error.message.includes('Choose an actual local ramp input page'))return null;
          throw error;
        });
      }
      if(input.command==='catalog')return api('/api/ramp-mission/catalog',{});
      if(input.command==='preview-csv')return api('/api/ramp-mission/preview-csv',input.args);
      if(input.command==='save') {
        const source=await api('/api/ramp-mission/source',input.args);
        await browser.navigate(origin+source.path);
        await refresh();
        return source;
      }
      throw Error('Unknown ramp input operation');
    }
    case 'tool':if(run)throw Error('Take over before using manual tools');return execute(input.tool,input.args);
    case 'small161':{
      const args=input.args||{};
      if(['create','example','start','resume','report'].includes(input.command)&&(agency043.busy()||workflowBridge.reserved()))throw Error('Finish or stop current work before a small-body experiment');
      if(input.command==='report'){
        const effect=await api('/api/small161/prepare',args),a=await api('/api/artifact/read',{id:effect.report.id});
        if(a.version!==effect.report.version)throw Error('Original small-body report changed');emit('view','preview');await openArtifact(a);
        const observed=await auditSmall161(canvas,effect,value=>api('/api/artifact/test',value));const completed=await api('/api/small161/acknowledge',{id:effect.id,observed});
        const checked=await api('/api/artifact/read',{id:effect.report.id});if(currentArtifact?.id===checked.id&&currentArtifact?.version===checked.version){currentArtifact=checked;emit('artifact',checked);}return completed;
      }
      if(!['state','example','create','world','read','preview','start','resume','stop','cancel','verify'].includes(input.command))throw Error('Unknown small-body operation');return api('/api/small161/'+input.command,args);
    }
    case 'accuracy160':{
      const args=input.args||{};
      if(['start','resume','report'].includes(input.command)&&(agency043.busy()||workflowBridge.reserved()))throw Error('Finish or stop current work before evaluating recorded motion');
      if(input.command==='report'){
        const effect=await api('/api/accuracy160/prepare',args),a=await api('/api/artifact/read',{id:effect.report.id});
        if(a.version!==effect.report.version)throw Error('Original accuracy artifact changed');emit('view','preview');await openArtifact(a);
        const observed=await auditAccuracy160(canvas,effect,value=>api('/api/artifact/test',value));const completed=await api('/api/accuracy160/acknowledge',{id:effect.id,resultSha256:effect.resultSha256,observed});
        const checked=await api('/api/artifact/read',{id:effect.report.id});if(currentArtifact?.id===checked.id&&currentArtifact?.version===checked.version){currentArtifact=checked;emit('artifact',checked);}return completed;
      }
      if(!['state','start','read','resume','stop','verify'].includes(input.command))throw Error('Unknown recorded accuracy operation');return api('/api/accuracy160/'+input.command,args);
    }
    case 'recorded162':{
      if(input.command==='cost164')return {java:await api('/api/cost164/status',{}),browser:reportCosts164.status(),recording:await api('/api/recorded163/status',{})};
      if(input.command==='cost')return api('/api/recorded163/status',{});
      if(agency043.busy()||workflowBridge.reserved())throw Error('Finish or stop current work before preparing recorded actions');
      if(input.command==='history164')return api('/api/cost164/history',input.args);
      if(input.command==='full')return api('/api/recorded163/preview-full',input.args);
      if(!['preview','select'].includes(input.command))throw Error('Unknown recorded action command');
      const proof=await api('/api/recorded162/preview',input.args);
      if(input.command==='select'){currentRecorded162=JSON.parse(JSON.stringify(proof.definition));for(const k of ['request','title','modelName','saveSkillName'])delete currentRecorded162[k];return {selected:true,...proof};}return proof;
    }
    case 'calibrated159':{
      if(agency043.busy()||workflowBridge.reserved())throw Error('Finish or stop current work before preparing calibrated actions');
      if(!['preview','select'].includes(input.command))throw Error('Unknown calibrated action command');
      const proof=await api('/api/calibrated159/preview',input.args);
      if(input.command==='select'){currentCalibrated159=JSON.parse(JSON.stringify(proof.definition));for(const k of ['request','title','modelName','saveSkillName'])delete currentCalibrated159[k];return {selected:true,...proof};}return proof;
    }
    case 'observation158':{
      if(agency043.busy()||workflowBridge.reserved())throw Error('Finish or stop current work before selecting observation inputs');
      if(input.command!=='select')throw Error('Unknown observation task selection');const a=input.args;
      if(!a||Object.keys(a).some(k=>!['evidenceId','browserContract126'].includes(k))||!/^[a-f0-9]{64}$/.test(a.evidenceId)||!a.browserContract126)throw Error('Select verified evidence and browser criteria');
      currentObservation158=JSON.parse(JSON.stringify(a));return {selected:true,evidenceId:a.evidenceId};
    }
    case 'workspace-interface':
      return process.env.FRAYNIX_WORKSPACE_TEST?(process.env.FRAYNIX_UNIFIED_TEST==='1'?'unified':'expert'):'';
    case 'agent': {
      if (input.offerRampInput===true && !input.chainRecommendation && typeof input.goal==='string'
          && input.goal.length<=1200 && !rampPath(browser.view.webContents.getURL(),origin)) {
        const needsRamp=rampRequest(input.goal)
          || !localWorkflowRequest(input.goal) && (await api('/api/requests/plain-workflow-intent',{request:input.goal})).needsRampInput;
        if(needsRamp)return {needsRampInput:true};
      }
      const options={
        ...(input.chainRecommendation?{chainRecommendation:true}:{}),
        ...(input.planWorld099===undefined?{}:{planWorld099:input.planWorld099}),
        ...(input.browserContract126?{browserContract126:input.browserContract126}:{})
      };
      startAgent(input.goal,input.model,options,input.plainOnly===true)
        .catch(error=>{activity('error',error.message);emit('answer',error.message);});
      return {started:true};
    }
    case 'stop':await stopAgent();return {stopped:true};
    case 'proof':return guidedProof();
    case 'learningProof':return learnFromEpisodes({proof:true});
    case 'learningEvaluate':return learnFromEpisodes();
    case 'learningRead':return api('/api/learning/read',{type:input.type,id:input.id});
    case 'learningRollback':{const result=await api('/api/learning/rollback',{});activity('learning','Previous controller restored',{activePolicy:result.activePolicy});await refresh();return result;}
    case 'new':return execute('canvas.write',{title:'Untitled web artifact',files:{'index.html':starter}});
    case 'sourceSave':return execute('canvas.write',input.args);
    case 'layout':layout(input.bounds);return true;
    case 'back':if(browser.view.webContents.navigationHistory.canGoBack())browser.view.webContents.navigationHistory.goBack();return true;
    case 'forward':if(browser.view.webContents.navigationHistory.canGoForward())browser.view.webContents.navigationHistory.goForward();return true;
    case 'game':return launchGame();
    case 'v2:modelsConfig':{const res=await api('/api/v2/models/config',input.patch||{});await refresh();return res;}
    case 'v2:modelsList':return api('/api/v2/models/list',{});
    case 'v2:modelsRefresh':{const res=await api('/api/v2/models/refresh',{});await refresh();return res;}
    case 'v2:chat':return api('/api/v2/chat',input.args||{});
    case 'v2:embed':return api('/api/v2/embed',input.args||{});
    case 'v2:permissions':{const res=await api('/api/v2/permissions',input.patch||{});await refresh();return res;}
    case 'v2:pickFolder':{const picked=await dialog.showOpenDialog(window,{title:'Grant local workspace folder',properties:['openDirectory']});return {folder:picked.canceled?null:(picked.filePaths?.[0]||null)};}
    case 'v2:toolsList':return api('/api/v2/tools/list',{});
    case 'v2:toolsExecute':return api('/api/v2/tools/execute',input.args||{});
    case 'v2:toolsApprove':return api('/api/v2/tools/approve',{approvalId:input.approvalId,expectedSha256:input.expectedSha256||'',decision:input.decision});
    case 'v2:ragStatus':return api('/api/v2/rag/status',{});
    case 'v2:ragIndex':return api('/api/v2/rag/index',input.args||{});
    case 'v2:ragQuery':return api('/api/v2/rag/query',input.args||{});
    case 'v2:mcpList':return api('/api/v2/mcp/list',{});
    case 'v2:mcpAdd':return api('/api/v2/mcp/add',input.args||{});
    case 'v2:mcpRemove':return api('/api/v2/mcp/remove',{id:input.id});
    case 'v2:mcpReconnect':return api('/api/v2/mcp/reconnect',{id:input.id});
    case 'v2:agentStart':return api('/api/v2/agent/start',input.args||{});
    case 'v2:agentRead':return api('/api/v2/agent/read',{sessionId:input.sessionId});
    case 'v2:agentList':return api('/api/v2/agent/list',{});
    case 'v2:agentApprove':return api('/api/v2/agent/approve',{approvalId:input.approvalId,expectedSha256:input.expectedSha256||'',decision:input.decision});
    case 'v2:agentCancel':return api('/api/v2/agent/cancel',{sessionId:input.sessionId});
    case 'v2:skillsList':return api('/api/v2/skills/list',{kind:input.kind||''});
    case 'v2:skillsRead':return api('/api/v2/skills/read',{slug:input.slug});
    case 'v2:skillsSave':return api('/api/v2/skills/save',input.args||{});
    case 'v2:skillsPromote':return api('/api/v2/skills/promote',{slug:input.slug,expectedSha256:input.expectedSha256||''});
    case 'v2:skillsRun':return api('/api/v2/skills/run',input.args||{});
    case 'v2:skillsDelete':return api('/api/v2/skills/delete',{slug:input.slug});
    case 'v2:memoryList':return api('/api/v2/memory/list',input.args||{});
    case 'v2:memoryRemember':return api('/api/v2/memory/remember',input.args||{});
    case 'v2:memoryRecall':return api('/api/v2/memory/recall',input.args||{});
    case 'v2:memoryForget':return api('/api/v2/memory/forget',{id:input.id});
    case 'v2:memoryPin':return api('/api/v2/memory/pin',{id:input.id,pinned:Boolean(input.pinned)});
    case 'v2:automationsList':return api('/api/v2/automations/list',{});
    case 'v2:automationsSave':return api('/api/v2/automations/save',input.args||{});
    case 'v2:automationsDelete':return api('/api/v2/automations/delete',{id:input.id});
    case 'v2:automationsToggle':return api('/api/v2/automations/toggle',{id:input.id,enabled:Boolean(input.enabled)});
    case 'v2:automationsRun':return api('/api/v2/automations/run',{id:input.id});
    case 'v2:routerConfig':return api('/api/v2/router/config',input.patch||{});
    case 'v2:samplesList':return api('/api/v2/samples/list',{});
    case 'v2:samplesLoad':return api('/api/v2/samples/load',input.args||{});
    case 'v2:createRoom':return api('/api/v2/env/create-room',input.args||{});
    case 'v2:checkpointsList':return api('/api/v2/checkpoints/list',{limit:input.limit||25});
    case 'v2:checkpointsRevert':return api('/api/v2/checkpoints/revert',{checkpointId:input.checkpointId});
    case 'v2:modelsVram':return api('/api/v2/models/vram',{});
    case 'v2:modelsUnload':return api('/api/v2/models/unload',{model:input.model});
    case 'v2:nomadStatus':return api('/api/v2/nomad/status',{});
    case 'v2:nomadConfig':return api('/api/v2/nomad/config',input.patch||{});
    case 'v2:voiceStatus':return api('/api/v2/voice/status',{});
    case 'v2:voiceConfig':return api('/api/v2/voice/config',input.patch||{});
    case 'v2:voiceSpeak':return api('/api/v2/voice/speak',{text:input.text,rate:input.rate||0});
    case 'v2:packsExport':return api('/api/v2/packs/export',input.args||{});
    case 'v2:packsImport':return api('/api/v2/packs/import',input.pack||{});
    case 'v2:previsList':return api('/api/v2/previs/list',{});
    case 'v2:previsRead':{const r=await api('/api/v2/previs/read',{projectId:input.projectId});if(r?.project?.artifactId){try{await openArtifact(await api('/api/artifact/read',{id:r.project.artifactId}));emit('view','preview');}catch{}}return r;}
    case 'v2:previsDelete':return api('/api/v2/previs/delete',{projectId:input.projectId});
    case 'v2:previsTemplates':return api('/api/v2/previs/templates',{});
    case 'v2:canvasSyncPrevis':{
      const raw=await canvas.isolated("(()=>{const el=document.getElementById('fraynix-live-state');return el?el.textContent:'';})()");
      if(!raw||typeof raw!=='string')throw Error('Open a 3D Previs or NLE Cutlist artifact on the Creation Canvas first');
      let parsed;
      try{parsed=JSON.parse(raw);}catch{throw Error('Canvas live state is invalid JSON');}
      if(!parsed?.projectId)throw Error('Canvas artifact does not contain a Previs projectId');
      const r=await api('/api/v2/previs/update',{projectId:parsed.projectId,title:parsed.title,environment:parsed.environment,cast:parsed.cast,shots:parsed.shots});
      if(parsed.kind==='cutlist'){
        const cut=await api('/api/v2/cutlist/compile',{projectId:parsed.projectId,recipe:input.recipe||'cartoon-director'});
        if(cut?.artifact?.id){try{await openArtifact(await api('/api/artifact/read',{id:cut.artifact.id}));emit('view','preview');}catch{}}
      } else if(r?.artifact?.id){try{await openArtifact(await api('/api/artifact/read',{id:r.artifact.id}));emit('view','preview');}catch{}}
      return r;
    }
    case 'v2:previsCreate':{const r=await api('/api/v2/previs/create',input.args||{});if(r?.artifact?.id){try{await openArtifact(await api('/api/artifact/read',{id:r.artifact.id}));emit('view','preview');}catch{}}return r;}
    case 'v2:previsReangle':{const r=await api('/api/v2/previs/reangle',input.args||{});if(r?.project?.artifactId){try{await openArtifact(await api('/api/artifact/read',{id:r.project.artifactId}));emit('view','preview');}catch{}}return r;}
    case 'v2:previsExport':return api('/api/v2/previs/export',input.args||{});
    case 'v2:studiosStatus':return api('/api/v2/studios/status',{});
    case 'v2:studiosConfig':return api('/api/v2/studios/config',input.patch||{});
    case 'v2:briefRefine':return api('/api/v2/brief/refine',input.args||{});
    case 'v2:pipelineRun':{const r=await api('/api/v2/pipeline/run',input.args||{});const preferHub=Boolean(input.args?.openHub);const artId=preferHub?(r?.hubArtifact?.id||r?.playableArtifact?.id||r?.previsArtifact?.id):(r?.playableArtifact?.id||r?.hubArtifact?.id||r?.previsArtifact?.id);if(artId){try{await openArtifact(await api('/api/artifact/read',{id:artId}));emit('view','preview');}catch{}}return r;}
    case 'v2:pipelineList':return api('/api/v2/pipeline/list',{});
    case 'v2:pipelineRead':return api('/api/v2/pipeline/read',{pipelineId:input.pipelineId});
    case 'v2:storyboardGenerate':{const r=await api('/api/v2/storyboard/generate',input.args||{});if(r?.artifact?.id){try{await openArtifact(await api('/api/artifact/read',{id:r.artifact.id}));emit('view','preview');}catch{}}return r;}
    case 'v2:previsUpdate':{const r=await api('/api/v2/previs/update',input.args||{});if(r?.artifact?.id){try{await openArtifact(await api('/api/artifact/read',{id:r.artifact.id}));emit('view','preview');}catch{}}return r;}
    case 'v2:cutlistCompile':{const r=await api('/api/v2/cutlist/compile',input.args||{});if(r?.artifact?.id){try{await openArtifact(await api('/api/artifact/read',{id:r.artifact.id}));emit('view','preview');}catch{}}return r;}
    case 'v2:studioExportBundle':return api('/api/v2/studio/exportBundle',input.args||{});
    case 'v2:studioListBundles':return api('/api/v2/studio/bundles',{});
    case 'v2:studioVerifyBundle':return api('/api/v2/studio/verifyBundle',input.args||{});
    case 'v2:studioExportZip':{
      const r=await api('/api/v2/studio/exportZip',input.args||{});
      if(input.saveAs&&r?.zipPath){
        const pick=await dialog.showSaveDialog(window,{title:'Save Portable Fraynix Production Bundle (.zip)',defaultPath:r.zipFileName||'fraynix-bundle.zip',filters:[{name:'ZIP Archive',extensions:['zip']}]});
        if(!pick.canceled&&pick.filePath){await fsp.copyFile(r.zipPath,pick.filePath);r.savedTo=pick.filePath;}
      } else if(input.reveal&&r?.zipPath){shell.showItemInFolder(r.zipPath);}
      return r;
    }
    case 'v2:studioImportZip':{
      let zipPath=String(input.zipPath||'').trim();
      if(!zipPath){
        const pick=await dialog.showOpenDialog(window,{title:'Import Verified Fraynix Production Bundle (.zip)',properties:['openFile'],filters:[{name:'Fraynix ZIP Bundle',extensions:['zip']}]});
        if(pick.canceled||!pick.filePaths?.[0])return {ok:false,canceled:true};
        zipPath=pick.filePaths[0];
      }
      const r=await api('/api/v2/studio/importZip',{zipPath,restorePrevis:input.restorePrevis!==false});
      if(r?.artifact?.id){try{await openArtifact(await api('/api/artifact/read',{id:r.artifact.id}));emit('view','preview');}catch{}}
      return r;
    }
    case 'v2:studioCompare':{
      const r=await api('/api/v2/studio/compare',input.args||{});
      if(r?.artifact?.id){try{await openArtifact(await api('/api/artifact/read',{id:r.artifact.id}));emit('view','preview');}catch{}}
      return r;
    }
    case 'v2:openArtifact':{
      const artId=String(input.artifactId||'').trim();
      if(!artId)throw Error('artifactId is required');
      const a=await api('/api/artifact/read',{id:artId});
      await openArtifact(a);emit('view','preview');return {ok:true,artifact:a};
    }
    case 'v2:revealBundle':{
      const bid=String(input.bundleId||'').trim();
      if(!/^bndl-[0-9]+-[a-f0-9]{6}$/.test(bid))throw Error('Invalid bundleId');
      const zipP=path.join(project,'runtime-v2','bundles',bid+'.zip');
      const dirP=path.join(project,'runtime-v2','bundles',bid);
      const target=fs.existsSync(zipP)?zipP:dirP;
      shell.showItemInFolder(target);return {ok:true,path:target};
    }
    case 'v2:studioDispatchBundle':return api('/api/v2/studio/dispatchBundle',input.args||{});
    case 'v2:audioRenderWav':{const r=await api('/api/v2/audio/renderWav',input.args||{});if(r?.artifact?.id){try{await openArtifact(await api('/api/artifact/read',{id:r.artifact.id}));emit('view','preview');}catch{}}return r;}
    default:throw Error('Unknown workspace operation');
  }
  } finally {if(manual)manualBusy=false;}
});
if(!app.requestSingleInstanceLock())app.quit();
else {
app.on('second-instance',()=>{if(window&&!window.isDestroyed()){if(window.isMinimized())window.restore();window.show();window.focus();}});
app.whenReady().then(async()=>{
  try{
    verifyRendererSources(path.join(__dirname,'renderer'));await engineStart();Menu.setApplicationMenu(null);
    window=new BrowserWindow({width:1600,height:1040,minWidth:740,minHeight:620,title:'Fraynix Agent Workspace',backgroundColor:'#10191c',webPreferences:{preload:path.join(__dirname,'preload.cjs'),nodeIntegration:false,contextIsolation:true,sandbox:true}});
    browser=new Surface('browser',window,(type,value)=>emit(type,value),{networkPolicy});canvas=new Surface('canvas',window,(type,value)=>emit(type,value),{networkPolicy});reportCosts164.attach(canvas);perceptionBridge=new BrowserPerception({browser,api,emit});trackingBridge=createTracking({api,openArtifact,execute,origin,activity,emit});observationBridge=createObservations({api,openArtifact,execute,activity,emit});tabletopBridge=createTabletop({api,openArtifact,execute,emit});researchWorker=new ResearchWorker({api,networkPolicy,activity,emit,withAuthority:(a,fn)=>a?agencyScope043.run(a,fn):fn()});knowledgeBridge=createKnowledge({api,execute,openArtifact,emit,activity,worker:researchWorker});runtime040=createRuntime040({api,execute,openArtifact,emit});alignment041=createAlignment041({api,execute,openArtifact,emit});window.on('close',()=>researchWorker.stop());
    // Only the trusted application top frame may request video. Other surfaces remain denied.
    const trustedMedia=(contents,permission,details={})=>contents===window.webContents&&permission==='media'&&details.isMainFrame!==false&&contents.getURL()===require('node:url').pathToFileURL(path.join(__dirname,'renderer','index.html')).href&&(!details.mediaTypes||details.mediaTypes.length===1&&details.mediaTypes[0]==='video')&&(!details.mediaType||details.mediaType==='video');
    window.webContents.session.setPermissionRequestHandler((contents,permission,callback,details)=>callback(trustedMedia(contents,permission,details)));
    window.webContents.session.setPermissionCheckHandler((contents,permission,origin,details)=>trustedMedia(contents,permission,details));
    window.webContents.setWindowOpenHandler(()=>({action:'deny'}));window.webContents.on('will-navigate',e=>e.preventDefault());
    agent042=createAgent042({api,execute,openArtifact,emit});agency043=createAgency043({api,execute,openArtifact,refresh,isAdmitting:()=>pendingAgency043>0,toolNames:catalog.map(t=>t.name),withContext:async(job,fn)=>{const prior=run,previous=captureContext;run=job;captureContext=job;try{return await fn();}finally{run=prior;captureContext=previous;}},getArtifact:()=>currentArtifact,getSurface:kind=>kind==='browser'?browser:canvas,showPreview:async()=>{emit('view','preview');await new Promise(r=>setTimeout(r,80));},emit,activity,sessionId:selfHostSession,planTools,captureWorkspace:async()=>{if(await window.webContents.executeJavaScript('Boolean(window.tabletopView?.stream||window.metricView?.stream||document.querySelector("dialog[open]"))'))throw Error('Close camera/footage dialogs before capturing the app interface');emit('view','preview');await new Promise(r=>setTimeout(r,120));const png=await captureComposite(),im=require('electron').nativeImage.createFromBuffer(Buffer.from(png,'base64')),size=im.getSize();return{png,viewport:[size.width,size.height],url:window.webContents.getURL(),title:window.getTitle()};},withAuthority:(value,fn)=>agencyScope043.run(value,fn)});
    await window.loadFile(path.join(__dirname,'renderer','index.html'));
    await api('/api/self/register',{sourceSha256:createHash('sha256').update(fs.readFileSync(path.join(__dirname,'policy.cjs'))).digest('hex'),capabilities:catalog.map(({name,description,args})=>({name,description,args}))});selfRegistered=true;const knowledgeState=await api('/api/knowledge/state',{});if(knowledgeState.selectedObjectId)await knowledgeBridge.select(knowledgeState.selectedObjectId);await updateSelfHost();researchWorker.start();const hostStateTimer044=setInterval(()=>updateSelfHost().catch(()=>{}),5000);window.on('closed',()=>clearInterval(hostStateTimer044));
    await browser.navigate(origin+'/welcome');await refresh();
    const artifacts=state.artifacts;
    if(artifacts.length){try{await openArtifact(await api('/api/artifact/read',{id:artifacts[artifacts.length-1].id}));}catch(error){activity('error','Saved artifact could not open; the workspace remains available. Select another artifact or revise its source.',{reason:error.message});}}
    else {
      try {
        await execute('canvas.write',{title:'Welcome canvas',files:{'index.html':starter}});
      } catch (error) {
        // The write can succeed before Electron runs out of loopback socket buffers.
        const saved=currentArtifact;
        if (!saved || !/\bERR_NO_BUFFER_SPACE\b/.test(error.message)) throw error;
        await new Promise(resolve=>setTimeout(resolve,500));
        try { await openArtifact(saved); }
        catch (retry) {
          activity('error','Saved artifact could not open; the workspace remains available. Select another artifact or revise its source.',{reason:retry.message});
        }
      }
    }
    workflowBridge=createWorkflows({browser,api,withAuthority:(a,fn)=>a?agencyScope043.run(a,fn):fn(),canvas,openArtifact,emit,refresh,activity,getDataset:()=>currentDataset,getScene:()=>currentScene,getGoals:()=>goalBridge,onAudit:async w=>{if(w.profile162&&w.report&&currentArtifact?.id===w.report.id&&currentArtifact?.version===w.report.version){const checked=await api("/api/artifact/read",{id:w.report.id});if(checked.version===w.report.version){currentArtifact=checked;emit("artifact",checked);}}if(captureContext?.ownedWorkflowId===w.id&&w.report)await episodeStep(captureContext,{tool:'workflow.audit',ok:!!w.audit?.passed,failure:w.audit?.passed?'none':'test-failed',elapsedMs:0,artifactId:w.report.id,artifactVersion:w.report.version});}});
    creationBridge=createCreation({api,activity});goalBridge=createGoals({api,withAuthority:(a,fn)=>a?agencyScope043.run(a,fn):fn(),browser,canvas,openArtifact,emit,refresh,activity,getScene:()=>currentScene,getDataset:()=>currentDataset,getSpatial:()=>currentSpatial,getPose:()=>currentPose,getWorld:()=>currentPersistentWorld,getPush:pushSelection,getMapping:()=>currentMapSelection,perception:perceptionBridge,creation:creationBridge,workflow:workflowBridge,getCreationSource:()=>creationSelection(),onScene:async scene=>{currentScene=scene;emit('scene',scene);emit('view','scene');},onTest:async(effect,receipt)=>{if(captureContext?.ownedGoalId===effect.goalId||effect.workflowId&&captureContext?.ownedWorkflowId===effect.workflowId)await episodeStep(captureContext,{tool:'canvas.test',ok:true,failure:receipt.passed?'none':'test-failed',elapsedMs:0,artifactId:receipt.id,artifactVersion:receipt.version,testPassed:receipt.passed});}});goalBridge.start();workflowBridge.start();await agency043.start(createHash('sha256').update(fs.readFileSync(path.join(__dirname,'policy.cjs'))).digest('hex'));
    async function handleDesktopBridgeV2(req){
      const reqId=req?.requestId;if(!reqId)return;
      try{
        let result;
        if(req.tool==='vision.capture'){
          const png=await captureComposite();
          const im=require('electron').nativeImage.createFromBuffer(Buffer.from(png,'base64'));
          const size=im.getSize();
          result={png,width:size.width,height:size.height,title:window.getTitle(),imageSha256:createHash('sha256').update(Buffer.from(png,'base64')).digest('hex')};
        } else if(['browser.navigate','browser.observe','browser.click','browser.type','canvas.write','canvas.observe','canvas.test'].includes(req.tool)){
          result=await execute(req.tool,req.args||{});
        } else {
          throw Error('Unsupported v2 desktop bridge tool: '+req.tool);
        }
        await api('/api/v2/bridge/respond',{requestId:reqId,ok:true,result:result||{}});
      }catch(error){
        await api('/api/v2/bridge/respond',{requestId:reqId,ok:false,error:error?.message||String(error)}).catch(()=>{});
      }
    }
    eventStreamV2=createEventStreamV2({getOrigin:()=>origin,getToken:()=>token,getSessionId:()=>selfHostSession,onEvent:(type,data)=>{if(type==='desktop.v2.request'){handleDesktopBridgeV2(data);return;}emit('v2:'+type,data);if(type==='models.updated')refresh().catch(()=>{});}});eventStreamV2.start();
    if(process.env.FRAYNIX_WORKSPACE_CAPTURE){setTimeout(async()=>{await fsp.writeFile(process.env.FRAYNIX_WORKSPACE_CAPTURE,Buffer.from(await captureComposite(),'base64'));},1600);}
    if(process.env.FRAYNIX_WORKSPACE_TEST)global.workspaceTest={surfaceClass102:Surface,sessionId043:selfHostSession,agency043,activityTrace:()=>log,crashEngine:()=>engine?.kill(),canvasChecks:steps=>canvas.test(steps),canvasRead:code=>canvas.isolated(code),execute,controlledExecute,guidedProof,api,capture:captureComposite,surfaceLayout:()=>({browser:{visible:surfacesVisible.browser,bounds:browser.view.getBounds()},canvas:{visible:surfacesVisible.canvas,bounds:canvas.view.getBounds()}}),launchGame,stopTestGame:()=>gameProcess?.kill(),origin:()=>origin,surfaces:()=>({browser:browser.view.webContents.id,canvas:canvas.view.webContents.id}),network:()=>networkPolicy.status(),knowledge:knowledgeBridge,runtime040,alignment041,research:researchWorker,stopAgent,startAgent,learnFromEpisodes,replay,project,goals:goalBridge,workflows:workflowBridge};
  } catch (error) {
    const diagnostic = error instanceof Error ? error.stack || error.message : String(error);
    try {
      await fsp.appendFile(path.join(project,'desktop-startup.log'),new Date().toISOString()+' '+diagnostic+'\n','utf8');
    } catch (logError) {
      console.error('Could not write the workspace startup log:',logError.message);
    }
    console.error(diagnostic);
    app.quit();
  }
});
}
app.on('window-all-closed',()=>app.quit());
app.on('before-quit',event=>{if(closing)return;event.preventDefault();closing=true;eventStreamV2?.stop();agency043?.stop();researchWorker?.stop();workflowBridge?.stop();goalBridge?.stop();learningJob?.abort();if(run)run.cancelled=true;browser?.close();canvas?.close();Promise.race([runtimeConnection042?runtimeConnection042.detach().catch(()=>{}):api('/api/game/close',{}).catch(()=>{}),new Promise(r=>setTimeout(r,5000))]).finally(()=>{if(!runtimeConnection042)engine?.kill();app.quit();});});
