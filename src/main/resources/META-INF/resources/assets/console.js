/*
 * RiskLens analyst console: a dependency-free page on top of the REST API.
 * Dashboard (live decisions, KPIs, explanation of each score) and a review queue where
 * analysts approve or block held transactions. Refreshes every 5 seconds.
 */
(() => {
  'use strict';

  const app = document.getElementById('app');
  const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[c]));
  const money = (amount, currency) => {
    try {
      return new Intl.NumberFormat('en-US', { style: 'currency', currency, maximumFractionDigits: 0 }).format(amount);
    } catch {
      return `${amount} ${currency}`;
    }
  };
  const time = (iso) => new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });
  const scoreColor = (s) => (s >= 90 ? 'var(--block)' : s >= 70 ? 'var(--review)' : 'var(--approve)');

  let auth = null;
  try { auth = JSON.parse(sessionStorage.getItem('risklens')); } catch { auth = null; }
  let view = 'dashboard';
  let selected = null;
  let timer = null;

  function toast(text, isErr) {
    const el = document.createElement('div');
    el.className = `toast ${isErr ? 'err' : ''}`;
    el.textContent = text;
    document.getElementById('toasts').appendChild(el);
    setTimeout(() => el.remove(), 4500);
  }

  async function api(path, { method = 'GET', body } = {}) {
    const headers = { Accept: 'application/json', Authorization: `Basic ${auth.token}` };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    const res = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
    const text = await res.text();
    const data = text ? JSON.parse(text) : null;
    if (!res.ok) {
      const err = new Error(data?.detail || `Request failed (${res.status})`);
      err.status = res.status;
      throw err;
    }
    return data;
  }

  // ---------- login ----------

  function login() {
    clearInterval(timer);
    app.innerHTML = `
      <div class="login"><form id="f">
        <div class="brand"><img src="assets/favicon.svg" alt="">RiskLens</div>
        <h1>Analyst console</h1>
        <label>Username<input name="u" value="admin" autocomplete="username" required></label>
        <label>Password<input name="p" type="password" value="admin-secret" autocomplete="current-password" required></label>
        <div class="err" id="e"></div>
        <button class="btn primary" type="submit">Sign in</button>
        <div class="hint">Demo users: <b>admin / admin-secret</b> (can run the simulator) ·
          <b>analyst / analyst-secret</b></div>
      </form></div>`;
    document.getElementById('f').onsubmit = async (e) => {
      e.preventDefault();
      const f = e.target;
      auth = { user: f.u.value, token: btoa(`${f.u.value}:${f.p.value}`) };
      try {
        await api('/api/v1/stats');
        try { sessionStorage.setItem('risklens', JSON.stringify(auth)); } catch { /* private mode */ }
        shell();
      } catch (ex) {
        document.getElementById('e').textContent = ex.status === 401 || ex.status === 403
          ? 'Wrong username or password, or not an analyst account.' : ex.message;
        auth = null;
      }
    };
  }

  // ---------- shell ----------

  function shell() {
    app.innerHTML = `
      <header class="top">
        <div class="brand"><img src="assets/favicon.svg" alt="">RiskLens</div>
        <nav class="tabs">
          <button class="tab" data-v="dashboard">Live decisions</button>
          <button class="tab" data-v="queue">Review queue <span class="count" id="qc">0</span></button>
        </nav>
        <div class="spacer"></div>
        <button class="btn" id="sim" title="Send 40 demo transactions (admin only)">Run simulator</button>
        <div class="live"><span class="dot"></span>Live · refreshes every 5 s</div>
        <span class="user">${esc(auth.user)} · <a href="#" id="out" style="color:var(--muted)">sign out</a></span>
        <a class="btn" href="/q/swagger-ui" target="_blank" rel="noopener">API docs</a>
      </header>
      <main id="main"></main>`;
    app.querySelectorAll('[data-v]').forEach((b) => { b.onclick = () => { view = b.dataset.v; render(); }; });
    document.getElementById('out').onclick = (e) => {
      e.preventDefault();
      sessionStorage.removeItem('risklens');
      auth = null;
      login();
    };
    document.getElementById('sim').onclick = runSimulator;
    render();
    clearInterval(timer);
    timer = setInterval(render, 5000);
  }

  async function runSimulator() {
    const b = document.getElementById('sim');
    b.disabled = true;
    b.textContent = 'Sending…';
    try {
      const r = await api('/api/v1/simulator/run?count=40', { method: 'POST' });
      toast(`Sent ${r.submitted} transactions: ${r.decisions.APPROVE || 0} approved, ${r.decisions.REVIEW || 0} to review, ${r.decisions.BLOCK || 0} blocked.`);
      render();
    } catch (ex) {
      toast(ex.status === 403 ? 'Only the admin user can run the simulator.' : ex.message, true);
    } finally {
      b.disabled = false;
      b.textContent = 'Run simulator';
    }
  }

  async function render() {
    app.querySelectorAll('[data-v]').forEach((b) => b.classList.toggle('active', b.dataset.v === view));
    try {
      const stats = await api('/api/v1/stats');
      document.getElementById('qc').textContent = stats.pendingReviews;
      if (view === 'dashboard') dashboard(stats);
      else await queue();
    } catch (ex) {
      if (ex.status === 401) { login(); return; }
      document.getElementById('main').innerHTML = `<div class="panel empty">Could not load: ${esc(ex.message)}</div>`;
    }
  }

  // ---------- dashboard ----------

  function dashboard(s) {
    const pct = (n) => (s.total ? Math.round((n / s.total) * 100) : 0);
    const d = s.byDecision;
    if (!selected && s.latest.length) selected = s.latest.find((a) => a.decision !== 'APPROVE') || s.latest[0];
    if (selected) selected = s.latest.find((a) => a.assessmentId === selected.assessmentId) || selected;
    const main = document.getElementById('main');
    main.innerHTML = `
      <div class="grid kpis">
        <div class="panel kpi"><span>Scored · last 24 h</span><b>${s.total}</b><small>transactions</small></div>
        <div class="panel kpi"><span>Approved</span><b style="color:var(--approve)">${pct(d.APPROVE)}%</b><small>${d.APPROVE} instant approvals</small></div>
        <div class="panel kpi"><span>Held for review</span><b style="color:var(--review)">${pct(d.REVIEW)}%</b><small>${s.pendingReviews} still pending</small></div>
        <div class="panel kpi"><span>Blocked</span><b style="color:var(--block)">${pct(d.BLOCK)}%</b><small>${d.BLOCK} stopped</small></div>
        <div class="panel kpi"><span>Avg scoring time</span><b>${s.avgLatencyMs.toFixed(1)} ms</b><small>rules + model, per transaction</small></div>
      </div>
      <div class="split">
        <div class="panel">
          <div class="panel-head"><div><h2>Latest decisions</h2><p>Click a row to see why it got its score.</p></div></div>
          ${s.latest.length ? `<table><thead><tr><th>Time</th><th>Transaction</th><th>Customer</th><th>Amount</th><th>Score</th><th>Decision</th></tr></thead><tbody>
            ${s.latest.map((a) => `<tr data-id="${a.assessmentId}" class="${selected && selected.assessmentId === a.assessmentId ? 'selected' : ''}">
              <td class="muted">${time(a.assessedAt)}</td><td class="mono">${esc(a.transactionRef)}</td><td>${esc(a.customerId)}</td>
              <td>${money(a.amount, a.currency)}</td>
              <td><div class="score"><i><em style="width:${a.score}%;background:${scoreColor(a.score)}"></em></i>${a.score}</div></td>
              <td><span class="badge ${a.decision}">${a.decision}</span></td></tr>`).join('')}
          </tbody></table>` : '<div class="empty">No transactions yet. Press <b>Run simulator</b> to send demo traffic.</div>'}
        </div>
        <div class="panel" id="detail">${selected ? explain(selected) : '<div class="empty">Select a transaction.</div>'}</div>
      </div>`;
    main.querySelectorAll('tr[data-id]').forEach((tr) => {
      tr.onclick = () => {
        selected = s.latest.find((a) => a.assessmentId === tr.dataset.id);
        dashboard(s);
      };
    });
  }

  function explain(a) {
    return `
      <div class="panel-head"><div><h2>Why ${esc(a.transactionRef)}?</h2><p>Model ${esc(a.modelVersion)} · scored in ${a.latencyMs} ms</p></div>
        <span class="badge ${a.decision}">${a.decision}</span></div>
      <div class="facts">
        <div><span>Risk score</span><b style="color:${scoreColor(a.score)}">${a.score} / 100</b></div>
        <div><span>Model alone</span><b>${a.modelScore} / 100</b></div>
        <div><span>Amount</span><b>${money(a.amount, a.currency)}</b></div>
      </div>
      ${a.reasons.length ? a.reasons.map((r) => `
        <div class="reason"><div><span class="src ${r.source}">${r.source}</span>${esc(r.message)}<div class="muted mono" style="font-size:11px">${esc(r.code)}</div></div>
          <div class="wbar" title="weight ${r.weight}"><em style="width:${Math.round(r.weight * 100)}%"></em></div></div>`).join('')
        : '<p class="muted">No risk signals: this looks like the customer\'s normal behaviour.</p>'}`;
  }

  // ---------- review queue ----------

  async function queue() {
    const cases = await api('/api/v1/reviews?status=PENDING&limit=50');
    const main = document.getElementById('main');
    if (view !== 'queue') return;
    if (document.activeElement && document.activeElement.tagName === 'TEXTAREA') return; // don't wipe a note being typed
    main.innerHTML = `
      <div class="panel-head" style="margin-bottom:14px"><div><h2>Review queue</h2>
        <p>Transactions held for a human decision, oldest first. Every decision is written to the audit log.</p></div></div>
      ${cases.length ? `<div class="queue">${cases.map((c) => `
        <div class="panel case">
          ${explain(c.assessment)}
          <textarea placeholder="Note (e.g. 'Called customer, confirmed')" data-note="${c.reviewId}"></textarea>
          <div class="case-foot">
            <button class="btn block" data-act="BLOCK" data-id="${c.reviewId}">Block</button>
            <button class="btn approve" data-act="APPROVE" data-id="${c.reviewId}">Approve</button>
          </div>
        </div>`).join('')}</div>` : '<div class="panel empty">Nothing waiting. Nice.</div>'}`;
    main.querySelectorAll('[data-act]').forEach((b) => {
      b.onclick = async () => {
        const note = main.querySelector(`[data-note="${b.dataset.id}"]`).value;
        try {
          await api(`/api/v1/reviews/${b.dataset.id}/decision`, { method: 'POST', body: { verdict: b.dataset.act, note } });
          toast(`Review #${b.dataset.id}: ${b.dataset.act === 'APPROVE' ? 'approved' : 'blocked'}.`);
          render();
        } catch (ex) {
          toast(ex.message, true);
        }
      };
    });
  }

  if (auth) shell(); else login();
})();
