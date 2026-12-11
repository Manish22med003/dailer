// Two small web pages served by the Worker. Sign-in is Google via Firebase Auth (same GIANT ROCK project as the app).
//   /app    your assistant notes in the browser, plus your status
//   /admin  admins only: overview, users, complimentary access, number pool, sales switch
// No build step: plain HTML + Firebase JS SDK from Google's CDN.

const FIREBASE = "https://www.gstatic.com/firebasejs/11.0.2";

const shell = (title: string, cfg: string, body: string, script: string) => new Response(`<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${title}</title><meta name="robots" content="noindex">
<style>
/* Same palette as the app (core/designsystem Color.kt): default accent Signal Green, light and dark. */
:root{color-scheme:light dark;--bg:#F6F6F8;--card:#fff;--ink:#0B0B0F;--soft:#6B6B76;--line:rgba(11,11,15,.08);--accent:#16A34A;--on-accent:#fff;--accent-soft:rgba(22,163,74,.12);--ok:#16A34A;--ok-soft:rgba(22,163,74,.12);--bad:#D92D20;--bad-soft:#FEE4E2;--warn-soft:#FEF3C7;--chip:rgba(11,11,15,.055);--glass:rgba(246,246,248,.85)}
@media (prefers-color-scheme:dark){:root{--bg:#000;--card:#111114;--ink:#F5F5F7;--soft:#9A9AA6;--line:rgba(255,255,255,.09);--accent:#34D399;--on-accent:#0B0B0F;--accent-soft:rgba(52,211,153,.16);--ok:#22C55E;--ok-soft:rgba(34,197,94,.16);--bad:#FF6B5E;--bad-soft:#3A1210;--warn-soft:#3A2A06;--chip:rgba(255,255,255,.09);--glass:rgba(0,0,0,.75)}}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.45 Inter,system-ui,-apple-system,Segoe UI,sans-serif}
header{position:sticky;top:0;background:var(--glass);backdrop-filter:blur(12px);border-bottom:1px solid var(--line);z-index:2}
.bar{max-width:880px;margin:auto;padding:14px 20px;display:flex;align-items:center;gap:12px}
.bar b{font-size:17px}.bar .sp{flex:1}main{max-width:880px;margin:auto;padding:24px 20px 60px}
h1{font-size:34px;letter-spacing:-.02em;margin:8px 0 20px}h2{font-size:20px;margin:28px 0 12px}
.card{background:var(--card);border-radius:20px;padding:18px 20px;margin:10px 0;box-shadow:0 1px 2px rgba(0,0,0,.04)}
.row{display:flex;gap:10px;align-items:center;flex-wrap:wrap}.muted{color:var(--soft);font-size:14px}
button,.btn{border:0;border-radius:999px;padding:11px 18px;font:600 15px Inter,system-ui;background:var(--accent);color:var(--on-accent);cursor:pointer}
button.soft{background:var(--accent-soft);color:var(--accent)}button.plain{background:transparent;color:var(--accent);padding:8px 10px}
input,select{font:16px Inter,system-ui;padding:11px 14px;border:1px solid var(--line);border-radius:14px;background:var(--card);color:var(--ink);min-width:0}
.chip{display:inline-block;padding:4px 10px;border-radius:999px;font-size:13px;background:var(--chip)}.urgent{background:var(--bad-soft);color:var(--bad)}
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
  if (!r.ok) { let error = null; try { error = (await r.json()).error; } catch (_) {} throw Object.assign(new Error("http " + r.status), { status: r.status, error }); }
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
  <h1>Git Dailer</h1>
  <div class="row" style="margin-bottom:14px"><button data-v="notes">Assistant notes</button><button class="soft" data-v="calls">Calls</button>
    <button class="soft" data-v="contacts">Contacts</button><button class="soft" data-v="appts">Appointments</button>
    <button class="soft" data-v="ask">Assistant calls</button></div>
  <section data-view="ask" class="hide">
    <div class="card">
      <h2 style="margin-top:0" id="askTitle">Ask my assistant to call</h2>
      <div class="muted">Your assistant calls from your assistant number and says your message. Calls are made between 9 am and 9 pm (India time).</div>
      <div id="people" style="margin-top:12px"></div>
      <div class="row" id="addRow"><button class="plain" id="addPerson">+ Add person</button><span class="muted">Several people are called one after another, 3 minutes apart.</span></div>
      <datalist id="cl"></datalist>
      <p class="muted" style="margin:14px 0 4px">Message (what the assistant says)</p>
      <textarea id="msg" rows="3" maxlength="500" style="width:100%;font:16px Inter,system-ui;padding:11px 14px;border:1px solid var(--line);border-radius:14px;background:var(--card);color:var(--ink)"></textarea>
      <div class="row" style="margin-top:10px">
        <label class="row"><input type="checkbox" id="reply"> I need their reply</label>
        <select id="lang"><option value="hi">Hindi</option><option value="en">English</option></select>
      </div>
      <div class="row" style="margin-top:10px">
        <label class="row"><input type="radio" name="when" value="now" checked> Now</label>
        <label class="row"><input type="radio" name="when" value="later"> Later</label>
        <input type="datetime-local" id="at" class="hide">
      </div>
      <div class="row" style="margin-top:14px"><button id="askGo">Call now</button><button class="plain hide" id="askCancelEdit">Cancel editing</button><span class="muted" id="askMsg"></span></div>
    </div>
    <h2>Scheduled calls</h2>
    <div id="sched"></div>
    <div class="muted">Calls you schedule in the app are made by your phone and are listed there.</div>
  </section>
  <section data-view="calls" class="hide">
    <div class="row" style="margin-bottom:10px"><button class="soft" data-c="all">All</button><button class="soft" data-c="missed">Missed</button>
      <span style="flex:1"></span><button class="plain" id="callsCsv">Export CSV</button><button class="plain" id="wipe">Delete everything</button></div>
    <div class="card"><table id="calls"></table></div>
    <div class="muted">Copied from your phone when "Call history on the web" is on. Kept 90 days.</div>
  </section>
  <section data-view="contacts" class="hide">
    <div class="row" style="margin-bottom:10px"><input id="cq" placeholder="Search name or number" style="flex:1">
      <button class="plain" id="vcf">Export VCF</button><button class="plain" id="contactsCsv">Export CSV</button></div>
    <div class="card"><table id="contacts"></table></div>
  </section>
  <section data-view="appts" class="hide"><div id="appts"></div></section>
  <section data-view="notes">
  <div class="card row" id="status"></div>
  <div class="row" style="margin:14px 0"><button class="soft" data-f="all">All</button><button class="soft" data-f="urgent">Urgent</button>
    <button class="soft" data-f="in">Inbound</button><button class="soft" data-f="out">Outbound</button><span class="sp"></span>
    <button class="plain" id="refresh">Refresh</button></div>
  <div id="notes"></div>
  </section>
</div>`, `
let all = [], filter = "all", calls = [], callFilter = "all", contacts = [];
const when = (ms) => new Date(ms).toLocaleString("en-IN", { timeZone: "Asia/Kolkata", day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" });
const dur = (s) => s ? Math.floor(s / 60) + ":" + String(s % 60).padStart(2, "0") : "";
const wa = (n) => "https://wa.me/" + String(n).replace(/[^0-9]/g, "");
const csvCell = (v) => '"' + String(v ?? "").replace(/"/g, '""') + '"';
function download(name, text, type) { const a = document.createElement("a"); a.href = URL.createObjectURL(new Blob([text], { type })); a.download = name; a.click(); }
function view(v) {
  document.querySelectorAll("[data-view]").forEach((s) => s.classList.toggle("hide", s.dataset.view !== v));
  document.querySelectorAll("[data-v]").forEach((b) => { b.className = b.dataset.v === v ? "" : "soft"; });
  ({ calls: loadCalls, contacts: loadContacts, appts: loadAppts, ask: loadAsk })[v]?.();
}
document.querySelectorAll("[data-v]").forEach((b) => b.onclick = () => view(b.dataset.v));
async function loadCalls() { try { calls = (await api("/api/assistant/calllog?limit=2000")).calls; } catch (e) { calls = []; } renderCalls(); }
function renderCalls() {
  const list = calls.filter((c) => callFilter === "all" || c.type === "missed" || c.type === "rejected");
  $("#calls").innerHTML = list.length ? '<tr><th>Who</th><th>When</th><th>Type</th><th>Length</th><th></th></tr>' + list.map((c) => '<tr><td>' + esc(c.name || c.number)
    + (c.name ? '<div class="muted">' + esc(c.number) + '</div>' : '') + '</td><td>' + when(c.at) + '</td><td>' + esc(c.type) + '</td><td>' + dur(c.duration_s)
    + '</td><td><a class="btn" href="tel:' + esc(c.number) + '">Call</a></td></tr>').join("")
    : '<tr><td class="muted">No calls here. Turn on "Call history on the web" in the app (Settings → Scam shield &amp; family).</td></tr>';
}
document.querySelectorAll("[data-c]").forEach((b) => b.onclick = () => { callFilter = b.dataset.c; renderCalls(); });
$("#callsCsv").onclick = () => download("git-dailer-calls.csv", "number,name,time,type,seconds\\n" + calls.map((c) => [c.number, c.name, new Date(c.at).toISOString(), c.type, c.duration_s].map(csvCell).join(",")).join("\\n"), "text/csv");
$("#wipe").onclick = async () => { if (!confirm("Delete all calls and contacts copied to the web? Your phone keeps its own.")) return; await api("/api/assistant/calllog", { method: "DELETE" }); calls = []; contacts = []; renderCalls(); };
async function loadContacts() { try { contacts = (await api("/api/assistant/contacts")).contacts; } catch (e) { contacts = []; } renderContacts(); }
function renderContacts() {
  const q = $("#cq").value.toLowerCase();
  const list = contacts.filter((c) => !q || c.name.toLowerCase().includes(q) || c.numbers.some((n) => n.includes(q)));
  $("#contacts").innerHTML = list.length ? list.map((c) => '<tr><td><b>' + esc(c.name) + '</b>' + c.numbers.map((n) => '<div class="muted">' + esc(n) + '</div>').join("")
    + '</td><td><a class="btn" href="tel:' + esc(c.numbers[0]) + '">Call</a> <a class="btn" target="_blank" rel="noopener" href="' + wa(c.numbers[0]) + '">WhatsApp</a></td></tr>').join("")
    : '<tr><td class="muted">No contacts here yet.</td></tr>';
}
$("#cq").oninput = renderContacts;
$("#vcf").onclick = () => download("git-dailer-contacts.vcf", contacts.map((c) => "BEGIN:VCARD\\r\\nVERSION:3.0\\r\\nFN:" + c.name.replace(/[,;\\\\]/g, (m) => "\\\\" + m) + "\\r\\n"
  + c.numbers.map((n) => "TEL;TYPE=CELL:" + n + "\\r\\n").join("") + "END:VCARD\\r\\n").join(""), "text/vcard");
$("#contactsCsv").onclick = () => download("git-dailer-contacts.csv", "name,numbers\\n" + contacts.map((c) => [c.name, c.numbers.join(" ")].map(csvCell).join(",")).join("\\n"), "text/csv");
async function loadAppts() {
  let list = []; try { list = (await api("/api/assistant/appointments")).appointments; } catch (e) {}
  $("#appts").innerHTML = list.length ? list.map((m) => '<div class="card"><div class="row"><b>' + esc(m.appointment_at) + '</b><span style="flex:1"></span>'
    + '<span class="muted">' + esc(m.caller_name || m.caller) + '</span></div><p>' + esc(m.appointment_note || m.summary || "") + '</p>'
    + '<div class="row"><a class="btn" href="tel:' + esc(m.caller) + '">Call</a></div></div>').join("")
    : '<div class="card muted">No appointments yet. Turn on business mode and booking in the app.</div>';
}
// ---- 1.4 Assistant calls: call now or schedule, for one or more people, with the name the assistant should say.
let sched = [], editing = null, people = [{ to: "", name: "", own: "" }];
const ERR = { outside_hours: "Only between 9 am and 9 pm (India time).", invalid_number: "Enter full numbers with the country code, like +91 98765 43210.",
  no_message: "Write the message first.", bad_time: "Pick a time in the next 90 days.", not_active: "Your assistant isn't active.", paused_no_minutes: "You're out of minutes.",
  no_number: "Your account has no assistant number yet. Set it up in the app.", spam_number: "That number is on your spam list.", try_again: "Couldn't reach the calling service. Try again.",
  in_progress: "That call is happening now.", empty: "Add someone to call." };
const STATUS = { scheduled: "Scheduled", placed: "Calling / waiting for the result", done: "Done", no_answer: "No answer", failed: "Didn't go", cancelled: "Cancelled" };
const fixNum = (n) => { const d = String(n).replace(/[^0-9+]/g, ""); return d.startsWith("+") ? d : d.length === 10 ? "+91" + d : d.length === 11 && d.startsWith("0") ? "+91" + d.slice(1) : d; };
function renderPeople() {
  $("#people").innerHTML = people.map((p, i) => '<div class="row" style="margin:6px 0">'
    + '<input list="cl" placeholder="Number or contact" value="' + esc(p.to) + '" oninput="setP(' + i + ',\\'to\\',this.value)" style="flex:1.2">'
    + '<input placeholder="Name to use (e.g. Amit ji)" value="' + esc(p.name) + '" oninput="setP(' + i + ',\\'name\\',this.value)" style="flex:1">'
    + (editing ? '' : '<input placeholder="Own message (optional)" value="' + esc(p.own) + '" oninput="setP(' + i + ',\\'own\\',this.value)" style="flex:1.4">')
    + (people.length > 1 ? '<button class="plain" onclick="rmP(' + i + ')">Remove</button>' : '') + '</div>').join("");
  $("#addRow").classList.toggle("hide", !!editing);
}
window.setP = (i, k, v) => {
  people[i][k] = v;
  if (k === "to") { // picked from the contacts list: "Name · +91…" fills the number and the name to use
    const m = v.match(/^(.*) · (\\+?[0-9 ]+)$/);
    if (m) { people[i].to = m[2].trim(); if (!people[i].name) people[i].name = m[1].trim(); renderPeople(); }
  }
};
window.rmP = (i) => { people.splice(i, 1); renderPeople(); };
$("#addPerson").onclick = () => { people.push({ to: "", name: "", own: "" }); renderPeople(); };
document.querySelectorAll("input[name=when]").forEach((r) => r.onchange = () => {
  const later = $("input[name=when]:checked").value === "later";
  $("#at").classList.toggle("hide", !later); $("#askGo").textContent = editing ? "Save" : later ? "Schedule" : "Call now";
});
function resetAsk() {
  editing = null; people = [{ to: "", name: "", own: "" }]; $("#msg").value = ""; $("#reply").checked = false; $("#askTitle").textContent = "Ask my assistant to call";
  $("#askCancelEdit").classList.add("hide"); document.querySelector("input[name=when][value=now]").checked = true; $("#at").classList.add("hide"); $("#askGo").textContent = "Call now"; renderPeople();
}
$("#askCancelEdit").onclick = resetAsk;
async function loadAsk() {
  renderPeople();
  if (!contacts.length) { try { contacts = (await api("/api/assistant/contacts")).contacts; } catch (e) {} }
  $("#cl").innerHTML = contacts.flatMap((c) => c.numbers.map((n) => '<option value="' + esc(c.name + " · " + n) + '">')).join("");
  await loadSched();
}
async function loadSched() { try { sched = (await api("/api/assistant/scheduled")).items; } catch (e) { sched = []; } renderSched(); }
function renderSched() {
  $("#sched").innerHTML = sched.length ? sched.slice().reverse().map((j) => '<div class="card"><div class="row"><b>' + esc(j.contact_name || j.to) + '</b>'
    + '<span class="chip' + (j.status === "failed" ? " urgent" : "") + '">' + esc(STATUS[j.status] || j.status) + '</span><span style="flex:1"></span>'
    + '<span class="muted">' + when(j.due_at) + '</span></div>' + (j.contact_name ? '<div class="muted">' + esc(j.to) + '</div>' : '')
    + '<p>' + esc(j.message) + '</p>'
    + (j.failure && j.status === "failed" ? '<div class="muted">' + esc(ERR[j.failure] || j.failure) + '</div>' : '')
    + (j.summary ? '<div class="muted">Summary: ' + esc(j.summary) + '</div>' : '') + (j.reply ? '<div><b>Reply:</b> ' + esc(j.reply) + '</div>' : '')
    + '<div class="row" style="margin-top:10px">'
    + (j.status === "scheduled" ? '<button class="soft" onclick="editJ(\\'' + esc(j.id) + '\\')">Edit / reschedule</button><button class="plain" onclick="cancelJ(\\'' + esc(j.id) + '\\')">Cancel</button>' : '')
    + (["failed", "cancelled", "no_answer", "done"].includes(j.status) ? '<button class="soft" onclick="editJ(\\'' + esc(j.id) + '\\')">Reschedule</button><button class="plain" onclick="cancelJ(\\'' + esc(j.id) + '\\')">Remove</button>' : '')
    + '</div></div>').join("") : '<div class="card muted">Nothing scheduled.</div>';
}
window.cancelJ = async (id) => { await api("/api/assistant/scheduled/" + encodeURIComponent(id), { method: "DELETE" }); await loadSched(); };
window.editJ = (id) => {
  const j = sched.find((x) => x.id === id); if (!j) return;
  editing = id; people = [{ to: j.to, name: j.contact_name || "", own: "" }]; $("#msg").value = j.message; $("#reply").checked = j.reply_needed; $("#lang").value = j.language;
  document.querySelector("input[name=when][value=later]").checked = true; $("#at").classList.remove("hide");
  const d = new Date(Math.max(j.due_at, Date.now() + 10 * 60_000)); d.setMinutes(d.getMinutes() - d.getTimezoneOffset()); $("#at").value = d.toISOString().slice(0, 16);
  $("#askTitle").textContent = "Edit scheduled call"; $("#askGo").textContent = "Save"; $("#askCancelEdit").classList.remove("hide"); renderPeople(); window.scrollTo(0, 0);
};
$("#askGo").onclick = async () => {
  const later = $("input[name=when]:checked").value === "later";
  const due = later ? new Date($("#at").value).getTime() : Date.now();
  const message = $("#msg").value.trim();
  const list = people.filter((p) => p.to.trim()).map((p) => ({ to: fixNum(p.to), contact_name: p.name.trim() || null, message: (p.own || "").trim() || message,
    purpose: "deliver_message", reply_needed: $("#reply").checked, language: $("#lang").value }));
  $("#askMsg").textContent = "";
  if (!list.length) { $("#askMsg").textContent = ERR.empty; return; }
  if (list.some((x) => !x.message)) { $("#askMsg").textContent = ERR.no_message; return; }
  if (later && !Number.isFinite(due)) { $("#askMsg").textContent = ERR.bad_time; return; }
  $("#askGo").disabled = true;
  try {
    if (editing) {
      await api("/api/assistant/scheduled/" + encodeURIComponent(editing), { method: "PUT", body: JSON.stringify({ ...list[0], due_at: due }) });
      $("#askMsg").textContent = "Saved.";
    } else if (!later && list.length === 1) {
      await api("/api/assistant/call", { method: "POST", body: JSON.stringify(list[0]) });
      $("#askMsg").textContent = "Calling " + (list[0].contact_name || list[0].to) + " now. The result shows in Assistant notes.";
    } else {
      await api("/api/assistant/scheduled", { method: "POST", body: JSON.stringify({ items: list.map((x, i) => ({ ...x, due_at: due + i * 180_000 })) }) });
      $("#askMsg").textContent = later ? "Scheduled." : "Calling now, one after another.";
    }
    resetAsk(); await loadSched();
  } catch (e) {
    let reason = ""; try { reason = (await e.response?.json())?.error; } catch (_) {}
    $("#askMsg").textContent = ERR[e.error || reason] || (e.status === 425 ? ERR.outside_hours : e.status === 404 ? ERR.not_active : "Couldn't do that. Try again.");
  } finally { $("#askGo").disabled = false; }
};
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
  <div class="row" id="tabs" style="margin-bottom:14px"></div>
  <div id="alerts"></div>

  <section data-tab="overview">
    <div class="grid" id="stats"></div>
    <div class="card"><div class="row"><b>Calls per day</b><span style="flex:1"></span>
      <select id="days"><option value="7">7 days</option><option value="30" selected>30 days</option><option value="90">90 days</option></select></div>
      <div id="chart" style="margin-top:12px"></div></div>
    <div class="card row"><div><b>Sales</b><div class="muted">Show the AI Assistant plan in the app. Keep closed until Play payment checking is live.</div></div>
      <span style="flex:1"></span><button class="soft" id="sales"></button></div>
  </section>

  <section data-tab="users" class="hide">
    <div class="row" style="margin-bottom:10px"><input id="q" placeholder="Search name, email or number" style="flex:1">
      <a class="btn" id="csv" href="#">Export CSV</a></div>
    <div class="card"><table id="users"></table></div>
    <div class="card hide" id="detail"></div>
  </section>

  <section data-tab="numbers" class="hide">
    <div class="card"><b>Add a number to the pool</b><div class="muted">Buy it first in Sarvam → Git Dailer workspace → Phone numbers.</div>
      <div class="row" style="margin-top:10px"><input id="nNum" placeholder="+91…" style="flex:1"><button id="nAdd">Add to pool</button></div></div>
    <div class="card"><b>Assign a number</b>
      <div class="row" style="margin-top:10px"><input id="aNum" placeholder="number" style="flex:1"><input id="aEmail" placeholder="user email" style="flex:1">
      <input id="aDep" placeholder="existing deployment id (optional)" style="flex:1"><button class="soft" id="aGo">Assign</button></div></div>
    <div class="card"><table id="numbers"></table></div>
  </section>

  <section data-tab="access" class="hide">
    <div class="card"><b>Complimentary access</b>
      <div class="row" style="margin-top:10px"><input id="gEmail" placeholder="email" style="flex:2"><label class="muted">Pro until <input id="gPro" type="date"></label>
      <label class="muted">Assistant until <input id="gAsst" type="date"></label><label class="muted"><input type="checkbox" id="gAdmin"> admin</label><button id="gSave">Save</button></div>
      <table id="grants" style="margin-top:10px"></table></div>
  </section>

  <section data-tab="health" class="hide"><div id="health"></div></section>
  <section data-tab="audit" class="hide"><div class="card"><table id="audit"></table></div></section>
</div>`, `
const TABS = [["overview","Overview"],["users","Users"],["numbers","Numbers"],["access","Access"],["health","Health"],["audit","Audit log"]];
const ist = (s) => { if (!s) return ""; const d = new Date(/[zZ]|[+-]\\d\\d:?\\d\\d$/.test(s) ? s : s.replace(" ", "T") + "Z"); return isNaN(d) ? s : d.toLocaleString("en-IN", { timeZone: "Asia/Kolkata", day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" }); };
let tab = "overview", users = [];
$("#tabs").innerHTML = TABS.map(([k, v]) => '<button class="soft" data-t="' + k + '">' + v + '</button>').join("");
document.querySelectorAll("[data-t]").forEach((b) => b.onclick = () => show(b.dataset.t));
function show(t) {
  tab = t;
  document.querySelectorAll("[data-tab]").forEach((s) => s.classList.toggle("hide", s.dataset.tab !== t));
  document.querySelectorAll("[data-t]").forEach((b) => { b.className = b.dataset.t === t ? "" : "soft"; });
  ({ overview, users: loadUsers, numbers, access: grants, health, audit: auditLog })[t]?.();
}
async function start() { show("overview"); }

async function overview() {
  const o = await api("/api/admin/overview");
  $("#stats").innerHTML = [["Users", o.users], ["With a number", o.with_number], ["Numbers", o.numbers], ["Free numbers", o.free_numbers], ["Calls, 7 days", o.calls_7d]]
    .map(([k, v]) => '<div class="card stat"><b>' + (v ?? 0) + '</b><span class="muted">' + k + '</span></div>').join("");
  $("#alerts").innerHTML = (o.free_numbers ?? 0) < 2 ? '<div class="card" style="background:var(--warn-soft)">⚠️ Only ' + (o.free_numbers ?? 0) + ' free number(s) left. Buy more in Sarvam (Git Dailer workspace) and add them under Numbers.</div>' : "";
  $("#sales").textContent = o.sales_open ? "Open: tap to close" : "Closed: tap to open";
  $("#sales").onclick = async () => { if (!o.sales_open && !confirm("Open sales? Only do this once Play payment checking is live.")) return; await api("/api/admin/config", { method: "PUT", body: JSON.stringify({ key: "sales_open", value: !o.sales_open }) }); overview(); };
  chart();
}
$("#days").onchange = chart;
async function chart() {
  const s = (await api("/api/admin/stats?days=" + $("#days").value)).series;
  if (!s.length) { $("#chart").innerHTML = '<div class="muted">No calls yet.</div>'; return; }
  const max = Math.max(1, ...s.map((x) => x.calls)), w = 100 / s.length;
  $("#chart").innerHTML = '<svg viewBox="0 0 100 42" preserveAspectRatio="none" style="width:100%;height:180px">'
    + s.map((x, i) => { const h = 36 * x.calls / max; return '<rect x="' + (i * w + w * .15) + '" y="' + (38 - h) + '" width="' + (w * .7) + '" height="' + h + '" rx=".6" style="fill:var(--accent)"><title>' + x.d + ': ' + x.calls + ' calls, ' + (x.minutes || 0) + ' min, ' + (x.urgent || 0) + ' urgent</title></rect>'; }).join("")
    + '</svg><div class="row muted"><span>' + s[0].d + '</span><span style="flex:1"></span><span>' + s[s.length - 1].d + '</span></div>'
    + '<div class="muted">Total: ' + s.reduce((a, x) => a + x.calls, 0) + ' calls, ' + s.reduce((a, x) => a + (x.minutes || 0), 0) + ' minutes</div>';
}

async function loadUsers() { users = (await api("/api/admin/users")).users; renderUsers(); }
$("#q").oninput = renderUsers;
function renderUsers() {
  const q = $("#q").value.toLowerCase();
  const list = users.filter((x) => !q || [x.name, x.email, x.number].some((v) => String(v || "").toLowerCase().includes(q)));
  $("#users").innerHTML = '<tr><th>User</th><th>Number</th><th>Voice</th><th>Status</th><th>Minutes</th><th></th></tr>'
    + list.map((x) => '<tr><td>' + esc(x.name || "") + '<div class="muted">' + esc(x.email || x.uid) + '</div></td><td>' + esc(x.number || "") + '</td><td>' + esc(x.voice)
      + '</td><td>' + esc(x.assistant_until ? "free until " + x.assistant_until : x.status) + '</td><td>' + (x.minutes_used ?? 0)
      + '</td><td><button class="plain" onclick="openUser(\\'' + esc(x.uid) + '\\')">Open</button></td></tr>').join("");
}
$("#csv").onclick = async (e) => {
  e.preventDefault();
  const t = await auth.currentUser.getIdToken();
  const r = await fetch("/api/admin/export", { headers: { authorization: "Bearer " + t } });
  const a = document.createElement("a"); a.href = URL.createObjectURL(await r.blob()); a.download = "git-dailer-users.csv"; a.click();
};
window.openUser = async (uid) => {
  const u = await api("/api/admin/user?uid=" + encodeURIComponent(uid));
  const d = $("#detail"); d.classList.remove("hide");
  d.innerHTML = '<div class="row"><h2 style="margin:0">' + esc(u.profile.owner_name || u.email) + '</h2><span style="flex:1"></span><button class="plain" onclick="document.querySelector(\\'#detail\\').classList.add(\\'hide\\')">Close</button></div>'
    + '<div class="muted">' + esc(u.email) + ' · ' + esc(u.number || "no number") + ' · deployment ' + esc(u.deployment_id || "—") + '</div>'
    + '<div class="grid" style="margin-top:10px">'
    + [["Status", u.status], ["Voice", u.voice], ["Minutes used", u.minutes_used], ["Calls (30 days)", u.calls?.last30 ?? 0], ["VIP", u.vip_count], ["Spam", u.spam_count], ["Push", u.has_push ? "on" : "off"], ["Status note", (u.profile.availability || "") + (u.profile.back_on ? ", back " + u.profile.back_on : "")]]
      .map(([k, v]) => '<div class="card stat" style="margin:0"><b style="font-size:18px">' + esc(v ?? "") + '</b><span class="muted">' + k + '</span></div>').join("") + '</div>'
    + '<div class="row" style="margin-top:12px">'
    + '<button class="soft" onclick="act(\\'user/voice\\',{uid:\\'' + esc(u.uid) + '\\',voice:\\'' + (u.voice === "male" ? "female" : "male") + '\\'})">Switch to ' + (u.voice === "male" ? "female" : "male") + ' voice</button>'
    + (u.deployment_id ? '<button class="soft" onclick="act(\\'user/pause\\',{uid:\\'' + esc(u.uid) + '\\',paused:' + (u.raw_status !== "paused_admin") + '})">' + (u.raw_status === "paused_admin" ? "Resume assistant" : "Pause assistant") + '</button>' : '')
    + '<button class="soft" onclick="act(\\'user/minutes\\',{uid:\\'' + esc(u.uid) + '\\',minutes_used:0})">Reset minutes</button>'
    + (u.number ? '<button class="plain" onclick="if(confirm(\\'Take ' + esc(u.number) + ' back into the pool?\\'))act(\\'release\\',{number:\\'' + esc(u.number) + '\\'})">Release number</button>' : '')
    + '</div><h2>Recent calls</h2><table><tr><th>When</th><th>Caller</th><th>Type</th><th>Length</th></tr>'
    + u.recent.map((c) => '<tr><td>' + esc(ist(c.started_at || c.created_at)) + '</td><td>' + esc(c.caller) + (String(c.urgent).toLowerCase() === "true" || c.urgent === 1 ? ' <span class="chip urgent">Urgent</span>' : '')
      + '</td><td>' + esc(c.direction) + (c.category ? " · " + esc(c.category) : "") + '</td><td>' + Math.round(c.duration_s || 0) + 's</td></tr>').join("")
    + '</table><div class="muted">Call content stays private: admins see who called and when, not what was said.</div>';
  d.scrollIntoView({ behavior: "smooth" });
};
window.act = async (path, body) => {
  try { await api("/api/admin/" + path, { method: "POST", body: JSON.stringify(body) }); }
  catch (e) { alert(e.status === 503 ? "Sarvam refused. Check Health (API key)." : "Couldn't do that (" + e.status + ")."); return; }
  await loadUsers(); if (body.uid) openUser(body.uid); else $("#detail").classList.add("hide");
};

async function numbers() {
  const n = (await api("/api/admin/numbers")).numbers;
  $("#numbers").innerHTML = '<tr><th>Number</th><th>User</th><th>Added</th><th></th></tr>'
    + n.map((x) => '<tr><td>' + esc(x.number) + '</td><td>' + esc(x.email || (x.user_uid ? x.user_uid : "free")) + '</td><td>' + esc((x.added_at || "").slice(0, 10)) + '</td><td>'
      + (x.user_uid ? '<button class="plain" onclick="if(confirm(\\'Release ' + esc(x.number) + '?\\'))act(\\'release\\',{number:\\'' + esc(x.number) + '\\'}).then(numbers)">Release</button>'
        : '<button class="plain" onclick="rmNum(\\'' + esc(x.number) + '\\')">Remove</button>') + '</td></tr>').join("");
}
window.rmNum = async (num) => { if (!confirm("Remove " + num + " from the pool? (Cancel it in Sarvam too.)")) return; await api("/api/admin/number", { method: "DELETE", body: JSON.stringify({ number: num }) }); numbers(); };
$("#nAdd").onclick = async () => { await api("/api/admin/number", { method: "POST", body: JSON.stringify({ number: $("#nNum").value }) }); $("#nNum").value = ""; numbers(); };
$("#aGo").onclick = async () => {
  try { await api("/api/admin/assign", { method: "POST", body: JSON.stringify({ number: $("#aNum").value, email: $("#aEmail").value, deployment_id: $("#aDep").value }) }); }
  catch (e) { alert(e.status === 400 ? "That user hasn't signed in yet (they must open the app or /app once)." : "Couldn't assign (" + e.status + ")."); return; }
  numbers();
};

async function grants() {
  const g = (await api("/api/admin/grants")).grants;
  $("#grants").innerHTML = '<tr><th>Email</th><th>Pro until</th><th>Assistant until</th><th>Admin</th><th></th></tr>'
    + g.map((x) => '<tr><td>' + esc(x.email) + '</td><td>' + esc(x.pro_until || "") + '</td><td>' + esc(x.assistant_until || "") + '</td><td>' + (x.is_admin ? "yes" : "")
      + '</td><td><button class="plain" onclick="rmGrant(\\'' + esc(x.email) + '\\')">Remove</button></td></tr>').join("");
}
window.rmGrant = async (email) => { if (confirm("Remove access for " + email + "?")) { try { await api("/api/admin/grant", { method: "DELETE", body: JSON.stringify({ email }) }); } catch (e) { alert("You can't remove your own admin access."); } grants(); } };
$("#gSave").onclick = async () => {
  await api("/api/admin/grant", { method: "PUT", body: JSON.stringify({ email: $("#gEmail").value, pro_until: $("#gPro").value, assistant_until: $("#gAsst").value, is_admin: $("#gAdmin").checked }) });
  grants();
};

async function health() {
  const h = await api("/api/admin/health");
  const ok = (b) => b ? '<span class="chip" style="background:var(--ok-soft);color:var(--ok)">OK</span>' : '<span class="chip urgent">Missing</span>';
  const ago = (s) => s ? ist(s) : "never";
  $("#health").innerHTML = '<div class="card"><b>Secrets</b><table>' + Object.entries(h.secrets).map(([k, v]) => '<tr><td>' + k + '</td><td>' + ok(v) + '</td></tr>').join("")
    + Object.entries(h.vars).map(([k, v]) => '<tr><td>' + k + '</td><td>' + ok(v) + '</td></tr>').join("") + '</table></div>'
    + '<div class="card"><b>Activity</b><table><tr><td>Last note from Sarvam</td><td>' + ago(h.last_webhook_at) + '</td></tr><tr><td>Last call start (on-start hook)</td><td>' + ago(h.last_onstart_at)
    + '</td></tr><tr><td>Last stored note</td><td>' + ago(h.last_note_at) + '</td></tr><tr><td>Sales</td><td>' + (h.sales_open ? "open" : "closed") + '</td></tr></table></div>'
    + '<div class="card"><b>Agents in use</b><table>' + Object.entries(h.agents).map(([k, v]) => '<tr><td>' + k + '</td><td class="muted">' + esc(v) + '</td></tr>').join("") + '</table></div>';
}
async function auditLog() {
  const a = (await api("/api/admin/audit")).audit;
  $("#audit").innerHTML = '<tr><th>When</th><th>Admin</th><th>Action</th><th>Target</th><th>Detail</th></tr>'
    + (a.length ? a.map((x) => '<tr><td>' + esc(ist(x.at)) + '</td><td>' + esc(x.admin) + '</td><td>' + esc(x.action) + '</td><td>' + esc(x.target || "") + '</td><td class="muted">' + esc(x.detail || "") + '</td></tr>').join("")
      : '<tr><td colspan="5" class="muted">Nothing yet.</td></tr>');
}
`);
}
