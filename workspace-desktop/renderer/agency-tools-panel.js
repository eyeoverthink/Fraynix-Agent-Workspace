export function createAgencyToolsPanel({ request, notice }) {
  const details = document.createElement('details');
  details.id = 'agency-v2-tools-panel';
  details.className = 'agency-v2-panel';
  details.innerHTML = `
    <summary>Workspace tools, RAG &amp; MCP <span id="agency-v2-tool-count" class="agency-v2-badge">Tools</span></summary>
    <div class="agency-v2-body">
      <div class="agency-v2-section">
        <div class="agency-v2-row">
          <strong>Granted workspace roots</strong>
          <button id="agency-v2-add-root" type="button" class="quiet">+ Grant folder</button>
        </div>
        <div id="agency-v2-roots" class="agency-v2-roots"></div>
        <div class="agency-v2-tiers">
          <label>Write
            <select id="agency-v2-write-mode" aria-label="Workspace write approval mode">
              <option value="approve">Ask</option>
              <option value="auto">Auto</option>
              <option value="deny">Deny</option>
            </select>
          </label>
          <label>Shell
            <select id="agency-v2-shell-mode" aria-label="Shell execution approval mode">
              <option value="approve">Ask</option>
              <option value="auto">Auto</option>
              <option value="deny">Deny</option>
            </select>
          </label>
          <label>MCP
            <select id="agency-v2-mcp-mode" aria-label="MCP tool approval mode">
              <option value="approve">Ask</option>
              <option value="auto">Auto</option>
              <option value="deny">Deny</option>
            </select>
          </label>
        </div>
      </div>

      <div class="agency-v2-section">
        <div class="agency-v2-row">
          <strong>Local RAG index</strong>
          <button id="agency-v2-rag-index" type="button" class="quiet">Index workspace</button>
        </div>
        <p id="agency-v2-rag-status" class="agency-v2-muted">0 files · 0 chunks</p>
        <div class="agency-v2-row">
          <input id="agency-v2-rag-query" type="search" placeholder="Semantic search indexed files…">
          <button id="agency-v2-rag-search" type="button" class="quiet">Search</button>
        </div>
        <pre id="agency-v2-rag-results" class="agency-v2-results" hidden></pre>
      </div>

      <div class="agency-v2-section">
        <div class="agency-v2-row">
          <strong>Local MCP servers (stdio)</strong>
          <button id="agency-v2-mcp-refresh" type="button" class="quiet">Refresh</button>
        </div>
        <div id="agency-v2-mcp-list" class="agency-v2-mcp-list"></div>
        <details class="agency-v2-subdetails">
          <summary>+ Add local MCP server</summary>
          <div class="agency-v2-mcp-form">
            <input id="agency-v2-mcp-name" type="text" placeholder="Server name (e.g. sqlite)">
            <input id="agency-v2-mcp-cmd" type="text" placeholder="Command (e.g. node or npx)">
            <input id="agency-v2-mcp-args" type="text" placeholder="Args (space-separated)">
            <button id="agency-v2-mcp-add" type="button" class="primary">Connect server</button>
          </div>
        </details>
      </div>
    </div>
  `;

  const anchor = document.getElementById('compute-v2-panel') || document.getElementById('settings099') || document.getElementById('model');
  if (anchor && anchor.parentElement) anchor.after(details);

  // Inline digest-bound approval card above chat status
  const approvalBox = document.createElement('section');
  approvalBox.id = 'v2-approval-banner';
  approvalBox.className = 'v2-approval-banner';
  approvalBox.hidden = true;
  approvalBox.setAttribute('aria-label', 'Pending tool approval');
  const runState = document.getElementById('run-state');
  if (runState && runState.parentElement) runState.before(approvalBox);

  const $ = id => document.getElementById(id);
  let pendingApprovals = [];

  function renderPermissions(perms) {
    if (!perms) return;
    $('agency-v2-write-mode').value = perms.writeMode || 'approve';
    $('agency-v2-shell-mode').value = perms.shellMode || 'approve';
    $('agency-v2-mcp-mode').value = perms.mcpMode || 'approve';
    const rootsEl = $('agency-v2-roots');
    rootsEl.replaceChildren();
    for (const root of perms.workspaceRoots || []) {
      const chip = document.createElement('div');
      chip.className = 'agency-v2-root-chip';
      const span = document.createElement('span');
      span.textContent = root;
      span.title = root;
      const rm = document.createElement('button');
      rm.type = 'button';
      rm.className = 'quiet';
      rm.textContent = '×';
      rm.title = 'Remove workspace root';
      rm.onclick = () => updatePermissions({ removeWorkspaceRoot: root });
      chip.append(span, rm);
      rootsEl.append(chip);
    }
    if (Array.isArray(perms.pendingApprovals)) {
      pendingApprovals = perms.pendingApprovals;
      renderApprovals();
    }
  }

  function renderRag(rag) {
    if (!rag) return;
    const modelLabel = rag.embeddingModel ? `${rag.embeddingModel} (${rag.dimensions}d)` : 'lexical fallback';
    $('agency-v2-rag-status').textContent = `${rag.files || 0} files · ${rag.chunks || 0} chunks · ${modelLabel}`;
  }

  function renderMcp(mcp) {
    const list = $('agency-v2-mcp-list');
    list.replaceChildren();
    const servers = mcp?.servers || [];
    if (!servers.length) {
      const empty = document.createElement('p');
      empty.className = 'agency-v2-muted';
      empty.textContent = 'No local MCP servers configured.';
      list.append(empty);
      return;
    }
    for (const s of servers) {
      const row = document.createElement('div');
      row.className = 'agency-v2-mcp-row';
      const label = document.createElement('span');
      label.textContent = `${s.name} · ${s.connected ? `${s.toolCount} tools` : (s.lastError || 'offline')}`;
      const actions = document.createElement('div');
      const rec = document.createElement('button');
      rec.type = 'button';
      rec.className = 'quiet';
      rec.textContent = '↻';
      rec.title = 'Reconnect';
      rec.onclick = async () => {
        try { renderMcp(await request('v2:mcpReconnect', { id: s.id })); await refreshTools(); }
        catch (e) { notice?.(e.message); }
      };
      const del = document.createElement('button');
      del.type = 'button';
      del.className = 'quiet';
      del.textContent = '×';
      del.title = 'Remove';
      del.onclick = async () => {
        try { renderMcp(await request('v2:mcpRemove', { id: s.id })); await refreshTools(); }
        catch (e) { notice?.(e.message); }
      };
      actions.append(rec, del);
      row.append(label, actions);
      list.append(row);
    }
  }

  function renderApprovals() {
    approvalBox.replaceChildren();
    if (!pendingApprovals.length) {
      approvalBox.hidden = true;
      return;
    }
    approvalBox.hidden = false;
    const item = pendingApprovals[0];
    const head = document.createElement('div');
    head.className = 'v2-approval-head';
    const titleEl = document.createElement('strong');
    titleEl.textContent = `Approve tool: ${item.tool}`;
    const metaEl = document.createElement('span');
    metaEl.textContent = `${item.riskTier} · ${String(item.approvalSha256 || '').slice(0, 10)}`;
    head.append(titleEl, metaEl);
    const preview = document.createElement('pre');
    preview.textContent = item.preview || JSON.stringify(item.args, null, 2);
    let diffEl = null;
    if (item.diff && Array.isArray(item.diff.lines) && item.diff.lines.length) {
      diffEl = document.createElement('div');
      diffEl.className = 'v2-diff-box';
      const sum = document.createElement('div');
      sum.className = 'v2-diff-summary';
      sum.textContent = `${item.diff.label || item.tool} · ${item.diff.summary || ''}${item.diff.truncated ? ' (truncated)' : ''}`;
      diffEl.append(sum);
      for (const ln of item.diff.lines) {
        const row = document.createElement('div');
        const op = ln.op || ' ';
        row.className = 'v2-diff-line ' + (op === '+' ? 'add' : op === '-' ? 'del' : op === '@' ? 'hunk' : 'ctx');
        row.textContent = `${op} ${ln.text ?? ''}`;
        diffEl.append(row);
      }
    }
    const bar = document.createElement('div');
    bar.className = 'v2-approval-actions';
    for (const [label, decision, cls] of [['Approve once', 'approve', 'primary'], ['Approve for session', 'approve_session', 'quiet'], ['Deny', 'deny', 'quiet']]) {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = cls;
      btn.textContent = label;
      btn.onclick = async () => {
        try {
          await request('v2:toolsApprove', { approvalId: item.approvalId, expectedSha256: item.approvalSha256, decision });
          pendingApprovals = pendingApprovals.filter(p => p.approvalId !== item.approvalId);
          renderApprovals();
          notice?.(`${item.tool}: ${decision}`);
        } catch (e) {
          notice?.(e.message);
        }
      };
      bar.append(btn);
    }
    approvalBox.append(head, diffEl || preview, bar);
  }

  async function updatePermissions(patch) {
    try {
      renderPermissions(await request('v2:permissions', { patch }));
    } catch (e) {
      notice?.(e.message);
    }
  }

  async function refreshTools() {
    try {
      const data = await request('v2:toolsList');
      $('agency-v2-tool-count').textContent = `${data.tools?.length || 0} tools`;
      renderPermissions(data.permissions);
      renderMcp(data.mcp);
    } catch {}
  }

  $('agency-v2-add-root').onclick = async () => {
    try {
      const picked = await request('v2:pickFolder');
      if (picked?.folder) await updatePermissions({ addWorkspaceRoot: picked.folder });
    } catch (e) {
      notice?.(e.message);
    }
  };
  $('agency-v2-write-mode').onchange = () => updatePermissions({ writeMode: $('agency-v2-write-mode').value });
  $('agency-v2-shell-mode').onchange = () => updatePermissions({ shellMode: $('agency-v2-shell-mode').value });
  $('agency-v2-mcp-mode').onchange = () => updatePermissions({ mcpMode: $('agency-v2-mcp-mode').value });

  $('agency-v2-rag-index').onclick = async () => {
    $('agency-v2-rag-index').disabled = true;
    $('agency-v2-rag-status').textContent = 'Indexing workspace with local embeddings…';
    try {
      const res = await request('v2:ragIndex', { args: {} });
      renderRag(res);
      notice?.(`Indexed ${res.indexedFiles} file(s), ${res.chunks} total chunks`);
    } catch (e) {
      $('agency-v2-rag-status').textContent = e.message;
      notice?.(e.message);
    } finally {
      $('agency-v2-rag-index').disabled = false;
    }
  };

  $('agency-v2-rag-search').onclick = async () => {
    const query = $('agency-v2-rag-query').value.trim();
    if (!query) return;
    try {
      const res = await request('v2:ragQuery', { args: { query, topK: 4 } });
      const out = $('agency-v2-rag-results');
      out.hidden = false;
      if (!res.hits?.length) {
        out.textContent = `No matches (${res.mode}). Index a folder first.`;
      } else {
        out.textContent = res.hits.map(h => `[${h.score}] ${h.path}:${h.startLine}-${h.endLine}\n${h.text.slice(0, 180)}`).join('\n---\n');
      }
    } catch (e) {
      notice?.(e.message);
    }
  };

  $('agency-v2-mcp-refresh').onclick = () => refreshTools();
  $('agency-v2-mcp-add').onclick = async () => {
    const name = $('agency-v2-mcp-name').value.trim();
    const command = $('agency-v2-mcp-cmd').value.trim();
    const args = $('agency-v2-mcp-args').value.trim().split(/\s+/).filter(Boolean);
    if (!name || !command) { notice?.('Enter MCP server name and command'); return; }
    $('agency-v2-mcp-add').disabled = true;
    try {
      const res = await request('v2:mcpAdd', { args: { name, command, args, enabled: true } });
      renderMcp(res);
      await refreshTools();
      if (res.connectError) notice?.(`MCP saved, connect error: ${res.connectError}`);
      else {
        $('agency-v2-mcp-name').value = '';
        $('agency-v2-mcp-cmd').value = '';
        $('agency-v2-mcp-args').value = '';
        notice?.(`Connected local MCP server: ${name}`);
      }
    } catch (e) {
      notice?.(e.message);
    } finally {
      $('agency-v2-mcp-add').disabled = false;
    }
  };

  details.addEventListener('toggle', () => {
    if (details.open) refreshTools();
  });

  return {
    syncFromState(state) {
      if (state?.v2Permissions) renderPermissions(state.v2Permissions);
      if (state?.ragStatus) renderRag(state.ragStatus);
    },
    onEvent(type, value) {
      if (type === 'v2:agency.permissions') renderPermissions(value);
      else if (type === 'v2:mcp.updated') { renderMcp(value); refreshTools(); }
      else if (type === 'v2:agency.approval' && value?.approvalId) {
        pendingApprovals = [...pendingApprovals.filter(p => p.approvalId !== value.approvalId), value];
        renderApprovals();
      } else if (type === 'v2:agency.approval.resolved' && value?.approvalId) {
        pendingApprovals = pendingApprovals.filter(p => p.approvalId !== value.approvalId);
        renderApprovals();
      }
    },
  };
}
