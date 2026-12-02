export function createComputePanel({ request, onRefresh, notice }) {
  const host = document.getElementById('workspace-chat-controls') || document.querySelector('.agent-panel');
  const details = document.createElement('details');
  details.id = 'compute-v2-panel';
  details.className = 'compute-v2-panel';
  details.innerHTML = `
    <summary>Local compute &amp; providers <span id="compute-v2-badge" class="compute-v2-badge">GPU</span></summary>
    <div class="compute-v2-body">
      <label class="compute-v2-check">
        <input id="compute-v2-gpu" type="checkbox" checked>
        <span>Use GPU acceleration (all layers)</span>
      </label>
      <div class="compute-v2-grid">
        <label>Context window
          <select id="compute-v2-ctx" aria-label="Model context window">
            <option value="8192">8K</option>
            <option value="16384">16K</option>
            <option value="32768" selected>32K</option>
            <option value="65536">64K</option>
            <option value="131072">128K</option>
          </select>
        </label>
        <label>Keep model loaded
          <select id="compute-v2-keepalive" aria-label="Model keep-alive duration">
            <option value="0">Unload after turn</option>
            <option value="300">5 min</option>
            <option value="600" selected>10 min</option>
            <option value="1800">30 min</option>
          </select>
        </label>
      </div>
      <label class="compute-v2-field">Local OpenAI-compatible endpoints (comma-separated loopback URLs)
        <input id="compute-v2-openai" type="text" placeholder="http://127.0.0.1:8080, http://127.0.0.1:1234" autocomplete="off">
      </label>
      <div class="compute-v2-actions">
        <button id="compute-v2-save" type="button" class="primary">Save &amp; refresh</button>
        <button id="compute-v2-refresh" type="button" class="quiet">Refresh stores</button>
        <button id="compute-v2-vram-btn" type="button" class="quiet">Check VRAM</button>
      </div>
      <div id="compute-v2-vram-list" class="compute-v2-vram-list"></div>
      <p id="compute-v2-status" class="compute-v2-status" role="status">GPU enabled · Ollama loopback</p>
    </div>
  `;

  const anchor = document.getElementById('settings099') || document.getElementById('model');
  if (anchor && anchor.parentElement) {
    anchor.after(details);
  } else if (host) {
    host.append(details);
  }

  // Live SSE streaming preview strip in conversation panel
  const streamBox = document.createElement('div');
  streamBox.id = 'v2-stream-preview';
  streamBox.className = 'v2-stream-preview';
  streamBox.hidden = true;
  streamBox.innerHTML = `<div class="v2-stream-head"><strong id="v2-stream-model">Live model stream</strong><span id="v2-stream-meta"></span></div><pre id="v2-stream-text"></pre>`;
  const runState = document.getElementById('run-state');
  if (runState && runState.parentElement) runState.before(streamBox);

  const $ = id => document.getElementById(id);
  let streamAccum = { requestId: '', thinking: '', content: '' };
  let hideTimer = null;

  function renderConfig(cfg, stores = null) {
    if (!cfg) return;
    const useGpu = !cfg.cpuOnly;
    $('compute-v2-gpu').checked = useGpu;
    const badge = $('compute-v2-badge');
    badge.textContent = useGpu ? 'GPU' : 'CPU';
    badge.classList.toggle('cpu', !useGpu);

    const ctxSel = $('compute-v2-ctx');
    const ctxVal = String(cfg.contextLength || 32768);
    if (![...ctxSel.options].some(o => o.value === ctxVal)) {
      const opt = document.createElement('option');
      opt.value = ctxVal;
      opt.textContent = Math.round(Number(ctxVal) / 1024) + 'K';
      ctxSel.append(opt);
    }
    ctxSel.value = ctxVal;

    const keepSel = $('compute-v2-keepalive');
    const keepVal = String(cfg.keepAliveSeconds ?? 600);
    if (![...keepSel.options].some(o => o.value === keepVal)) {
      const opt = document.createElement('option');
      opt.value = keepVal;
      opt.textContent = keepVal + 's';
      keepSel.append(opt);
    }
    keepSel.value = keepVal;

    if (document.activeElement !== $('compute-v2-openai')) {
      $('compute-v2-openai').value = (cfg.openAiEndpoints || []).join(', ');
    }

    const parts = [useGpu ? 'GPU all layers' : 'CPU-only', `${Math.round((cfg.contextLength || 32768) / 1024)}K ctx`];
    if (cfg.keepAliveSeconds > 0) parts.push(`keep ${Math.round(cfg.keepAliveSeconds / 60)}m`);
    else parts.push('unload/turn');
    if (Array.isArray(stores) && stores.length) {
      const online = stores.filter(s => s.online).length;
      parts.push(`${online}/${stores.length} stores online`);
    }
    $('compute-v2-status').textContent = parts.join(' · ');
  }

  function onStreamEvent(data) {
    if (!data) return;
    if (hideTimer) { clearTimeout(hideTimer); hideTimer = null; }
    if (data.requestId && data.requestId !== streamAccum.requestId) {
      streamAccum = { requestId: data.requestId, thinking: '', content: '' };
    }
    if (typeof data.content === 'string') streamAccum.content = data.content;
    else if (typeof data.contentDelta === 'string') streamAccum.content += data.contentDelta;
    if (typeof data.thinking === 'string') streamAccum.thinking = data.thinking;
    else if (typeof data.thinkingDelta === 'string') streamAccum.thinking += data.thinkingDelta;

    const preview = streamAccum.content || (streamAccum.thinking ? `[thinking] ${streamAccum.thinking}` : '');
    if (preview || data.toolCalls?.length) {
      streamBox.hidden = false;
      $('v2-stream-model').textContent = data.model || 'Local model';
      const toolCount = data.toolCalls?.length || 0;
      $('v2-stream-meta').textContent = data.done
        ? `done · ${data.frames || 0} frames${toolCount ? ` · ${toolCount} tool call(s)` : ''}`
        : `streaming · ${data.frames || 0} frames`;
      $('v2-stream-text').textContent = preview.slice(-600);
    }
    if (data.done) {
      hideTimer = setTimeout(() => { streamBox.hidden = true; }, 3500);
    }
  }

  async function save() {
    const rawEndpoints = $('compute-v2-openai').value
      .split(',')
      .map(s => s.trim())
      .filter(Boolean);
    const patch = {
      cpuOnly: !$('compute-v2-gpu').checked,
      contextLength: Number($('compute-v2-ctx').value),
      keepAliveSeconds: Number($('compute-v2-keepalive').value),
      openAiEndpoints: rawEndpoints,
    };
    $('compute-v2-save').disabled = true;
    try {
      const res = await request('v2:modelsConfig', { patch });
      renderConfig(res.config);
      const list = await request('v2:modelsRefresh');
      renderConfig(list.config, list.stores);
      if (onRefresh) await onRefresh();
      if (notice) notice(`Local compute updated (${patch.cpuOnly ? 'CPU' : 'GPU'}, ${Math.round(patch.contextLength / 1024)}K ctx)`);
    } catch (error) {
      $('compute-v2-status').textContent = error.message;
      if (notice) notice(error.message);
    } finally {
      $('compute-v2-save').disabled = false;
    }
  }

  async function refreshStores() {
    $('compute-v2-refresh').disabled = true;
    try {
      const list = await request('v2:modelsRefresh');
      renderConfig(list.config, list.stores);
      if (onRefresh) await onRefresh();
    } catch (error) {
      $('compute-v2-status').textContent = error.message;
    } finally {
      $('compute-v2-refresh').disabled = false;
    }
  }

  function renderVram(data) {
    const box = $('compute-v2-vram-list');
    if (!box) return;
    box.replaceChildren();
    if (!data || !data.online) return;
    const models = data.models || [];
    const totalGb = ((data.totalVramBytes || 0) / (1024 ** 3)).toFixed(2);
    const head = document.createElement('div');
    head.className = 'compute-v2-status';
    head.textContent = models.length
      ? `Resident in VRAM (${totalGb} GB across ${models.length} model${models.length === 1 ? '' : 's'}):`
      : 'VRAM clear · no Ollama models resident';
    box.append(head);
    for (const m of models) {
      const row = document.createElement('div');
      row.className = 'compute-v2-vram-row';
      const label = document.createElement('span');
      const gb = ((m.vramBytes || m.sizeBytes || 0) / (1024 ** 3)).toFixed(2);
      label.textContent = `${m.name} · ${gb} GB`;
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'quiet';
      btn.textContent = 'Unload';
      btn.onclick = async () => {
        btn.disabled = true;
        try {
          await request('v2:modelsUnload', { model: m.name });
          await refreshVram();
          notice?.(`Unloaded ${m.name} from VRAM`);
        } catch (e) {
          notice?.(e.message);
          btn.disabled = false;
        }
      };
      row.append(label, btn);
      box.append(row);
    }
  }

  async function refreshVram() {
    try {
      renderVram(await request('v2:modelsVram'));
    } catch {}
  }

  $('compute-v2-save').onclick = () => save();
  $('compute-v2-refresh').onclick = () => refreshStores();
  $('compute-v2-vram-btn').onclick = () => refreshVram();
  details.ontoggle = () => { if (details.open) refreshVram(); };

  return {
    syncFromState(state) {
      if (state?.computeConfig) renderConfig(state.computeConfig);
    },
    onEvent(type, value) {
      if (type === 'v2:model.compute') renderConfig(value);
      else if (type === 'v2:model.vram') renderVram(value);
      else if (type === 'v2:model.stream') onStreamEvent(value);
    },
  };
}
