export function createToolRunnerV2({ request, notice, relayout, onInsertPrompt }) {
  const dialog = document.createElement('dialog');
  dialog.id = 'tool-runner-v2-dialog';
  dialog.className = 'tool-runner-v2-dialog';
  dialog.innerHTML = `
    <div class="panel-head">
      <div>
        <h2 id="trv2-title">Run Agency Tool</h2>
        <p id="trv2-desc" class="trv2-desc"></p>
      </div>
      <div class="trv2-head-right">
        <span id="trv2-risk" class="trv2-risk">READ_ONLY</span>
        <button id="trv2-close" type="button" class="quiet">Close</button>
      </div>
    </div>
    <form id="trv2-form" class="trv2-form">
      <div id="trv2-fields" class="trv2-fields"></div>
      <div class="trv2-actions">
        <button id="trv2-run" type="submit" class="primary">Run tool</button>
        <button id="trv2-ask-agent" type="button" class="quiet">Insert into chat</button>
      </div>
      <p id="trv2-status" class="trv2-status" role="status"></p>
      <pre id="trv2-output" class="trv2-output" hidden></pre>
    </form>
  `;
  document.body.append(dialog);

  const $ = id => document.getElementById(id);
  let activeTool = null;
  let fieldDefs = [];

  function open(tool) {
    if (!tool) return;
    activeTool = tool;
    fieldDefs = [];
    $('trv2-title').textContent = tool.name;
    $('trv2-desc').textContent = tool.description || '';
    const risk = tool.riskTier || 'READ_ONLY';
    $('trv2-risk').textContent = risk;
    $('trv2-risk').className = 'trv2-risk ' + risk.toLowerCase();
    $('trv2-status').textContent = '';
    $('trv2-output').hidden = true;
    $('trv2-output').textContent = '';

    const container = $('trv2-fields');
    container.replaceChildren();
    const schema = tool.parameters || {};
    const props = schema.properties || {};
    const required = new Set(schema.required || []);
    const keys = Object.keys(props);

    if (!keys.length) {
      const p = document.createElement('p');
      p.className = 'trv2-empty';
      p.textContent = 'This tool takes no arguments.';
      container.append(p);
    } else {
      for (const key of keys) {
        const spec = props[key] || {};
        const isReq = required.has(key);
        const type = spec.type || 'string';
        const label = document.createElement('label');
        label.className = type === 'boolean' ? 'trv2-check' : 'trv2-field';
        let input;

        if (Array.isArray(spec.enum) && spec.enum.length) {
          input = document.createElement('select');
          if (!isReq) {
            const opt = document.createElement('option');
            opt.value = '';
            opt.textContent = '(default)';
            input.append(opt);
          }
          for (const val of spec.enum) {
            const opt = document.createElement('option');
            opt.value = String(val);
            opt.textContent = String(val);
            input.append(opt);
          }
        } else if (type === 'boolean') {
          input = document.createElement('input');
          input.type = 'checkbox';
        } else if (type === 'integer' || type === 'number') {
          input = document.createElement('input');
          input.type = 'number';
          if (spec.minimum !== undefined) input.min = String(spec.minimum);
          if (spec.maximum !== undefined) input.max = String(spec.maximum);
          input.step = type === 'integer' ? '1' : 'any';
          input.placeholder = isReq ? 'required' : 'optional';
        } else if (type === 'object' || type === 'array' || ['content', 'instructions', 'target', 'replacement'].includes(key)) {
          input = document.createElement('textarea');
          input.rows = 4;
          input.spellcheck = false;
          input.placeholder = type === 'object' ? '{"key": "value"}' : type === 'array' ? '["item1"]' : (isReq ? 'required' : 'optional');
        } else {
          input = document.createElement('input');
          input.type = 'text';
          input.placeholder = key === 'path' || key === 'cwd' ? '.' : (isReq ? 'required' : 'optional');
        }

        if (isReq && type !== 'boolean') input.required = true;
        const caption = document.createElement('span');
        caption.textContent = `${key}${isReq ? ' *' : ''} (${type})`;
        if (type === 'boolean') label.append(input, caption);
        else label.append(caption, input);
        container.append(label);
        fieldDefs.push({ key, type, isReq, input });
      }
    }

    dialog.showModal();
    relayout?.();
  }

  function collectArgs() {
    const args = {};
    for (const { key, type, isReq, input } of fieldDefs) {
      if (type === 'boolean') {
        if (input.checked) args[key] = true;
        continue;
      }
      const raw = input.value;
      if (raw === '' && !isReq) continue;
      if (type === 'integer') args[key] = parseInt(raw, 10);
      else if (type === 'number') args[key] = parseFloat(raw);
      else if (type === 'object' || type === 'array') {
        args[key] = raw.trim() ? JSON.parse(raw) : (type === 'array' ? [] : {});
      } else {
        args[key] = raw;
      }
    }
    return args;
  }

  $('trv2-close').onclick = () => dialog.close();
  dialog.addEventListener('close', () => relayout?.());

  $('trv2-form').onsubmit = async event => {
    event.preventDefault();
    if (!activeTool) return;
    let args;
    try {
      args = collectArgs();
    } catch (e) {
      $('trv2-status').textContent = 'Invalid argument JSON: ' + e.message;
      return;
    }
    $('trv2-run').disabled = true;
    $('trv2-status').textContent = `Running ${activeTool.name}…`;
    try {
      const res = await request('v2:toolsExecute', { args: { tool: activeTool.name, args } });
      const out = $('trv2-output');
      out.hidden = false;
      out.textContent = JSON.stringify(res, null, 2).slice(0, 6000);
      if (res.status === 'approval_required') {
        $('trv2-status').textContent = `Approval required (${res.approvalSha256?.slice(0, 10)}). Approve in the chat banner.`;
        notice?.(`${activeTool.name} requires approval`);
      } else {
        $('trv2-status').textContent = `Completed in ${res.receipt?.durationMs ?? 0}ms · SHA ${res.receipt?.resultSha256?.slice(0, 10) || ''}`;
      }
    } catch (e) {
      $('trv2-status').textContent = e.message;
    } finally {
      $('trv2-run').disabled = false;
    }
  };

  $('trv2-ask-agent').onclick = () => {
    if (!activeTool) return;
    let args = {};
    try { args = collectArgs(); } catch {}
    const prompt = `Use ${activeTool.name} with ${JSON.stringify(args)} and summarize the result.`;
    dialog.close();
    onInsertPrompt?.(prompt);
  };

  return { open };
}
