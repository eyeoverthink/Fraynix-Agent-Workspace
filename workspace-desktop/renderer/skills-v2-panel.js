export function createSkillsV2Panel({ request, message, notice, relayout, onPlaybookStarted }) {
  const details = document.createElement('details');
  details.id = 'skills-v2-panel';
  details.className = 'skills-v2-panel';
  details.innerHTML = `
    <summary>Skill Studio (SKILL.md &amp; Workflows) <span id="skills-v2-count" class="skills-v2-badge">0</span></summary>
    <div class="skills-v2-body">
      <div class="skills-v2-toolbar">
        <button id="skills-v2-new" type="button" class="primary">+ New skill</button>
        <button id="skills-v2-refresh" type="button" class="quiet">Refresh</button>
      </div>
      <div id="skills-v2-list" class="skills-v2-list"></div>
      <pre id="skills-v2-output" class="skills-v2-output" hidden></pre>
    </div>
  `;

  const anchor = document.getElementById('agency-v2-tools-panel') || document.getElementById('compute-v2-panel') || document.getElementById('model');
  if (anchor && anchor.parentElement) anchor.after(details);

  const dialog = document.createElement('dialog');
  dialog.id = 'skills-v2-dialog';
  dialog.className = 'skills-v2-dialog';
  dialog.innerHTML = `
    <div class="panel-head">
      <h2 id="skills-v2-dialog-title">Skill Studio</h2>
      <button id="skills-v2-close" type="button" class="quiet">Close</button>
    </div>
    <form id="skills-v2-form" class="skills-v2-form">
      <div class="skills-v2-grid">
        <label>Name <input id="skills-v2-name" type="text" required placeholder="e.g. Offline Repo Audit"></label>
        <label>Slug <input id="skills-v2-slug" type="text" placeholder="auto-generated-from-name"></label>
      </div>
      <div class="skills-v2-grid">
        <label>Kind
          <select id="skills-v2-kind">
            <option value="playbook">Playbook (SKILL.md for local model)</option>
            <option value="workflow">Workflow (N-step declarative tools)</option>
          </select>
        </label>
        <label>Preferred tools (comma-separated)
          <input id="skills-v2-tools" type="text" placeholder="fs.list, fs.read, rag.query">
        </label>
      </div>
      <label>Description <input id="skills-v2-desc" type="text" required placeholder="What this skill does and when to use it"></label>
      <label>SKILL.md instructions (Markdown)
        <textarea id="skills-v2-instructions" rows="7" placeholder="# Procedure&#10;1. Inspect files..."></textarea>
      </label>
      <label id="skills-v2-steps-wrap" hidden>Declarative workflow steps (JSON array)
        <textarea id="skills-v2-steps" rows="7" spellcheck="false"></textarea>
      </label>
      <p id="skills-v2-dialog-status" class="skills-v2-status" role="status"></p>
      <div class="skills-v2-form-actions">
        <button id="skills-v2-save" type="submit" class="primary">Save skill</button>
        <button id="skills-v2-promote-btn" type="button" hidden>Promote skill</button>
      </div>
    </form>
  `;
  document.body.append(dialog);

  const $ = id => document.getElementById(id);
  let editingSha = '';
  let editingSlug = '';

  const DEFAULT_STEPS_TEMPLATE = JSON.stringify([
    { id: 'summary', tool: 'workspace.summary', args: {} },
    { id: 'files', tool: 'fs.list', args: { path: '{{input.path}}', maxDepth: 2 } },
  ], null, 2);

  function syncKindVisibility() {
    const isWorkflow = $('skills-v2-kind').value === 'workflow';
    $('skills-v2-steps-wrap').hidden = !isWorkflow;
    if (isWorkflow && !$('skills-v2-steps').value.trim()) {
      $('skills-v2-steps').value = DEFAULT_STEPS_TEMPLATE;
    }
  }

  function renderList(data) {
    const skills = data?.skills || [];
    $('skills-v2-count').textContent = String(skills.length);
    const list = $('skills-v2-list');
    list.replaceChildren();
    if (!skills.length) {
      const p = document.createElement('p');
      p.className = 'skills-v2-muted';
      p.textContent = 'No v2 skills yet. Click + New skill or ask Autonomous Agent to draft one.';
      list.append(p);
      return;
    }
    for (const s of skills) {
      const card = document.createElement('div');
      card.className = 'skills-v2-card';
      const top = document.createElement('div');
      top.className = 'skills-v2-card-head';
      const title = document.createElement('strong');
      title.textContent = `${s.name} (v${s.version})`;
      const badges = document.createElement('span');
      badges.className = 'skills-v2-tags';
      const kindEm = document.createElement('em');
      kindEm.className = 'kind';
      kindEm.textContent = s.kind;
      const statusEm = document.createElement('em');
      statusEm.className = s.promoted ? 'promoted' : 'draft';
      statusEm.textContent = s.status;
      badges.append(kindEm, statusEm);
      top.append(title, badges);

      const desc = document.createElement('p');
      desc.className = 'skills-v2-muted';
      desc.textContent = s.description;

      const actions = document.createElement('div');
      actions.className = 'skills-v2-card-actions';

      const runBtn = document.createElement('button');
      runBtn.type = 'button';
      runBtn.className = 'primary';
      runBtn.textContent = 'Run';
      runBtn.onclick = () => runSkill(s);

      const editBtn = document.createElement('button');
      editBtn.type = 'button';
      editBtn.className = 'quiet';
      editBtn.textContent = 'Edit';
      editBtn.onclick = () => openEditor(s.slug);

      actions.append(runBtn, editBtn);

      if (!s.promoted) {
        const promBtn = document.createElement('button');
        promBtn.type = 'button';
        promBtn.className = 'quiet';
        promBtn.textContent = 'Promote';
        promBtn.onclick = async () => {
          try {
            await request('v2:skillsPromote', { slug: s.slug, expectedSha256: s.sha256 });
            await refresh();
            notice?.(`Promoted skill: ${s.name}`);
          } catch (e) { notice?.(e.message); }
        };
        actions.append(promBtn);
      }

      const delBtn = document.createElement('button');
      delBtn.type = 'button';
      delBtn.className = 'quiet';
      delBtn.textContent = '×';
      delBtn.title = 'Delete skill';
      delBtn.onclick = async () => {
        try {
          await request('v2:skillsDelete', { slug: s.slug });
          await refresh();
          notice?.(`Deleted skill: ${s.slug}`);
        } catch (e) { notice?.(e.message); }
      };
      actions.append(delBtn);

      card.append(top, desc, actions);
      list.append(card);
    }
  }

  async function refresh() {
    try {
      renderList(await request('v2:skillsList'));
    } catch {}
  }

  async function openEditor(slug = '') {
    editingSlug = slug;
    editingSha = '';
    $('skills-v2-dialog-status').textContent = '';
    if (slug) {
      try {
        const full = await request('v2:skillsRead', { slug });
        $('skills-v2-dialog-title').textContent = `Edit skill · ${full.slug}`;
        $('skills-v2-name').value = full.name || '';
        $('skills-v2-slug').value = full.slug || '';
        $('skills-v2-kind').value = full.kind || 'playbook';
        $('skills-v2-tools').value = (full.tools || []).join(', ');
        $('skills-v2-desc').value = full.description || '';
        $('skills-v2-instructions').value = full.instructions || '';
        $('skills-v2-steps').value = full.steps?.length ? JSON.stringify(full.steps, null, 2) : DEFAULT_STEPS_TEMPLATE;
        editingSha = full.sha256 || '';
        $('skills-v2-promote-btn').hidden = Boolean(full.promoted);
      } catch (e) {
        notice?.(e.message);
        return;
      }
    } else {
      $('skills-v2-dialog-title').textContent = 'New SKILL.md or Workflow';
      $('skills-v2-name').value = '';
      $('skills-v2-slug').value = '';
      $('skills-v2-kind').value = 'playbook';
      $('skills-v2-tools').value = 'fs.list, fs.read, fs.search, rag.query';
      $('skills-v2-desc').value = '';
      $('skills-v2-instructions').value = '# Goal\nDescribe the repeatable steps and verification checks.\n';
      $('skills-v2-steps').value = DEFAULT_STEPS_TEMPLATE;
      $('skills-v2-promote-btn').hidden = true;
    }
    syncKindVisibility();
    dialog.showModal();
    relayout?.();
  }

  async function runSkill(skill) {
    const out = $('skills-v2-output');
    if (skill.kind === 'workflow') {
      out.hidden = false;
      out.textContent = `Running workflow "${skill.name}"…`;
      try {
        const res = await request('v2:skillsRun', { args: { slug: skill.slug, inputs: { path: '.' } } });
        out.textContent = JSON.stringify(res, null, 2).slice(0, 2000);
        notice?.(`Workflow ${skill.slug}: ${res.status}`);
      } catch (e) {
        out.textContent = `Error: ${e.message}`;
        notice?.(e.message);
      }
      return;
    }
    const model = document.getElementById('model')?.value;
    if (!model) {
      notice?.('Select a local model before running a playbook skill');
      return;
    }
    try {
      const goal = `Execute skill "${skill.name}" (${skill.slug}) on this workspace.`;
      message?.(goal, 'user');
      const session = await request('v2:skillsRun', { args: { slug: skill.slug, model, goal } });
      onPlaybookStarted?.(session);
      notice?.(`Started skill "${skill.name}" on ${model}`);
    } catch (e) {
      notice?.(e.message);
    }
  }

  $('skills-v2-kind').onchange = syncKindVisibility;
  $('skills-v2-new').onclick = () => openEditor('');
  $('skills-v2-refresh').onclick = () => refresh();
  $('skills-v2-close').onclick = () => dialog.close();
  dialog.addEventListener('close', () => relayout?.());

  $('skills-v2-form').onsubmit = async event => {
    event.preventDefault();
    const kind = $('skills-v2-kind').value;
    let steps = [];
    if (kind === 'workflow') {
      try {
        steps = JSON.parse($('skills-v2-steps').value || '[]');
        if (!Array.isArray(steps)) throw new Error('Workflow steps must be a JSON array');
      } catch (e) {
        $('skills-v2-dialog-status').textContent = 'Invalid JSON steps: ' + e.message;
        return;
      }
    }
    const tools = $('skills-v2-tools').value.split(',').map(s => s.trim()).filter(Boolean);
    const payload = {
      name: $('skills-v2-name').value.trim(),
      slug: $('skills-v2-slug').value.trim(),
      kind,
      description: $('skills-v2-desc').value.trim(),
      instructions: $('skills-v2-instructions').value,
      tools,
      ...(kind === 'workflow' ? { steps } : {}),
    };
    try {
      const saved = await request('v2:skillsSave', { args: payload });
      editingSlug = saved.slug;
      editingSha = saved.sha256;
      $('skills-v2-slug').value = saved.slug;
      $('skills-v2-promote-btn').hidden = Boolean(saved.promoted);
      $('skills-v2-dialog-status').textContent = `Saved ${saved.slug} v${saved.version} (${saved.status})`;
      await refresh();
    } catch (e) {
      $('skills-v2-dialog-status').textContent = e.message;
    }
  };

  $('skills-v2-promote-btn').onclick = async () => {
    if (!editingSlug) return;
    try {
      const res = await request('v2:skillsPromote', { slug: editingSlug, expectedSha256: editingSha });
      editingSha = res.sha256;
      $('skills-v2-promote-btn').hidden = true;
      $('skills-v2-dialog-status').textContent = `Promoted ${res.slug} v${res.version}`;
      await refresh();
    } catch (e) {
      $('skills-v2-dialog-status').textContent = e.message;
    }
  };

  details.addEventListener('toggle', () => {
    if (details.open) refresh();
  });

  return {
    runSkill,
    syncFromState(state) {
      if (state?.skillsV2) renderList(state.skillsV2);
    },
    onEvent(type, value) {
      if (type === 'v2:skills.updated') renderList(value);
    },
  };
}
