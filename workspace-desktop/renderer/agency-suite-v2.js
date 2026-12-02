export function createAgencySuiteV2({ request, notice }) {
  const details = document.createElement('details');
  details.id = 'agency-suite-v2-panel';
  details.className = 'agency-suite-v2';

  const summary = document.createElement('summary');
  const sumTitle = document.createElement('span');
  sumTitle.textContent = 'Memory, Automations, Router & NOMAD';
  const sumBadge = document.createElement('span');
  sumBadge.id = 'suite-v2-badge';
  sumBadge.className = 'suite-v2-badge';
  sumBadge.textContent = 'v2';
  summary.append(sumTitle, sumBadge);

  const body = document.createElement('div');
  body.className = 'suite-v2-body';

  const tabs = document.createElement('div');
  tabs.className = 'suite-v2-tabs';
  const panes = {};
  const tabBtns = {};
  for (const [id, label] of [['memory', 'Memory'], ['automations', 'Automations'], ['router', 'Router'], ['ecosystem', 'NOMAD & Packs']]) {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = id === 'memory' ? 'selected' : '';
    b.textContent = label;
    b.onclick = () => selectTab(id);
    tabBtns[id] = b;
    tabs.append(b);
    const pane = document.createElement('div');
    pane.className = 'suite-v2-pane';
    pane.hidden = id !== 'memory';
    panes[id] = pane;
  }

  function selectTab(active) {
    for (const k of Object.keys(panes)) {
      panes[k].hidden = k !== active;
      tabBtns[k].classList.toggle('selected', k === active);
    }
  }

  // --- Tab 1: Memory Vault ---
  const memInput = document.createElement('textarea');
  memInput.rows = 2;
  memInput.placeholder = 'Remember a durable fact, rule, or preference…';
  const memBar = document.createElement('div');
  memBar.className = 'suite-v2-row';
  const memPinChk = document.createElement('input');
  memPinChk.type = 'checkbox';
  const memPinLbl = document.createElement('label');
  memPinLbl.className = 'suite-v2-check';
  const memPinTxt = document.createElement('span');
  memPinTxt.textContent = 'Pin';
  memPinLbl.append(memPinChk, memPinTxt);
  const memAddBtn = document.createElement('button');
  memAddBtn.type = 'button';
  memAddBtn.className = 'primary';
  memAddBtn.textContent = 'Remember';
  memBar.append(memPinLbl, memAddBtn);
  const memList = document.createElement('div');
  memList.className = 'suite-v2-list';
  panes.memory.append(memInput, memBar, memList);

  // --- Tab 2: Automations ---
  const autoName = document.createElement('input');
  autoName.type = 'text';
  autoName.placeholder = 'Automation name (e.g. Auto-index workspace)';
  const autoRow = document.createElement('div');
  autoRow.className = 'suite-v2-grid';
  const autoTrigger = document.createElement('select');
  for (const [v, t] of [['folder_watch', 'Folder watcher'], ['interval', 'Interval schedule']]) {
    const o = document.createElement('option'); o.value = v; o.textContent = t; autoTrigger.append(o);
  }
  const autoAction = document.createElement('select');
  for (const [v, t] of [['rag_index', 'Re-index RAG'], ['skill_workflow', 'Run workflow skill'], ['skill_playbook', 'Run playbook skill']]) {
    const o = document.createElement('option'); o.value = v; o.textContent = t; autoAction.append(o);
  }
  autoRow.append(autoTrigger, autoAction);
  const autoSlug = document.createElement('input');
  autoSlug.type = 'text';
  autoSlug.placeholder = 'Skill slug (for workflow/playbook) or leave blank for RAG';
  const autoAddBtn = document.createElement('button');
  autoAddBtn.type = 'button';
  autoAddBtn.className = 'primary';
  autoAddBtn.textContent = '+ Add automation';
  const autoList = document.createElement('div');
  autoList.className = 'suite-v2-list';
  panes.automations.append(autoName, autoRow, autoSlug, autoAddBtn, autoList);

  // --- Tab 3: Multi-Model Router ---
  const routerFields = {};
  const routerGrid = document.createElement('div');
  routerGrid.className = 'suite-v2-router-grid';
  for (const [role, label] of [['planner', 'Planner'], ['worker', 'Worker'], ['coder', 'Coder'], ['vision', 'Vision'], ['embedding', 'Embedding']]) {
    const lbl = document.createElement('label');
    const sp = document.createElement('span');
    sp.textContent = label;
    const sel = document.createElement('select');
    sel.setAttribute('aria-label', label + ' local model');
    lbl.append(sp, sel);
    routerFields[role] = sel;
    routerGrid.append(lbl);
  }
  const routerSaveBtn = document.createElement('button');
  routerSaveBtn.type = 'button';
  routerSaveBtn.className = 'primary';
  routerSaveBtn.textContent = 'Save role routing';
  const routerStatus = document.createElement('p');
  routerStatus.className = 'suite-v2-muted';
  panes.router.append(routerGrid, routerSaveBtn, routerStatus);

  // --- Tab 4: Project NOMAD Loopback Bridge, Trust Profiles, Offline Voice & .fraynix-pack ---
  const trustLabel = document.createElement('label');
  const trustSpan = document.createElement('span');
  trustSpan.textContent = 'Trust profile';
  const trustSel = document.createElement('select');
  for (const [v, t] of [['supervised', 'Supervised Builder (writes & shell ask)'], ['read_only', 'Read-Only Analyst (writes & shell denied)'], ['autonomous_sandbox', 'Autonomous Sandbox (auto writes w/ Undo, shell asks)']]) {
    const o = document.createElement('option'); o.value = v; o.textContent = t; trustSel.append(o);
  }
  const trustApplyBtn = document.createElement('button');
  trustApplyBtn.type = 'button';
  trustApplyBtn.className = 'quiet';
  trustApplyBtn.textContent = 'Apply profile';
  const trustRow = document.createElement('div');
  trustRow.className = 'suite-v2-row';
  trustLabel.append(trustSpan, trustSel);
  trustRow.append(trustLabel, trustApplyBtn);

  const nomadInputs = {};
  const nomadGrid = document.createElement('div');
  nomadGrid.className = 'suite-v2-router-grid';
  for (const [key, lblText, ph] of [
    ['kiwixUrl', 'NOMAD Kiwix', 'http://127.0.0.1:8090'],
    ['qdrantUrl', 'NOMAD Qdrant', 'http://127.0.0.1:6333'],
    ['flatNotesUrl', 'NOMAD FlatNotes', 'http://127.0.0.1:8085'],
    ['commandCenterUrl', 'NOMAD Center', 'http://127.0.0.1:8080'],
  ]) {
    const l = document.createElement('label');
    const s = document.createElement('span');
    s.textContent = lblText;
    const inp = document.createElement('input');
    inp.type = 'text';
    inp.placeholder = ph;
    inp.value = ph;
    nomadInputs[key] = inp;
    l.append(s, inp);
    nomadGrid.append(l);
  }
  const nomadBar = document.createElement('div');
  nomadBar.className = 'suite-v2-row';
  const nomadProbeBtn = document.createElement('button');
  nomadProbeBtn.type = 'button';
  nomadProbeBtn.className = 'primary';
  nomadProbeBtn.textContent = 'Probe NOMAD & Studios';
  const demoPrevisBtn = document.createElement('button');
  demoPrevisBtn.type = 'button';
  demoPrevisBtn.className = 'quiet';
  demoPrevisBtn.textContent = '3D Previs';
  const storyboardBtn = document.createElement('button');
  storyboardBtn.type = 'button';
  storyboardBtn.className = 'quiet';
  storyboardBtn.textContent = 'Storyboard';
  const cutlistBtn = document.createElement('button');
  cutlistBtn.type = 'button';
  cutlistBtn.className = 'quiet';
  cutlistBtn.textContent = 'Cutlist NLE';
  const bundleBtn = document.createElement('button');
  bundleBtn.type = 'button';
  bundleBtn.className = 'quiet';
  bundleBtn.textContent = 'Export Bundle';
  const wavStemBtn = document.createElement('button');
  wavStemBtn.type = 'button';
  wavStemBtn.className = 'quiet';
  wavStemBtn.textContent = 'WAV Foley Stem';
  const dispatchBtn = document.createElement('button');
  dispatchBtn.type = 'button';
  dispatchBtn.className = 'quiet';
  dispatchBtn.textContent = 'Dispatch NOMAD/Video';
  const fullPipeBtn = document.createElement('button');
  fullPipeBtn.type = 'button';
  fullPipeBtn.className = 'quiet';
  fullPipeBtn.textContent = '5-Stage Pipeline';
  const voiceTestBtn = document.createElement('button');
  voiceTestBtn.type = 'button';
  voiceTestBtn.className = 'quiet';
  voiceTestBtn.textContent = 'Voice';
  nomadBar.append(nomadProbeBtn, demoPrevisBtn, storyboardBtn, cutlistBtn, wavStemBtn, bundleBtn, dispatchBtn, fullPipeBtn, voiceTestBtn);

  const packBar = document.createElement('div');
  packBar.className = 'suite-v2-row';
  const packExportBtn = document.createElement('button');
  packExportBtn.type = 'button';
  packExportBtn.className = 'quiet';
  packExportBtn.textContent = 'Export .fraynix-pack';
  const packImportInput = document.createElement('input');
  packImportInput.type = 'file';
  packImportInput.accept = '.json';
  packImportInput.hidden = true;
  const packImportBtn = document.createElement('button');
  packImportBtn.type = 'button';
  packImportBtn.className = 'quiet';
  packImportBtn.textContent = 'Import .fraynix-pack';
  packBar.append(packExportBtn, packImportBtn, packImportInput);

  const ecoStatus = document.createElement('p');
  ecoStatus.className = 'suite-v2-muted';
  ecoStatus.textContent = 'Loopback-only Project NOMAD bridge, offline voice & signed agency packs.';
  panes.ecosystem.append(trustRow, nomadGrid, nomadBar, packBar, ecoStatus);

  body.append(tabs, panes.memory, panes.automations, panes.router, panes.ecosystem);
  details.append(summary, body);

  const anchor = document.getElementById('skills-v2-panel') || document.getElementById('agency-v2-tools-panel') || document.getElementById('model');
  if (anchor && anchor.parentElement) anchor.after(details);

  // Phase 17: Compact 1-click Agency Command Center strip above chat controls
  const cmdCenter = document.createElement('div');
  cmdCenter.id = 'v2-command-center';
  cmdCenter.className = 'v2-cmd-center';
  const cmdTitle = document.createElement('span');
  cmdTitle.className = 'v2-cmd-center-title';
  cmdTitle.textContent = 'STUDIO HUB';
  cmdCenter.append(cmdTitle);
  const quickSpecs = [
    ['Previs', () => demoPrevisBtn.click()],
    ['Storyboard', () => storyboardBtn.click()],
    ['Cutlist', () => cutlistBtn.click()],
    ['WAV Stem', () => wavStemBtn.click()],
    ['5-Stage', () => fullPipeBtn.click()],
    ['Bundle', () => bundleBtn.click()],
    ['Dispatch', () => dispatchBtn.click()],
    ['Probe Studios', () => { details.open = true; selectTab('ecosystem'); nomadProbeBtn.click(); }],
  ];
  for (const [label, fn] of quickSpecs) {
    const qb = document.createElement('button');
    qb.type = 'button';
    qb.className = 'quiet';
    qb.textContent = label;
    qb.onclick = fn;
    cmdCenter.append(qb);
  }
  const chatBar = document.getElementById('agent-v2-bar');
  if (chatBar && chatBar.parentElement) chatBar.before(cmdCenter);

  // Parallel specialist workers live strip above step trace
  const workersStrip = document.createElement('div');
  workersStrip.id = 'v2-workers-strip';
  workersStrip.className = 'v2-workers-strip';
  workersStrip.hidden = true;
  const stepTrace = document.getElementById('v2-step-trace');
  if (stepTrace && stepTrace.parentElement) stepTrace.before(workersStrip);

  const liveWorkers = new Map();
  let knownModels = [];

  function renderWorkers() {
    workersStrip.replaceChildren();
    if (!liveWorkers.size) { workersStrip.hidden = true; return; }
    workersStrip.hidden = false;
    const head = document.createElement('strong');
    head.textContent = `Specialist subagents (${liveWorkers.size})`;
    workersStrip.append(head);
    for (const w of liveWorkers.values()) {
      const card = document.createElement('div');
      card.className = 'v2-worker-chip ' + String(w.status || 'running').replace(/[^a-z0-9_-]/gi, '');
      const top = document.createElement('span');
      top.textContent = `${w.role || 'worker'} · ${w.model || ''} · ${w.status || 'running'}`;
      const sub = document.createElement('small');
      sub.textContent = (w.answer || w.goal || '').slice(0, 90);
      card.append(top, sub);
      workersStrip.append(card);
    }
  }

  function renderMemory(data) {
    memList.replaceChildren();
    const rows = data?.memories || [];
    sumBadge.textContent = `${rows.length} mem`;
    if (!rows.length) {
      const p = document.createElement('p');
      p.className = 'suite-v2-muted';
      p.textContent = 'No long-term memories saved yet.';
      memList.append(p);
      return;
    }
    for (const m of rows.slice(0, 20)) {
      const card = document.createElement('div');
      card.className = 'suite-v2-card';
      const top = document.createElement('div');
      top.className = 'suite-v2-row';
      const title = document.createElement('strong');
      title.textContent = (m.pinned ? '★ ' : '') + (m.title || m.id);
      const btns = document.createElement('div');
      btns.className = 'suite-v2-btns';
      const pinBtn = document.createElement('button');
      pinBtn.type = 'button';
      pinBtn.className = 'quiet';
      pinBtn.textContent = m.pinned ? 'Unpin' : 'Pin';
      pinBtn.onclick = async () => {
        try { renderMemory(await request('v2:memoryList', {})); await request('v2:memoryPin', { id: m.id, pinned: !m.pinned }); renderMemory(await request('v2:memoryList', {})); }
        catch (e) { notice?.(e.message); }
      };
      const delBtn = document.createElement('button');
      delBtn.type = 'button';
      delBtn.className = 'quiet';
      delBtn.textContent = '×';
      delBtn.onclick = async () => {
        try { await request('v2:memoryForget', { id: m.id }); renderMemory(await request('v2:memoryList', {})); }
        catch (e) { notice?.(e.message); }
      };
      btns.append(pinBtn, delBtn);
      top.append(title, btns);
      const text = document.createElement('p');
      text.className = 'suite-v2-muted';
      text.textContent = m.content;
      card.append(top, text);
      memList.append(card);
    }
  }

  function renderAutomations(data) {
    autoList.replaceChildren();
    const rows = data?.automations || [];
    if (!rows.length) {
      const p = document.createElement('p');
      p.className = 'suite-v2-muted';
      p.textContent = 'No offline automations configured.';
      autoList.append(p);
      return;
    }
    for (const a of rows) {
      const card = document.createElement('div');
      card.className = 'suite-v2-card';
      const top = document.createElement('div');
      top.className = 'suite-v2-row';
      const title = document.createElement('strong');
      title.textContent = `${a.name} (${a.trigger})`;
      const btns = document.createElement('div');
      btns.className = 'suite-v2-btns';
      const runBtn = document.createElement('button');
      runBtn.type = 'button';
      runBtn.className = 'primary';
      runBtn.textContent = 'Run';
      runBtn.onclick = async () => {
        try {
          const r = await request('v2:automationsRun', { id: a.id });
          notice?.(`Automation ${a.name}: ${r.status}`);
          renderAutomations(await request('v2:automationsList'));
        } catch (e) { notice?.(e.message); }
      };
      const togBtn = document.createElement('button');
      togBtn.type = 'button';
      togBtn.className = 'quiet';
      togBtn.textContent = a.enabled ? 'Pause' : 'Enable';
      togBtn.onclick = async () => {
        try { await request('v2:automationsToggle', { id: a.id, enabled: !a.enabled }); renderAutomations(await request('v2:automationsList')); }
        catch (e) { notice?.(e.message); }
      };
      const delBtn = document.createElement('button');
      delBtn.type = 'button';
      delBtn.className = 'quiet';
      delBtn.textContent = '×';
      delBtn.onclick = async () => {
        try { await request('v2:automationsDelete', { id: a.id }); renderAutomations(await request('v2:automationsList')); }
        catch (e) { notice?.(e.message); }
      };
      btns.append(runBtn, togBtn, delBtn);
      top.append(title, btns);
      const meta = document.createElement('p');
      meta.className = 'suite-v2-muted';
      meta.textContent = `${a.action}${a.skillSlug ? ' · ' + a.skillSlug : ''} · runs: ${a.runCount || 0} · ${a.lastStatus || 'idle'}`;
      card.append(top, meta);
      autoList.append(card);
    }
  }

  function renderRouter(routerData, modelNames = null) {
    if (Array.isArray(modelNames) && modelNames.length) knownModels = modelNames;
    if (!routerData) return;
    const cfg = routerData.configured || {};
    const res = routerData.resolved || {};
    for (const [role, sel] of Object.entries(routerFields)) {
      const current = cfg[role] || '';
      sel.replaceChildren();
      const autoOpt = document.createElement('option');
      autoOpt.value = '';
      autoOpt.textContent = `Auto (${res[role] || 'none'})`;
      sel.append(autoOpt);
      for (const name of knownModels) {
        const opt = document.createElement('option');
        opt.value = name;
        opt.textContent = name;
        sel.append(opt);
      }
      if (current && !knownModels.includes(current)) {
        const extra = document.createElement('option');
        extra.value = current;
        extra.textContent = current;
        sel.append(extra);
      }
      sel.value = current;
    }
    routerStatus.textContent = `Planner: ${res.planner || '—'} · Worker: ${res.worker || '—'} · Embed: ${res.embedding || '—'}`;
  }

  memAddBtn.onclick = async () => {
    const content = memInput.value.trim();
    if (!content) return;
    try {
      await request('v2:memoryRemember', { args: { content, pinned: memPinChk.checked } });
      memInput.value = '';
      memPinChk.checked = false;
      renderMemory(await request('v2:memoryList', {}));
      notice?.('Saved to long-term Memory Vault');
    } catch (e) { notice?.(e.message); }
  };

  autoAddBtn.onclick = async () => {
    const name = autoName.value.trim();
    if (!name) { notice?.('Enter an automation name'); return; }
    try {
      await request('v2:automationsSave', {
        args: {
          name,
          trigger: autoTrigger.value,
          action: autoAction.value,
          skillSlug: autoSlug.value.trim(),
          intervalSeconds: 300,
          watchPath: '.',
          enabled: true,
        },
      });
      autoName.value = '';
      autoSlug.value = '';
      renderAutomations(await request('v2:automationsList'));
      notice?.(`Saved offline automation: ${name}`);
    } catch (e) { notice?.(e.message); }
  };

  routerSaveBtn.onclick = async () => {
    const patch = {};
    for (const [role, sel] of Object.entries(routerFields)) patch[role] = sel.value;
    try {
      const updated = await request('v2:routerConfig', { patch });
      renderRouter(updated);
      notice?.('Multi-model role routing saved');
    } catch (e) { notice?.(e.message); }
  };

  trustApplyBtn.onclick = async () => {
    try {
      await request('v2:permissions', { patch: { trustProfile: trustSel.value } });
      ecoStatus.textContent = `Applied trust profile: ${trustSel.value}`;
      notice?.(`Trust profile switched to ${trustSel.value}`);
    } catch (e) { ecoStatus.textContent = e.message; }
  };

  nomadProbeBtn.onclick = async () => {
    try {
      const patch = {};
      for (const [k, inp] of Object.entries(nomadInputs)) if (inp.value.trim()) patch[k] = inp.value.trim();
      await request('v2:nomadConfig', { patch });
      const [st, studios] = await Promise.all([request('v2:nomadStatus'), request('v2:studiosStatus')]);
      const sv = st.services || {};
      const ss = studios.studios || {};
      const cols = (st.qdrantCollections || []).length;
      ecoStatus.textContent = `NOMAD [Kiwix:${sv.kiwix ? 'ON' : 'off'} Qdrant:${sv.qdrant ? `ON(${cols})` : 'off'} Notes:${sv.flatNotes ? 'ON' : 'off'}] · Studios [Video:${ss.videoStudio ? 'ON' : 'off'} Nodular:${ss.nodular ? 'ON' : 'off'} Chandra:${ss.chandra ? 'ON' : 'off'}]`;
    } catch (e) { ecoStatus.textContent = e.message; }
  };

  demoPrevisBtn.onclick = async () => {
    demoPrevisBtn.disabled = true;
    try {
      const res = await request('v2:previsCreate', { args: { title: 'Market Chase · Pillar Previs', genre: 'film', aspect: '16:9', renderTier: '480p_proxy' } });
      ecoStatus.textContent = `Opened live 3D Pillar Previs (${res.project?.shots?.length || 0} shots, draggable S/E waypoints + WebM Recorder)`;
      notice?.('3D Pillar Previs Studio opened on Creation Canvas');
    } catch (e) { ecoStatus.textContent = e.message; }
    finally { demoPrevisBtn.disabled = false; }
  };

  storyboardBtn.onclick = async () => {
    storyboardBtn.disabled = true;
    try {
      const res = await request('v2:storyboardGenerate', { args: { recipe: 'cartoon-director' } });
      ecoStatus.textContent = `Generated Visual Storyboard (${res.shotCount || 0} beats · sha256:${String(res.storyboardSha256 || '').slice(0, 10)})`;
      notice?.('Visual Storyboard & Cast Sheet opened on Creation Canvas');
    } catch (e) { ecoStatus.textContent = e.message; }
    finally { storyboardBtn.disabled = false; }
  };

  cutlistBtn.onclick = async () => {
    cutlistBtn.disabled = true;
    try {
      const res = await request('v2:cutlistCompile', { args: { recipe: 'cartoon-director', fps: 24 } });
      ecoStatus.textContent = `Opened NLE Cutlist Studio (${res.shotCount || 0} beats · ${res.totalSec || 0}s @ ${res.fps || 24}fps · CMX 3600 EDL ready)`;
      notice?.('Offline NLE Animatic & Cutlist Studio opened on Creation Canvas');
    } catch (e) { ecoStatus.textContent = e.message; }
    finally { cutlistBtn.disabled = false; }
  };

  bundleBtn.onclick = async () => {
    bundleBtn.disabled = true;
    try {
      const res = await request('v2:studioExportBundle', { args: { recipe: 'cartoon-director' } });
      const b = res?.bundle;
      ecoStatus.textContent = `Exported signed Studio + NOMAD Bundle ${b?.bundleId || ''} (7 files + manifest · sha256:${String(b?.bundleSha256 || '').slice(0, 10)})`;
      notice?.(`Exported SHA-256 Studio & NOMAD bundle with WAV stem (${b?.bundleId || 'saved'})`);
    } catch (e) { ecoStatus.textContent = e.message; }
    finally { bundleBtn.disabled = false; }
  };

  wavStemBtn.onclick = async () => {
    wavStemBtn.disabled = true;
    try {
      const res = await request('v2:audioRenderWav', { args: { recipe: 'cartoon-director' } });
      ecoStatus.textContent = `Synthesized offline PCM .wav (${res.durationSec || 0}s · ${Math.round((res.wavBytes || 0) / 1024)} KB · sha256:${String(res.wavSha256 || '').slice(0, 10)})`;
      notice?.('Offline PCM WAV Foley Stem & Waveform Deck opened on Creation Canvas');
    } catch (e) { ecoStatus.textContent = e.message; }
    finally { wavStemBtn.disabled = false; }
  };

  dispatchBtn.onclick = async () => {
    dispatchBtn.disabled = true;
    try {
      const res = await request('v2:studioDispatchBundle', { args: { recipe: 'cartoon-director' } });
      const n = res?.nomadFlatNotes?.status || 'offline_saved';
      const v = res?.fraymusVideoStudio?.status || 'offline_saved';
      ecoStatus.textContent = `Dispatched ${res.bundleId || ''} · NOMAD FlatNotes:${n} · VideoStudio:${v}`;
      notice?.(`Loopback dispatch finished (NOMAD:${n}, VideoStudio:${v})`);
    } catch (e) { ecoStatus.textContent = e.message; }
    finally { dispatchBtn.disabled = false; }
  };

  fullPipeBtn.onclick = async () => {
    fullPipeBtn.disabled = true;
    try {
      const res = await request('v2:pipelineRun', { args: { title: 'Market Chase Production', genre: 'film', aspect: '16:9', generatePlayable: true } });
      const pipe = res?.pipeline;
      ecoStatus.textContent = `5-Stage Pipeline complete · Previs + Verified Room GLB + Playable Prototype + Studio Brief (sha256:${String(pipe?.manifestSha256 || '').slice(0, 10)})`;
      notice?.('5-Stage Production Pipeline completed — Playable & Previs artifacts saved');
    } catch (e) { ecoStatus.textContent = e.message; }
    finally { fullPipeBtn.disabled = false; }
  };

  voiceTestBtn.onclick = async () => {
    try {
      const st = await request('v2:voiceStatus');
      ecoStatus.textContent = `Offline Voice · TTS:${st.ttsBackend} · STT:${st.sttAvailable ? 'whisper ready' : 'install whisper-cli'}`;
      if (st.ttsAvailable) {
        await request('v2:voiceSpeak', { text: 'Fraynix offline agency is ready.' });
      }
    } catch (e) { ecoStatus.textContent = e.message; }
  };

  packExportBtn.onclick = async () => {
    try {
      const pack = await request('v2:packsExport', { args: { name: 'fraynix-agency-pack' } });
      const blob = new Blob([JSON.stringify(pack, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `fraynix-agency-pack-${String(pack.payloadSha256 || '').slice(0, 8)}.json`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
      ecoStatus.textContent = `Exported signed pack (${pack.counts?.skills || 0} skills, ${pack.counts?.memories || 0} memories, sha256:${String(pack.payloadSha256 || '').slice(0, 10)})`;
    } catch (e) { ecoStatus.textContent = e.message; }
  };

  packImportBtn.onclick = () => packImportInput.click();
  packImportInput.onchange = async () => {
    const f = packImportInput.files?.[0];
    packImportInput.value = '';
    if (!f) return;
    try {
      const parsed = JSON.parse(await f.text());
      const res = await request('v2:packsImport', { pack: parsed });
      ecoStatus.textContent = `Imported verified pack (${res.imported?.skills || 0} skills, ${res.imported?.memories || 0} memories, ${res.imported?.automations || 0} automations)`;
      notice?.('Imported verified .fraynix-pack bundle');
    } catch (e) { ecoStatus.textContent = e.message; }
  };

  details.addEventListener('toggle', async () => {
    if (!details.open) return;
    try {
      const list = await request('v2:modelsList');
      const allNames = (list.models || []).map(m => m.name);
      const r = await request('v2:routerConfig', {});
      renderRouter(r, allNames);
    } catch {}
  });

  return {
    syncFromState(state) {
      if (state?.memoryVaultV2) renderMemory(state.memoryVaultV2);
      if (state?.automationsV2) renderAutomations(state.automationsV2);
      if (state?.modelRouterV2) renderRouter(state.modelRouterV2, (state.models || []).map(m => m.name));
    },
    onEvent(type, value) {
      if (type === 'v2:memory.updated') renderMemory(value);
      else if (type === 'v2:automations.updated') renderAutomations(value);
      else if (type === 'v2:router.updated') renderRouter(value);
      else if (type === 'v2:agency.v2.worker' && value?.subagentId) {
        liveWorkers.set(value.subagentId, value);
        renderWorkers();
        if (value.status !== 'running') {
          setTimeout(() => { liveWorkers.delete(value.subagentId); renderWorkers(); }, 8000);
        }
      }
    },
  };
}
