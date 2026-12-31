(function () {
  'use strict';
  const $ = s => document.querySelector(s), P = Tile.P, N = window.N || null;
  const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const nat = (f, ...a) => { try { if (N && N[f]) return N[f](...a); } catch (e) { console.error(f, e); } };
  const fmt = (d, o) => C.dt(d).toLocaleDateString('tr-TR', o);
  const num = n => n.toLocaleString('tr-TR');
  const g = Tile.glyph, IX = '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2.600" stroke-linecap="round" aria-hidden="true"><path d="M5 5l14 14M19 5L5 19"/></svg>';
  const GO = '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2.600" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 5l7 7-7 7"/></svg>';
  const XB = `<button class="x" data-a="close" aria-label="Kapat">${IX}</button>`;
  let S, tab = 'bugun', sel, filter = 'hep', calOff = 0, lastStats, popId = null, booted = false;

  /* ---------- kayıt ---------- */
  let wT;
  const save = () => {
    const j = JSON.stringify(S);
    if (N) nat('save', j); else try { localStorage.setItem('mucize', j); } catch (e) { }
    clearTimeout(wT); wT = setTimeout(push, 250);
  };
  const push = () => { if (!S.on) return; nat('sync', JSON.stringify(C.alarms())); nat('widget', JSON.stringify(C.widget())); };
  const isDark = () => S.set.theme === 'dark' || (S.set.theme === 'auto' && (N ? !!nat('night') : matchMedia('(prefers-color-scheme: dark)').matches));
  function theme() {
    const r = document.documentElement, d = isDark(); d ? r.setAttribute('data-dark', '') : r.removeAttribute('data-dark'); r.dataset.color = S.set.color;
    const st = $('#pt') || document.head.appendChild(Object.assign(document.createElement('style'), { id: 'pt' }));
    st.textContent = `.bgp{background-image:url("${Tile.pattern(getComputedStyle(r).getPropertyValue('--pat').trim())}")}`;
    nat('bars', d);
  }

  /* ---------- ses ve titreşim ---------- */
  let ac; const SC = [0, 2, 4, 7, 9, 12, 14, 16, 19, 21, 24];
  function ting(i, v, when) {
    if (!S.set.sound) return;
    try {
      ac = ac || new (window.AudioContext || window.webkitAudioContext)(); if (ac.state === 'suspended') ac.resume();
      const t = ac.currentTime + (when || 0), f = 523.25 * Math.pow(2, SC[Math.min(i, 10)] / 12);
      [[1, .5, .9], [2.76, .22, .45], [5.4, .1, .22]].forEach(([m, a, l]) => { const o = ac.createOscillator(), G = ac.createGain(); o.frequency.value = f * m; G.gain.setValueAtTime(0, t); G.gain.linearRampToValueAtTime(a * (v || .3), t + .005); G.gain.exponentialRampToValueAtTime(.0001, t + l); o.connect(G).connect(ac.destination); o.start(t); o.stop(t + l + .05); });
    } catch (e) { }
  }
  const chord = (a, gap) => a.forEach((n, i) => ting(n, .28, i * (gap || .09)));
  const buzz = k => { if (S.set.vib) { if (N) nat('vib', k); else if (navigator.vibrate) navigator.vibrate(k === 'big' ? [30, 60, 30, 60, 90] : 14); } };

  /* ---------- yağan yapraklar ---------- */
  let parts = [], raf;
  function rain(colors, n) {
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const c = $('#fx'), W = innerWidth, H = innerHeight, dp = Math.min(2, devicePixelRatio || 1), x = c.getContext('2d'); c.width = W * dp; c.height = H * dp; x.scale(dp, dp); const pth = new Path2D(Tile.petal(0, -9, 9, 5));
    for (let i = 0; i < n; i++) parts.push({ x: Math.random() * W, y: -20 - Math.random() * H * .5, v: 2 + Math.random() * 3, s: .7 + Math.random() * .9, a: Math.random() * 6, r: (Math.random() - .5) * .12, w: Math.random() * 6, c: colors[i % colors.length] });
    cancelAnimationFrame(raf);
    (function f() { x.clearRect(0, 0, W, H); parts = parts.filter(p => p.y < H + 30); for (const p of parts) { p.y += p.v * 1.5; p.w += .04; p.x += Math.sin(p.w) * 1.2; p.a += p.r; x.save(); x.translate(p.x, p.y); x.rotate(p.a); x.scale(p.s * Math.cos(p.w * .7), p.s); x.fillStyle = p.c; x.fill(pth); x.restore(); } if (parts.length) raf = requestAnimationFrame(f); else x.clearRect(0, 0, W, H); })();
  }
  let tT;
  function toast(m, act, fn) { const t = $('#toast'); t.innerHTML = `<span>${esc(m)}</span>` + (act ? `<button>${esc(act)}</button>` : ''); if (act) t.querySelector('button').onclick = () => { t.classList.remove('on'); fn(); }; t.classList.toggle('up', stack.length > 0); void t.offsetWidth; t.classList.add('on'); clearTimeout(tT); tT = setTimeout(() => t.classList.remove('on'), act ? 4500 : 2600); }

  /* ---------- katmanlar ---------- */
  const stack = [], veil = () => { for (const q of ['#view', '#nav']) $(q).inert = stack.length > 0; };
  function sheet(fn, o) { const el = document.createElement('div'); el.className = 'layer'; el.innerHTML = '<div class="scrim" data-a="close"></div><div class="sheet" role="dialog" aria-modal="true"></div>'; const L = { el, fn, body: el.lastChild, off: (o || {}).off }; L.body.innerHTML = fn(); $('#layers').append(el); stack.push(L); veil(); drag(L); return L; }
  function full(html, o) { const el = document.createElement('div'); el.className = 'full'; el.setAttribute('role', 'dialog'); if ((o || {}).bg) el.style.background = o.bg; el.innerHTML = '<div class="bgp"></div>' + html; const L = { el, off: (o || {}).off, hold: (o || {}).hold }; $('#layers').append(el); stack.push(L); veil(); return L; }
  function close(L) { L = L || stack[stack.length - 1]; if (!L) return; const i = stack.indexOf(L); if (i < 0) return; stack.splice(i, 1); L.el.remove(); veil(); if (L.off) L.off(); }
  const redo = () => {
    const L = stack[stack.length - 1]; if (!L || !L.fn) return;
    const b = L.body, y = b.scrollTop, f = b.contains(document.activeElement) ? document.activeElement : null, key = f && (f.id ? '#' + f.id : f.dataset.m ? `[data-m="${f.dataset.m}"]` : ''), pos = f && f.selectionStart;
    const keep = [...b.querySelectorAll('textarea[id]:not([data-m])')].map(t => [t.id, t.value]); // yazılmakta olan metin kaybolmasın
    b.innerHTML = L.fn(); keep.forEach(([i, v]) => { const t = b.querySelector('#' + i); if (t) t.value = v; }); b.scrollTop = y;
    if (key) { const n = b.querySelector(key); if (n && n.type !== 'time' && n.type !== 'date') { n.focus({ preventScroll: true }); try { n.setSelectionRange(pos, pos); } catch (e) { } } }
  };
  const head = t => `<div class="grab"><h2>${t}</h2>${XB}</div>`;
  function drag(L) { let y0 = null, dy = 0; const b = L.body; b.addEventListener('touchstart', e => { if (e.target.closest('.grab')) { y0 = e.touches[0].clientY; dy = 0; b.style.transition = 'none'; } }, { passive: true }); b.addEventListener('touchmove', e => { if (y0 == null) return; dy = Math.max(0, e.touches[0].clientY - y0); b.style.transform = `translateY(${dy}px)`; }, { passive: true }); b.addEventListener('touchend', () => { if (y0 == null) return; y0 = null; b.style.transition = 'transform .2s'; if (dy > 110) close(L); else b.style.transform = ''; }); }
  function ask(title, text, yes, fn, warn) { sheet(() => `${head(esc(title))}<p class="mute">${esc(text)}</p><div class="two"><button class="btn lite" data-a="close">Vazgeç</button><button class="btn" ${warn ? 'style="background:#c93a21"' : ''} data-a="yes">${esc(yes)}</button></div>`).yes = fn; }

  /* ---------- ortak parçalar ---------- */
  function tick(t, d) {
    const e = C.entry(d, t.id) || {}, c = P[t.color] || P.k, p = C.prog(t, d);
    const inner = e.done ? `<g class="${popId === t.id ? 'spin' : ''}"><path d="${Tile.STAR8}" fill="${c}" stroke="${P.n}" stroke-width=".9"/><path d="M-4 .3L-1.200 3.200 4.200-2.800" fill="none" stroke="#fff" stroke-width="2.200" stroke-linecap="round" stroke-linejoin="round"/></g>`
      : `<clipPath id="k${t.id}"><rect x="-11" y="${11 - 22 * p}" width="22" height="${22 * p}"/></clipPath><path d="${Tile.STAR8}" fill="var(--card)" stroke="${c}" stroke-width="1.700"/>${p ? `<path d="${Tile.STAR8}" fill="${c}" opacity=".45" clip-path="url(#k${t.id})"/>` : ''}`;
    return `<button class="tick" data-a="tap" data-id="${t.id}" aria-pressed="${!!e.done}" aria-label="${esc(t.title)}: ${e.done ? 'yapıldı, geri al' : 'tamamla'}"><svg viewBox="-11.500 -11.500 23 23">${inner}</svg>${!e.done && t.goal > 1 && e.n ? `<span class="n">${e.n}</span>` : ''}</button>`;
  }
  const meta = (t, d) => {
    const e = C.entry(d, t.id) || {}, a = [];
    if (C.late(t)) a.push(`${C.diff(t.start, C.today())} gün gecikti`);
    if (t.time) a.push(t.time.replace(':', '.')); if (t.goal > 1) a.push(`${e.n || 0}/${t.goal} ${esc(t.unit)}`.trim());
    if (t.sub.length) a.push(`${(e.sub || []).length}/${t.sub.length} adım`); if (t.focus) a.push(`${t.focus} dk`);
    return a.join(', ');
  };
  const row = (t, d) => { const e = C.entry(d, t.id) || {}, m = meta(t, d); return `<div class="row ${e.done ? 'ok' : ''} ${C.mutable(d) ? '' : 'lock'}">${tick(t, d)}<button class="tx" data-a="open" data-id="${t.id}" style="display:flex;align-items:center;gap:8px"><span class="em">${esc(t.emoji)}</span><span style="min-width:0;flex:1"><b>${esc(t.title)}</b>${m ? `<small>${m}</small>` : ''}</span></button>${t.focus && !e.done && d === C.today() ? `<button class="go" data-a="focusTask" data-id="${t.id}" aria-label="${t.focus} dakika odaklan">${g('glass', 22)}</button>` : ''}</div>`; };
  const items = d => C.due(d).map(t => ({ id: t.id, c: P[t.color] || P.k, done: !!(C.entry(d, t.id) || {}).done, frac: C.prog(t, d) }));

  /* ---------- Bugün ---------- */
  const hello = () => { const h = new Date(C.now()).getHours(); return h < 5 ? 'İyi geceler' : h < 12 ? 'Günaydın' : h < 18 ? 'İyi günler' : 'İyi akşamlar'; };
  function vBugun() {
    const s = lastStats, today = C.today(), d = sel, L = C.due(d), it = items(d), done = it.filter(x => x.done).length, left = L.length - done, lv = C.level(s.xp), st = C.streak();
    const ttl = d === today ? `${hello()}${S.name ? ',<br>' + esc(S.name) : ''}` : d === C.add(today, -1) ? 'Dün' : d === C.add(today, 1) ? 'Yarın' : fmt(d, { day: 'numeric', month: 'long' });
    const sub = !L.length ? (d > today ? 'Bu gün için plan yok.' : d < today ? 'O gün görev yoktu.' : 'Çinin boş, ilk yaprağı sen ekle.') : !left ? 'Çini tamam. Eline sağlık!' : d > today ? `${L.length} yaprak planlandı.` : done ? `${done} yaprak boyandı, ${left} kaldı.` : `${L.length} yaprak seni bekliyor.`;
    let wk = ''; for (let i = -27; i <= 7; i++) { const x = C.add(today, i), z = S.day[x] || {}, n = C.doneCount(x), q = z.u ? n / z.u : (n ? 1 : 0); wk += `<button class="wd ${x === d ? 'sel' : ''} ${i > 0 ? 'fut' : ''}" data-a="day" data-d="${x}" aria-label="${fmt(x, { day: 'numeric', month: 'long', weekday: 'long' })}">${i === 0 ? 'Bugün' : fmt(x, { weekday: 'short' })}<b>${+x.slice(8)}</b><img alt="" src="${Tile.mini(x, q, n, S.frozen[x], isDark())}"></button>`; }
    let h = `<header class="hero"><div class="bgp"></div><div class="bar"><button data-a="day" data-d="${today}" style="min-height:36px;font-weight:650">${fmt(d, { weekday: 'long', day: 'numeric', month: 'long' })}</button><span style="display:flex;gap:7px"><button class="chip" data-a="streak" aria-label="Seri: ${st} gün">${g('flame', 19)}${st}</button><button class="chip" data-a="shop" aria-label="${s.gold} altın">${g('coin', 19)}${num(s.gold)}</button></span></div>
    <div class="today"><div class="big">${Tile.day(it, { seed: d, dark: isDark(), pop: popId })}</div><div><h1>${ttl}</h1><p>${sub}</p><button data-a="tab" data-t="ben" style="width:100%"><div class="xp"><i style="width:${lv.cur / lv.need * 100}%"></i></div><small>Seviye ${lv.n}, ${lv.title.toLocaleLowerCase('tr')}</small></button></div></div>
    <div class="week" id="week">${wk}</div></header><div class="pad">`;
    const lt = S.letters.filter(l => !l.opened && l.on <= today); if (lt.length) h += `<button class="near" style="margin-top:12px" data-a="openLetter" data-id="${lt[0].id}"><img alt="" src="${Tile.ach('mektup', 5, 'mail', 'glaze')}"><span class="tx"><b>Geçmişten mektubun var</b><small>${fmt(lt[0].wrote, { day: 'numeric', month: 'long', year: 'numeric' })} günü kendine yazdın.</small></span>${GO}</button>`;
    const tr = S.set.tr;
    if (d === today && tr.on === null && !tr.hide) h += `<section class="qbox"><h3>Trompeti kur</h3><p class="mute" style="margin-bottom:6px">Günde üç kez trompet çalıp “${esc(S.name ? S.name + ', iş vakti!' : 'İş vakti!')}” desin. İki izin yeter.</p>${trSteps()}<button class="link" data-a="trHide">Şimdi değil</button></section>`;
    if (d === today && S.wr !== C.monday(today) && C.week(C.add(C.monday(today), -7)).total) h += `<button class="near" style="margin-top:12px" data-a="report"><img alt="" src="${Tile.ach('hafta', 3, 'cal', 'glaze')}"><span class="tx"><b>Geçen haftanın özeti hazır</b><small>Neler yaptığına bir bak.</small></span>${GO}</button>`;
    const nr = S.count.filter(c => c.on >= today && C.diff(today, c.on) <= 30).sort((a, b) => a.on < b.on ? -1 : 1).slice(0, 3); if (d === today && nr.length) h += `<div class="pills" style="margin-top:18px">${nr.map(c => `<button class="pill" data-a="counts">${esc(c.e)} ${esc(c.n)}: ${cd(c)}</button>`).join('')}</div>`;
    if (S.run) h += `<button class="btn" style="margin-top:18px" data-a="focusBack">${g('glass', 20)}Odak sürüyor, dön</button>`;
    const byS = {}; L.filter(t => !(C.late(t) && d === today)).forEach(t => (byS[C.slotOf(t)] = byS[C.slotOf(t)] || []).push(t));
    const late = d === today ? L.filter(C.late) : [];
    if (late.length) h += `<section class="sec"><h2>Gecikenler</h2>${late.map(t => row(t, d)).join('')}</section>`;
    for (const [k, n] of D.SLOTS) if (byS[k]) h += `<section class="sec"><h2>${n}</h2>${byS[k].map(t => row(t, d)).join('')}</section>`;
    if (!L.length) h += d >= today ? `<div class="empty"><h2>${d === today ? 'Bugün ne yapmak istersin?' : 'Henüz görev yok'}</h2><p>Kendi görevini yaz ya da hazır bir rutinle başla.</p><div class="two"><button class="btn" data-a="add">Görev yaz</button><button class="btn lite" data-a="tab" data-t="kesfet">Rutinlere bak</button></div></div>` : `<div class="empty"><p>O gün planlanmış bir şey yoktu.</p></div>`;
    const sk = C.skipped(d); if (sk.length && C.mutable(d)) h += `<section class="sec"><h2>Bugünlük geçilenler</h2>${sk.map(t => `<div class="row"><span class="em">${esc(t.emoji)}</span><span class="tx"><b class="mute">${esc(t.title)}</b></span><button class="link" data-a="unskip" data-id="${t.id}">Geri getir</button></div>`).join('')}</section>`;
    if (d === today) { const q = C.quests(); if (q.length) h += `<section class="qbox"><h3>Günün üç sürprizi <span class="mute">${q.filter(x => x.ok).length}/${q.length}</span></h3>${q.map(x => `<button class="quest ${x.ok ? 'ok' : ''}" ${x.go && !x.ok ? `data-a="${x.go}"` : 'tabindex="-1"'}>${g(x.ok ? 'gift' : 'star', 24)}<span>${x.n}</span></button>`).join('')}</section>`;
      const wq = C.weekly(); if (wq.length) h += `<section class="qbox"><h3>Haftanın seferleri <span class="mute">${wq.filter(x => x.ok).length}/3</span></h3>${wq.map(x => `<div class="hab" style="border:0;padding:7px 0"><span class="bar"><b>${x.n}</b><small>${x.ok ? 'Tamam' : x.v + '/' + x.g}</small></span><span class="pr" style="display:block"><i style="width:${x.ok ? 100 : x.v / x.g * 100}%;${x.ok ? 'background:var(--gold)' : ''}"></i></span></div>`).join('')}</section>`;
      h += `<p class="mute" style="text-align:center;padding:24px 20px 6px">${D.LINES[Tile.hash(today) % D.LINES.length]}</p>`; }
    else if (d < C.add(today, -1) && L.length) h += '<p class="mute" style="text-align:center;padding:22px 0">Geçmiş çiniler fırından çıktı. Sadece dünü ve bugünü değiştirebilirsin.</p>';
    return h + '</div>';
  }

  /* ---------- Keşfet ---------- */
  function vKesfet() {
    return `<header class="hero"><div class="bgp"></div><h1>Keşfet</h1><p style="color:var(--onmute);margin-top:4px">Sakinleş, odaklan, yaz, yeni bir rutin dene.</p></header>
    <div class="pad"><div class="tools"><button class="tool" style="background:#0c7f8b" data-a="breath">${g('wind')}<span>Nefes al<small>1 ile 5 dakika arası</small></span></button><button class="tool" style="background:#c93a21" data-a="focus">${g('glass')}<span>Odaklan<small>Süre bitene kadar tek iş</small></span></button><button class="tool" style="background:#6b3fa0" data-a="journal">${g('book')}<span>Günlük<small>Ruh halin ve iki satır</small></span></button><button class="tool" style="background:#17784c" data-a="letters">${g('mail')}<span>Gelecekteki bana<small>Zamanı gelince açılır</small></span></button></div>
    <section class="sec"><h2>Yardımcıların</h2>${[['trumpet', 'horn', 'Trompet', S.set.tr.on ? 'Her gün ' + S.set.tr.t.filter(Boolean).map(x => x.replace(':', '.')).join(', ') : 'Günde üç kez iş vaktini çalar'], ['pickOne', 'question', 'Bana bir görev seç', 'Karar veremediğinde'], ['counts', 'cal', 'Geri sayım', S.count.length ? S.count.length + ' gün sayıyorsun' : 'Sınav, doğum günü, tatil'], ['quits', 'leaf', 'Bıraktıklarım', S.quit.length ? 'En uzun ' + Math.max(...S.quit.map(C.clean)) + ' gündür uzaksın' : 'Uzak durduğun günleri sayar'], ['report', 'check', 'Haftalık özet', 'Geçen haftan nasıldı'], ['allTasks', 'pen', 'Bütün görevlerin', S.tasks.filter(t => !t.gone).length + ' görev']].map(([a, i, n, s]) => `<button class="row" data-a="${a}"><span class="em" style="color:var(--act)">${g(i, 27)}</span><span class="tx"><b>${n}</b><small>${s}</small></span><span class="go">${GO}</span></button>`).join('')}</section>
    <section class="sec"><h2>Hazır rutinler</h2>${D.PACKS.map(p => `<button class="pack" data-a="pack" data-id="${p.id}"><img alt="" src="${Tile.ach('p' + p.id, { y: 5, k: 3, t: 2, r: 4, m: 1, g: 2 }[p.c], p.g, 'glaze')}"><span class="tx"><b>${p.n}</b><small>${p.d}</small></span><small>${p.t.length} görev</small></button>`).join('')}</section></div>`;
  }
  let picks = {};
  const shPack = p => () => `${head(p.n)}<p class="mute">${p.d} İstemediklerini kapat.</p>${p.t.map((t, i) => { const w = t.days ? t.days.map(x => ['Paz', 'Pzt', 'Sal', 'Çar', 'Per', 'Cum', 'Cmt'][x]).join(', ') : 'Her gün'; return `<button class="sw" role="switch" aria-checked="${!!picks[i]}" data-a="pick" data-i="${i}"><span style="display:flex;gap:12px;align-items:center;padding:8px 0"><span style="font-size:24px">${t.emoji}</span><span><b style="display:block;font-weight:650">${t.title}</b><small>${w}${t.goal ? `, ${t.goal} ${t.unit}` : ''}${t.focus ? `, ${t.focus} dk` : ''}</small></span></span><span class="t"></span></button>`; }).join('')}<button class="btn" data-a="packAdd" data-id="${p.id}" ${Object.values(picks).some(Boolean) ? '' : 'disabled'}>${Object.values(picks).filter(Boolean).length} görevi ekle</button>`;

  /* ---------- Başarımlar ---------- */
  const isC = a => !!a.type;
  const cGoal = a => isC(a) ? (a.type === 'run' ? a.days : a.goal) : a.goal;
  const cVal = a => isC(a) ? Math.min(cGoal(a), C.customVal(a)) : C.val(a, lastStats);
  const cR = a => { if (!isC(a)) return a.r; const x = a.type === 'run' ? a.days * Math.sqrt(a.min) : a.goal / 2; return x < 8 ? 1 : x < 20 ? 2 : x < 45 ? 3 : x < 110 ? 4 : 5; };
  const got = a => isC(a) ? a.done : S.un[a.id];
  const nm = a => isC(a) ? a.name : a.n;
  const ds = a => isC(a) ? (a.type === 'run' ? `${a.days} gün boyunca her gün en az ${a.min} ${a.cat ? D.CATS[a.cat].n.toLocaleLowerCase('tr') + ' görevi' : 'görev'} tamamla.` : a.task ? `“${(C.task(a.task) || { title: 'Silinmiş görev' }).title}” görevini ${a.goal} kez tamamla.` : `${a.goal} ${a.cat ? D.CATS[a.cat].n.toLocaleLowerCase('tr') + ' görevi' : 'görev'} tamamla.`) : a.d;
  const im = (a, m) => Tile.ach(a.id, cR(a), isC(a) ? a.gl || 'gem' : a.gl, m, isDark());
  const find = i => C.A[i] || S.custom.find(c => c.id === i);
  const hid = a => a.g === 'gizli' && !got(a);
  function cell(a) {
    const u = got(a), v = u ? 1 : cVal(a) / cGoal(a);
    return `<button class="ac ${u ? '' : 'no'}" data-a="ach" data-id="${a.id}"><span class="im"><img alt="" loading="lazy" src="${hid(a) ? Tile.ach('gizli', 1, 'question', 'raw', isDark()) : im(a, u ? 'glaze' : 'raw')}">${!u && v > 0 && !hid(a) ? `<img alt="" loading="lazy" style="clip-path:inset(${(1 - v) * 100}% 0 0 0)" src="${im(a, 'glaze')}">` : ''}</span><span>${hid(a) ? 'Gizli' : esc(nm(a))}</span></button>`;
  }
  function vPano() {
    const un = Object.keys(S.un).filter(i => C.A[i]).map(i => C.A[i]).concat(S.custom.filter(c => c.done)).sort((a, b) => (isC(b) ? b.done : S.un[b.id]) - (isC(a) ? a.done : S.un[a.id]));
    const total = D.A.length, have = Object.keys(S.un).length;
    const near = D.A.filter(a => !S.un[a.id] && a.g !== 'gizli').map(a => [a, cVal(a) / a.goal]).filter(x => x[1] > 0).sort((a, b) => b[1] - a[1] || a[0].r - b[0].r).slice(0, 3);
    let h = `<header class="hero"><div class="bgp"></div><h1>Başarım duvarın</h1><p style="color:var(--onmute);margin-top:4px">${un.length ? `${total} çiniden ${have} tanesi duvarda.` : 'Duvarın boş. İlk görevini tamamla, ilk çinin yerini alsın.'}</p>${un.length ? `<div class="wall">${un.slice(0, 24).map((a, i) => `<button data-a="ach" data-id="${a.id}" aria-label="${esc(nm(a))}"><img alt="" src="${im(a, 'glaze')}"></button>`).join('')}</div>` : ''}</header><div class="pad">`;
    if (near.length) h += `<section class="sec"><h2>Bunlara az kaldı</h2>${near.map(([a, v]) => `<button class="near" data-a="ach" data-id="${a.id}"><img alt="" src="${im(a, 'raw')}"><span class="tx"><b>${a.n}</b><small>${a.d}</small><span class="pr" style="display:block"><i style="width:${v * 100}%"></i></span></span><b class="num">${num(cVal(a))}/${num(a.goal)}</b></button>`).join('')}</section>`;
    h += `<section class="sec"><h2>Senin tasarladıkların<button class="link" data-a="newCustom">Yeni tasarla</button></h2>${S.custom.length ? `<div class="grid3">${S.custom.map(cell).join('')}</div>` : '<p class="mute">Kendi kuralını koy: “10 gün boyunca her gün en az 2 görev” gibi. Başarınca kendi çinin duvara eklenir.</p>'}</section>`;
    h += `<div class="hs" style="margin-top:26px">${[['hep', 'Hepsi'], ['var', 'Kazandıkların'], ['yok', 'Kalanlar']].map(([k, n]) => `<button class="pill ${filter === k ? 'on' : ''}" data-a="filter" data-k="${k}">${n}</button>`).join('')}</div>`;
    for (const [k, n] of D.AG) { const l = D.A.filter(a => a.g === k), v = l.filter(a => filter === 'hep' || (filter === 'var') === !!S.un[a.id]); if (!v.length) continue; h += `<section class="sec"><h2>${n}<small style="font:600 14px Hanken">${l.filter(a => S.un[a.id]).length}/${l.length}</small></h2><div class="grid3">${v.map(cell).join('')}</div></section>`; }
    if (filter === 'var' && !have) h += '<p class="empty mute">Henüz kazandığın başarım yok.</p>';
    return h + '</div>';
  }
  const shAch = a => () => {
    const u = got(a), h = hid(a), v = cVal(a), G = cGoal(a), r = isC(a) ? C.customPay(a) : D.RAR[a.r], R = cR(a);
    return `<div class="grab"><h2></h2>${XB}</div><div style="text-align:center"><div class="bigt"><img alt="" src="${h ? Tile.ach('gizli', 1, 'question', 'raw', isDark()) : im(a, u ? 'glaze' : 'raw')}">${!u && !h && v ? `<img alt="" style="clip-path:inset(${(1 - v / G) * 100}% 0 0 0)" src="${im(a, 'glaze')}">` : ''}</div><span class="rar r${R}">${D.RAR[R].n}</span><h1 style="margin:12px 0 6px">${h ? 'Gizli başarım' : esc(nm(a))}</h1><p class="mute">${h ? 'Ne olduğunu kazanınca göreceksin. Uygulamayı kullanmaya devam et.' : esc(ds(a))}</p>
    ${u ? `<p style="margin-top:12px;font-weight:650">${new Date(u).toLocaleDateString('tr-TR', { day: 'numeric', month: 'long', year: 'numeric' })} günü kazandın</p>` : h ? '' : `<div class="pr" style="margin:18px 0 6px;height:10px;border-radius:5px"><i style="width:${v / G * 100}%"></i></div><b>${num(v)} / ${num(G)}</b>`}
    <div class="pay"><span>${g('star', 20)}${r.xp} puan</span><span>${g('coin', 20)}${r.al} altın</span></div>
    ${u ? `<button class="btn" data-a="share" data-id="${a.id}">Paylaş</button>` : ''}${isC(a) ? `<button class="btn warn" data-a="delCustom" data-id="${a.id}">Bu başarımı sil</button>` : ''}</div>`;
  };
  let cu;
  const shCustom = () => { const R = cR(cu), lv = D.RAR[R]; return `${head('Kendi başarımın')}<div class="bigt" style="width:130px;margin-top:8px"><img alt="" src="${Tile.ach(cu.id, R, cu.gl, 'glaze')}"></div><p style="text-align:center"><span class="rar r${R}">${lv.n}</span></p>
    <div class="f"><label for="cn">Adı</label><input class="in" id="cn" data-m="cu.name" maxlength="28" placeholder="Örneğin: Demir hafta" value="${esc(cu.name)}"></div>
    <div class="f"><span class="lb">Kural</span><div class="pills"><button class="pill ${cu.type === 'run' ? 'on' : ''}" data-a="cu" data-k="type" data-v="run">Her gün üst üste</button><button class="pill ${cu.type === 'sum' ? 'on' : ''}" data-a="cu" data-k="type" data-v="sum">Toplam sayı</button></div></div>
    ${cu.type === 'run' ? `<div class="two"><div class="f"><span class="lb">Kaç gün</span>${stepper('cu.days', cu.days)}</div><div class="f"><span class="lb">Günde en az</span>${stepper('cu.min', cu.min)}</div></div>` : `<div class="f"><span class="lb">Kaç kez</span>${stepper('cu.goal', cu.goal)}</div><div class="f"><span class="lb">Hangi görev</span><div class="hs"><button class="pill ${!cu.task ? 'on' : ''}" data-a="cu" data-k="task" data-v="">Hepsi</button>${S.tasks.filter(t => !t.gone && t.rep !== 'once').map(t => `<button class="pill ${cu.task === t.id ? 'on' : ''}" data-a="cu" data-k="task" data-v="${t.id}">${esc(t.emoji)} ${esc(t.title)}</button>`).join('')}</div></div>`}
    ${cu.type === 'run' || !cu.task ? `<div class="f"><span class="lb">Alan</span><div class="hs"><button class="pill ${!cu.cat ? 'on' : ''}" data-a="cu" data-k="cat" data-v="">Hepsi</button>${Object.entries(D.CATS).map(([k, c]) => `<button class="pill ${cu.cat === k ? 'on' : ''}" data-a="cu" data-k="cat" data-v="${k}">${c.e} ${c.n}</button>`).join('')}</div></div>` : ''}
    <div class="f"><span class="lb">Çininin sembolü</span><div class="hs">${Object.keys(Tile.GL).map(k => `<button class="pill ${cu.gl === k ? 'on' : ''}" style="padding:0 11px" data-a="cu" data-k="gl" data-v="${k}" aria-label="${k}">${g(k, 22)}</button>`).join('')}</div></div>
    <p class="mute" style="margin-top:18px">${esc(ds(cu))} Sayım bugün başlar.</p><button class="btn" data-a="saveCustom">Başarımı kur</button>`; };

  /* ---------- Ben ---------- */
  function vBen() {
    const s = lastStats, lv = C.level(s.xp), today = C.today(), x = C.dt(today); x.setDate(1); x.setMonth(x.getMonth() + calOff); const y = x.getFullYear(), m = x.getMonth(), nD = new Date(y, m + 1, 0).getDate(), off = (x.getDay() + 6) % 7;
    let cal = ['Pt', 'Sa', 'Ça', 'Pe', 'Cu', 'Ct', 'Pz'].map(d => `<span>${d}</span>`).join('') + '<span></span>'.repeat(off);
    for (let i = 1; i <= nD; i++) { const d = C.ds(new Date(y, m, i, 12)), z = S.day[d] || {}, n = C.doneCount(d); cal += `<button class="c ${d === today ? 't' : ''}" data-a="calDay" data-d="${d}" aria-label="${fmt(d, { day: 'numeric', month: 'long' })}, ${n} görev">${d > today ? `<i>${i}</i>` : `<img alt="" src="${Tile.mini(d, z.u ? n / z.u : (n ? 1 : 0), n, S.frozen[d], isDark())}">`}</button>`; }
    const w = []; for (let i = 6; i >= 0; i--) { const d = C.add(today, -i); w.push([d, C.doneCount(d)]); } const mx = Math.max(1, ...w.map(a => a[1])), wt = w.reduce((a, b) => a + b[1], 0); let pw = 0; for (let i = 7; i < 14; i++) pw += C.doneCount(C.add(today, -i));
    const hab = S.tasks.filter(t => !t.gone && t.rep !== 'once').map(t => { let due = 0, ok = 0; for (let i = 0; i < 30; i++) { const d = C.add(today, -i), e = C.entry(d, t.id) || {}; if (!C.isDue(t, d) || e.skip) continue; if (i === 0 && !e.done) continue; due++; if (e.done) ok++; } return { t, due, ok }; }).filter(h => h.due).sort((a, b) => b.ok / b.due - a.ok / a.due);
    const cats = Object.entries(s.cat).filter(c => c[1]).sort((a, b) => b[1] - a[1]), cm = Math.max(1, ...cats.map(c => c[1]));
    const md = []; for (let i = 13; i >= 0; i--) md.push((S.journal[C.add(today, -i)] || {}).m || 0);
    return `<header class="hero"><div class="bgp"></div><div class="bar"><h1>${S.name ? esc(S.name) : 'Ben'}</h1><button class="chip" style="padding:0 14px" data-a="settings">Ayarlar</button></div><div class="xp" style="margin-top:18px;height:12px;border-radius:6px"><i style="width:${lv.cur / lv.need * 100}%"></i></div><div class="bar"><b>Seviye ${lv.n}, ${lv.title.toLocaleLowerCase('tr')}</b><small>Seviye ${lv.n + 1} için ${num(lv.need - lv.cur)} puan</small></div>
    <div class="facts"><div><span class="num">${C.streak()}</span><small>günlük seri</small></div><div><span class="num">${s.streak}</span><small>en uzun seri</small></div><div><span class="num">${num(s.total)}</span><small>biten görev</small></div></div></header><div class="pad">
    <section class="sec"><h2>${x.toLocaleDateString('tr-TR', { month: 'long', year: 'numeric' })}<span><button class="link" style="width:44px;justify-content:center" data-a="cal" data-v="-1" aria-label="Önceki ay"><span style="transform:scaleX(-1);display:grid">${GO}</span></button><button class="link" style="width:44px;justify-content:center" data-a="cal" data-v="1" aria-label="Sonraki ay" ${calOff >= 0 ? 'disabled style="opacity:.3"' : ''}>${GO}</button></span></h2><div class="cal">${cal}</div></section>
    <section class="sec"><h2>Son yedi gün</h2><p class="mute">${wt} görev bitti${pw ? (wt === pw ? ', önceki haftayla aynı.' : `, önceki haftadan ${Math.abs(wt - pw)} ${wt > pw ? 'fazla' : 'az'}.`) : '.'}</p><div class="bars">${w.map(([d, n]) => `<div class="${n ? '' : 'z'}"><b>${n || ''}</b><i style="height:${n / mx * 100}px"></i>${d === today ? 'Bugün' : fmt(d, { weekday: 'short' })}</div>`).join('')}</div></section>
    ${hab.length ? `<section class="sec"><h2>Alışkanlıkların, son 30 gün</h2>${hab.slice(0, 12).map(h => `<button class="hab" data-a="open" data-id="${h.t.id}"><span class="bar"><b>${esc(h.t.emoji)} ${esc(h.t.title)}</b><small>${h.ok}/${h.due}</small></span><span class="pr" style="display:block"><i style="width:${h.ok / h.due * 100}%;background:${P[h.t.color]}"></i></span></button>`).join('')}</section>` : ''}
    ${md.some(Boolean) ? `<section class="sec"><h2>Ruh halin, son 14 gün</h2><div class="moodline">${md.map(v => `<span style="bottom:${v ? (v - 1) * 16 : 0}px">${v ? D.MOODS[v - 1][0] : '<span class="mute">·</span>'}</span>`).join('')}</div></section>` : ''}
    ${cats.length ? `<section class="sec"><h2>Emeğin nereye gitti</h2>${cats.map(([k, n]) => `<div class="hab"><span class="bar"><b>${D.CATS[k].e} ${D.CATS[k].n}</b><small>${num(n)}</small></span><span class="pr" style="display:block"><i style="width:${n / cm * 100}%"></i></span></div>`).join('')}</section>` : ''}
    <section class="sec"><h2>Kendine ödül</h2><p class="mute" style="margin-bottom:12px">${num(s.gold)} altının ve ${S.beads} nazar boncuğun var.</p><button class="btn lite" data-a="shop">Ödüllere bak</button></section></div>`;
  }

  const V = { bugun: vBugun, kesfet: vKesfet, pano: vPano, ben: vBen };
  function render(keep) {
    lastStats = C.stats(); lastStats.gold = C.gold(lastStats);
    const v = $('#view'), y = v.scrollTop, wx = $('#week') && $('#week').scrollLeft; v.innerHTML = V[tab](); v.scrollTop = keep ? y : 0;
    const w = $('#week'); if (w) { if (keep && wx != null) w.scrollLeft = wx; else { const e = w.querySelector('.sel'); if (e) w.scrollLeft = e.offsetLeft - w.clientWidth * .5 + e.offsetWidth * .5; } }
    $('#nav').innerHTML = [['bugun', 'Bugün', 'tulip'], ['kesfet', 'Keşfet', 'sprout'], 0, ['pano', 'Başarımlar', 'crown'], ['ben', 'Ben', 'cal']].map(b => b ? `<button data-a="tab" data-t="${b[0]}" class="${tab === b[0] ? 'on' : ''}" ${tab === b[0] ? 'aria-current="page"' : ''}>${g(b[2], 25)}${b[1]}</button>` : `<button class="add" data-a="add" aria-label="Yeni görev"><svg viewBox="-11 -11 22 22"><path d="${Tile.STAR8}" fill="#e2482d" stroke="var(--card)" stroke-width="1.200"/><path d="M0-3.800V3.800M-3.800 0H3.800" stroke="#fff" stroke-width="1.700" stroke-linecap="round"/></svg></button>`).join('');
    popId = null;
  }

  /* ---------- değişiklik sonrası: sürpriz, boncuk, seviye, başarım ---------- */
  const queue = []; let playing = false;
  function commit(o) {
    o = o || {}; const lv0 = lastStats ? lastStats.level : 1;
    const ws = C.weeklyCheck(), qs = C.questCheck(), bead = C.beadCheck(), { list, s } = C.award();
    save(); render(true); redo();
    if (qs.length) setTimeout(() => { toast(qs.length > 1 ? `${qs.length} sürpriz tamam: +${qs.length * 10} altın` : `Sürpriz tamam: ${qs[0].n}`); ting(7, .2); }, 250);
    if (ws.length) setTimeout(() => { toast(`Sefer tamam: ${ws[0].n}, +${ws.length * 40} altın`); chord([0, 4, 7]); }, qs.length ? 2900 : 250);
    if (bead) queue.push({ k: 'bead' });
    if (o.perfect && S.ev.pd !== C.today()) { S.ev.pd = C.today(); queue.push({ k: 'day' }); }
    list.sort((a, b) => cR(a) - cR(b)).forEach(a => queue.push({ k: 'ach', a }));
    if (s.level > lv0) { const i = queue.findIndex(q => q.k === 'lv'); if (i >= 0) queue.splice(i, 1); queue.push({ k: 'lv', n: s.level }); }
    if (queue.length) setTimeout(play, o.wait == null ? 750 : o.wait);
  }
  const calm = () => { const c = $('#fx'); if (!parts.length) return; c.style.opacity = 0; setTimeout(() => { parts = []; c.style.opacity = 1; }, 350); };
  function play() {
    if (playing) return; const q = queue.shift(); if (!q) return; playing = true;
    const off = () => { calm(); playing = false; setTimeout(play, 180); }, more = queue.filter(x => x.k === 'ach').length, skip = queue.length > 2 ? `<button class="btn ghost" data-a="skipAll">Hepsini geç (${queue.length})</button>` : '';
    if (q.k === 'ach') {
      const a = q.a, R = cR(a), p = isC(a) ? C.customPay(a) : D.RAR[R], bg = ['', '#1a3a9a', '#0a6d78', '#1b3a9c', '#a92f18', '#5b3590'][R];
      full(`<div class="bigt hit"><img alt="" src="${Tile.ach(a.id, R, isC(a) ? a.gl : a.gl, 'raw', false)}"><img class="glz" alt="" src="${im(a, 'glaze')}"></div><span class="rar r${R}">${D.RAR[R].n} başarım</span><h1 style="font-size:36px;margin:14px 0 8px">${esc(nm(a))}</h1><p style="max-width:320px">${esc(ds(a))}</p><div class="pay"><span>${g('star', 20)}+${p.xp} puan</span><span>${g('coin', 20)}+${p.al} altın</span></div><div style="width:100%;max-width:360px;margin-top:20px"><button class="btn white" data-a="close">Duvarıma ekle</button><button class="btn ghost" data-a="share" data-id="${a.id}">Paylaş</button>${skip}</div>`, { bg, off });
      setTimeout(() => { chord(R > 3 ? [0, 2, 4, 5, 7, 8, 10] : R > 1 ? [0, 2, 4, 5, 7] : [0, 2, 4, 5], .11); buzz('big'); }, 500);
      setTimeout(() => rain([P.r, P.t, P.y, '#fff', P.k], 18 + R * 22), 900); if (R >= 4 && S.set.sound) setTimeout(() => nat('play', 'zafer'), 900);
    } else if (q.k === 'day') {
      full(`<div class="bigt">${Tile.day(items(C.today()), { seed: C.today() })}</div><h1 style="font-size:34px;margin-bottom:8px">Bugünün çinisi tamam</h1><p style="max-width:310px">Bütün yaprakları boyadın. Bu çini takviminde kalacak.</p><div style="width:100%;max-width:360px;margin-top:24px"><button class="btn white" data-a="close">Ne güzel</button>${skip}</div>`, { off }); chord([0, 4, 5, 7], .12); buzz('big'); rain([P.t, P.y, '#fff', P.r], 50);
    } else if (q.k === 'lv') {
      const l = C.level(lastStats.xp), th = D.THEMES.find(t => t[2] > 1 && t[2] === q.n);
      full(`<p style="font-weight:700">Yeni seviye</p><div class="num" style="font-size:120px;line-height:1">${q.n}</div><h1 style="margin:4px 0 8px">${l.title}</h1><p style="max-width:310px">${th ? `${th[1]} renk teması açıldı. Ayarlardan seçebilirsin.` : 'Her görev, bir sonraki seviyeye biraz daha yaklaştırıyor.'}</p><div style="width:100%;max-width:360px;margin-top:26px"><button class="btn white" data-a="close">Devam</button>${skip}</div>`, { off }); chord([0, 2, 4, 7], .08); buzz('big');
    } else {
      full(`<div class="bigt" style="border-radius:50%;width:170px">${NAZAR}</div><h1 style="margin-bottom:8px">Nazar boncuğu kazandın</h1><p style="max-width:310px">Bir günü kaçırırsan bu boncuk serini korur. Şu an ${S.beads} boncuğun var, en fazla 3 biriktirebilirsin.</p><div style="width:100%;max-width:360px;margin-top:24px"><button class="btn white" data-a="close">Teşekkürler</button>${skip}</div>`, { off }); chord([4, 5, 7], .1);
    }
  }
  const NAZAR = '<svg viewBox="-50 -50 100 100"><circle r="50" fill="#13235e"/><circle r="44" fill="#2148b8"/><circle r="28" fill="#fff"/><circle r="19" fill="#5fc4e8"/><circle r="9" fill="#0a1238"/></svg>';

  /* ---------- görev penceresi ---------- */
  const REP = t => t.rep === 'daily' ? 'Her gün' : t.rep === 'weekly' ? t.days.slice().sort((a, b) => (a + 6) % 7 - (b + 6) % 7).map(x => ['Paz', 'Pzt', 'Sal', 'Çar', 'Per', 'Cum', 'Cmt'][x]).join(', ') : t.rep === 'monthly' ? `Her ayın ${t.dom}. günü` : fmt(t.start, { day: 'numeric', month: 'long' });
  const shTask = id => () => {
    const t = C.task(id), d = tab === 'bugun' ? sel : C.today(), e = C.entry(d, id) || {}, due = C.isDue(t, d) && !t.gone, mu = C.mutable(d) && due; let tot = 0; for (const k in S.log) if (S.log[k][id] && S.log[k][id].done) tot++;
    let hist = ''; for (let i = 13; i >= 0; i--) { const x = C.add(C.today(), -i), z = C.entry(x, id) || {}; hist += `<svg viewBox="-12 -12 24 24" style="flex:1;min-width:0" aria-hidden="true"><path d="${Tile.STAR8}" fill="${z.done ? P[t.color] : 'none'}" stroke="${z.done ? P.n : 'var(--line)'}" stroke-width="${C.isDue(t, x) || z.done ? 1.6 : 0}"/></svg>`; }
    return `${head(`${esc(t.emoji)} ${esc(t.title)}`)}<p class="mute">${REP(t)}${t.time ? `, saat ${t.time.replace(':', '.')}` : ''}${t.remind ? ', hatırlatma açık' : ''}. ${D.CATS[t.cat].n}.</p>
    ${t.note ? `<p style="margin-top:10px;white-space:pre-wrap;overflow-wrap:anywhere">${esc(t.note)}</p>` : ''}
    ${t.goal > 1 && mu ? `<div class="f"><span class="lb">${e.n || 0} / ${t.goal} ${esc(t.unit)}</span><div class="step"><button data-a="cnt" data-id="${id}" data-v="-1" aria-label="Azalt">−</button><b>${e.n || 0}</b><button data-a="cnt" data-id="${id}" data-v="1" aria-label="Artır">+</button></div></div>` : ''}
    ${t.sub.length ? `<div class="f"><span class="lb">Adımlar</span>${t.sub.map(s => { const on = (e.sub || []).includes(s.id); return `<button class="quest ${on ? 'ok' : ''}" ${mu ? `data-a="sub" data-id="${id}" data-s="${s.id}"` : ''}>${g('star', 26)}<span>${esc(s.t)}</span></button>`; }).join('')}</div>` : ''}
    ${t.rep !== 'once' ? `<div class="f"><span class="lb">Son iki hafta, toplam ${tot} kez</span><div style="display:flex;gap:2px">${hist}</div></div>` : ''}
    ${mu ? `<button class="btn" data-a="tapClose" data-id="${id}">${e.done ? 'Yapılmadı olarak işaretle' : t.goal > 1 ? 'Hepsini tamamla' : 'Tamamladım'}</button>` : ''}
    ${!t.gone ? `<div class="two">${t.focus || (mu && !e.done) ? `<button class="btn lite" data-a="focusTask" data-id="${id}">Odaklan</button>` : ''}<button class="btn lite" data-a="edit" data-id="${id}">Düzenle</button>${mu && !e.done ? `<button class="btn lite" data-a="skip" data-id="${id}">${t.rep === 'once' ? 'Yarına at' : 'Bugünü geç'}</button>` : ''}<button class="btn warn" data-a="del" data-id="${id}">Sil</button></div>` : ''}`;
  };
  let ed, emoOpen = false, autoE = true;
  const clock = (attr, v, lb) => `<span class="tm pill ${v ? 'on' : ''}">${v ? v.replace(':', '.') : 'Saat seç'}<input type="time" ${attr} value="${v}" aria-label="${lb}"></span>`;
  const stepper = (m, v) => `<div class="step"><button data-a="inc" data-k="${m}" data-v="-1" aria-label="Azalt">−</button><b>${v}</b><button data-a="inc" data-k="${m}" data-v="1" aria-label="Artır">+</button></div>`;
  const shEdit = () => {
    const nw = !C.task(ed.id), DN = [['Pt', 1], ['Sa', 2], ['Ça', 3], ['Pe', 4], ['Cu', 5], ['Ct', 6], ['Pz', 0]];
    return `${head(nw ? 'Yeni görev' : 'Görevi düzenle')}<div class="tt"><button class="emj" data-a="emoji" aria-label="Simge seç">${esc(ed.emoji)}</button><input class="in" id="et" data-m="ed.title" maxlength="60" placeholder="Ne yapacaksın?" value="${esc(ed.title)}" aria-label="Görev adı" style="font-size:18px;font-weight:650"></div>
    ${emoOpen ? `<div class="emo">${D.EMOJI.map(e => `<button data-a="setEmo" data-v="${e}">${e}</button>`).join('')}</div>` : ''}
    <div class="f"><span class="lb">Ne zaman</span><div class="pills">${[['daily', 'Her gün'], ['weekly', 'Haftanın günleri'], ['once', 'Bir kez'], ['monthly', 'Ayda bir']].map(([k, n]) => `<button class="pill ${ed.rep === k ? 'on' : ''}" data-a="ed" data-k="rep" data-v="${k}">${n}</button>`).join('')}</div>
    ${ed.rep === 'weekly' ? `<div class="pills" style="margin-top:10px;gap:5px;flex-wrap:nowrap">${DN.map(([n, v]) => `<button class="pill sq ${ed.days.includes(v) ? 'on' : ''}" aria-pressed="${ed.days.includes(v)}" data-a="edDay" data-v="${v}">${n}</button>`).join('')}</div>` : ''}
    ${ed.rep === 'once' ? `<input type="date" class="in" style="margin-top:10px" data-m="ed.start" value="${ed.start}" aria-label="Tarih">` : ''}${ed.rep === 'monthly' ? `<div style="display:flex;align-items:center;gap:12px;margin-top:10px">${stepper('ed.dom', ed.dom)}<span>ayın kaçında</span></div>` : ''}</div>
    <div class="f"><span class="lb">Günün hangi vakti</span><div class="pills">${D.SLOTS.map(([k, n]) => `<button class="pill ${!ed.time && ed.slot === k ? 'on' : ''}" data-a="ed" data-k="slot" data-v="${k}">${n}</button>`).join('')}</div>
    <div class="sw" style="margin-top:4px;border:0"><span>Belirli bir saat</span><span style="display:flex;align-items:center;gap:4px">${clock('data-m="ed.time"', ed.time, 'Belirli bir saat')}${ed.time ? `<button class="x" style="margin:0" data-a="noTime" aria-label="Saati kaldır">${IX}</button>` : ''}</span></div>
    ${ed.time ? `<button class="sw" style="border:0" role="switch" aria-checked="${ed.remind}" data-a="remind"><span>Bu saatte hatırlat</span><span class="t"></span></button>` : ''}</div>
    <div class="f"><span class="lb">Alan</span><div class="hs">${Object.entries(D.CATS).map(([k, c]) => `<button class="pill ${ed.cat === k ? 'on' : ''}" data-a="edCat" data-v="${k}">${c.e} ${c.n}</button>`).join('')}</div></div>
    <details ${ed._o ? 'open' : ''}><summary data-a="det">Adımlar, sayı, renk ve not</summary>
    <div class="f" style="margin-top:4px"><span class="lb">Küçük adımlara böl</span>${ed.sub.map((s, i) => `<div style="display:flex;gap:4px;margin-bottom:8px"><input class="in" data-m="ed.sub.${i}.t" maxlength="60" value="${esc(s.t)}" aria-label="${i + 1}. adım"><button class="x" style="margin:3px 0 0" data-a="subDel" data-i="${i}" aria-label="Adımı sil">${IX}</button></div>`).join('')}<button class="link" data-a="subAdd">Adım ekle</button></div>
    ${ed.sub.length ? '' : `<div class="f"><span class="lb">Günde kaç kez</span><div style="display:flex;gap:10px">${stepper('ed.goal', ed.goal)}${ed.goal > 1 ? `<input class="in" data-m="ed.unit" maxlength="12" placeholder="bardak, sayfa…" value="${esc(ed.unit)}" aria-label="Birim">` : ''}</div></div>`}
    <div class="f"><span class="lb">Odak süresi</span><div class="pills">${[0, 5, 10, 15, 25, 45].map(n => `<button class="pill ${ed.focus === n ? 'on' : ''}" data-a="ed" data-k="focus" data-n="1" data-v="${n}">${n ? n + ' dk' : 'Yok'}</button>`).join('')}</div></div>
    <div class="f"><span class="lb">Yaprağın rengi</span><div class="dots">${['k', 't', 'r', 'g', 'y', 'm'].map(k => `<button class="${ed.color === k ? 'on' : ''}" style="background:${P[k]}" data-a="ed" data-k="color" data-v="${k}" aria-label="${{ k: 'Kobalt', t: 'Firuze', r: 'Mercan', g: 'Zümrüt', y: 'Sarı', m: 'Mor' }[k]}"></button>`).join('')}</div></div>
    <div class="f"><label for="en">Not</label><textarea class="in" id="en" data-m="ed.note" maxlength="300" style="min-height:76px" placeholder="Kendine hatırlatmak istediğin bir şey">${esc(ed.note)}</textarea></div></details>
    <div class="under"><button class="btn" data-a="saveTask">${nw ? 'Görevi ekle' : 'Değişiklikleri kaydet'}</button></div>`;
  };

  /* ---------- diğer pencereler ---------- */
  const shStreak = () => { const n = C.streak(), s = lastStats, nx = D.A.find(a => a.key === 'streak' && a.goal > n && !S.un[a.id]); return `${head(n ? `${n} günlük seri` : 'Seri henüz başlamadı')}<p class="mute">Her gün en az bir görev tamamladıkça serin uzar. En uzun serin ${s.streak} gün.</p>${nx ? `<button class="near" data-a="ach" data-id="${nx.id}"><img alt="" src="${im(nx, 'raw')}"><span class="tx"><b>${nx.n}</b><small>${nx.d}</small></span><b class="num">${n}/${nx.goal}</b></button>` : ''}<div style="display:flex;gap:16px;align-items:center;margin-top:16px"><span style="width:60px;flex:none">${NAZAR}</span><p><b>${S.beads} nazar boncuğun var</b><br><small>Bir günü kaçırırsan boncuk kendiliğinden serini korur. Her 7 günde bir kazanırsın, en fazla 3 tutabilirsin.</small></p></div><button class="btn lite" data-a="shop">Boncuk al</button>`; };
  const shShop = () => { const G = C.gold(); return `${head(`${num(G)} altının var`)}<p class="mute">Görevler altın kazandırır. Fiyatını sen koy, hak edince gönül rahatlığıyla al.</p><div class="row"><span style="width:38px;flex:none">${NAZAR}</span><span class="tx"><b>Nazar boncuğu</b><small>Serini bir gün korur, elinde ${S.beads}/3</small></span><button class="pill ${G >= 150 && S.beads < 3 ? 'on' : ''}" data-a="buyBead" ${G >= 150 && S.beads < 3 ? '' : 'disabled'}>${S.beads < 3 ? '150' : 'Dolu'}</button></div>${S.rewards.map(r => `<div class="row"><span class="em">${esc(r.e)}</span><button class="tx" data-a="editRew" data-id="${r.id}"><b>${esc(r.t)}</b><small>${S.buys.filter(b => b.r === r.id).length ? `${S.buys.filter(b => b.r === r.id).length} kez aldın` : 'Düzenlemek için dokun'}</small></button><button class="pill ${G >= r.p ? 'on' : ''}" data-a="buy" data-id="${r.id}" ${G >= r.p ? '' : 'disabled'} aria-label="${r.p} altına al">${num(r.p)}</button></div>`).join('')}<button class="btn lite" data-a="editRew">Yeni ödül ekle</button>`; };
  let rw; const shRew = () => `${head(rw._n ? 'Yeni ödül' : 'Ödülü düzenle')}<div class="tt"><input class="in" style="width:62px;flex:none;text-align:center;font-size:24px;padding:4px" data-m="rw.e" maxlength="4" value="${esc(rw.e)}" aria-label="Simge"><input class="in" data-m="rw.t" maxlength="40" placeholder="Kendine ne ısmarlarsın?" value="${esc(rw.t)}" aria-label="Ödül adı"></div><div class="f"><span class="lb">Kaç altın</span><div class="pills">${[30, 60, 100, 150, 250, 400, 750, 1500].map(n => `<button class="pill ${rw.p === n ? 'on' : ''}" data-a="rwP" data-v="${n}">${num(n)}</button>`).join('')}</div></div><button class="btn" data-a="saveRew">Kaydet</button>${rw._n ? '' : '<button class="btn warn" data-a="delRew">Ödülü sil</button>'}`;
  const shJournal = () => { const d = C.today(), j = S.journal[d] || {}, q = D.ASK[Tile.hash('a' + d) % D.ASK.length], old = Object.keys(S.journal).filter(x => x !== d).sort().reverse(); return `${head('Günlük')}<div class="f" style="margin-top:4px"><span class="lb">Bugün nasılsın?</span><div class="moods">${D.MOODS.map(([e, n], i) => `<button class="${j.m === i + 1 ? 'on' : ''}" data-a="mood" data-v="${i + 1}" aria-pressed="${j.m === i + 1}">${e}<small>${n}</small></button>`).join('')}</div></div><div class="f"><label for="jt">${q}</label><textarea class="in" id="jt" maxlength="4000" placeholder="İki satır da yeter">${esc(j.t || '')}</textarea></div><button class="btn" data-a="saveJ">Kaydet</button>${old.length ? `<h3 style="margin-top:28px">Önceki sayfalar</h3>${old.slice(0, 60).map(x => `<div class="entry"><small>${fmt(x, { day: 'numeric', month: 'long', weekday: 'long' })} ${S.journal[x].m ? D.MOODS[S.journal[x].m - 1][0] : ''}</small>${S.journal[x].t ? `<p>${esc(S.journal[x].t)}</p>` : ''}</div>`).join('')}` : ''}`; };
  const plus = m => { const t = C.today(), x = C.dt(t), day = x.getDate(); x.setDate(1); x.setMonth(x.getMonth() + m); x.setDate(Math.min(day, new Date(x.getFullYear(), x.getMonth() + 1, 0).getDate())); return C.ds(x); };
  let lt; const shLetters = () => { const o = [['Bir hafta', C.add(C.today(), 7)], ['Bir ay', plus(1)], ['Altı ay', plus(6)], ['Bir yıl', plus(12)]]; return `${head('Gelecekteki bana')}<textarea class="in" id="lt" data-m="lt.t" maxlength="6000" style="min-height:170px" placeholder="Sevgili ben,">${esc(lt.t)}</textarea><div class="f"><span class="lb">Ne zaman açılsın</span><div class="pills">${o.map(([n, d]) => `<button class="pill ${lt.on === d ? 'on' : ''}" data-a="ltOn" data-v="${d}">${n} sonra</button>`).join('')}</div><input type="date" class="in" style="margin-top:10px" data-m="lt.on" min="${C.add(C.today(), 1)}" value="${lt.on}" aria-label="Açılma tarihi"></div><button class="btn" data-a="seal">Mektubu mühürle</button>${S.letters.length ? `<h3 style="margin-top:28px">Mektupların</h3>${S.letters.slice().sort((a, b) => a.on < b.on ? 1 : -1).map(l => { const r = l.on <= C.today(); return `<button class="row" data-a="${r ? 'openLetter' : 'locked'}" data-id="${l.id}"><span class="em" style="color:${r ? 'var(--act)' : 'var(--mute)'}">${g('mail', 26)}</span><span class="tx"><b>${l.opened ? fmt(l.wrote, { day: 'numeric', month: 'long', year: 'numeric' }) + ' tarihli' : r ? 'Açılmayı bekliyor' : `${num(C.diff(C.today(), l.on))} gün sonra açılacak`}</b><small>${fmt(l.on, { day: 'numeric', month: 'long', year: 'numeric' })}</small></span>${r ? GO : ''}</button>`; }).join('')}` : ''}`; };
  const shSet = () => { const s = S.set, lv = lastStats.level; const sw = (k, n, sm) => `<button class="sw" role="switch" aria-checked="${!!s[k]}" data-a="set" data-k="${k}"><span>${n}${sm ? `<br><small>${sm}</small>` : ''}</span><span class="t"></span></button>`; const tm = (k, n, sm) => `<div class="sw"><span>${n}<br><small>${sm}</small></span><span style="display:flex;align-items:center">${clock(`data-set="${k}"`, s[k], n)}${s[k] ? `<button class="x" style="margin:0" data-a="setOff" data-k="${k}" aria-label="Kapat">${IX}</button>` : ''}</span></div>`;
    return `${head('Ayarlar')}<div class="f" style="margin-top:4px"><label for="sn">Adın</label><input class="in" id="sn" data-set="name" maxlength="24" value="${esc(S.name)}"></div>
    <div class="f"><span class="lb">Görünüm</span><div class="pills">${[['auto', 'Telefonla aynı'], ['light', 'Açık'], ['dark', 'Koyu']].map(([k, n]) => `<button class="pill ${s.theme === k ? 'on' : ''}" data-a="setV" data-k="theme" data-v="${k}">${n}</button>`).join('')}</div></div>
    <div class="f"><span class="lb">Sır rengi</span><div class="pills">${D.THEMES.map(([k, n, l]) => `<button class="pill ${s.color === k ? 'on' : ''}" ${lv < l ? 'disabled style="opacity:.55"' : ''} data-a="setV" data-k="color" data-v="${k}">${n}${lv < l ? `, seviye ${l}` : ''}</button>`).join('')}</div></div>
    <div class="f">${tm('morning', 'Sabah özeti', 'O günün planını haber verir')}${tm('evening', 'Akşam hatırlatması', 'Gün bitmeden eksikleri söyler')}${sw('sound', 'Sesler')}${sw('vib', 'Titreşim')}</div>
    <div class="f"><span class="lb">Gün ne zaman biter?</span><p class="mute" style="margin:-4px 0 10px">Geç yatıyorsan gece yaptıkların önceki güne sayılsın.</p><div class="pills">${[0, 2, 4].map(n => `<button class="pill ${s.cut === n ? 'on' : ''}" data-a="setV" data-k="cut" data-n="1" data-v="${n}">${n ? `Gece 0${n}.00` : 'Gece yarısı'}</button>`).join('')}</div></div>
    <button class="btn lite" data-a="trumpet">Trompet ayarları</button>${N && !nat('notifOk') ? '<button class="btn lite" data-a="notifFix">Bildirimlere izin ver</button>' : ''}${N ? '<button class="btn lite" data-a="pinWidget">Ana ekrana widget ekle</button>' : ''}
    <div class="f"><span class="lb">Verilerin</span><p class="mute">Her şey yalnızca bu telefonda durur. Uygulamanın internet izni bile yok. Telefon değiştirecek olursan yedeğini al.</p><div class="two"><button class="btn lite" data-a="exp">Yedek al</button><button class="btn lite" data-a="imp">Yedek yükle</button></div><button class="btn warn" data-a="wipe">Her şeyi sıfırla</button></div><p class="mute" style="text-align:center;margin-top:14px"><small>Mucize ${esc(nat('ver') || '')}</small></p>`; };

  /* ---------- trompet, sayaçlar, özet ---------- */
  const cd = c => { const n = C.diff(C.today(), c.on); return n === 0 ? 'bugün' : n > 0 ? `${num(n)} gün` : `${num(-n)} gün geçti`; };
  const trSteps = () => { const a = !!nat('notifOk'), b = !!nat('batOk'); return `<button class="quest ${a ? 'ok' : ''}" ${a ? '' : 'data-a="trNotif"'}>${g(a ? 'check' : 'star', 24)}<span>Bildirimlere izin ver</span></button><button class="quest ${b ? 'ok' : ''}" ${b ? '' : 'data-a="trBat"'}>${g(b ? 'check' : 'star', 24)}<span>Pil tasarrufunu “Kısıtlama yok” yap</span></button>`; };
  const shTr = () => { const t = S.set.tr, sw = (k, n, s) => `<button class="sw" role="switch" aria-checked="${!!t[k]}" data-a="trSw" data-k="${k}"><span>${n}${s ? `<br><small>${s}</small>` : ''}</span><span class="t"></span></button>`; return `${head('Trompet')}<p class="mute">Trompet çalar ve “${esc(S.name ? S.name + ', iş vakti!' : 'İş vakti!')}” der. Sonraki 45 dakikada bitirdiğin görevler trompet başarımlarına sayılır.</p>${sw('on', 'Trompet açık')}
    ${nat('notifOk') && nat('batOk') ? '' : `<div class="qbox" style="margin-top:14px"><h3>Kaçırmaman için</h3>${trSteps()}</div>`}
    <div class="f"><span class="lb">Çalma saatleri</span>${t.t.map((h, i) => `<div class="sw"><span>${['Birinci', 'İkinci', 'Üçüncü'][i]} çağrı</span><span style="display:flex;align-items:center">${clock(`data-tr="${i}"`, h, `${i + 1}. çağrı saati`)}${h ? `<button class="x" style="margin:0" data-a="trOff" data-i="${i}" aria-label="Bu çağrıyı kapat">${IX}</button>` : ''}</span></div>`).join('')}</div>
    <div class="f"><span class="lb">Trompet sesi</span><div class="pills">${D.SOUNDS.map(([k, n]) => `<button class="pill ${t.s === k ? 'on' : ''}" data-a="trSnd" data-v="${k}">${n}</button>`).join('')}</div></div><div class="f">${sw('loud', 'Telefon sessizdeyken de çal', 'Alarm sesi düzeyinde çalar')}${sw('skip', 'Görevler bittiyse çalma')}</div><button class="btn" data-a="trTest">Şimdi dinle</button>`; };
  let cn, qt;
  const shCounts = () => `${head('Geri sayım')}${S.count.slice().sort((a, b) => a.on < b.on ? -1 : 1).map(c => `<div class="row"><span class="em">${esc(c.e)}</span><span class="tx"><b>${esc(c.n)}</b><small>${fmt(c.on, { day: 'numeric', month: 'long', year: 'numeric' })}</small></span><b class="num">${cd(c)}</b><button class="x" style="margin:0" data-a="cntDel" data-id="${esc(c.id)}" aria-label="${esc(c.n)} sayımını sil">${IX}</button></div>`).join('')}<div class="f"><span class="lb">Yeni sayım</span><div class="tt"><input class="in" style="width:62px;flex:none;text-align:center;font-size:24px;padding:4px" data-m="cn.e" maxlength="4" value="${esc(cn.e)}" aria-label="Simge"><input class="in" data-m="cn.n" maxlength="30" placeholder="Neyi bekliyorsun?" value="${esc(cn.n)}" aria-label="Adı"></div><input type="date" class="in" style="margin-top:10px" data-m="cn.on" value="${cn.on}" aria-label="Tarih"></div><button class="btn" data-a="cntAdd">Sayımı ekle</button>`;
  const shQuits = () => `${head('Bıraktıklarım')}<p class="mute">Uzak durmak istediğin şeyi yaz, geçen günleri birlikte sayalım. Kayarsan ceza yok, en iyi sayın saklanır.</p>${S.quit.map(q => `<div class="row"><span class="em">${esc(q.e)}</span><span class="tx"><b>${esc(q.n)}</b><small>En uzun ${Math.max(q.best || 0, C.clean(q))} gün</small></span><b class="num" style="font-size:20px">${C.clean(q)} gün</b><button class="link" style="padding-left:10px" data-a="qtMenu" data-id="${esc(q.id)}">Seçenekler</button></div>`).join('')}<div class="f"><span class="lb">Yeni ekle</span><div class="tt"><input class="in" style="width:62px;flex:none;text-align:center;font-size:24px;padding:4px" data-m="qt.e" maxlength="4" value="${esc(qt.e)}" aria-label="Simge"><input class="in" data-m="qt.n" maxlength="30" placeholder="Örneğin: gazlı içecek" value="${esc(qt.n)}" aria-label="Neyi bırakıyorsun"></div><div class="f"><label for="qf">Hangi günden beri</label><input type="date" id="qf" class="in" data-m="qt.from" max="${C.today()}" value="${qt.from}"></div></div><button class="btn" data-a="qtAdd">Saymaya başla</button>`;
  const shReport = () => { const m = C.add(C.monday(C.today()), -7), w = C.week(m), p = C.week(C.add(m, -7)), mx = Math.max(1, ...w.per), av = w.moods.length ? Math.round(w.moods.reduce((a, b) => a + b, 0) / w.moods.length) : 0; if (!w.total) return `${head('Haftalık özet')}<p class="mute">Geçen hafta biten görev yok. Bu haftanın özeti pazartesi burada olacak.</p>`;
    return `${head('Geçen haftan')}<p class="mute">${fmt(m, { day: 'numeric', month: 'long' })} ile ${fmt(C.add(m, 6), { day: 'numeric', month: 'long' })} arası</p><div class="bars">${w.per.map((n, i) => `<div class="${n ? '' : 'z'}"><b>${n || ''}</b><i style="height:${n / mx * 100}px"></i>${fmt(C.add(m, i), { weekday: 'short' })}</div>`).join('')}</div><div class="f">${[['Biten görev', w.total + (p.total ? `, önceki hafta ${p.total}` : '')], ['Görev bitirdiğin gün', w.days + '/7'], ['Tam çini', w.perfect], w.best && ['En verimli gün', `${fmt(w.best.d, { weekday: 'long' })}, ${w.best.n} görev`], w.top && D.CATS[w.top[0]] && ['En çok emek', D.CATS[w.top[0]].n], w.focus && ['Odak', w.focus + ' dakika'], av && ['Ruh halin', D.MOODS[av - 1].join(' ')]].filter(Boolean).map(([a, b]) => `<div class="sw"><span>${a}</span><b>${b}</b></div>`).join('')}</div><button class="btn" data-a="close">Yeni haftaya hazırım</button>`; };
  const shAll = () => { const l = S.tasks.filter(t => !t.gone); return `${head('Bütün görevlerin')}${l.length ? Object.entries(D.CATS).map(([k, c]) => { const v = l.filter(t => t.cat === k); return v.length ? `<h3 style="margin-top:18px">${c.e} ${c.n}</h3>${v.map(t => `<button class="row" data-a="open" data-id="${t.id}"><span class="em">${esc(t.emoji)}</span><span class="tx"><b>${esc(t.title)}</b><small>${REP(t)}${t.time ? ', ' + t.time.replace(':', '.') : ''}${t.doneOn ? ', bitti' : ''}</small></span><span class="go">${GO}</span></button>`).join('')}` : ''; }).join('') : '<p class="mute">Henüz görevin yok.</p>'}<button class="btn" data-a="add">Yeni görev</button>`; };
  let pk; const shPick = () => { const t = C.task(pk); return `${head('Sıradaki işin')}<div style="text-align:center;padding:10px 0"><div style="font-size:64px;line-height:1.2">${esc(t.emoji)}</div><h1>${esc(t.title)}</h1><p class="mute" style="margin-top:6px">Düşünme, sadece başla.</p></div><button class="btn" data-a="pickGo">${t.focus || 10} dakika odaklan</button><button class="btn lite" style="margin-top:10px" data-a="pickOne">Başka seç</button>`; };
  function trCheck() { const t = S.set.tr; if (t.on === null && !t.hide && nat('notifOk') && nat('batOk')) { t.on = true; nat('play', t.s); setTimeout(() => toast('Trompet kuruldu: ' + t.t.filter(Boolean).map(x => x.replace(':', '.')).join(', ')), 500); return true; } }

  /* ---------- odak arka plan sesi ---------- */
  let nz, nk = 0; const NZ = ['Sessiz', 'Yağmur', 'Dalga', 'Derin uğultu'];
  function noise(k) {
    if (nz) { try { nz.forEach(x => x.stop && x.stop()); nz[nz.length - 1].disconnect(); } catch (e) { } nz = null; } nk = k; if (!k) return;
    try {
      ac = ac || new (window.AudioContext || window.webkitAudioContext)(); ac.resume(); const n = ac.sampleRate * 6, b = ac.createBuffer(1, n, ac.sampleRate), d = b.getChannelData(0); let l = 0;
      for (let i = 0; i < n; i++) { const w = Math.random() * 2 - 1; if (k === 1) d[i] = w * .35; else { l = (l + .02 * w) / 1.02; d[i] = l * 3.2; } } const f = ac.sampleRate / 4; for (let i = 0; i < f; i++) d[i] = d[i] * (i / f) + d[n - f + i | 0] * (1 - i / f);
      const s = ac.createBufferSource(), q = ac.createBiquadFilter(), v = ac.createGain(); s.buffer = b; s.loop = true; s.loopEnd = 5.75; q.type = k === 1 ? 'highpass' : 'lowpass'; q.frequency.value = k === 1 ? 900 : k === 2 ? 700 : 260; v.gain.value = k === 1 ? .25 : .5; s.connect(q).connect(v).connect(ac.destination); s.start(); nz = [s];
      if (k === 2) { const o = ac.createOscillator(), og = ac.createGain(); o.frequency.value = .11; og.gain.value = .32; o.connect(og).connect(v.gain); o.start(); nz.push(o); } nz.push(v);
    } catch (e) { }
  }

  /* ---------- odak ---------- */
  let foT, foL; const FP = Tile.petal(1, 15, 46, 8);
  const shFocus = () => `${head('Neye odaklanacaksın?')}<div class="pills">${[5, 10, 15, 25, 45, 60].map(n => `<button class="pill ${fo.min === n ? 'on' : ''}" data-a="foMin" data-v="${n}">${n} dk</button>`).join('')}</div><div class="f"><span class="lb">Görev</span><div class="pills"><button class="pill ${!fo.task ? 'on' : ''}" data-a="foTask" data-v="">Serbest</button>${C.due(C.today()).filter(t => !(C.entry(C.today(), t.id) || {}).done).map(t => `<button class="pill ${fo.task === t.id ? 'on' : ''}" data-a="foTask" data-v="${t.id}">${esc(t.emoji)} ${esc(t.title)}</button>`).join('')}</div></div><button class="btn" data-a="foGo">Başla</button>`;
  let fo = { min: 25, task: '' };
  const left = () => S.run.end ? Math.max(0, S.run.end - C.now()) : S.run.left;
  function startFocus(min, task) { while (stack.length) close(); S.run = { min, task: task || '', end: C.now() + min * 6e4 }; save(); showFocus(); }
  function showFocus() {
    const t = S.run.task && C.task(S.run.task);
    foL = full(`${XB}<div class="breath" style="margin-bottom:0"><svg viewBox="-50 -50 100 100">${Tile.ring(12, FP, 'fill="none" stroke="#fff" stroke-opacity=".6" stroke-width=".9"')}<g id="fop"></g><path d="${Tile.star(12, .7654)}" fill="#f2b430" stroke="#13235e" stroke-width=".8"/></svg></div><div class="timer" id="fot"></div><p>${t ? esc(t.emoji + ' ' + t.title) : 'Tek iş, tek an.'}</p><div class="two" style="width:100%;max-width:340px;margin-top:26px"><button class="btn white" data-a="foPause" id="fob"></button><button class="btn ghost" data-a="foStop">Bitir</button></div><button class="btn ghost" style="margin-top:8px" data-a="foNoise" id="fon">Arka plan: ${NZ[nk].toLocaleLowerCase('tr')}</button>`, { off: () => { clearInterval(foT); noise(0); nat('keepOn', false); foL = null; render(true); } });
    nat('keepOn', true); clearInterval(foT); foT = setInterval(tickF, 250); tickF();
  }
  function tickF() { if (!S.run) return; const l = left(), q = 1 - l / (S.run.min * 6e4), n = q * 12, s = Math.ceil(l / 1000); if (!foL) return endFocus(); $('#fot').textContent = `${Math.floor(s / 60)}.${String(s % 60).padStart(2, '0')}`; $('#fob').textContent = S.run.end ? 'Duraklat' : 'Devam et'; let h = ''; const c = [P.t, P.r, P.y, '#fff']; for (let i = 0; i < 12; i++) { const o = Math.min(1, Math.max(0, n - i)); if (o) h += `<path d="${FP}" transform="rotate(${i * 30})" fill="${c[i % 4]}" stroke="#13235e" stroke-width=".9" opacity="${o}"/>`; } $('#fop').innerHTML = h; if (l <= 0) endFocus(); }
  function endFocus() { const r = S.run; if (!r) return; S.run = null; if (foL) close(foL); C.focusDone(r.min); const t = r.task && C.task(r.task); let pf = false; if (t && t.goal <= 1) { C.finish(t, C.today()); pf = isPerfect(); popId = t.id; } chord([0, 4, 7, 4, 7], .16); buzz('big'); toast(`${r.min} dakika odaklandın`); commit({ perfect: pf, wait: 1200 }); }
  const isPerfect = () => { const x = S.day[C.today()]; return !!(x && x.u >= 2 && x.n >= x.u); };

  /* ---------- nefes ---------- */
  const BR = [['Sakinleş', 'Uzun ver, yavaşla', [4, 0, 6, 0]], ['Kutu nefesi', 'Al, tut, ver, tut', [4, 4, 4, 4]], ['Uykuya doğru', 'Al 4, tut 7, ver 8', [4, 7, 8, 0]]]; let br = { k: 0, m: 1 };
  const shBreath = () => `${head('Nefes al')}<div>${BR.map(([n, d], i) => `<button class="row" data-a="brK" data-v="${i}"><span class="tx"><b>${n}</b><small>${d}</small></span><svg viewBox="-12 -12 24 24" width="32"><path d="${Tile.STAR8}" fill="${br.k === i ? 'var(--act)' : 'none'}" stroke="var(--act)" stroke-width="1.500"/></svg></button>`).join('')}</div><div class="f"><span class="lb">Süre</span><div class="pills">${[1, 3, 5].map(n => `<button class="pill ${br.m === n ? 'on' : ''}" data-a="brM" data-v="${n}">${n} dakika</button>`).join('')}</div></div><button class="btn" data-a="brGo">Başla</button><p class="mute" style="margin-top:12px;text-align:center"><small>Başın dönerse dur ve normal nefesine dön.</small></p>`;
  function runBreath() {
    close(); const pt = BR[br.k][2], end = Date.now() + br.m * 6e4; let live = true, tm;
    const L = full(`${XB}<div class="breath"><svg viewBox="-50 -50 100 100"><g class="a" id="bra">${Tile.ring(10, Tile.petal(0, 8, 48, 9), 'fill="#fff" fill-opacity=".28" stroke="#fff" stroke-width=".7"', .5)}${Tile.ring(10, Tile.petal(1, 8, 42, 8), 'fill="#5fd0d8" stroke="#13235e" stroke-width=".8"')}</g><path d="${Tile.star(8, .7654)}" fill="#f2b430" stroke="#13235e" stroke-width=".8"/></svg></div><h1 id="brt" style="font-size:36px" aria-live="polite">Hazırlan</h1><p id="brn" class="num" style="font-size:24px;margin-top:6px;min-height:34px"></p>`, { bg: '#0a6d78', off: () => { live = false; clearTimeout(tm); nat('keepOn', false); } });
    nat('keepOn', true); let ph = 0;
    const step = () => { if (!live) return; if (ph === 0 && Date.now() >= end - 1500) { close(L); C.breathDone(); toast('Güzeldi. Bir nefes daha hafifledin.'); chord([0, 4, 7], .15); commit(); return; } const n = pt[ph]; if (!n) { ph = (ph + 1) % 4; return step(); } $('#brt').textContent = ['Nefes al', 'Tut', 'Nefes ver', 'Tut'][ph]; const a = $('#bra'); a.style.transitionDuration = n + 's'; if (ph === 0) a.style.transform = 'scale(1)'; if (ph === 2) a.style.transform = 'scale(.42)'; if (ph === 0) ting(0, .12); if (ph === 2) ting(4, .1); buzz('s'); let k = n; const cd = () => { if (!live) return; if (k === 0) { ph = (ph + 1) % 4; return step(); } $('#brn').textContent = k--; tm = setTimeout(cd, 1000); }; cd(); };
    tm = setTimeout(step, 1400);
  }

  /* ---------- paylaşım görseli ---------- */
  async function shareCard(a) {
    const c = document.createElement('canvas'); c.width = 1080; c.height = 1350; const x = c.getContext('2d'), R = cR(a); await document.fonts.ready;
    const load = s => new Promise((r, j) => { const i = new Image(); i.onload = () => r(i); i.onerror = j; i.src = Tile.uri(s.replace('<svg ', '<svg width="800" height="800" ')); });
    const t = await load(Tile.achSvg(a.id, R, a.gl || 'gem', 'glaze')); x.fillStyle = ['', '#2148b8', '#0c7f8b', '#1a3a9a', '#a92f18', '#5b3590'][R]; x.fillRect(0, 0, 1080, 1350);
    x.globalAlpha = .1; for (let i = 0; i < 5; i++) for (let j = 0; j < 7; j++) x.drawImage(t, i * 216, j * 216 - 60, 216, 216); x.globalAlpha = 1;
    x.fillStyle = '#fff'; x.fillRect(228, 148, 624, 624); x.drawImage(t, 240, 160, 600, 600); x.textAlign = 'center'; x.font = '700 40px Gabarito'; x.fillText(`${D.RAR[R].n} başarım`, 540, 868);
    let fs = 96; do { x.font = `800 ${fs}px Gabarito`; fs -= 4; } while (x.measureText(nm(a)).width > 960 && fs > 40); x.fillText(nm(a), 540, 980);
    x.font = '500 40px Hanken'; const w = ds(a).split(' '); let l = '', y = 1060; for (const q of w) { if (x.measureText(l + q).width > 860) { x.fillText(l.trim(), 540, y); y += 54; l = ''; } l += q + ' '; } x.fillText(l.trim(), 540, y);
    x.font = '700 40px Gabarito'; x.fillText(S.name ? `${S.name}, Mucize` : 'Mucize', 540, 1290); return c.toDataURL('image/png');
  }

  /* ---------- karşılama ---------- */
  let ob = 0, obP = new Set();
  function onboard() {
    const L = full('', {}); L.hold = true; L.draw = () => {
      const b = ['', '', ''];
      b[0] = `<div class="bigt" id="obt">${Tile.day([P.k, P.r, P.t, P.y, P.g, P.m].map((c, i) => ({ id: i, c, done: 1 })), { seed: 'mucize' })}</div><h1 style="font-size:46px">Mucize</h1><p style="max-width:310px;margin:10px auto 28px;font-size:17px">Her görev bir yaprak boyar. Her gün bir çini olur. Her başarım duvarına eklenir.</p><button class="btn white" data-a="obN">Başla</button>`;
      b[1] = `<h1 style="margin-bottom:8px">Sana nasıl seslenelim?</h1><p style="margin-bottom:22px">Hesap açmak yok, bilgilerin telefonundan çıkmaz.</p><input class="in" id="obn" maxlength="24" placeholder="Adın" value="${esc(S.name)}" aria-label="Adın" style="text-align:center;color:#13235e;background:#fff;font-size:20px"><button class="btn white" style="margin-top:16px" data-a="obN">Devam</button><button class="btn ghost" data-a="obN">Şimdilik geç</button>`;
      b[2] = `<h1 style="margin-bottom:8px">Neyle başlayalım?</h1><p style="margin-bottom:20px">Az seç, sonra eklersin. İki tane yeter.</p><div class="pills" style="justify-content:center">${D.PACKS.filter(p => ['sabah', 'aksam', 'su', 'hareket', 'zihin', 'ders', 'ev', 'zor'].includes(p.id)).map(p => `<button class="pill" style="${obP.has(p.id) ? 'background:#fff;color:#13235e' : 'background:var(--deep);color:#fff'}" aria-pressed="${obP.has(p.id)}" data-a="obP" data-id="${p.id}">${g(p.g, 20)}${p.n}</button>`).join('')}</div><button class="btn white" style="margin-top:28px" data-a="obEnd">${obP.size ? 'Bunlarla başla' : 'Boş başla'}</button>`;
      L.el.innerHTML = `<div class="bgp"></div><div style="width:100%;max-width:380px">${b[ob]}</div>`;
    }; L.draw(); return L;
  }

  /* ---------- eylemler ---------- */
  const closeAll = () => { while (stack.length && !stack[stack.length - 1].hold) close(); };
  const openEdit = t => { ed = JSON.parse(JSON.stringify(t)); emoOpen = false; autoE = !C.task(t.id); sheet(shEdit); };
  const M = { get ed() { return ed; }, get cu() { return cu; }, get rw() { return rw; }, get lt() { return lt; }, get cn() { return cn; }, get qt() { return qt; } };
  const put = (path, v) => { const k = path.split('.'), l = k.pop(); let o = M; for (const x of k) o = o[x]; o[l] = v; };
  const val = path => path.split('.').reduce((o, k) => o[k], M);
  function tapped(t, d, el, r) {
    const today = d === C.today();
    if (r === 'done') { popId = t.id; const i = C.doneCount(d) - 1; ting(Math.min(i, 10)); buzz('tap'); if (el) { const b = el.getBoundingClientRect(), p = document.createElement('div'); p.className = 'plus'; p.textContent = '+10'; p.style.left = b.left + 8 + 'px'; p.style.top = b.top - 6 + 'px'; document.body.append(p); setTimeout(() => p.remove(), 1000); } }
    else if (r === 'step') { ting(0, .15); buzz('s'); }
    commit({ perfect: r === 'done' && today && isPerfect() });
  }
  const ACT = {
    trNotif: () => { if (S.asked) nat('notifFix'); else { S.asked = 1; nat('askNotif'); } }, trBat: () => nat('askBat'), trHide: () => { S.set.tr.hide = true; save(); render(true); toast('Keşfet sayfasından istediğin zaman kurabilirsin'); },
    trumpet: () => sheet(shTr), trSw: (e, d) => { const t = S.set.tr; t[d.k] = !t[d.k]; if (d.k === 'on' && t.on && !nat('notifOk')) nat('askNotif'); commit(); }, trOff: (e, d) => { S.set.tr.t[+d.i] = ''; commit(); }, trSnd: (e, d) => { S.set.tr.s = d.v; nat('play', d.v); commit(); }, trTest: () => { nat('play', S.set.tr.s); toast(S.name ? `${S.name}, iş vakti!` : 'İş vakti!'); },
    pickOne: () => { const l = C.due(C.today()).filter(t => !(C.entry(C.today(), t.id) || {}).done); if (!l.length) return toast('Bugün bekleyen görevin yok.'); const o = l.filter(t => t.id !== pk); pk = (o.length ? o : l)[Math.floor(Math.random() * (o.length || l.length))].id; ting(4); const L = stack[stack.length - 1]; if (L && L.fn === shPick) redo(); else sheet(shPick); }, pickGo: () => startFocus(C.task(pk).focus || 10, pk),
    counts: () => { cn = { e: '🎯', n: '', on: C.add(C.today(), 7) }; sheet(shCounts); }, cntAdd: () => { if (!cn.n.trim() || !cn.on) return toast('Bir ad ve tarih gir.'); S.count.push({ id: C.id(), e: cn.e.trim() || '🎯', n: cn.n.trim(), on: cn.on }); cn = { e: '🎯', n: '', on: cn.on }; commit(); }, cntDel: (e, d) => { const o = S.count; S.count = o.filter(c => c.id !== d.id); commit(); toast('Sayım silindi', 'Geri al', () => { S.count = o; commit(); }); },
    quits: () => { qt = { e: '🚫', n: '', from: C.today() }; sheet(shQuits); }, qtAdd: () => { if (!qt.n.trim()) return toast('Neyi bıraktığını yaz.'); if (!qt.from || qt.from > C.today()) return toast('Bugün ya da önceki bir gün seç.'); S.quit.push({ id: C.id(), e: qt.e.trim() || '🚫', n: qt.n.trim(), from: qt.from, best: 0 }); qt = { e: '🚫', n: '', from: C.today() }; commit(); },
    qtMenu: (e, d) => { const q = S.quit.find(x => x.id === d.id); sheet(() => `${head(esc(q.n))}<p class="mute">${C.clean(q)} gündür uzaksın. Kaydıysan sorun değil, geçen günler boşa gitmedi.</p><button class="btn" data-a="qtReset" data-id="${esc(q.id)}">Bugünden yeniden başla</button><button class="btn warn" data-a="qtDel" data-id="${esc(q.id)}">Listeden kaldır</button>`); }, qtReset: (e, d) => { const q = S.quit.find(x => x.id === d.id); q.best = Math.max(q.best || 0, C.clean(q)); q.from = C.today(); close(); commit(); toast('Yeni bir başlangıç. Yanındayız.'); }, qtDel: (e, d) => { S.quit = S.quit.filter(x => x.id !== d.id); close(); commit(); },
    report: () => { S.wr = C.monday(C.today()); save(); render(true); sheet(shReport); }, allTasks: () => sheet(shAll), foNoise: () => { noise((nk + 1) % NZ.length); $('#fon').textContent = 'Arka plan: ' + NZ[nk].toLocaleLowerCase('tr'); },
    close: () => { const L = stack[stack.length - 1]; if (L && !L.hold) close(L); }, yes: () => { const L = stack[stack.length - 1]; close(L); L.yes(); },
    skipAll: () => { queue.length = 0; ACT.close(); render(true); },
    tab: (e, d) => { closeAll(); tab = d.t; sel = C.today(); calOff = 0; render(); },
    day: (e, d) => { sel = d.d; render(true); if (e.textContent.includes(' ')) { const w = $('#week .sel'); if (w) w.scrollIntoView({ inline: 'center', block: 'nearest' }); } },
    calDay: (e, d) => { if (d.d > C.today() || C.diff(d.d, C.today()) > 27) { const n = C.doneCount(d.d); toast(d.d > C.today() ? 'O güne daha var.' : `${fmt(d.d, { day: 'numeric', month: 'long' })}: ${n} görev bitti`); return; } tab = 'bugun'; sel = d.d; render(); },
    cal: (e, d) => { calOff = Math.min(0, calOff + +d.v); render(true); }, filter: (e, d) => { filter = d.k; render(true); },
    tap: (e, d) => { const t = C.task(d.id); if (!C.mutable(sel)) return toast(sel > C.today() ? 'Bu yaprağın günü gelmedi.' : 'Sadece dünü ve bugünü değiştirebilirsin.'); tapped(t, sel, e, C.tap(t, sel)); },
    tapClose: (e, d) => { const t = C.task(d.id), day = tab === 'bugun' ? sel : C.today(), x = (C.entry(day, t.id) || {}).done; close(); if (x) { C.tap(t, day); tapped(t, day, null, 'undo'); } else { C.finish(t, day); tapped(t, day, null, 'done'); } },
    sub: (e, d) => { const t = C.task(d.id), day = tab === 'bugun' ? sel : C.today(), r = C.tapSub(t, day, d.s); if (r === 'done') close(); tapped(t, day, null, r); },
    cnt: (e, d) => { const t = C.task(d.id), day = tab === 'bugun' ? sel : C.today(), x = C.entry(day, t.id) || {}, was = x.done, n = Math.max(0, (x.n || 0) + +d.v); C.setCount(t, day, n); const now = (C.entry(day, t.id) || {}).done; tapped(t, day, null, now && !was ? 'done' : 'step'); },
    open: (e, d) => sheet(shTask(d.id)),
    add: () => { const d = tab === 'bugun' && sel > C.today() ? sel : C.today(); openEdit(C.newTask({ own: true, start: d })); if (!N) setTimeout(() => { const i = $('#et'); if (i) i.focus({ preventScroll: true }); }, 280); },
    edit: (e, d) => { close(); openEdit(C.task(d.id)); },
    del: (e, d) => { const t = C.task(d.id); close(); C.remove(t); commit(); toast('Görev silindi', 'Geri al', () => { C.restore(t); commit(); }); },
    skip: (e, d) => { const t = C.task(d.id), s0 = t.start, day = tab === 'bugun' ? sel : C.today(); close(); C.skip(t, day, true); commit(); toast(t.rep === 'once' ? 'Yarına atıldı' : 'Bugünlük geçildi', 'Geri al', () => { if (t.rep === 'once') { t.start = s0; C.stamp(C.today()); } else C.skip(t, day, false); commit(); }); },
    unskip: (e, d) => { C.skip(C.task(d.id), sel, false); commit(); },
    emoji: () => { emoOpen = !emoOpen; redo(); }, setEmo: (e, d) => { ed.emoji = d.v; emoOpen = false; autoE = false; redo(); },
    ed: (e, d) => { ed[d.k] = d.n ? +d.v : d.v; if (d.k === 'slot') { ed.time = ''; ed.remind = false; } if (d.k === 'rep' && d.v === 'weekly' && !ed.days.length) ed.days = [C.dow(C.today())]; if (d.k === 'rep' && d.v === 'monthly') ed.dom = +C.today().slice(8); redo(); },
    edDay: (e, d) => { const v = +d.v, i = ed.days.indexOf(v); if (i < 0) ed.days.push(v); else if (ed.days.length > 1) ed.days.splice(i, 1); redo(); },
    edCat: (e, d) => { const same = ed.color === D.CATS[ed.cat].c; ed.cat = d.v; ed._c = 1; if (same) ed.color = D.CATS[d.v].c; const h = e.parentNode.scrollLeft; redo(); const p = $(`.sheet [data-a=edCat][data-v=${d.v}]`); if (p) p.parentNode.scrollLeft = h; },
    noTime: () => { ed.time = ''; ed.remind = false; redo(); }, remind: () => { ed.remind = !ed.remind; if (ed.remind) nat('askNotif'); redo(); },
    det: () => { ed._o = !ed._o; }, subAdd: () => { ed._o = true; ed.sub.push({ id: C.id(), t: '' }); ed.goal = 1; redo(); const i = document.querySelectorAll('[data-m^="ed.sub"]'); i[i.length - 1].focus(); }, subDel: (e, d) => { ed.sub.splice(+d.i, 1); redo(); },
    inc: (e, d) => { const lim = { 'ed.goal': [1, 99], 'ed.dom': [1, 31], 'cu.days': [2, 365], 'cu.min': [1, 20], 'cu.goal': [2, 1000] }[d.k], v = val(d.k), big = d.k === 'cu.goal' && (v >= 20 || (v === 20 && +d.v > 0)) ? 5 : 1; put(d.k, Math.max(lim[0], Math.min(lim[1], v + d.v * big))); redo(); },
    saveTask: () => {
      ed.title = ed.title.trim(); if (!ed.title) { toast('Önce göreve bir ad ver.'); const i = $('#et'); if (i) i.focus(); return; } ed.sub = ed.sub.filter(s => s.t.trim()); if (ed.sub.length) ed.goal = 1; if (!/^\d{4}-\d\d-\d\d$/.test(ed.start)) ed.start = C.today(); if (!ed.time) ed.remind = false; delete ed._o; delete ed._c;
      const old = C.task(ed.id); close(); if (old) { if (old.rep === 'once' && ed.rep !== 'once') { ed.doneOn = null; if (ed.start > C.today()) ed.start = C.today(); } Object.assign(old, ed); C.stamp(C.today()); commit(); toast('Kaydedildi'); } else { C.addTask(ed); if (ed.rep === 'once' && ed.start > C.today()) toast(`${fmt(ed.start, { day: 'numeric', month: 'long' })} gününe eklendi`); else if (!C.isDue(ed, C.today())) toast('Eklendi, günü gelince görünecek'); else toast('Yeni yaprak eklendi'); if (tab !== 'bugun') { tab = 'bugun'; sel = C.today(); } commit(); }
    },
    pack: (e, d) => { const p = D.PACKS.find(x => x.id === d.id); picks = {}; p.t.forEach((t, i) => picks[i] = !S.tasks.some(x => !x.gone && x.title === t.title)); sheet(shPack(p)); }, pick: (e, d) => { picks[d.i] = !picks[d.i]; redo(); },
    packAdd: (e, d) => { const p = D.PACKS.find(x => x.id === d.id), n = p.t.filter((t, i) => picks[i]); n.forEach(t => C.addTask(C.fromPack(t, p.id))); S.ev.packs++; if (!S.ev.packIds.includes(p.id)) S.ev.packIds.push(p.id); close(); tab = 'bugun'; sel = C.today(); commit(); $('#view').scrollTop = 0; toast(`${n.length} görev eklendi`); },
    ach: (e, d) => sheet(shAch(find(d.id))),
    share: async (e, d) => { const a = find(d.id); try { const u = await shareCard(a); if (N) nat('share', u.split(',')[1], `${nm(a)}: ${ds(a)}`); else { const l = document.createElement('a'); l.href = u; l.download = 'mucize.png'; l.click(); } S.ev.shared++; commit({ wait: 1500 }); } catch (x) { toast('Görsel hazırlanamadı, tekrar dene.'); } },
    newCustom: () => { cu = { id: 'o' + C.id(), name: '', type: 'run', days: 10, min: 2, goal: 30, task: '', cat: '', gl: 'gem', from: C.today() }; sheet(shCustom); }, cu: (e, d) => { const h = e.closest('.hs'), x = h && h.scrollLeft; cu[d.k] = d.v; redo(); if (h) { const p = $(`.sheet [data-a=cu][data-k=${d.k}][data-v="${d.v}"]`); if (p) p.parentNode.scrollLeft = x; } },
    saveCustom: () => { cu.name = cu.name.trim(); if (!cu.name) { toast('Başarımına bir ad ver.'); $('#cn').focus(); return; } if (cu.type === 'run') cu.task = ''; else if (cu.task) cu.cat = ''; S.custom.unshift(cu); close(); commit(); toast('Başarımın kuruldu, sayım başladı'); },
    delCustom: (e, d) => ask('Başarım silinsin mi?', 'Çinisi de duvarından kalkar.', 'Sil', () => { S.custom = S.custom.filter(c => c.id !== d.id); close(); commit(); }, true),
    streak: () => sheet(shStreak), shop: () => sheet(shShop), buy: (e, d) => { const r = S.rewards.find(x => x.id === d.id); if (C.gold() < r.p) return; S.spent += r.p; S.buys.push({ r: r.id, t: r.t, at: C.now(), p: r.p }); chord([5, 7]); toast(`${r.e} ${r.t}: hak ettin!`); rain([P.y], 24); commit({ wait: 1400 }); }, buyBead: () => { if (C.gold() < 150 || S.beads > 2) return; S.spent += 150; S.beads++; chord([4, 7]); commit(); toast('Boncuk cebinde'); },
    editRew: (e, d) => { const r = S.rewards.find(x => x.id === d.id); rw = r ? Object.assign({}, r) : { id: C.id(), e: '🎁', t: '', p: 100, _n: 1 }; sheet(shRew); }, rwP: (e, d) => { rw.p = +d.v; redo(); }, saveRew: () => { if (!rw.t.trim()) return toast('Ödüle bir ad ver.'); const r = S.rewards.find(x => x.id === rw.id); rw.e = rw.e.trim() || '🎁'; delete rw._n; if (r) Object.assign(r, rw); else S.rewards.push(rw); close(); commit(); }, delRew: () => { S.rewards = S.rewards.filter(x => x.id !== rw.id); close(); commit(); },
    journal: () => { sheet(shJournal); }, mood: (e, d) => { const t = $('#jt').value, k = C.today(); const j = S.journal[k] = S.journal[k] || {}; j.m = +d.v; if (t.trim()) j.t = t.trim(); ting(+d.v); buzz('s'); commit(); }, saveJ: () => { const v = $('#jt').value.trim(), k = C.today(), j = S.journal[k] || {}; if (!v && !j.m) return toast('Bir ruh hali seç ya da bir şey yaz.'); if (v) j.t = v; else delete j.t; if (j.m || j.t) S.journal[k] = j; else delete S.journal[k]; close(); commit(); toast('Günlüğüne kaydedildi'); },
    letters: () => { lt = lt || { t: '', on: plus(1) }; sheet(shLetters); }, ltOn: (e, d) => { lt.on = d.v; redo(); }, locked: () => toast('Daha vakti gelmedi. Sabır da bir çinidir.'),
    seal: () => { if (!lt.t.trim()) return toast('Mektubun henüz boş.'); if (!(lt.on > C.today())) return toast('Yarından sonraki bir gün seç.'); S.letters.push({ id: C.id(), t: lt.t.trim(), on: lt.on, wrote: C.today() }); const o = lt.on; lt = null; close(); chord([7, 4, 0], .12); nat('askNotif'); commit(); toast(`Mühürlendi. ${fmt(o, { day: 'numeric', month: 'long', year: 'numeric' })} günü açılacak`); },
    openLetter: (e, d) => { const l = S.letters.find(x => x.id === d.id); const f = !l.opened; l.opened = l.opened || C.now(); full(`${XB}<h2>${fmt(l.wrote, { day: 'numeric', month: 'long', year: 'numeric' })} günü yazdın</h2><div class="letter">${esc(l.t)}</div><button class="btn white" style="max-width:360px" data-a="close">Sakla</button>`, { off: () => { if (f) commit(); } }); if (f) { chord([0, 4, 7], .2); save(); } },
    focus: () => { if (S.run) return ACT.focusBack(); fo.task = ''; sheet(shFocus); }, focusTask: (e, d) => { if (S.run) return ACT.focusBack(); const t = C.task(d.id); if (t.focus) return startFocus(t.focus, t.id); close(); fo.task = t.id; sheet(shFocus); }, focusBack: () => { closeAll(); showFocus(); }, foMin: (e, d) => { fo.min = +d.v; redo(); }, foTask: (e, d) => { fo.task = d.v; const t = C.task(d.v); if (t && t.focus) fo.min = t.focus; redo(); }, foGo: () => { nat('askNotif'); startFocus(fo.min, fo.task); },
    foPause: () => { if (S.run.end) { S.run.left = left(); S.run.end = 0; } else { S.run.end = C.now() + S.run.left; } save(); tickF(); }, foStop: () => ask('Odağı bitirelim mi?', 'Bu süre toplamına eklenmez.', 'Bitir', () => { S.run = null; if (foL) close(foL); save(); render(true); }),
    breath: () => sheet(shBreath), brK: (e, d) => { br.k = +d.v; redo(); }, brM: (e, d) => { br.m = +d.v; redo(); }, brGo: runBreath,
    settings: () => sheet(shSet), set: (e, d) => { S.set[d.k] = !S.set[d.k]; save(); redo(); if (S.set[d.k]) d.k === 'sound' ? ting(4) : buzz('big'); }, setV: (e, d) => { S.set[d.k] = d.n ? +d.v : d.v; theme(); if (d.k === 'cut') sel = C.today(); save(); render(true); redo(); }, setOff: (e, d) => { S.set[d.k] = ''; save(); redo(); }, notifFix: () => nat('notifFix'), pinWidget: () => { push(); if (!nat('pinWidget')) toast('Ana ekrana uzun bas, Widget’lar bölümünden Mucize’yi seç.'); },
    exp: () => { const j = JSON.stringify(S), n = `mucize-yedek-${C.today()}.json`; if (N) nat('exportFile', n, j); else { const l = document.createElement('a'); l.href = URL.createObjectURL(new Blob([j])); l.download = n; l.click(); } }, imp: () => { if (N) nat('importFile'); else { const i = document.createElement('input'); i.type = 'file'; i.onchange = () => i.files[0].text().then(window.onImport); i.click(); } },
    wipe: () => ask('Her şey silinsin mi?', 'Görevlerin, başarımların, günlüğün ve mektupların kalıcı olarak silinir. Geri alınamaz.', 'Hepsini sil', () => { S = C.load(null); save(); nat('sync', '[]'); nat('widget', '{}'); location.reload(); }, true),
    obN: () => { if (ob === 1) S.name = ($('#obn').value || '').trim(); ob++; stack[0].draw(); ting(ob * 2); }, obP: (e, d) => { obP.has(d.id) ? obP.delete(d.id) : obP.add(d.id); stack[0].draw(); ting(obP.size); buzz('s'); },
    obEnd: () => { for (const i of obP) { const p = D.PACKS.find(x => x.id === i); p.t.forEach(t => { if (!S.tasks.some(x => x.title === t.title)) C.addTask(C.fromPack(t, i)); }); } S.on = true; stack[0].hold = false; close(stack[0]); S.asked = 1; nat('askNotif'); C.award(); save(); render(); }
  };
  document.addEventListener('click', e => { if (e.target.type === 'time' && !N) { try { e.target.showPicker(); } catch (x) { } } const el = e.target.closest('[data-a]'); if (!el || el.disabled) return; const f = ACT[el.dataset.a]; if (f) f(el, el.dataset); });
  document.addEventListener('input', e => {
    const m = e.target.dataset.m, st = e.target.dataset.set; if (m) { put(m, e.target.value);
      if (m === 'ed.title' && autoE) { const gs = C.guess(ed.title); if (gs) { ed.emoji = gs.emoji; if (!ed._c) { ed.cat = gs.cat; ed.color = D.CATS[gs.cat].c; } $('.emj').textContent = ed.emoji; document.querySelectorAll('.sheet [data-a=edCat]').forEach(b => b.classList.toggle('on', b.dataset.v === ed.cat)); } } }
    if (st === 'name') { S.name = e.target.value.trim(); save(); render(true); }
  });
  document.addEventListener('change', e => { const m = e.target.dataset.m, st = e.target.dataset.set; if (m === 'ed.time') { if (ed.time && !ed.remind) { ed.remind = true; nat('askNotif'); } redo(); } if (m === 'lt.on') redo(); if (e.target.dataset.tr) { S.set.tr.t[+e.target.dataset.tr] = e.target.value; commit(); } if (st && st !== 'name') { S.set[st] = e.target.value; if (e.target.value) nat('askNotif'); save(); redo(); } });
  document.addEventListener('keydown', e => { if (e.key === 'Escape') window.onBack(); if (e.key === 'Enter' && e.target.id === 'et') { e.preventDefault(); e.target.blur(); } });

  /* ---------- telefonla köprü ---------- */
  window.onBack = () => { const L = stack[stack.length - 1]; if (L) { if (L.hold) { if (ob > 0) { if (ob === 1) S.name = ($('#obn').value || '').trim(); ob--; L.draw(); return true; } return false; } close(L); return true; } if (tab !== 'bugun' || sel !== C.today()) { tab = 'bugun'; sel = C.today(); render(); return true; } return false; };
  window.setInsets = (t, b) => { document.documentElement.style.setProperty('--top', t + 'px'); document.documentElement.style.setProperty('--bot', b + 'px'); };
  window.onImport = txt => { let o; try { o = JSON.parse(txt); } catch (e) { } if (!C.valid(o)) return toast('Bu dosya bir Mucize yedeği değil.'); ask('Yedek yüklensin mi?', `Yedekte ${o.tasks.filter(t => !t.gone).length} görev ve ${Object.keys(o.un || {}).length} başarım var. Şu anki verilerin yerine geçer.`, 'Yükle', () => { S = C.load(o); S.on = true; S.run = null; closeAll(); theme(); sel = C.today(); save(); render(); toast('Yedek yüklendi'); }); };
  window.onExported = ok => toast(ok ? 'Yedek kaydedildi' : 'Yedek kaydedilemedi');
  window.onResume = () => { if (!booted || !S.on) return; wake(); };
  function wake() {
    if (stack.length && stack[stack.length - 1].fn === shSet) redo();
    const t = C.today(); if (S.seen !== t && !S.run && !stack.some(L => L.hold || L.el.querySelector('textarea'))) { closeAll(); tab = 'bugun'; sel = t; }
    if (S.seen !== t) { if (sel === S.seen || !sel) sel = t; const n = C.protect(); S.seen = t; C.stamp(t); if (n) setTimeout(() => toast(n > 1 ? `${n} nazar boncuğu serini korudu` : 'Nazar boncuğun serini korudu'), 900); }
    trCheck(); if (!sel) sel = t; let p = []; try { p = JSON.parse(nat('drain') || '[]'); } catch (e) { } C.drain(p);
    if (S.run && S.run.end && S.run.end <= C.now()) { endFocus(); return; }
    commit(); if (S.run && !foL) showFocus();
  }
  setInterval(() => { if (booted && S.on && S.seen !== C.today() && !stack.length) wake(); }, 20000);
  window.onNight = () => { theme(); render(true); redo(); };
  matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => { theme(); render(true); });
  window.addEventListener('error', e => console.error('HATA', e.message, e.lineno));

  function boot() {
    let o = null; try { o = JSON.parse(N ? nat('load') || 'null' : localStorage.getItem('mucize')); } catch (e) { }
    S = C.load(C.valid(o) ? o : null); sel = C.today(); theme(); lastStats = C.stats(); lastStats.gold = C.gold(lastStats); booted = true;
    if (!S.on) { S.seen = sel; onboard(); render(); } else { render(); wake(); }
    nat('ready');
  }
  window.App = { get S() { return S; }, commit, render, reload: boot };
  boot();
})();
