declare const process: any;
import { DEFAULT_ANSWER, FAQ, ORIGIN, PAGES, SPAM_ANSWER, sitePage, withFooterLinks, withLlmsPages, withSitemapEntries } from "../src/site";
const assert = (c: boolean, m: string) => { if (!c) { console.error("FAIL", m); process.exit(1); } };
const words = (s: string) => s.trim().split(/\s+/).length;
const unesc = (s: string) => s.replace(/&#39;/g, "'").replace(/&quot;/g, '"').replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&amp;/g, "&");

async function main() {
  for (const [name, a] of [["spam", SPAM_ANSWER], ["default", DEFAULT_ANSWER]] as const) {
    const n = words(a);
    console.log(`direct answer ${name}: ${n} words`);
    assert(n >= 40 && n <= 60, `${name} answer is 40-60 words`);
  }
  for (const p of PAGES) {
    const r = sitePage(p.path)!;
    assert(r !== null && r.status === 200, `${p.path} returns 200`);
    const html = await r.text();
    assert(html.includes(`<link rel="canonical" href="${ORIGIN}${p.path}">`), `${p.path} canonical`);
    assert(html.includes('property="og:title"') && html.includes('name="description"'), `${p.path} og + description`);
    assert(!/noindex/.test(html), `${p.path} indexable`);
    assert(!/play\.google\.com/i.test(html), `${p.path} has no Google Play link`);
    assert(!/\bbest\b|#1\b|\bratings?\b|\busers\b/i.test(html), `${p.path} makes no best/#1/rating claims`);
    assert(html.includes("GIANT ROCK"), `${p.path} names GIANT ROCK`);
    for (const m of html.matchAll(/<script type="application\/ld\+json">(.*?)<\/script>/g)) JSON.parse(m[1]);
  }
  assert(sitePage("/faq/") !== null && sitePage("/nope") === null, "trailing slash and unknown paths");
  for (const p of PAGES.filter((x) => x.path !== "/faq")) {
    const html = await sitePage(p.path)!.text();
    const first = html.match(/<div class="summary"><p[^>]*>(.*?)<\/p>/)![1];
    assert(words(unesc(first)) >= 40 && words(unesc(first)) <= 60, `${p.path} starts with the direct answer`);
    assert(html.indexOf("1909") < 0 || html.indexOf("1909") < html.indexOf("Git Dailer is one"), `${p.path} free steps first`);
  }

  // FAQ: FAQPage JSON-LD, and the visible Q&A match it exactly.
  const faq = await sitePage("/faq")!.text();
  const blocks = [...faq.matchAll(/<script type="application\/ld\+json">(.*?)<\/script>/g)].map((m) => JSON.parse(m[1]));
  const fp = blocks.find((b) => b["@type"] === "FAQPage");
  assert(!!fp && fp.mainEntity.length === FAQ.length, "FAQPage JSON-LD present");
  const shown = [...faq.matchAll(/<h3>(.*?)<\/h3>\n<p>(.*?)<\/p>/g)].map((m) => ({ q: unesc(m[1]), a: unesc(m[2]) }));
  assert(shown.length === fp.mainEntity.length, "same number of visible questions");
  fp.mainEntity.forEach((e: any, i: number) => {
    assert(e["@type"] === "Question" && e.name === shown[i].q && e.acceptedAnswer.text === shown[i].a, `FAQ ${i} matches`);
  });

  // Sitemap, llms.txt and footers (samples shaped like the live static files).
  const sitemap = `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n  <url><loc>${ORIGIN}/</loc></url>\n</urlset>\n`;
  const sm = withSitemapEntries(sitemap);
  for (const p of PAGES) assert(sm.includes(`<loc>${ORIGIN}${p.path}</loc>`), `sitemap has ${p.path}`);
  assert(sm.trimEnd().endsWith("</urlset>") && withSitemapEntries(sm) === sm, "sitemap valid and idempotent");
  const llms = `# Git Dailer\n\n## Pages\n- [Home](${ORIGIN}/)\n- [About](${ORIGIN}/about)\n\n## Maker\n- GIANT ROCK\n`;
  const lt = withLlmsPages(llms);
  for (const p of PAGES) assert(lt.includes(`(${ORIGIN}${p.path})`), `llms.txt has ${p.path}`);
  assert(lt.indexOf("/faq") < lt.indexOf("## Maker") && withLlmsPages(lt) === lt, "llms.txt links in Pages, idempotent");
  const home = `<main></main>\n<footer>\n  <div class="wrap">\n    <span>© 2026 GIANT ROCK</span>\n    <nav><a href="/about">About</a><a href="/privacy">Privacy</a></nav>\n  </div>\n</footer>`;
  const about = `<footer><a href="/">Home</a><a href="/privacy">Privacy</a>© 2026 GIANT ROCK</footer>`;
  for (const h of [home, about]) {
    const out = withFooterLinks(h);
    assert(out.includes('<a href="/faq">FAQ</a>') && out.includes("/how-to-block-spam-calls-on-android"), "footer links added");
    assert(withFooterLinks(out) === out, "footer idempotent");
  }
  console.log("site tests OK");
}
main().catch((e) => { console.error(e); process.exit(1); });
