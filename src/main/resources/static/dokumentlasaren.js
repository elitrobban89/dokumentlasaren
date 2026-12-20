// Dokumentläsaren: koden för sidan. Laddas från Render både av index.html, admin.html och
// WordPress-snippeten på elitrobban.se, så en ändring här syns överallt utan att klistra om.
(() => {
  // API:t ligger på samma server som den här filen laddades från
  const API = window.DOKUMENTLASAREN_API || new URL(document.currentScript.src).origin;

  // Ett slumpat id per webbläsare, så att historiken blir besökarens egen
  let visitorId = localStorage.getItem("dokumentlasaren-id");
  if (!visitorId) {
    visitorId = crypto.randomUUID();
    localStorage.setItem("dokumentlasaren-id", visitorId);
  }

  const el = id => document.getElementById("dl-" + id);
  if (!el("wrap")) return; // Sidan saknar markupen

  // Uppstartsskärmen, vid varje sidladdning. WordPress-sidan har den redan från CarAdvice (visaSplash finns då).
  // Vaknade servern så sent att besökaren redan skriver ska ingen skärm lägga sig över sökrutan.
  if (!el("upload-form") && !window.visaSplash && !el("query").value && document.activeElement !== el("query")) {
    const splash = document.createElement("script");
    splash.src = new URL("splash.js", document.currentScript.src).href;
    document.head.append(splash);
  }

  const number = new Intl.NumberFormat("sv-SE");
  const decimals = n => new Intl.NumberFormat("sv-SE", { minimumFractionDigits: n, maximumFractionDigits: n });

  // textContent, aldrig innerHTML: filerna kan innehålla vad som helst
  function make(tag, cls, text) {
    const node = document.createElement(tag);
    if (cls) node.className = cls;
    if (text !== undefined) node.textContent = text;
    return node;
  }

  // Render somnar efter en stunds tystnad. Tar svaret mer än 3 s visas varför.
  let pending = 0;
  async function getJson(path, options = {}, quiet = false) {
    pending++;
    const slow = setTimeout(() => quiet || setStatus("Servern vaknar efter en paus. Första svaret kan ta upp till en minut."), 3000);
    try {
      const response = await fetch(API + path, {
        ...options,
        headers: { "X-Visitor-Id": visitorId, ...(options.headers || {}) }
      });
      const body = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(body.error || "Fel " + response.status);
      return body;
    } finally {
      clearTimeout(slow);
      if (--pending === 0) setStatus("");
    }
  }

  function setStatus(text) {
    if (el("status")) el("status").textContent = text;
  }

  function typeBadge(fileName) {
    const ext = (fileName || "").split(".").pop().toLowerCase();
    return make("span", "dl-type" + (ext === "pdf" ? " dl-pdf" : ""), ext.toUpperCase());
  }

  // Rubriktecken från Markdown (# och ##) är brus i ett utdrag
  const clean = text => (text || "").replace(/(^|\s)#{1,6}\s+/g, "$1");

  // Markerar hela ord som börjar med något av frågans ord (3 tecken eller fler), t.ex.
  // "familj" -> "familjebilen", ungefär som fulltextsökningen själv böjer orden. Utan innerHTML.
  function highlighted(text, query) {
    const p = make("p", "dl-snippet");
    const words = query.toLowerCase().split(/[^\p{L}\p{N}]+/u).filter(w => w.length >= 3);
    if (words.length === 0) { p.textContent = text; return p; }
    const escaped = words.map(w => w.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"));
    const pattern = new RegExp("((?<![\\p{L}\\p{N}])(?:" + escaped.join("|") + ")[\\p{L}\\p{N}]*)", "giu");
    // split med en fångstgrupp: udda platser är träffarna
    text.split(pattern).forEach((part, i) => {
      if (part) p.append(i % 2 === 1 ? make("mark", undefined, part) : document.createTextNode(part));
    });
    return p;
  }

  function skeleton(target) {
    target.replaceChildren(make("div", "dl-skeleton"), make("div", "dl-skeleton"), make("div", "dl-skeleton"));
  }

  function setPill(type, result) {
    const pill = el(type + "-pill");
    if (!pill) return;
    if (!result || result.error) { pill.hidden = true; return; }
    pill.hidden = false;
    if (result.cache === "HIT") {
      const s = result.ttlSeconds || 0;
      pill.textContent = "⚡ Från cache · " + Math.floor(s / 60) + ":" + String(s % 60).padStart(2, "0") + " kvar";
      pill.className = "dl-pill dl-hit-pill";
      pill.title = "Svaret kom från Redis. Atlas och Voyage AI behövde inte frågas.";
    } else {
      pill.textContent = "Hämtat från Atlas";
      pill.className = "dl-pill";
      pill.title = "Svaret söktes fram nu och sparas i Redis i 10 minuter.";
    }
  }

  function showResult(type, result) {
    const target = el(type + "-result");
    setPill(type, result);
    target.replaceChildren();
    if (result.error) { target.append(make("p", "dl-error", result.error)); return; }
    if (result.hits.length === 0) {
      target.append(make("p", "dl-empty", type === "text"
          ? "Inget dokument innehåller orden i frågan. Prova sökningen på betydelse bredvid."
          : "Inga träffar."));
      return;
    }

    // Vektorlikheten är redan 0–1. Fulltextpoängen har inget tak, så den visas mot bästa träffen.
    const top = Math.max(...result.hits.map(h => h.score));
    for (const hit of result.hits) {
      const card = make("article", "dl-hit");

      const head = make("div", "dl-hit-head");
      head.append(make("span", "dl-rank", String(hit.rank)), typeBadge(hit.file), make("span", "dl-file", hit.file || "(okänd fil)"));
      if (hit.chunkIndex !== null) head.append(make("span", "dl-chunk", "bit " + (hit.chunkIndex + 1)));

      const share = type === "vektor" ? hit.score : (top > 0 ? hit.score / top : 0);
      const meter = make("div", "dl-meter");
      const track = make("div", "dl-meter-track");
      const fill = make("div", "dl-meter-fill");
      fill.style.width = Math.round(Math.max(0, Math.min(1, share)) * 100) + "%";
      track.append(fill);
      const value = type === "vektor"
          ? "likhet " + decimals(3).format(hit.score)
          : "poäng " + decimals(2).format(hit.score);
      meter.title = type === "vektor"
          ? "Hur nära frågan stycket ligger i betydelse, från 0 till 1"
          : "Hur väl orden matchar (textScore). Stapeln visas mot bästa träffen.";
      meter.append(track, make("span", "dl-meter-value", value));

      const body = full => {
        const text = clean(full ? hit.text : hit.snippet);
        return type === "text" ? highlighted(text, result.query) : make("p", "dl-snippet", text);
      };
      let shown = body(false);
      card.append(head, meter, shown);
      if (hit.text && hit.snippet.endsWith("...")) {
        const more = make("button", "dl-more", "Visa mer");
        more.type = "button";
        more.setAttribute("aria-expanded", "false");
        more.addEventListener("click", () => {
          const open = more.getAttribute("aria-expanded") !== "true";
          const next = body(open);
          next.classList.toggle("dl-full", open);
          shown.replaceWith(next);
          shown = next;
          more.setAttribute("aria-expanded", String(open));
          more.textContent = open ? "Visa mindre" : "Visa mer";
        });
        card.append(more);
      }
      target.append(card);
    }
  }

  // AI-svaret. Rutan och dess stil skapas här, så att WordPress-blocket inte behöver klistras in igen.
  document.head.append(make("style", undefined, `
    #dl-wrap .dl-panel.dl-answer { margin-top: 1.25rem; border-color: #bcd6ca; background: linear-gradient(180deg, #f4faf7, #fff 9rem); }
    #dl-wrap .dl-panel.dl-answer[hidden] { display: none; }
    #dl-wrap .dl-answer-text { max-width: 72ch; font-size: 1rem; line-height: 1.65; }
    #dl-wrap .dl-answer-text > * + * { margin-top: .8rem; }
    #dl-wrap .dl-answer-text ul { list-style: disc; padding-left: 1.3rem; }
    #dl-wrap .dl-answer-text li + li { margin-top: .35rem; }
    #dl-wrap .dl-cite { display: inline-block; min-width: 1.6em; margin: 0 .1em; padding: 0 .3em; border-radius: 5px; text-align: center;
      background: var(--dl-green-soft); color: var(--dl-green); font-size: .72em; font-weight: 700; line-height: 1.6; vertical-align: .15em; cursor: help; }
    #dl-wrap .dl-sources { display: flex; flex-wrap: wrap; gap: .5rem; margin-top: 1.1rem; }
    #dl-wrap .dl-sources .dl-cite { vertical-align: 0; cursor: default; }
    #dl-wrap .dl-answer-note { margin-top: .9rem; font-size: .8rem; color: var(--dl-muted); }
    #dl-wrap .dl-answer .dl-skeleton { height: 16px; margin-bottom: .7rem; }
    #dl-wrap .dl-answer .dl-skeleton:last-child { width: 60%; }
    #dl-wrap .dl-more { margin: .35rem 0 0 32px; padding: .15rem 0; border: 0; background: none; color: var(--dl-green);
      font-size: .85rem; font-weight: 600; text-decoration: underline; text-underline-offset: 3px; cursor: pointer; }
    #dl-wrap .dl-snippet.dl-full { white-space: pre-line; }
    #dl-wrap .dl-ai, #dl-wrap .dl-pill.dl-ai { display: inline-flex; align-items: center; gap: .45rem; background: var(--dl-green); color: #fff; }
    #dl-wrap .dl-pill.dl-ai[hidden] { display: none; }
    #dl-wrap .dl-ai::before { content: ""; width: 8px; height: 8px; border-radius: 50%; background: #4ade80; }
    #dl-wrap .dl-hero .dl-ai { margin-bottom: .8rem; padding: .3rem .8rem; border-radius: 999px; font-size: .8rem; font-weight: 600; }
    #dl-wrap .dl-hero .dl-ai::before, #dl-wrap .dl-ai.dl-writing::before { animation: dl-pulse 1.6s ease-out infinite; }
    @keyframes dl-pulse { from { box-shadow: 0 0 0 0 rgba(74,222,128,.7); } to { box-shadow: 0 0 0 8px rgba(74,222,128,0); } }
    @media (prefers-reduced-motion: reduce) { #dl-wrap .dl-ai::before { animation: none !important; } }`));

  const shortModel = model => model.split("/").pop();

  // Badgen överst visas bara när servern har en nyckel till Groq
  async function showAiBadge() {
    try {
      const { svarsmodell } = await getJson("/api/system", {}, true);
      if (!svarsmodell) return;
      const badge = make("span", "dl-ai", "Groq AI svarar");
      badge.title = "Svaren skrivs av " + shortModel(svarsmodell) + " via Groq, utifrån dokumenten";
      el("wrap").querySelector(".dl-hero").prepend(badge);
    } catch (e) {
      // Utan badge fungerar sidan som vanligt, och refresh() säger till om servern inte svarar
    }
  }

  let answerBox;
  function answerPanel() {
    if (answerBox) return answerBox;
    const panel = make("section", "dl-panel dl-answer");
    panel.setAttribute("aria-labelledby", "dl-answer-title");
    const head = make("div", "dl-panel-head");
    const icon = make("span", "dl-icon", "💬");
    icon.setAttribute("aria-hidden", "true");
    const titles = make("div");
    const title = make("h3", undefined, "Svar på din fråga");
    title.id = "dl-answer-title";
    titles.append(title, make("p", undefined, "Skrivet av AI utifrån dokumenten"));
    const badge = make("span", "dl-pill dl-ai");
    head.append(icon, titles, badge);
    const content = make("div");
    content.setAttribute("aria-live", "polite");
    panel.append(head, content);
    el("wrap").querySelector(".dl-grid").before(panel);
    return answerBox = { panel, content, badge };
  }

  // **fetstil**, *kursiv* och källnummer som [1] eller [1, 2]. Allt blir textnoder, aldrig HTML.
  function inline(node, text, sources) {
    for (const part of text.split(/(\*\*[^*]+\*\*|\*[^*\s][^*]*\*|[[【]\d+(?:\s*,\s*\d+)*[\]】])/)) {
      if (!part) continue;
      if (part.startsWith("**") && part.length > 4) { node.append(make("strong", undefined, part.slice(2, -2))); continue; }
      if (/^\*.+\*$/.test(part)) { node.append(make("em", undefined, part.slice(1, -1))); continue; }
      if (!/^[[【]\d/.test(part)) { node.append(part); continue; }
      for (const n of part.match(/\d+/g)) {
        const source = sources.find(s => s.number === Number(n));
        if (!source) continue; // Ett nummer som inte finns säger ingenting
        const cite = make("span", "dl-cite", n);
        cite.title = "Källa " + n + ": " + source.file;
        node.append(cite);
      }
    }
    return node;
  }

  function showAnswer(answer) {
    const { panel, content, badge } = answerPanel();
    panel.hidden = !answer.available;
    content.replaceChildren();
    if (!answer.available) return;
    badge.hidden = Boolean(answer.error);
    badge.classList.remove("dl-writing");
    badge.textContent = "Groq AI har svarat";
    if (answer.error) { content.append(make("p", "dl-empty", answer.error)); return; }

    const text = make("div", "dl-answer-text");
    let list = null, paragraph = null;
    for (const line of answer.text.split("\n").map(l => l.trim())) {
      const item = line.match(/^(?:[-*•]|\d+\.)\s+(.*)/);
      if (!line) { paragraph = null; }
      else if (item) {
        if (!list) text.append(list = make("ul"));
        paragraph = null;
        list.append(inline(make("li"), item[1], answer.sources));
      } else {
        list = null;
        if (paragraph) paragraph.append(" "); else text.append(paragraph = make("p"));
        inline(paragraph, line.replace(/^#{1,6}\s+/, ""), answer.sources);
      }
    }

    // Bara källorna som svaret hänvisar till
    const used = new Set([...text.querySelectorAll(".dl-cite")].map(c => Number(c.textContent)));
    const sources = make("div", "dl-sources");
    for (const source of answer.sources.filter(s => used.has(s.number))) {
      const doc = make("span", "dl-doc");
      doc.append(make("span", "dl-cite", String(source.number)), typeBadge(source.file), make("span", undefined, source.file));
      sources.append(doc);
    }
    content.append(text, sources, make("p", "dl-answer-note",
        "Skrivet av " + shortModel(answer.model) + " via Groq" + (answer.cache === "HIT" ? ", sparat från en tidigare fråga" : "")
        + ". AI kan göra fel, så kontrollera viktiga uppgifter i källorna."));
  }

  let answerNumber = 0;
  async function askForAnswer(q) {
    const mine = ++answerNumber;
    const { panel, content, badge } = answerPanel();
    panel.hidden = false;
    badge.hidden = false;
    badge.classList.add("dl-writing");
    badge.textContent = "Groq AI svarar…";
    skeleton(content);
    let answer;
    try {
      answer = await getJson("/api/answer?q=" + encodeURIComponent(q), {}, true);
    } catch (e) {
      answer = { available: true, error: "Inget AI-svar: " + e.message };
    }
    if (mine === answerNumber) showAnswer(answer);
  }

  async function refresh() {
    try {
      const [history, stats, docs] = await Promise.all([
        getJson("/api/history"), getJson("/api/stats"), getJson("/api/documents")
      ]);

      el("history").replaceChildren(...(history.length
          ? history.map(q => {
              const li = make("li");
              const chip = make("button", "dl-chip", q);
              chip.type = "button";
              chip.addEventListener("click", () => search(q));
              li.append(chip);
              return li;
            })
          : [make("li", "dl-empty", "Inga frågor än.")]));

      const answered = stats.cacheHit + stats.cacheMiss;
      setText("stat-searches", number.format(stats.searches));
      setText("stat-hitrate", answered ? Math.round(100 * stats.cacheHit / answered) + " %" : "–");
      setText("stat-hitnote", answered ? number.format(stats.cacheHit) + " av " + number.format(answered) + " sökningar" : "Redis, 10 minuter");
      setText("stat-docs", number.format(stats.documents));
      setText("stat-chunks", number.format(stats.chunks));

      el("documents").replaceChildren(...docs.map(d => {
        const li = make("li", "dl-doc");
        li.title = number.format(d.characters) + " tecken";
        li.append(typeBadge(d.fileName), make("span", undefined, d.fileName));
        return li;
      }));
    } catch (e) {
      setStatus("Kunde inte nå servern: " + e.message);
    }
  }

  function setText(id, text) {
    if (el(id)) el(id).textContent = text;
  }

  async function search(q) {
    q = q.trim();
    if (!q) return;
    el("query").value = q;
    const button = el("submit");
    if (button) button.disabled = true;
    skeleton(el("text-result"));
    skeleton(el("vektor-result"));
    answerNumber++; // Kommer svaret på förra frågan nu ska det inte visas
    if (answerBox) answerBox.panel.hidden = true;
    try {
      const body = await getJson("/api/search?q=" + encodeURIComponent(q));
      showResult("text", body.text);
      showResult("vektor", body.vektor);
      askForAnswer(q);
    } catch (e) {
      for (const type of ["text", "vektor"]) {
        setPill(type, null);
        el(type + "-result").replaceChildren(make("p", "dl-error", e.message));
      }
    } finally {
      if (button) button.disabled = false;
    }
    refresh();
  }

  el("search-form").addEventListener("submit", event => {
    event.preventDefault();
    search(el("query").value);
  });

  for (const chip of document.querySelectorAll("#dl-wrap .dl-examples .dl-chip")) {
    chip.addEventListener("click", () => search(chip.dataset.q));
  }

  // Uppladdningen finns bara på adminsidan (admin.html), inte på elitrobban.se
  el("upload-form")?.addEventListener("submit", async event => {
    event.preventDefault();
    const data = new FormData();
    for (const file of el("files").files) data.append("files", file);
    el("upload-result").replaceChildren(make("li", "dl-muted", "Laddar upp…"));
    try {
      const results = await getJson("/api/admin/import", {
        method: "POST", body: data, headers: { "X-Admin-Key": el("admin-key").value }
      });
      el("upload-result").replaceChildren(...results.map(r =>
          make("li", undefined, r.fileName + ": " + r.status + (r.chunks ? " (" + r.chunks + " bitar)" : "") + ". " + r.message)));
    } catch (e) {
      el("upload-result").replaceChildren(make("li", "dl-error", e.message));
    }
    refresh();
  });

  // Uppstartsskärmen ligger kvar tills sidan är ifylld (APP.redo i splash.js)
  Promise.all([showAiBadge(), refresh()]).then(() => { window.dokumentlasarenRedo = true; });
})();
