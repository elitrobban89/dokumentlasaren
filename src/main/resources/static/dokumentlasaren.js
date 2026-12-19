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
  async function getJson(path, options = {}) {
    pending++;
    const slow = setTimeout(() => setStatus("Servern vaknar efter en paus. Första svaret kan ta upp till en minut."), 3000);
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

      card.append(head, meter,
          type === "text" ? highlighted(clean(hit.snippet), result.query) : make("p", "dl-snippet", clean(hit.snippet)));
      target.append(card);
    }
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
    try {
      const body = await getJson("/api/search?q=" + encodeURIComponent(q));
      showResult("text", body.text);
      showResult("vektor", body.vektor);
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

  refresh();
})();
