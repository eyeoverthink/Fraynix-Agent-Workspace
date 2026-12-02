export function createAgentV2Panel({ request, message, notice }) {
  const bar = document.createElement('div');
  bar.id = 'agent-v2-bar';
  bar.className = 'agent-v2-bar';
  bar.innerHTML = `
    <label class="agent-v2-toggle" title="Route chat directly to the multi-step local ReAct agent (fs, git, shell, RAG, MCP, subagents)">
      <input id="agent-v2-enabled" type="checkbox">
      <span>Autonomous Agent (v2)</span>
    </label>
    <div class="agent-v2-controls">
      <span id="agent-v2-status" class="agent-v2-status">Off</span>
      <input id="agent-v2-image-input" type="file" accept="image/png,image/jpeg,image/webp" hidden>
      <button id="agent-v2-refine-btn" type="button" class="quiet" title="Refine rough notes into a structured shot/task brief using your local planner model">Refine</button>
      <button id="agent-v2-image-btn" type="button" class="quiet" title="Attach image/screenshot for local vision">+ Img</button>
      <button id="agent-v2-history-btn" type="button" class="quiet" title="Load a saved autonomous thread">History</button>
      <button id="agent-v2-new" type="button" class="quiet" title="Start a fresh autonomous thread" hidden>New thread</button>
      <button id="agent-v2-cancel" type="button" class="quiet" hidden>Stop</button>
    </div>
  `;

  const modeBar = document.createElement('div');
  modeBar.id = 'agent-v2-modes';
  modeBar.className = 'agent-v2-modes';
  let activeCreativeMode = 'previs';
  let activeSkillSlug = '';
  const MODES = [
    ['previs', 'Movie / Previs', 'previs-film-director', 'Create a 3-shot 3D pillar-blockout previs (4–6s beats, 480p proxy first, Director + POV + 2x2 Quad view) for: '],
    ['game', 'Game / 3D', 'game-vertical-slice', 'Build a parametric 3D room GLB and playable HTML5 vertical slice prototype on the canvas for: '],
    ['code', 'Code & Build', 'codebase-audit', 'Inspect the granted workspace root, propose clean edits with diffs, and verify tests for: '],
    ['nomad', 'NOMAD Media', 'nomad-media-producer', 'Probe local Project NOMAD (Kiwix/Qdrant/FlatNotes), synthesize verified facts, and draft a video-studio brief on: '],
  ];
  for (const [mId, label, skillSlug, starter] of MODES) {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'quiet agent-v2-mode-pill';
    b.dataset.mode = mId;
    b.textContent = label;
    b.onclick = () => {
      activeCreativeMode = mId;
      activeSkillSlug = activeSkillSlug === skillSlug ? '' : skillSlug;
      for (const el of modeBar.querySelectorAll('button')) el.classList.toggle('active', Boolean(activeSkillSlug) && el.dataset.mode === mId);
      $('agent-v2-enabled').checked = true;
      localStorage.setItem('fraynix.agentV2.enabled', '1');
      syncBar();
      const g = document.getElementById('goal');
      if (g && !g.value.trim() && activeSkillSlug) {
        g.value = starter;
        g.focus();
      }
      notice?.(activeSkillSlug
        ? `Creative mode: ${label} (focused skill: ${activeSkillSlug})`
        : 'Cleared focused skill — using intent-routed core tools');
    };
    modeBar.append(b);
  }

  const historyDrawer = document.createElement('div');
  historyDrawer.id = 'agent-v2-history';
  historyDrawer.className = 'agent-v2-history';
  historyDrawer.hidden = true;

  const routePill = document.createElement('div');
  routePill.id = 'v2-route-pill';
  routePill.className = 'v2-route-pill';
  routePill.hidden = true;

  const trace = document.createElement('details');
  trace.id = 'v2-step-trace';
  trace.className = 'v2-step-trace';
  trace.hidden = true;
  trace.open = true;
  trace.innerHTML = `
    <summary><span>Autonomous step trace</span><span id="v2-step-summary" class="v2-step-summary"></span></summary>
    <div id="v2-step-list" class="v2-step-list"></div>
  `;

  const actions = document.querySelector('.agent-actions');
  const goalBox = document.getElementById('goal');
  if (goalBox && goalBox.parentElement) {
    goalBox.before(bar);
    bar.before(trace);
    bar.after(modeBar, historyDrawer, routePill);
  } else if (actions && actions.parentElement) {
    actions.before(trace, bar, modeBar, historyDrawer, routePill);
  }

  const $ = id => document.getElementById(id);
  let activeSessionId = '';
  let activeStatus = 'idle';
  let deliveredAnswerFor = '';
  let stepsByTurn = new Map();
  let pendingImages = [];

  $('agent-v2-refine-btn').onclick = async () => {
    const g = document.getElementById('goal');
    const raw = g?.value?.trim();
    if (!raw) { notice?.('Type or dictate rough notes in the box first, then click Refine.'); return; }
    $('agent-v2-refine-btn').disabled = true;
    $('agent-v2-refine-btn').textContent = 'Refining…';
    try {
      const model = document.getElementById('model')?.value || '';
      const res = await request('v2:briefRefine', { args: { text: raw, mode: activeCreativeMode, model } });
      if (res?.refined && g) {
        g.value = res.refined;
        g.focus();
        notice?.(`Brief refined locally (${res.model || 'local planner'})`);
      }
    } catch (e) {
      notice?.(e.message);
    } finally {
      $('agent-v2-refine-btn').disabled = false;
      $('agent-v2-refine-btn').textContent = 'Refine';
    }
  };

  $('agent-v2-image-btn').onclick = () => $('agent-v2-image-input').click();
  $('agent-v2-image-input').onchange = async () => {
    const file = $('agent-v2-image-input').files?.[0];
    if (!file) return;
    if (file.size > 4_000_000) { notice?.('Image must be under 4 MB'); return; }
    const buf = await file.arrayBuffer();
    const bytes = new Uint8Array(buf);
    let bin = '';
    for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
    pendingImages = [btoa(bin)];
    $('agent-v2-image-btn').textContent = 'Img ✓';
    notice?.(`Attached ${file.name} for next autonomous message`);
  };

  // Restore user preference (always starts OFF in unified test runs to preserve legacy routing tests)
  const savedPref = localStorage.getItem('fraynix.agentV2.enabled') === '1';
  $('agent-v2-enabled').checked = savedPref;

  function syncBar() {
    const on = $('agent-v2-enabled').checked;
    const running = activeStatus === 'running' || activeStatus === 'waiting_approval';
    $('agent-v2-new').hidden = !on || !activeSessionId || running;
    $('agent-v2-cancel').hidden = !running;
    if (!on) {
      $('agent-v2-status').textContent = 'Off';
      $('agent-v2-status').className = 'agent-v2-status';
      return;
    }
    const label = activeStatus === 'running'
      ? 'Running…'
      : activeStatus === 'waiting_approval'
        ? 'Waiting approval'
        : activeSessionId
          ? `Thread ${activeSessionId.slice(-6)}`
          : 'Ready';
    $('agent-v2-status').textContent = label;
    $('agent-v2-status').className = 'agent-v2-status ' + (running ? 'active' : 'on');
  }

  function renderSteps() {
    const list = $('v2-step-list');
    list.replaceChildren();
    const sorted = [...stepsByTurn.values()].sort((a, b) => (a.turn || 0) - (b.turn || 0));
    if (!sorted.length) {
      trace.hidden = true;
      return;
    }
    trace.hidden = false;
    const estChars = sorted.reduce((acc, s) => acc + JSON.stringify(s).length, 0);
    const estTok = Math.max(1, Math.round(estChars / 4));
    const maxCtx = Number(document.getElementById('compute-v2-ctx')?.value || 32768);
    const pct = Math.min(100, Math.round((estTok / maxCtx) * 100));
    $('v2-step-summary').textContent = `${sorted.length} turn${sorted.length === 1 ? '' : 's'} · ~${estTok >= 1000 ? (estTok / 1000).toFixed(1) + 'K' : estTok}/${Math.round(maxCtx / 1024)}K ctx (${pct}%) · ${activeStatus}`;

    for (const step of sorted) {
      const card = document.createElement('div');
      card.className = 'v2-step-card';
      const head = document.createElement('div');
      head.className = 'v2-step-head';
      const ms = step.llmDurationMs ? ` · ${step.llmDurationMs}ms` : '';
      const turnEl = document.createElement('strong');
      turnEl.textContent = `Turn ${step.turn}`;
      const phaseEl = document.createElement('span');
      phaseEl.textContent = `${step.phase || (step.toolCalls?.length ? `${step.toolCalls.length} tool(s)` : 'reply')}${ms}`;
      head.append(turnEl, phaseEl);
      card.append(head);

      if (step.thinking) {
        const thought = document.createElement('p');
        thought.className = 'v2-step-thinking';
        thought.textContent = step.thinking.slice(0, 260) + (step.thinking.length > 260 ? '…' : '');
        card.append(thought);
      }

      if (step.toolCalls?.length) {
        const resultsById = new Map((step.toolResults || []).map(r => [r.id || r.tool, r]));
        for (const tc of step.toolCalls) {
          const res = resultsById.get(tc.id) || resultsById.get(tc.name);
          const row = document.createElement('details');
          row.className = 'v2-tool-call';
          const status = res?.status || 'running';
          const summary = document.createElement('summary');
          const nameSpan = document.createElement('span');
          nameSpan.className = 'v2-tool-name';
          nameSpan.textContent = tc.name;
          const statusSpan = document.createElement('span');
          statusSpan.className = 'v2-tool-status ' + String(status).replace(/[^a-z0-9_-]/gi, '');
          statusSpan.textContent = status;
          summary.append(nameSpan, statusSpan);
          const pre = document.createElement('pre');
          pre.textContent = JSON.stringify({ args: tc.args, result: res?.output?.result || res?.output?.error || res?.output || null }, null, 2).slice(0, 1400);
          row.append(summary, pre);
          const cpId = res?.output?.result?.checkpointId;
          if (cpId && status === 'ok') {
            const undoBtn = document.createElement('button');
            undoBtn.type = 'button';
            undoBtn.className = 'quiet v2-undo-btn';
            undoBtn.textContent = 'Undo edit';
            undoBtn.onclick = async () => {
              undoBtn.disabled = true;
              try {
                const rv = await request('v2:checkpointsRevert', { checkpointId: cpId });
                undoBtn.textContent = rv.action === 'deleted_new_file' ? 'Removed' : 'Reverted ✓';
                notice?.(`Reverted ${tc.name} (${cpId})`);
              } catch (e) {
                undoBtn.disabled = false;
                notice?.(e.message);
              }
            };
            row.append(undoBtn);
          }
          card.append(row);
        }
      }
      list.append(card);
    }
    list.scrollTop = list.scrollHeight;
  }

  $('agent-v2-enabled').onchange = () => {
    localStorage.setItem('fraynix.agentV2.enabled', $('agent-v2-enabled').checked ? '1' : '0');
    syncBar();
  };

  $('agent-v2-new').onclick = () => {
    activeSessionId = '';
    activeStatus = 'idle';
    deliveredAnswerFor = '';
    stepsByTurn.clear();
    renderSteps();
    syncBar();
    notice?.('Started a fresh autonomous thread');
  };

  $('agent-v2-cancel').onclick = async () => {
    if (!activeSessionId) return;
    try {
      await request('v2:agentCancel', { sessionId: activeSessionId });
    } catch (e) {
      notice?.(e.message);
    }
  };

  $('agent-v2-history-btn').onclick = async () => {
    if (!historyDrawer.hidden) {
      historyDrawer.hidden = true;
      return;
    }
    historyDrawer.hidden = false;
    historyDrawer.textContent = 'Loading saved autonomous threads…';
    try {
      const res = await request('v2:agentList');
      const items = (res.sessions || []).filter(s => !s.parentSessionId);
      historyDrawer.replaceChildren();
      if (!items.length) {
        const p = document.createElement('p');
        p.className = 'agent-v2-empty';
        p.textContent = 'No saved autonomous threads yet.';
        historyDrawer.append(p);
        return;
      }
      for (const item of items.slice(0, 12)) {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'agent-v2-history-item';
        const title = document.createElement('strong');
        title.textContent = (item.goal || item.sessionId).slice(0, 64);
        const meta = document.createElement('small');
        meta.textContent = `${item.model} · ${item.turn} turn(s) · ${item.status}`;
        btn.append(title, meta);
        btn.onclick = async () => {
          try {
            const full = await request('v2:agentRead', { sessionId: item.sessionId });
            $('agent-v2-enabled').checked = true;
            localStorage.setItem('fraynix.agentV2.enabled', '1');
            activeSessionId = full.sessionId;
            activeStatus = full.status;
            deliveredAnswerFor = `${full.sessionId}:${full.turn}:${full.status}`;
            stepsByTurn = new Map((full.steps || []).map(s => [s.turn, s]));
            renderSteps();
            syncBar();
            historyDrawer.hidden = true;
            notice?.(`Loaded thread ${full.sessionId.slice(-6)} (${full.turn} turns)`);
          } catch (e) {
            notice?.(e.message);
          }
        };
        historyDrawer.append(btn);
      }
    } catch (e) {
      historyDrawer.textContent = e.message;
    }
  };

  syncBar();

  const apiHandle = {
    isEnabled() {
      return $('agent-v2-enabled').checked;
    },
    noteDeterministicRoute(routeLabel, originalGoal) {
      routePill.replaceChildren();
      routePill.hidden = false;
      const span = document.createElement('span');
      span.textContent = `Shortcut route: ${routeLabel}`;
      const overrideBtn = document.createElement('button');
      overrideBtn.type = 'button';
      overrideBtn.className = 'quiet';
      overrideBtn.textContent = 'Let local model handle this';
      overrideBtn.onclick = async () => {
        routePill.hidden = true;
        $('agent-v2-enabled').checked = true;
        localStorage.setItem('fraynix.agentV2.enabled', '1');
        syncBar();
        const model = document.getElementById('model')?.value;
        await apiHandle.submit(originalGoal, model);
      };
      routePill.append(span, overrideBtn);
    },
    attachSession(session) {
      if (!session?.sessionId) return;
      routePill.hidden = true;
      historyDrawer.hidden = true;
      $('agent-v2-enabled').checked = true;
      localStorage.setItem('fraynix.agentV2.enabled', '1');
      activeSessionId = session.sessionId;
      activeStatus = session.status || 'running';
      deliveredAnswerFor = '';
      stepsByTurn.clear();
      renderSteps();
      syncBar();
    },
    async submit(goal, model) {
      routePill.hidden = true;
      historyDrawer.hidden = true;
      if (!model) {
        message('Select a local model under Model & inputs before running Autonomous Agent (v2).');
        return;
      }
      activeStatus = 'running';
      syncBar();
      try {
        const imgs = pendingImages;
        pendingImages = [];
        $('agent-v2-image-btn').textContent = '+ Img';
        $('agent-v2-image-input').value = '';
        const res = await request('v2:agentStart', {
          args: {
            model,
            goal,
            ...(imgs.length ? { images: imgs } : {}),
            ...(activeSessionId ? { sessionId: activeSessionId } : (activeSkillSlug ? { skillSlug: activeSkillSlug } : {})),
          },
        });
        activeSessionId = res.sessionId;
        activeStatus = res.status;
        deliveredAnswerFor = '';
        syncBar();
      } catch (error) {
        activeStatus = 'failed';
        syncBar();
        message('Autonomous Agent error: ' + error.message);
      }
    },
    onEvent(type, value) {
      if (!value) return;
      if (type === 'v2:agency.v2.step' && value.sessionId === activeSessionId) {
        if (value.turn) {
          const prev = stepsByTurn.get(value.turn) || {};
          stepsByTurn.set(value.turn, { ...prev, ...value });
          renderSteps();
        }
      } else if (type === 'v2:agency.v2.session' && value.sessionId === activeSessionId) {
        activeStatus = value.status || activeStatus;
        syncBar();
        renderSteps();
        const key = `${value.sessionId}:${value.turn}:${value.status}`;
        if (value.status === 'completed' && value.finalAnswer && deliveredAnswerFor !== key) {
          deliveredAnswerFor = key;
          message(value.finalAnswer, 'assistant');
        } else if (value.status === 'failed' && value.error && deliveredAnswerFor !== key) {
          deliveredAnswerFor = key;
          message(`Autonomous run failed: ${value.error}`, 'assistant');
        } else if (value.status === 'cancelled' && deliveredAnswerFor !== key) {
          deliveredAnswerFor = key;
          message('Autonomous run cancelled.', 'assistant');
        }
      }
    },
  };
  return apiHandle;
}
