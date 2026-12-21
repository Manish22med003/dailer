// Public, indexable pages served by the Worker next to the static site (env.ASSETS):
//   /faq                                      FAQ with FAQPage JSON-LD (built from one list, so the visible Q&A and the JSON-LD match)
//   /how-to-block-spam-calls-on-android       answer page
//   /how-to-change-default-phone-app-android  answer page
// The layout copies the static /about page (same head tags, fonts, styles, nav and footer).
// The static site's sitemap.xml, llms.txt and the home and about footers get the new links added on the way out
// (withSitemapEntries, withLlmsPages, withFooterLinks), so the static files don't have to change.
// Facts only from the existing site and llms.txt. No ratings, user numbers or "best" claims. No Google Play links.

export const ORIGIN = "https://dailer.giantrock.org";
const APK = "https://giantrock.org/dl/git-dailer-1.3.0.apk";
const UPDATED = "2026-12-21";

export const esc = (s: string) => s.replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!);
// JSON inside <script>: also break "</" so text can never close the tag.
const ld = (o: unknown) => JSON.stringify(o).replace(/</g, "\\u003c");

const PUBLISHER = { "@type": "Organization", name: "GIANT ROCK", url: "https://giantrock.org", email: "support@giantrock.org" };

interface Page { path: string; title: string; h1: string; description: string; jsonld: unknown[]; body: string }

function render(p: Page): Response {
  const url = ORIGIN + p.path;
  const html = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(p.title)}</title>
<meta name="description" content="${esc(p.description)}">
<link rel="icon" href="/img/icon.svg" type="image/svg+xml">
<link rel="canonical" href="${url}">
<meta property="og:type" content="article">
<meta property="og:site_name" content="Git Dailer by GIANT ROCK">
<meta property="og:title" content="${esc(p.title)}">
<meta property="og:description" content="${esc(p.description)}">
<meta property="og:url" content="${url}">
<meta property="og:image" content="${ORIGIN}/img/og-dailer.png">
<meta name="twitter:card" content="summary_large_image">
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
<link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600&family=Inter+Tight:wght@800&family=JetBrains+Mono:wght@400&display=swap" rel="stylesheet">
<style>
:root{--ink:#0B0B0F;--ink-2:#6B6B76;--line:rgba(11,11,15,.08);--copper:#C4541F}
*{box-sizing:border-box}body{margin:0;background:#fff;color:var(--ink);font:400 17px/1.6 Inter,-apple-system,"Segoe UI",Roboto,sans-serif;-webkit-font-smoothing:antialiased}
a{color:var(--copper)}a:focus-visible{outline:3px solid var(--copper);outline-offset:3px;border-radius:6px}
.nav{border-bottom:1px solid var(--line)}.nav div{max-width:760px;margin:0 auto;padding:0 24px;height:52px;display:flex;align-items:center;justify-content:space-between}
.brand{display:flex;align-items:center;gap:9px;color:var(--ink);text-decoration:none;font-weight:600;font-size:15px}.brand img{width:26px;height:26px;border-radius:7px;box-shadow:0 0 0 1px var(--line)}
main{max-width:760px;margin:0 auto;padding:56px 24px 72px}
h1{font:800 clamp(34px,5.4vw,52px)/1.02 "Inter Tight",Inter,sans-serif;letter-spacing:-.045em;margin:0 0 12px}
.updated{font:400 13px/1 "JetBrains Mono",monospace;color:var(--ink-2);margin:0 0 40px}
h2{font:600 22px/1.25 Inter,sans-serif;letter-spacing:-.02em;margin:44px 0 10px}
h3{font:600 18px/1.3 Inter,sans-serif;margin:28px 0 6px}
p,li{color:#2a2a30}ul,ol{padding-left:22px}li{margin:6px 0}
.summary{background:#F6F6F8;border-radius:18px;padding:20px 22px}
.note{border-left:3px solid var(--copper);padding:2px 0 2px 16px;color:var(--ink-2)}
footer{max-width:760px;margin:0 auto;padding:24px;border-top:1px solid var(--line);font-size:13px;color:var(--ink-2)}
footer a{margin-right:14px}
</style>
${p.jsonld.map((o) => `<script type="application/ld+json">${ld(o)}</script>`).join("\n")}
<script src="/consent.js" defer data-accent="#C4541F" data-theme="light"></script>
</head>
<body>
<header class="nav"><div><a class="brand" href="/"><img src="/img/icon.svg" alt="">Git Dailer</a><a href="/faq" style="font-size:13px;color:#6B6B76;text-decoration:none">FAQ</a></div></header>
<main>
<h1>${esc(p.h1)}</h1>
<p class="updated">Updated ${UPDATED} · GIANT ROCK</p>
${p.body}
</main>
<footer><a href="/">Home</a><a href="/about">About</a><a href="/faq">FAQ</a><a href="/privacy">Privacy</a><a href="/delete-account">Delete account</a>© 2026 GIANT ROCK <a href="#cookie-settings" data-consent-open>Cookie settings</a></footer>
</body>
</html>`;
  return new Response(html, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "public, max-age=3600" } });
}

const article = (path: string, headline: string, description: string) => ({
  "@context": "https://schema.org", "@type": "Article", headline, description, url: ORIGIN + path,
  mainEntityOfPage: ORIGIN + path, dateModified: UPDATED, author: PUBLISHER, publisher: PUBLISHER, inLanguage: "en-IN",
});

const GIT_DAILER_NOTE = `<p class="note">Git Dailer is made by GIANT ROCK, the team behind this website. It is free with no ads, for Android phones and
Wear OS watches. It is not on Google Play yet: <a href="${APK}" download>download version 1.3.0 (APK, 49 MB)</a> directly from GIANT ROCK.</p>`;

// ---------------------------------------------------------------- answer pages

// The first paragraph of each answer page is the direct answer (40 to 60 words; the test counts them).
export const SPAM_ANSWER = "To block spam calls on Android for free, open your phone app's Recents, long-press the spam number and tap Block. " +
  "Turn on your phone app's spam filter if it has one, and register for TRAI's Do Not Disturb by calling or texting 1909. " +
  "For more control, a call-screening phone app can block or warn by rules.";

export const DEFAULT_ANSWER = "To change the default phone app on Android, open Settings, go to Apps, then Default apps, tap Phone app and " +
  "choose the app you want. Many phone apps also ask when you first open them: tap Set as default. You can switch back the same way " +
  "at any time; your contacts and call history are not deleted.";

const SPAM_PATH = "/how-to-block-spam-calls-on-android";
const SPAM_TITLE = "How to block spam calls on Android (free) | Git Dailer";
const SPAM_DESC = "Free ways to block spam and telemarketing calls on Android in India: block numbers, your phone app's spam filter, TRAI DND 1909, and call-screening rules.";

function spamPage(): Response {
  return render({
    path: SPAM_PATH, title: SPAM_TITLE, h1: "How to block spam calls on Android", description: SPAM_DESC,
    jsonld: [article(SPAM_PATH, "How to block spam calls on Android", SPAM_DESC)],
    body: `<div class="summary"><p style="margin:0">${esc(SPAM_ANSWER)}</p></div>

<h2>1. Block a number in your phone app</h2>
<p>Every Android phone app can block a number. Open <b>Recents</b>, long-press the call (or tap it and open details) and choose
<b>Block</b> or <b>Block / report spam</b>. Blocked numbers go to Android's system blocked-numbers list, which your phone and
carrier share, so the block keeps working if you change phone apps. The exact words differ between phone makers.</p>

<h2>2. Turn on the spam filter you already have</h2>
<p>Many phone apps that come with Android have a caller ID and spam setting. Open the phone app, then <b>Settings</b>, and look
for <b>Caller ID &amp; spam</b>, <b>Spam protection</b> or <b>Block numbers</b>. Some can also block calls from hidden
(private) numbers or from numbers that are not in your contacts. Be careful with "block unknown callers": deliveries, doctors
and banks often call from numbers you have not saved.</p>

<h2>3. Register for TRAI Do Not Disturb (DND) on 1909</h2>
<p>In India, TRAI's Do Not Disturb register tells registered telemarketers not to call or text you. It is free on every mobile
operator:</p>
<ul>
<li>Call <b>1909</b> from your mobile number and follow the menu, or</li>
<li>Send an SMS to <b>1909</b> (for example <b>FULLY BLOCK</b> to block all categories, or your operator's category codes).</li>
<li>You can also use TRAI's DND app to register and to report calls that break DND.</li>
</ul>
<p>DND reduces calls from registered telemarketers. It does not stop scam calls from ordinary 10-digit numbers, so keep using
blocking and the steps below.</p>

<h2>4. Simple habits that help</h2>
<ul>
<li>Don't call back one-ring missed calls from numbers you don't know, especially international ones.</li>
<li>Never share an OTP, PIN or card details on a call, whoever the caller says they are.</li>
<li>Report and block numbers that call repeatedly; it also helps your phone app's spam filter.</li>
</ul>

<h2>5. Use a call-screening phone app (optional)</h2>
<p>If the built-in options are not enough, you can set a phone app with call-screening rules as your default phone app
(<a href="/how-to-change-default-phone-app-android">here is how</a>). Git Dailer is one such app. It can:</p>
<ul>
<li>block, silence or warn by number, prefix, country, or hidden and unknown callers, with optional schedules;</li>
<li>run a spam guard on your phone that learns one-ring and telemarketing patterns and shows the reasons on the call screen;</li>
<li>import a block list from a file;</li>
<li>use an opt-in shared spam list, where a number is listed only after 3 or more people report it within 30 days.</li>
</ul>
<p>Spam checks run on your phone. Git Dailer does not record phone calls.</p>
${GIT_DAILER_NOTE}

<h2>More answers</h2>
<p><a href="/how-to-change-default-phone-app-android">How to change the default phone app on Android</a> ·
<a href="/faq">Git Dailer FAQ</a></p>`,
  });
}

const DEFAULT_PATH = "/how-to-change-default-phone-app-android";
const DEFAULT_TITLE = "How to change the default phone app on Android | Git Dailer";
const DEFAULT_DESC = "Step by step: set a different default phone (dialer) app on Android, including Samsung, and how to switch back. Contacts and call history stay.";

function defaultPage(): Response {
  return render({
    path: DEFAULT_PATH, title: DEFAULT_TITLE, h1: "How to change the default phone app on Android", description: DEFAULT_DESC,
    jsonld: [article(DEFAULT_PATH, "How to change the default phone app on Android", DEFAULT_DESC)],
    body: `<div class="summary"><p style="margin:0">${esc(DEFAULT_ANSWER)}</p></div>

<h2>Steps in Android Settings</h2>
<ol>
<li>Install the phone app you want to use.</li>
<li>Open <b>Settings</b> → <b>Apps</b>.</li>
<li>Tap <b>Default apps</b> (on Samsung: <b>Choose default apps</b>).</li>
<li>Tap <b>Phone app</b> and pick the new app.</li>
</ol>
<p>Menu names differ a little between phone makers and Android versions. If you can't find it, search Settings for
"default apps" or "phone app".</p>

<h2>From the app itself</h2>
<p>Most phone apps show a prompt the first time you open them. Tap <b>Set as default</b> and confirm in the Android dialog.
Android shows this dialog itself, so the app can't switch without your OK.</p>

<h2>What changes, and what doesn't</h2>
<ul>
<li>The new app shows the dial pad, the incoming and in-call screens, and screens calls.</li>
<li>Your contacts and call history are stored by Android, so they stay; every phone app reads the same ones.</li>
<li>Numbers you blocked in Android's system list stay blocked.</li>
<li>Emergency calls always work, whichever app is the default.</li>
</ul>

<h2>How to switch back</h2>
<p>Repeat the same steps and pick your old phone app (often called <b>Phone</b>). Uninstalling the new app also switches back
to the phone app that came with your phone.</p>

<h2>Trying Git Dailer as your phone app (optional)</h2>
<p>Git Dailer is a phone app for Android with spam call protection checked on your phone, notes after calls, and call insights.
It is not on Google Play yet, so you install the APK file: open the download, allow your browser to install unknown apps when
Android asks, then open Git Dailer and tap Set as default. It works without an account.</p>
${GIT_DAILER_NOTE}

<h2>More answers</h2>
<p><a href="/how-to-block-spam-calls-on-android">How to block spam calls on Android</a> · <a href="/faq">Git Dailer FAQ</a></p>`,
  });
}

// ---------------------------------------------------------------- FAQ

// Plain text only: the same strings go into the page and the FAQPage JSON-LD.
export const FAQ: ReadonlyArray<{ q: string; a: string }> = [
  { q: "What is Git Dailer?", a: "Git Dailer is a calm, private phone (dialer) app for Android. It replaces the default phone app with big calling cards, spam call protection checked on your phone, notes and reminders after calls, call insights and an optional AI call assistant." },
  { q: "Who makes Git Dailer?", a: "Git Dailer is made by GIANT ROCK, which also makes PDF Office, Rokvault, Kove and ShubhKaal. See giantrock.org." },
  { q: "Is Git Dailer free?", a: "Yes. Git Dailer is free and has no ads. Only the optional AI call assistant is a paid add-on, in India." },
  { q: "Is Git Dailer on Google Play?", a: "Not yet. Download version 1.3.0 (APK, 49 MB) directly from GIANT ROCK at giantrock.org/dl/git-dailer-1.3.0.apk." },
  { q: "Which devices does Git Dailer work on?", a: "Android phones, plus Wear OS watches for favourites, recents and quick replies." },
  { q: "Does Git Dailer record phone calls?", a: "No. Git Dailer does not record phone calls. Notes after a call are typed or spoken by you." },
  { q: "Can Git Dailer block spam calls?", a: "Yes. You can block, silence or warn by number, prefix, country, or hidden and unknown callers. A spam guard on your phone learns one-ring and telemarketing patterns and shows the reasons on the call screen. You can also import a block list." },
  { q: "How does the shared spam list work?", a: "It is opt-in. A number is listed only after 3 or more different people report it within 30 days." },
  { q: "What does the AI call assistant do?", a: "When you miss a call, an AI assistant answers on your own assistant number, takes a message and agrees a callback time. It is optional, a paid add-on in India, and its call notes are kept for 30 days." },
  { q: "Do my calls and contacts leave my phone?", a: "No. Calls, contacts, call history and notes stay on your phone unless you turn on web call history, which is off by default, keeps 90 days and can be deleted any time. Backups go to your own Google Drive." },
  { q: "Do I need an account?", a: "No. Git Dailer works without an account. Google sign-in is optional and only used for Drive backup, contact export and AI features." },
  { q: "How do I delete my account and data?", a: "Follow the steps at dailer.giantrock.org/delete-account, or write to support@giantrock.org." },
];

const FAQ_PATH = "/faq";
const FAQ_TITLE = "Git Dailer FAQ: free private phone app for Android | GIANT ROCK";
const FAQ_DESC = "Answers about Git Dailer by GIANT ROCK: price, download, Wear OS, spam call blocking, the shared spam list, privacy and the AI call assistant.";

export const faqJsonLd = () => ({
  "@context": "https://schema.org", "@type": "FAQPage", url: ORIGIN + FAQ_PATH,
  mainEntity: FAQ.map(({ q, a }) => ({ "@type": "Question", name: q, acceptedAnswer: { "@type": "Answer", text: a } })),
});

function faqPage(): Response {
  return render({
    path: FAQ_PATH, title: FAQ_TITLE, h1: "Git Dailer FAQ", description: FAQ_DESC, jsonld: [faqJsonLd()],
    body: `${FAQ.map(({ q, a }) => `<h3>${esc(q)}</h3>\n<p>${esc(a)}</p>`).join("\n")}

<h2>Guides</h2>
<ul>
<li><a href="/how-to-block-spam-calls-on-android">How to block spam calls on Android</a></li>
<li><a href="/how-to-change-default-phone-app-android">How to change the default phone app on Android</a></li>
</ul>
<p><a href="${APK}" download>Download Git Dailer 1.3.0 (APK, 49 MB)</a> · <a href="mailto:support@giantrock.org">support@giantrock.org</a></p>`,
  });
}

// ---------------------------------------------------------------- routing + additions to the static files

export const PAGES: ReadonlyArray<{ path: string; title: string; render: () => Response }> = [
  { path: FAQ_PATH, title: "Git Dailer FAQ", render: faqPage },
  { path: SPAM_PATH, title: "How to block spam calls on Android", render: spamPage },
  { path: DEFAULT_PATH, title: "How to change the default phone app on Android", render: defaultPage },
];

export function sitePage(path: string): Response | null {
  const p = path.length > 1 && path.endsWith("/") ? path.slice(0, -1) : path;
  return PAGES.find((x) => x.path === p)?.render() ?? null;
}

export function withSitemapEntries(xml: string): string {
  const add = PAGES.filter((p) => !xml.includes(`<loc>${ORIGIN}${p.path}</loc>`))
    .map((p) => `  <url><loc>${ORIGIN}${p.path}</loc><lastmod>${UPDATED}</lastmod></url>\n`).join("");
  const i = xml.lastIndexOf("</urlset>");
  return add && i >= 0 ? xml.slice(0, i) + add + xml.slice(i) : xml;
}

export function withLlmsPages(txt: string): string {
  const lines = PAGES.filter((p) => !txt.includes(ORIGIN + p.path)).map((p) => `- [${p.title}](${ORIGIN}${p.path})`);
  if (!lines.length) return txt;
  const h = txt.indexOf("## Pages\n");
  if (h < 0) return txt.replace(/\s*$/, "\n\n## Pages\n" + lines.join("\n") + "\n");
  const end = txt.indexOf("\n\n", h);
  const at = end < 0 ? txt.replace(/\s*$/, "").length : end;
  return txt.slice(0, at) + "\n" + lines.join("\n") + txt.slice(at);
}

// Adds FAQ and guide links to the page's footer, just before its Privacy link (home and about both have one).
export function withFooterLinks(html: string): string {
  const f = html.lastIndexOf("<footer");
  if (f < 0) return html;
  const end = html.indexOf("</footer>", f);
  if (end < 0 || html.slice(f, end).includes('href="/faq"')) return html;
  const at = html.indexOf('<a href="/privacy"', f);
  if (at < 0 || at > end) return html;
  const links = `<a href="/faq">FAQ</a><a href="${SPAM_PATH}">Block spam calls</a><a href="${DEFAULT_PATH}">Change default phone app</a>`;
  return html.slice(0, at) + links + html.slice(at);
}

// Static files the Worker passes through with the additions above (needs these paths in run_worker_first).
export const PATCHED: Record<string, (s: string) => string> = {
  "/sitemap.xml": withSitemapEntries,
  "/llms.txt": withLlmsPages,
  "/": withFooterLinks,
  "/about": withFooterLinks,
};
