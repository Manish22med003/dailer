// Two small web pages served by the Worker. Sign-in is Google via Firebase Auth (same GIANT ROCK project as the app).
//   /app    your assistant notes in the browser, plus your status
//   /admin  admins only: overview, users, complimentary access, number pool, sales switch
// No build step: plain HTML + Firebase JS SDK from Google's CDN.

const FIREBASE = "https://www.gstatic.com/firebasejs/11.0.2";

const shell = (title: string, cfg: string, body: string, script: string) => new Response(`<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${title}</title><meta name="robots" content="noindex">
<style>
:root{--bg:#F6F6F8;--card:#fff;--ink:#111114;--soft:#6B6B76;--line:#E6E6EB;--accent:#C4541F;--ok:#16A34A;--bad:#D92D20}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.45 Inter,system-ui,-apple-system,Segoe UI,sans-serif}
header{position:sticky;top:0;background:rgba(246,246,248,.85);backdrop-filter:blur(12px);border-bottom:1px solid var(--line);z-index:2}
.bar{max-width:880px;margin:auto;padding:14px 20px;display:flex;align-items:center;gap:12px}
.bar b{font-size:17px}.bar .sp{flex:1}main{max-width:880px;margin:auto;padding:24px 20px 60px}
h1{font-size:34px;letter-spacing:-.02em;margin:8px 0 20px}h2{font-size:20px;margin:28px 0 12px}
.card{background:var(--card);border-radius:20px;padding:18px 20px;margin:10px 0;box-shadow:0 1px 2px rgba(0,0,0,.04)}
.row{display:flex;gap:10px;align-items:center;flex-wrap:wrap}.muted{color:var(--soft);font-size:14px}
button,.btn{border:0;border-radius:999px;padding:11px 18px;font:600 15px Inter,system-ui;background:var(--accent);color:#fff;cursor:pointer}
button.soft{background:#F1E6E0;color:var(--accent)}button.plain{background:transparent;color:var(--accent);padding:8px 10px}
input,select{font:16px Inter,system-ui;padding:11px 14px;border:1px solid var(--line);border-radius:14px;background:#fff;min-width:0}
.chip{display:inline-block;padding:4px 10px;border-radius:999px;font-size:13px;background:#F1F1F4}.urgent{background:#FDE8E7;color:var(--bad)}
.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:10px}.stat b{font-size:28px;display:block}
table{width:100%;border-collapse:collapse;font-size:14px}td,th{padding:10px 8px;border-bottom:1px solid var(--line);text-align:left;vertical-align:top}
.center{text-align:center;padding:80px 20px}.hide{display:none}details summary{cursor:pointer;color:var(--accent);font-size:14px;margin-top:8px}
</style></head><body>
<header><div class="bar"><b>Git Dailer</b><span class="muted" id="who"></span><span class="sp"></span><button class="plain hide" id="out">Sign out</button></div></header>
<main>${body}</main>
<script type="module">
import { initializeApp } from "${FIREBASE}/firebase-app.js";
import { getAuth, GoogleAuthProvider, signInWithPopup, onAuthStateChanged, signOut } from "${FIREBASE}/firebase-auth.js";
const app = initializeApp(${cfg || "{}"});
const auth = getAuth(app);
const $ = (s) => document.querySelector(s);
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
async function api(path, opts = {}) {
  const t = await auth.currentUser.getIdToken();
  const r = await fetch(path, { ...opts, headers: { authorization: "Bearer " + t, "content-type": "application/json", ...(opts.headers || {}) } });
  if (!r.ok) throw Object.assign(new Error("http " + r.status), { status: r.status });
  return r.status === 204 ? null : r.json();
}
$("#out").onclick = () => signOut(auth);
window.signIn = () => signInWithPopup(auth, new GoogleAuthProvider());
onAuthStateChanged(auth, (u) => {
  $("#who").textContent = u ? u.email : ""; $("#out").classList.toggle("hide", !u);
  document.querySelectorAll("[data-in]").forEach((e) => e.classList.toggle("hide", !u));
  document.querySelectorAll("[data-out]").forEach((e) => e.classList.toggle("hide", !!u));
  if (u) start(u).catch((e) => { $("#err").textContent = e.status === 403 ? "This page is for admins." : "Couldn't load. Try again."; });
});
${script}
</script></body></html>`, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "x-frame-options": "DENY" } });

const signInBlock = (title: string, lead: string) => `
<div class="center" data-out><h1>${title}</h1><p class="muted">${lead}</p><button onclick="signIn()">Continue with Google</button></div>
<p id="err" class="muted"></p>`;

export function appPage(cfg: string): Response {
  return shell("Git Dailer: your assistant", cfg, `
${signInBlock("Your AI call assistant", "Sign in with the Google account you use in the Git Dailer app.")}
<div data-in class="hide">
  <h1>Assistant notes</h1>
  <div class="card row" id="status"></div>
  <div class="row" style="margin:14px 0"><button class="soft" data-f="all">All</button><button class="soft" data-f="urgent">Urgent</button>
    <button class="soft" data-f="in">Inbound</button><button class="soft" data-f="out">Outbound</button><span class="sp"></span>
    <button class="plain" id="refresh">Refresh</button></div>
  <div id="notes"></div>
</div>`, `
let all = [], filter = "all";
async function start() {
  const c = await api("/api/assistant/config");
  $("#status").innerHTML = c.number
    ? '<div><b>Your assistant number</b><div class="muted">' + esc(c.number) + '</div></div><span class="sp" style="flex:1"></span>'
      + '<span class="chip">' + esc(c.status) + '</span>' + (c.minutes_left != null && c.minutes_left < 9999 ? '<span class="chip">' + c.minutes_left + ' min left</span>' : '')
    : '<div class="muted">Set up your assistant in the Git Dailer app first.</div>';
  await load();
}
async function load() {
  try { all = (await api("/api/assistant/messages")).messages; } catch (e) { all = []; }
  render();
}
function render() {
  const list = all.filter((m) => filter === "all" || (filter === "urgent" && m.urgent) || (filter === "in" && m.direction !== "outbound") || (filter === "out" && m.direction === "outbound"));
  $("#notes").innerHTML = list.length ? list.map((m) => '<div class="card">'
    + '<div class="row"><b>' + esc(m.caller_name || m.caller) + '</b>' + (m.urgent ? '<span class="chip urgent">Urgent</span>' : '')
    + '<span class="chip">' + (m.direction === "outbound" ? "Outbound" : "Inbound") + '</span><span style="flex:1"></span>'
    + '<span class="muted">' + esc((m.started_at || "").replace("T", " ").slice(0, 16)) + '</span></div>'
    + (m.caller_name ? '<div class="muted">' + esc(m.caller) + '</div>' : '')
    + '<p>' + esc(m.summary || m.reason || "") + '</p>'
    + (m.follow_up_action ? '<div class="muted">Next: ' + esc(m.follow_up_action) + '</div>' : '')
    + (m.callback_time ? '<div class="muted">Call back: ' + esc(m.callback_time) + '</div>' : '')
    + (m.reply ? '<div class="muted">Reply: ' + esc(m.reply) + '</div>' : '')
    + (m.transcript?.length ? '<details><summary>Transcript</summary>' + m.transcript.map((t) => '<div class="muted"><b>' + (t.role === "agent" ? "Assistant" : "Caller") + ':</b> ' + esc(t.text) + '</div>').join("") + '</details>' : '')
    + '<div class="row" style="margin-top:10px"><a class="btn" href="tel:' + esc(m.caller) + '">Call back</a>'
    + '<button class="plain" onclick="del(\\'' + esc(m.id) + '\\')">Delete</button></div></div>').join("")
    : '<div class="card muted">No notes yet. When your assistant takes a call, it shows up here.</div>';
}
window.del = async (id) => { await api("/api/assistant/messages", { method: "DELETE", body: JSON.stringify({ id }) }); all = all.filter((m) => m.id !== id); render(); };
document.querySelectorAll("[data-f]").forEach((b) => b.onclick = () => { filter = b.dataset.f; render(); });
$("#refresh").onclick = load;
`);
}

export function adminPage(cfg: string): Response {
  return shell("Git Dailer: admin", cfg, `
${signInBlock("Admin", "Admins only.")}
<div data-in class="hide">
  <h1>Admin</h1>
  <div class="grid" id="stats"></div>
  <div class="card row"><div><b>Sales</b><div class="muted">Show the AI Assistant plan in the app</div></div><span style="flex:1"></span>
    <button class="soft" id="sales"></button></div>

  <h2>Complimentary access</h2>
  <div class="card">
    <div class="row"><input id="gEmail" placeholder="email" style="flex:2"><input id="gPro" type="date" title="Pro until"><input id="gAsst" type="date" title="Assistant until">
      <label class="muted"><input type="checkbox" id="gAdmin"> admin</label><button id="gSave">Save</button></div>
    <table id="grants"></table>
  </div>

  <h2>Number pool</h2>
  <div class="card">
    <div class="row"><input id="nNum" placeholder="+91… bought in Sarvam" style="flex:1"><button id="nAdd">Add to pool</button></div>
    <div class="row" style="margin-top:10px"><input id="aNum" placeholder="number" style="flex:1"><input id="aEmail" placeholder="give to user (email)" style="flex:1">
      <input id="aDep" placeholder="existing deployment id (optional)" style="flex:1"><button class="soft" id="aGo">Assign</button></div>
    <table id="numbers"></table>
  </div>

  <h2>Users</h2>
  <div class="card"><table id="users"></table></div>
</div>`, `
async function start() { await Promise.all([overview(), grants(), numbers(), users()]); }
async function overview() {
  const o = await api("/api/admin/overview");
  $("#stats").innerHTML = [["Users", o.users], ["With a number", o.with_number], ["Numbers", o.numbers], ["Free numbers", o.free_numbers], ["Calls, 7 days", o.calls_7d]]
    .map(([k, v]) => '<div class="card stat"><b>' + (v ?? 0) + '</b><span class="muted">' + k + '</span></div>').join("");
  $("#sales").textContent = o.sales_open ? "Open: tap to close" : "Closed: tap to open";
  $("#sales").onclick = async () => { await api("/api/admin/config", { method: "PUT", body: JSON.stringify({ key: "sales_open", value: !o.sales_open }) }); overview(); };
}
async function grants() {
  const g = (await api("/api/admin/grants")).grants;
  $("#grants").innerHTML = '<tr><th>Email</th><th>Pro until</th><th>Assistant until</th><th>Admin</th><th></th></tr>'
    + g.map((x) => '<tr><td>' + esc(x.email) + '</td><td>' + esc(x.pro_until || "") + '</td><td>' + esc(x.assistant_until || "") + '</td><td>' + (x.is_admin ? "yes" : "")
      + '</td><td><button class="plain" onclick="rmGrant(\\'' + esc(x.email) + '\\')">Remove</button></td></tr>').join("");
}
window.rmGrant = async (email) => { if (confirm("Remove access for " + email + "?")) { await api("/api/admin/grant", { method: "DELETE", body: JSON.stringify({ email }) }); grants(); } };
$("#gSave").onclick = async () => {
  await api("/api/admin/grant", { method: "PUT", body: JSON.stringify({ email: $("#gEmail").value, pro_until: $("#gPro").value, assistant_until: $("#gAsst").value, is_admin: $("#gAdmin").checked }) });
  grants(); users();
};
async function numbers() {
  const n = (await api("/api/admin/numbers")).numbers;
  $("#numbers").innerHTML = '<tr><th>Number</th><th>User</th><th>Added</th></tr>'
    + n.map((x) => '<tr><td>' + esc(x.number) + '</td><td>' + esc(x.email || (x.user_uid ? x.user_uid : "free")) + '</td><td>' + esc((x.added_at || "").slice(0, 10)) + '</td></tr>').join("");
}
$("#nAdd").onclick = async () => { await api("/api/admin/number", { method: "POST", body: JSON.stringify({ number: $("#nNum").value }) }); $("#nNum").value = ""; numbers(); overview(); };
$("#aGo").onclick = async () => {
  await api("/api/admin/assign", { method: "POST", body: JSON.stringify({ number: $("#aNum").value, email: $("#aEmail").value, deployment_id: $("#aDep").value }) });
  numbers(); users(); overview();
};
async function users() {
  const u = (await api("/api/admin/users")).users;
  $("#users").innerHTML = '<tr><th>User</th><th>Number</th><th>Voice</th><th>Status</th><th>Minutes</th></tr>'
    + u.map((x) => '<tr><td>' + esc(x.name || "") + '<div class="muted">' + esc(x.email || x.uid) + '</div></td><td>' + esc(x.number || "") + '</td><td>' + esc(x.voice)
      + '</td><td>' + esc(x.assistant_until ? "free until " + x.assistant_until : x.status) + '</td><td>' + (x.minutes_used ?? 0) + '</td></tr>').join("");
}
`);
}
