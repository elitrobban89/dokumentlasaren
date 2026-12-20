/* dokumentlasaren — (c) 2026 Robert Andersson Kopler. Alla rättigheter förbehållna. */
// Uppstartsskärm för Dokumentläsaren: filerna läses, delas i bitar och blir punkter i ett rum
// där det som betyder samma sak ligger nära varandra.
//
// Finns i två exemplar: här, och i CarAdvice som dokumentlasaren-splash.js. WordPress-sidan hämtar
// den från CarAdvice, som alltid är vaken, så att skärmen syns medan den här tjänsten vaknar.
// Splash-vakten i CarAdvice säger till om exemplaren skiljer sig.
(function () {
  'use strict';

  // Siffrorna kommer alltid från Dokumentläsaren, även när filen laddas från CarAdvice.
  var SERVER = new URL(document.currentScript.src).origin;
  if (/caradvice/.test(SERVER)) SERVER = 'https://dokumentlasaren.onrender.com';

  function scen() {
    var filer = [['PDF', '#b5523b', 0], ['TXT', '#2f6f8f', 0.9], ['MD', '#014932', 1.8]].map(function (f) {
      return '<span class="fil" data-s="--f:' + f[1] + ';--d:' + f[2] + 's"><b>' + f[0] + '</b><i></i><i></i><i></i><i></i></span>';
    }).join('');
    // Tre högar av punkter på ett klot, en per ämne. Frågan hamnar i den hög den liknar mest.
    var moln = '', MITT = [[34, -16, 20, '#014932'], [-32, 4, 26, '#c9822a'], [4, 24, -34, '#2f6f8f']];
    MITT.forEach(function (m, k) {
      for (var i = 0; i < 9; i++) {
        var v = i * 2.4, r = 5 + (i * 7) % 17;
        moln += '<span class="punkt" data-s="--f:' + m[3] + ';--d:' + (0.7 + k * 0.3 + i * 0.12).toFixed(2) + 's;transform:translate3d(' + (m[0] + Math.cos(v) * r).toFixed(1) + 'px,' +
          (m[1] + Math.sin(v) * r).toFixed(1) + 'px,' + (m[2] + Math.cos(v * 1.7) * r).toFixed(1) + 'px)"><i></i></span>';
      }
    });
    return filer + '<span class="ljus"></span><span class="rum"><span class="klot">' + moln +
      '<span class="ring r1"></span><span class="ring r2"></span><span class="fraga" data-s="transform:translate3d(30px,-12px,24px)"><i>?</i></span></span></span>';
  }

  var APP = {
    // Sidan laddas bara när någon öppnar eller laddar om den, så skärmen visas varje gång
    // och den ligger kvar tills sidan går att använda: servern sover ibland och behöver upp till en minut.
    vanta: 90000, redo: function () { return !document.getElementById('dl-wrap') || window.dokumentlasarenRedo; },
    id: 'dokumentlasaren', varje: true, namn: 'Dokumentläsaren', under: 'Sök på orden du skriver eller på vad du menar', logga: '📄', adress: SERVER + '/api/system',
    boot: ['ansluter till MongoDB Atlas…', 'läser filerna och delar dem i bitar…', 'lägger bitarna nära dem som liknar dem…'], klart: 'ställ din fråga',
    scen: scen,
    rader: [
      ['☕', 'Java', 'STARTAD', function (i) { return ihop(java(i), i.springBoot && 'Spring Boot ' + esc(i.springBoot)) || 'plattformen startad'; }],
      ['🍃', 'MongoDB Atlas', 'ONLINE', function (i) { return ihop(i.db && '<b>' + esc(i.db.split('-')[0]) + '</b>', 'filerna, bitarna och indexen'); }],
      ['⚡', 'Redis / Valkey', 'CACHE', function (i) { return ihop(i.cache && '<b>' + esc(i.cache) + '</b>', 'träffarna sparas i 10 minuter'); }],
      ['🧠', 'Voyage AI', '', function (i) { return ihop(i.modell && '<b>' + esc(i.modell) + '</b>', i.dimensioner ? tal(i.dimensioner) + ' tal per textbit' : 'gör text till tal'); }],
      ['💬', 'Groq AI', 'SVARAR', function (i) { return ihop(i.svarsmodell && '<b>' + esc(i.svarsmodell.split('/').pop()) + '</b>', 'skriver svaret ur dokumenten'); }],
      ['📄', 'Dokument', 'LIVE', function (i, e) { return i.dokument ? '<b>' + tal(i.dokument * e) + '</b> bilbeskrivningar att söka i' : 'PDF, TXT och Markdown'; }],
      ['✂️', 'Textbitar', 'LIVE', function (i, e) { return i.bitar ? '<b>' + tal(i.bitar * e) + '</b> bitar med varsin vektor' : 'dokumenten delas i bitar'; }],
      ['🔤', 'Samma ord', '', function () { return 'fulltextsökning på svenska'; }],
      ['🧭', 'Samma betydelse', 'REDO', function () { return 'vektorsökning: närmast i rummet vinner'; }]
    ],
    stil: ':host{--bak:radial-gradient(820px 460px at 50% -8%,#ffe3d8,transparent 70%),linear-gradient(180deg,#fff,#fbf7f4);--text:#16211c;--dim:#5b6b63;--stark:#014932;' +
      '--kort:#fff;--kant:#dfe9e4;--skugga:0 1px 2px rgba(1,73,50,.06),0 22px 60px rgba(1,73,50,.16);--logga:linear-gradient(150deg,#0b6b4a,#014932);--scen:linear-gradient(180deg,#fff6f2,#ffe9e1);' +
      '--rad:#f4f8f6;--ikon:#ffefea;--ton:#014932;--bock:#15803d;--pill:#e3eee9;--pilltext:#014932;--fyll:linear-gradient(90deg,#014932,#c9a24a)}' +
      '.fil{position:absolute;left:50%;top:50%;width:54px;height:70px;margin:-35px 0 0 -27px;padding:9px 8px;border-radius:5px;background:#fff;border:1px solid #e2d5cf;box-shadow:0 9px 20px rgba(90,50,30,.18);animation:fil 2.7s linear var(--d) infinite both}' +
      '.fil b{display:block;margin-bottom:7px;padding:1px 0;border-radius:3px;text-align:center;font-size:10px;letter-spacing:.06em;color:#fff;background:var(--f)}.fil i{display:block;height:3px;margin-top:5px;border-radius:2px;background:#d9cfca}.fil i:last-child{width:60%}' +
      '@keyframes fil{0%{opacity:0;transform:translate3d(-230px,8px,-60px) rotateY(58deg)}18%{opacity:1}52%{opacity:1;transform:translate3d(-62px,0,40px) rotateY(16deg)}66%{opacity:0;transform:translate3d(-6px,0,20px) rotateY(0) scaleX(.1)}100%{opacity:0;transform:translate3d(-6px,0,20px) scaleX(.1)}}' +
      '.ljus{position:absolute;left:calc(50% - 8px);top:10%;width:4px;height:80%;border-radius:4px;background:#22c55e;box-shadow:0 0 18px 5px rgba(34,197,94,.45);animation:ljus 1.35s ease-in-out infinite}@keyframes ljus{0%,100%{opacity:.45;transform:scaleY(.82)}50%{opacity:1;transform:scaleY(1)}}' +
      '.rum{position:absolute;left:75%;top:50%;transform-style:preserve-3d;transform:rotateX(-16deg)}.klot{position:absolute;transform-style:preserve-3d;animation:klot 9s linear infinite}@keyframes klot{to{transform:rotateY(360deg)}}' +
      '.punkt,.fraga{position:absolute;transform-style:preserve-3d}.punkt i{display:block;width:9px;height:9px;margin:-4px;border-radius:50%;background:radial-gradient(circle at 35% 30%,#fff,var(--f) 55%);animation:punkt .5s cubic-bezier(.3,1.5,.5,1) var(--d) both,mot 9s linear infinite}@keyframes punkt{from{opacity:0;translate:-90px 0;scale:.2}}@keyframes mot{to{transform:rotateY(-360deg)}}' +
      '.ring{position:absolute;width:126px;height:126px;margin:-63px;border:1px solid rgba(1,73,50,.22);border-radius:50%}.r1{transform:rotateX(90deg)}.r2{transform:rotateY(60deg)}' +
      '.fraga i{font-style:normal;width:20px;height:20px;margin:-10px;border-radius:50%;display:grid;place-items:center;font-size:12px;font-weight:800;color:#3b2600;background:#fbbf24;box-shadow:0 0 0 4px rgba(251,191,36,.3),0 0 20px rgba(251,191,36,.8);animation:mot 9s linear infinite}' +
      '@media (max-width:480px){.klot{scale:.8}}'
  };

  // ── Motorn: lika i databasWebb, dokumentlasaren och fangdjupet-web ──────────────────────
  //
  //   · en gång per flik (sessionStorage), eller vid varje sidladdning om APP.varje är satt. ?splash=1 tvingar fram den, window.visaSplash() också.
  //   · siffrorna och versionerna kommer ur /api/system, alltså ur det som kör. Saknas de visas
  //     raden utan tal, aldrig med påhittade.
  //   · den väntar på svaret, men aldrig längre än MAX_VANTA (APP.vanta). Har appen en APP.redo väntar den
  //     också på att sidan är ifylld, högst REDO_VANTA efter svaret. Esc eller Hoppa över stänger.
  //   · allt ligger i en shadow root, så sidans stilar och splashens inte rör varandra. Stilarna
  //     läggs in som CSSStyleSheet och style-attribut sätts via CSSOM: båda går genom en CSP utan
  //     'unsafe-inline'.
  var RADTID = 270, MAX_VANTA = APP.vanta || 9000, REDO_VANTA = 8000;
  var lugnt = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  var iRam = window.self !== window.top;

  function esc(s) {
    return String(s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; });
  }
  function tal(n) { return Math.round(n).toLocaleString('sv-SE'); }
  function java(i) { return i.java ? '<b>Java ' + esc(String(i.java).split(/[+-]/)[0]) + '</b>' : ''; }
  function ihop() { return Array.prototype.filter.call(arguments, Boolean).join(' · '); }

  var GRUNDSTIL =
    ':host{all:initial}*{box-sizing:border-box}' +
    '.lager{position:fixed;inset:0;z-index:2147483000;display:flex;align-items:' + (iRam ? 'flex-start' : 'center') + ';justify-content:center;padding:52px 14px 18px;overflow:auto;' +
      'background:var(--bak);color:var(--text);font:14px/1.35 var(--font,Inter,system-ui,-apple-system,"Segoe UI",sans-serif);transition:opacity .45s ease,transform .45s ease}' +
    '.lager.ut{opacity:0;transform:scale(1.025);pointer-events:none}' +
    '.kort{position:relative;width:min(480px,100%);padding:20px 20px 15px;border-radius:20px;background:var(--kort);border:1px solid var(--kant);box-shadow:var(--skugga);animation:in .5s cubic-bezier(.22,1,.36,1) both;overflow:hidden}' +
    '@keyframes in{from{opacity:0;transform:perspective(900px) translateY(16px) rotateX(-7deg)}}' +
    '.huvud{display:flex;align-items:center;gap:12px}.logga{flex:none;width:46px;height:46px;border-radius:13px;display:grid;place-items:center;font-size:25px;background:var(--logga);box-shadow:0 6px 16px rgba(0,0,0,.22)}' +
    '.logga img{width:34px;height:34px}h1{margin:0;font-size:19px;line-height:1.2;font-weight:750;letter-spacing:-.01em}.under{font-size:12.5px;color:var(--dim);margin-top:1px}' +
    '.scen{position:relative;height:150px;margin:14px 0 10px;border-radius:14px;overflow:hidden;background:var(--scen);border:1px solid var(--kant);perspective:620px}' +
    '.boot{margin:0 0 8px;padding:6px 11px;border-radius:9px;background:var(--rad);border:1px solid var(--kant);font:12px/1.4 ui-monospace,"Cascadia Code",Consolas,monospace;color:var(--dim)}.boot b{color:var(--ton)}' +
    '.rader{display:grid;grid-template-columns:minmax(0,1fr);gap:4px}.rad{display:flex;align-items:center;gap:11px;padding:5px 10px;border-radius:10px;background:var(--rad);border:1px solid transparent;opacity:0;transform:translateY(7px);transition:opacity .28s,transform .28s,border-color .3s}' +
    '.rad.syns{opacity:1;transform:none}.rad.klar{border-color:var(--kant)}' +
    '.ik{flex:none;width:29px;height:29px;border-radius:8px;display:grid;place-items:center;font-size:15px;background:var(--ikon);filter:grayscale(.7);opacity:.7;transition:filter .4s,opacity .4s}.klar .ik{filter:none;opacity:1}' +
    '.klar .ik span{animation:guppa 2.6s ease-in-out var(--d,0s) infinite}@keyframes guppa{0%,100%{transform:rotate(-6deg)}45%{transform:rotate(7deg) translateY(-2px)}}' +
    '.tx{flex:1;min-width:0}.tx strong{display:flex;align-items:center;gap:7px;font-size:13.5px;font-weight:650}.tx em{display:block;min-height:1.35em;font-style:normal;font-size:12px;color:var(--dim);white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.tx em b{color:var(--stark);font-variant-numeric:tabular-nums}' +
    '.pill{font-size:9px;font-weight:750;letter-spacing:.07em;padding:1px 6px;border-radius:20px;background:var(--pill);color:var(--pilltext)}' +
    '.st{flex:none;width:19px;height:19px;display:grid;place-items:center}.st::before{content:"";box-sizing:border-box;width:13px;height:13px;border-radius:50%;border:2px solid var(--kant);border-top-color:var(--ton);animation:snurr .6s linear infinite}' +
    '.klar .st::before{content:"✓";width:19px;height:19px;border:0;display:grid;place-items:center;background:var(--bock);color:#fff;font:800 11px/1 system-ui;animation:pop .3s cubic-bezier(.22,1.4,.36,1)}' +
    '@keyframes snurr{to{transform:rotate(360deg)}}@keyframes pop{from{transform:scale(.3)}}' +
    '.stapel{height:5px;margin-top:12px;border-radius:5px;background:var(--rad);overflow:hidden}.stapel i{display:block;height:100%;transform:scaleX(0);transform-origin:0 50%;border-radius:5px;background:var(--fyll);transition:transform .3s ease}' +
    '.fot{display:flex;justify-content:space-between;gap:10px;margin-top:8px;font-size:11.5px;color:var(--dim)}.fot b{color:var(--stark)}.fot code{font:11px ui-monospace,Consolas,monospace}' +
    '.hoppa{position:fixed;top:12px;right:14px;z-index:2;padding:6px 14px;border-radius:20px;border:1px solid var(--kant);background:var(--kort);color:var(--text);font-family:inherit;font-size:12.5px;font-weight:600;cursor:pointer}.hoppa:hover,.hoppa:focus-visible{border-color:var(--ton);outline:2px solid var(--ton);outline-offset:1px}' +
    '@media (max-width:480px){.kort{padding:16px 13px 12px;border-radius:17px}.scen{height:122px}.logga{width:40px;height:40px}h1{font-size:17px}}' +
    '@media (prefers-reduced-motion:reduce){*,*::before,*::after{animation-duration:.01ms!important;animation-iteration-count:1!important;animation-delay:0s!important;transition:none!important}}';

  function kor() {
    var vard = document.createElement('div');
    vard.id = 'splash-' + APP.id;
    var rot = vard.attachShadow({ mode: 'open' });
    var stil = new CSSStyleSheet();
    stil.replaceSync(GRUNDSTIL + APP.stil);
    rot.adoptedStyleSheets = [stil];

    var info = {}, slutat = false, stangd = false, start = Date.now();
    rot.innerHTML = '<div class="lager" role="dialog" aria-label="' + esc(APP.namn) + ' startar">' +
      '<button class="hoppa" type="button">Hoppa över</button><div class="kort">' +
      '<div class="huvud"><span class="logga">' + APP.logga + '</span><div><h1>' + esc(APP.namn) + '</h1><div class="under">' + esc(APP.under) + '</div></div></div>' +
      '<div class="scen" aria-hidden="true">' + APP.scen() + '</div>' +
      '<p class="boot"><b>›</b> <span></span></p>' +
      '<div class="rader">' + APP.rader.map(function (r, i) {
        return '<div class="rad" data-s="--d:' + (i * 0.12).toFixed(2) + 's"><span class="ik"><span>' + r[0] + '</span></span><span class="tx"><strong>' + esc(r[1]) +
          (r[2] ? '<span class="pill">' + r[2] + '</span>' : '') + '</strong><em></em></span><span class="st"></span></div>';
      }).join('') + '</div><div class="stapel"><i></i></div>' +
      '<div class="fot"><span>Driftsatt via <b>Render</b> <code></code></span><b class="pct">0 %</b></div></div></div>';
    rot.querySelectorAll('[data-s]').forEach(function (e) { e.style.cssText = e.getAttribute('data-s'); });

    var lager = rot.querySelector('.lager'), kort = rot.querySelector('.kort'), rader = rot.querySelectorAll('.rad');
    var boot = rot.querySelector('.boot span'), fyll = rot.querySelector('.stapel i'), pct = rot.querySelector('.pct');

    function text(i, e) { rader[i].querySelector('em').innerHTML = APP.rader[i][3](info, e); }
    // Talen rullar upp.
    function rulla(i) {
      if (lugnt) { text(i, 1); return; }
      var t0 = performance.now();
      (function steg(nu) {
        if (stangd) return;
        var p = Math.min(1, Math.max(0, (nu - t0) / 650));
        text(i, 1 - Math.pow(1 - p, 3));
        if (p < 1) requestAnimationFrame(steg);
      })(t0);
    }
    function satt(p) { fyll.style.transform = 'scaleX(' + p + ')'; pct.textContent = Math.round(p * 100) + ' %'; }
    // Kortet krymps så att hela ryms i fönstret eller i sin iframe.
    function passa() {
      kort.style.zoom = '';
      var ledig = lager.clientHeight - 70;
      if (ledig > 200 && kort.offsetHeight > ledig) kort.style.zoom = Math.max(0.6, ledig / kort.offsetHeight).toFixed(3);
    }

    function stang() {
      if (stangd) return;
      stangd = true;
      window.removeEventListener('keydown', tangent);
      window.removeEventListener('resize', passa);
      lager.classList.add('ut');
      setTimeout(function () { vard.remove(); }, lugnt ? 0 : 460);
    }
    function tangent(e) { if (e.key === 'Escape') stang(); }
    rot.querySelector('.hoppa').addEventListener('click', stang);
    window.addEventListener('keydown', tangent);
    window.addEventListener('resize', passa);

    document.body.appendChild(vard);
    passa();

    var klara = 0, svarat = 0;         // svarat = tiden då servern svarade
    // En rad får sin bock först när servern har svarat: en sovande databas är inte ONLINE.
    function bocka(i) { rader[i].classList.add('klar'); rulla(i); }
    function slut() {
      if (slutat || stangd || klara < rader.length || !(svarat || Date.now() - start > MAX_VANTA)) return;
      if (svarat && APP.redo && !APP.redo() && Date.now() - svarat < REDO_VANTA) { setTimeout(slut, 150); return; }
      slutat = true;
      if (svarat) satt(1);
      boot.textContent = svarat ? APP.klart : 'servern vaknar, det tar en stund till…';
      // Utan animationer (Windows: Animeringseffekter av) kommer allt på en gång. Låt det hinna läsas.
      setTimeout(stang, lugnt ? 2500 : 750);
    }
    // Svarar servern med fel medan den vaknar frågar vi igen, så länge det finns tid kvar.
    function fraga() {
      return fetch(APP.adress, { cache: 'no-store' }).then(function (r) { if (!r.ok) throw 0; return r.json(); }).catch(function () {
        if (stangd || Date.now() - start + 3000 > MAX_VANTA) return {};
        return new Promise(function (vidare) { setTimeout(vidare, 3000); }).then(fraga);
      });
    }
    // Stapeln kryper framåt medan servern vaknar, så att det syns att något händer.
    var kryp = setInterval(function () {
      if (stangd || svarat) { clearInterval(kryp); return; }
      if (klara === rader.length) satt(0.5 + 0.4 * (1 - Math.exp((start - Date.now()) / 25000)));
    }, 1000);
    fraga().then(function (d) {
        info = d || {};
        svarat = Date.now();
        if (info.deployCommit) rot.querySelector('.fot code').textContent = 'main · ' + info.deployCommit;
        for (var i = 0; i < klara; i++) bocka(i);
        satt(0.92 * klara / rader.length);
        slut();
      });
    setTimeout(slut, MAX_VANTA + 50);

    rader.forEach(function (rad, i) {
      setTimeout(function () {
        if (stangd) return;
        rad.classList.add('syns');
        text(i, 0);
        boot.textContent = APP.boot[Math.floor(i / rader.length * APP.boot.length)];
      }, lugnt ? 0 : 250 + i * RADTID);
      setTimeout(function () {
        if (stangd) return;
        klara++;
        if (svarat) bocka(i);
        satt((svarat ? 0.92 : 0.5) * klara / rader.length);
        if (klara === rader.length && !svarat) boot.textContent = MAX_VANTA > 9000 ? 'servern vaknar, det kan ta upp till en minut…' : 'servern vaknar…';
        slut();
      }, lugnt ? 10 : 250 + i * RADTID + 330);
    });
  }

  window.visaSplash = kor;
  var NYCKEL = 'splash_' + APP.id + '_v1', sedd = false;
  try { sedd = !!sessionStorage.getItem(NYCKEL); sessionStorage.setItem(NYCKEL, '1'); } catch (e) { /* lagringen avstängd: visa den */ }
  var tvinga = /[?&]splash=1/.test(location.search);
  // Äldre webbläsare utan adoptedStyleSheets får appen direkt, utan uppstartsskärm.
  var kan = 'adoptedStyleSheets' in Document.prototype && 'replaceSync' in CSSStyleSheet.prototype;
  if (kan && (tvinga || APP.varje || !sedd)) {
    if (document.body) kor(); else document.addEventListener('DOMContentLoaded', kor);
  }
})();
