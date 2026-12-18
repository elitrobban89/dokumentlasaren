// Dokumentläsaren: koden för sidan. Laddas från Render både av index.html och av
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

  function make(tag, text, cls) {
    const node = document.createElement(tag);
    if (text !== undefined) node.textContent = text; // textContent, aldrig innerHTML: filerna kan innehålla vad som helst
    if (cls) node.className = cls;
    return node;
  }

  async function getJson(path, options = {}) {
    const response = await fetch(API + path, {
      ...options,
      headers: { "X-Visitor-Id": visitorId, ...(options.headers || {}) }
    });
    const body = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(body.error || "Fel " + response.status);
    return body;
  }

  function showResult(target, result) {
    target.replaceChildren();
    target.classList.remove("dl-muted");
    if (result.error) { target.append(make("p", result.error, "dl-error")); return; }
    const info = result.cache === "HIT"
        ? "HIT: från Redis-cachen, " + result.ttlSeconds + " s kvar"
        : "MISS: hämtat från Atlas, sparat i 10 min";
    target.append(make("span", info, "dl-badge dl-" + result.cache));
    if (result.hits.length === 0) { target.append(make("p", "Inga träffar.", "dl-muted")); return; }
    for (const hit of result.hits) {
      const div = make("div", undefined, "dl-hit");
      const where = hit.chunkIndex === null ? "" : ", bit " + hit.chunkIndex;
      const score = result.type === "text" ? "poäng " + hit.score.toFixed(2) : "likhet " + hit.score.toFixed(3);
      div.append(make("strong", hit.rank + ". " + hit.file), make("small", where + " (" + score + ")"),
          make("div", hit.snippet));
      target.append(div);
    }
  }

  async function refresh() {
    try {
      const history = await getJson("/api/history");
      el("history").replaceChildren(...history.map(q => make("li", q)));

      const s = await getJson("/api/stats");
      el("stats").replaceChildren(
          make("div", "Frågor: " + s.searches),
          make("div", "HIT: " + s.cacheHit + ", MISS: " + s.cacheMiss),
          make("div", s.documents + " dokument i " + s.chunks + " bitar"));

      const docs = await getJson("/api/documents");
      el("documents").replaceChildren(...docs.map(d => make("li", d.fileName + " (" + d.characters + " tecken)")));
    } catch (e) {
      el("stats").replaceChildren(make("p", "Kunde inte nå servern: " + e.message, "dl-error"));
    }
  }

  el("search-form").addEventListener("submit", async event => {
    event.preventDefault();
    const q = el("query").value.trim();
    if (!q) return;
    for (const id of ["text-result", "vektor-result"]) el(id).replaceChildren(make("p", "Söker…", "dl-muted"));
    try {
      const body = await getJson("/api/search?q=" + encodeURIComponent(q));
      showResult(el("text-result"), body.text);
      showResult(el("vektor-result"), body.vektor);
    } catch (e) {
      for (const id of ["text-result", "vektor-result"]) el(id).replaceChildren(make("p", e.message, "dl-error"));
    }
    refresh();
  });

  // Uppladdningen finns bara på adminsidan (admin.html), inte på elitrobban.se
  el("upload-form")?.addEventListener("submit", async event => {
    event.preventDefault();
    const data = new FormData();
    for (const file of el("files").files) data.append("files", file);
    el("upload-result").replaceChildren(make("li", "Laddar upp…", "dl-muted"));
    try {
      const results = await getJson("/api/admin/import", {
        method: "POST", body: data, headers: { "X-Admin-Key": el("admin-key").value }
      });
      el("upload-result").replaceChildren(...results.map(r =>
          make("li", r.fileName + ": " + r.status + (r.chunks ? " (" + r.chunks + " bitar)" : "") + ". " + r.message)));
    } catch (e) {
      el("upload-result").replaceChildren(make("li", e.message, "dl-error"));
    }
    refresh();
  });

  refresh();
})();
