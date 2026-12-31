/* Mantık katmanı: arayüzden bağımsız, node ile test edilir */
(function (G) {
  const D = G.D;
  const C = { now: () => Date.now() };
  const pad = n => String(n).padStart(2, '0');
  const ds = x => `${x.getFullYear()}-${pad(x.getMonth() + 1)}-${pad(x.getDate())}`;
  const dt = (s, h, m) => { const [y, mo, d] = s.split('-').map(Number); return new Date(y, mo - 1, d, h == null ? 12 : h, m || 0); };
  const add = (s, n) => { const x = dt(s); x.setDate(x.getDate() + n); return ds(x); };
  const diff = (a, b) => Math.round((Date.UTC(...ymd(b)) - Date.UTC(...ymd(a))) / 864e5);
  const ymd = s => { const [y, m, d] = s.split('-').map(Number); return [y, m - 1, d]; };
  const dow = s => dt(s).getDay();
  const id = () => Math.random().toString(36).slice(2, 9) + (C.now() % 1e6).toString(36);

  const fresh = () => ({
    v: 1, name: '', on: false, created: C.now(), tasks: [], log: {}, day: {}, frozen: {}, beads: 1, beadAt: '',
    un: {}, q: {}, custom: [], rewards: D.SHOP.map(([e, t, p]) => ({ id: id(), e, t, p })), buys: [], spent: 0,
    journal: {}, letters: [], ev: { breath: 0, breathLog: {}, chest: {}, progN: 0, listN: 0, focus: {}, focusN: 0, focusMax: 0, packs: 0, packIds: [], created: {}, shared: 0, overdue: 0 }, run: null,
    set: { theme: 'auto', color: 'kobalt', sound: true, vib: true, morning: '', evening: '21:00', cut: 0, tr: { on: null, t: ['09:00', '14:00', '20:00'], s: 'hucum', loud: false, skip: false, hide: false, say: true } }, seen: '', w: {}, quit: [], count: [], mine: [], lists: [], prog: null, progDone: {}, own: {}
  });
  let S = fresh();
  C.get = () => S;
  C.load = o => {
    const f = fresh(); S = Object.assign(f, o || {});
    const b = fresh(); S.ev = Object.assign(b.ev, S.ev); { const d = b.set.tr; S.set = Object.assign(b.set, S.set); S.set.tr = Object.assign(d, S.set.tr); if (!Array.isArray(S.set.tr.t) || S.set.tr.t.length !== 3) S.set.tr.t = ['09:00', '14:00', '20:00']; }
    for (const k of ['tasks', 'custom', 'rewards', 'buys', 'letters', 'quit', 'count', 'mine', 'lists']) if (!Array.isArray(S[k])) S[k] = [];
    for (const k of ['log', 'day', 'frozen', 'un', 'q', 'journal', 'w', 'progDone', 'own']) if (!S[k] || typeof S[k] !== 'object' || Array.isArray(S[k])) S[k] = {};
    return S;
  };
  C.fresh = fresh;
  C.valid = o => !!(o && typeof o === 'object' && Array.isArray(o.tasks) && o.log && typeof o.log === 'object' && !Array.isArray(o.log) && o.v &&
    o.tasks.every(t => t && /^\w+$/.test(t.id) && D.CATS[t.cat] && Array.isArray(t.sub) && Array.isArray(t.days) && typeof t.title === 'string' && /^\d{4}-\d\d-\d\d$/.test(t.start)) && Object.keys(o.log).every(k => /^\d{4}-\d\d-\d\d$/.test(k)));

  C.dayOf = ms => ds(new Date(ms - (S.set.cut || 0) * 36e5));
  C.today = () => C.dayOf(C.now());
  Object.assign(C, { ds, dt, add, diff, dow, id });

  /* ---- görevler ---- */
  C.newTask = o => Object.assign({ id: id(), title: '', emoji: '⭐', color: 'k', cat: 'bakim', rep: 'daily', days: [], dom: 1, start: C.today(), end: null, doneOn: null, slot: 'her', time: '', remind: false, goal: 1, unit: '', sub: [], focus: 0, note: '', made: C.now(), own: false, src: '' }, o || {});
  C.fromPack = (t, p) => {
    const days = t.days || [];
    return C.newTask({ title: t.title, emoji: t.emoji, cat: t.cat, color: D.CATS[t.cat].c, slot: t.slot, goal: t.goal || 1, unit: t.unit || '', focus: t.focus || 0, rep: days.length ? 'weekly' : 'daily', days, sub: (t.sub || []).map(x => ({ id: id(), t: x })), src: p || '' });
  };
  C.guess = title => { const s = title.toLocaleLowerCase('tr'); for (const [re, e, c] of D.GUESS) if (new RegExp(re).test(s)) return { emoji: e, cat: c }; return null; };
  C.addTask = t => { S.tasks.push(t); const d = C.today(); if (t.own) S.ev.created[d] = (S.ev.created[d] || 0) + 1; C.stamp(d); return t; };
  C.task = i => S.tasks.find(t => t.id === i);
  C.remove = t => { const d = C.today(), e = C.entry(d, t.id); t.end = e && (e.done) ? add(d, 1) : d; t.gone = true; C.stamp(d); };
  C.restore = t => { t.end = null; delete t.gone; C.stamp(C.today()); };

  C.isDue = (t, d) => {
    const today = C.today();
    if (t.rep === 'once') {
      if (t.doneOn) return t.doneOn === d;
      if (t.end && d >= t.end) return false;
      const eff = t.start < today ? today : t.start;
      return eff === d;
    }
    if (d < t.start || (t.end && d >= t.end)) return false;
    if (t.rep === 'weekly') return t.days.includes(dow(d));
    if (t.rep === 'monthly') { const x = dt(d), last = new Date(x.getFullYear(), x.getMonth() + 1, 0).getDate(); return x.getDate() === Math.min(t.dom, last); }
    return true;
  };
  C.entry = (d, i) => (S.log[d] || {})[i];
  C.mutable = d => { const t = C.today(); return d === t || d === add(t, -1); };
  C.late = t => t.rep === 'once' && !t.doneOn && t.start < C.today();
  const slotIx = { sabah: 0, ogle: 1, aksam: 2, her: 3 };
  C.slotOf = t => { if (!t.time) return t.slot; const h = +t.time.slice(0, 2), c = S.set.cut || 0; if (h < c) return 'aksam'; return h < 12 ? 'sabah' : h < 18 ? 'ogle' : 'aksam'; };
  C.due = d => S.tasks.filter(t => C.isDue(t, d) || (S.log[d] && S.log[d][t.id] && S.log[d][t.id].done && t.rep !== 'once'))
    .filter(t => !((C.entry(d, t.id) || {}).skip))
    .sort((a, b) => slotIx[C.slotOf(a)] - slotIx[C.slotOf(b)] || (a.time || '99').localeCompare(b.time || '99') || (a.ord || a.made) - (b.ord || b.made));
  C.prog = (t, d) => { const e = C.entry(d, t.id); if (!e) return 0; if (e.done) return 1; if (t.goal > 1) return Math.min(1, (e.n || 0) / t.goal); if (t.sub.length) return (e.sub || []).length / t.sub.length; return 0; };

  /* günün özeti kaydedilir: sonradan görev değişse de geçmiş bozulmaz */
  C.stamp = d => {
    if (d > C.today()) return;
    const list = C.due(d), done = list.filter(t => (C.entry(d, t.id) || {}).done).length;
    if (!list.length) { delete S.day[d]; return; }
    S.day[d] = { u: list.length, n: done };
  };
  const E = (d, i) => { S.log[d] = S.log[d] || {}; return S.log[d][i] = S.log[d][i] || {}; };
  const setDone = (t, d, v, at) => {
    const e = E(d, t.id);
    if (v) { e.done = 1; e.at = at || C.now(); if (t.goal > 1) e.n = Math.max(e.n || 0, t.goal); if (t.sub.length) e.sub = t.sub.map(x => x.id); if (t.own) e.own = 1; if (t.sub.length >= 3) e.st = 1; e.c = t.cat; if (C.called(d, e.at)) e.tr = 1;
      if (t.rep === 'once') { if (diff(t.start, d) >= 7) { S.ev.overdue++; e.od = 1; } t.doneOn = d; } }
    else { delete e.done; delete e.at; delete e.tr; if (e.od) { S.ev.overdue = Math.max(0, S.ev.overdue - 1); delete e.od; } if (t.rep === 'once') t.doneOn = null; if (t.goal > 1) e.n = 0; if (t.sub.length) e.sub = []; if (!e.n && !(e.sub || []).length) delete S.log[d][t.id]; if (!Object.keys(S.log[d]).length) delete S.log[d]; }
    C.stamp(d);
  };
  /* trompetten sonraki 45 dakika */
  C.called = (d, at) => S.set.tr.on === true && S.set.tr.t.some(h => { if (!h) return false; const x = at - C.at(d, h); return x >= 0 && x <= 27e5; });
  C.tap = (t, d, at) => { const e = C.entry(d, t.id) || {}; if (e.done) return setDone(t, d, false), 'undo'; if (t.goal > 1) { const x = E(d, t.id); x.n = (x.n || 0) + 1; if (x.n >= t.goal) return setDone(t, d, true, at), 'done'; C.stamp(d); return 'step'; } setDone(t, d, true, at); return 'done'; };
  C.finish = (t, d, at) => { if (!(C.entry(d, t.id) || {}).done) setDone(t, d, true, at); };
  C.setCount = (t, d, n) => { const e = C.entry(d, t.id) || {}; if (n >= t.goal) { if (!e.done) setDone(t, d, true); E(d, t.id).n = n; return; } if (e.done) setDone(t, d, false); if (n > 0) E(d, t.id).n = n; else if (S.log[d]) { delete S.log[d][t.id]; if (!Object.keys(S.log[d]).length) delete S.log[d]; } C.stamp(d); };
  C.tapSub = (t, d, sid) => { const e = E(d, t.id); e.sub = e.sub || []; const i = e.sub.indexOf(sid); if (i < 0) e.sub.push(sid); else e.sub.splice(i, 1); const all = t.sub.every(s => e.sub.includes(s.id)); if (all && !e.done && t.goal <= 1) { setDone(t, d, true); return 'done'; } if (!all && e.done && t.goal <= 1) { const keep = e.sub.slice(); setDone(t, d, false); if (keep.length) E(d, t.id).sub = keep; C.stamp(d); return 'undo'; } C.stamp(d); return 'step'; };
  C.skip = (t, d, v) => { if (v) { E(d, t.id).skip = 1; if (t.rep === 'once') { delete S.log[d][t.id]; t.start = add(C.today(), 1); } } else if (C.entry(d, t.id)) { delete S.log[d][t.id].skip; if (!Object.keys(S.log[d][t.id]).length) delete S.log[d][t.id]; } if (S.log[d] && !Object.keys(S.log[d]).length) delete S.log[d]; C.stamp(d); };
  C.skipped = d => S.tasks.filter(t => (C.entry(d, t.id) || {}).skip);

  /* ---- seri ---- */
  C.doneCount = d => { let n = 0; const l = S.log[d]; if (l) for (const k in l) if (l[k].done) n++; return n; };
  C.streak = () => { const t = C.today(); let d = C.doneCount(t) ? t : add(t, -1), n = 0; for (;;) { if (C.doneCount(d)) n++; else if (!S.frozen[d]) break; d = add(d, -1); } return n; };
  /* açılışta: kaçırılan günleri nazar boncuğu ile koru */
  C.protect = () => {
    const t = C.today(); let d = add(t, -1), miss = [];
    while (!C.doneCount(d) && !S.frozen[d]) { miss.push(d); if (miss.length > 3) return 0; d = add(d, -1); }
    if (!miss.length || miss.length > S.beads) return 0;
    if (!C.doneCount(d) && !S.frozen[d]) return 0;
    let k = d, any = false; for (let i = 0; i < 9; i++) { if (C.doneCount(k)) { any = true; break; } if (!S.frozen[k]) break; k = add(k, -1); }
    if (!any) return 0;
    miss.forEach(x => S.frozen[x] = 1); S.beads -= miss.length; return miss.length;
  };
  C.beadCheck = () => { const n = C.streak(), t = C.today(); if (n > 0 && n % 7 === 0 && C.doneCount(t) && S.beadAt !== t && S.beads < 3) { S.beadAt = t; S.beads++; return true; } return false; };

  const bestRun = (dates, ok) => { let best = 0, cur = 0, prev = null; for (const d of dates) { if (!ok(d)) continue; cur = prev && add(prev, 1) === d ? cur + 1 : 1; prev = d; if (cur > best) best = cur; } return best; };
  C.curRun = (min, from, okf) => { const ok = okf || (d => C.doneCount(d) >= min), t = C.today(); let d = ok(t) ? t : add(t, -1), n = 0; while ((!from || d >= from) && ok(d)) { n++; d = add(d, -1); } return n; };

  /* ---- istatistik ---- */
  const RUNS = [...new Set(D.A.filter(a => a.key.startsWith('run:')).map(a => +a.key.slice(4)))];
  C.stats = () => {
    const s = { total: 0, own: 0, maxday: 0, perfect: 0, stepped: 0, early: 0, noon: 0, late: 0, h1111: 0, midnight: 0, lastmin: 0, newyear: 0, hidrellez: 0, fri13: 0, feb29: 0, catsDay: 0, burst: 0, same: 0, comeback: 0, weekends: 0, fullmonth: 0, streak: 0, tr: 0, trDay: 0 };
    const cat = {}, same = {}, cnt = {}, dates = [], earlyD = new Set(), times = [], months = {};
    for (const k in D.CATS) cat[k] = 0;
    for (const d of Object.keys(S.log).sort()) {
      let n = 0, tn = 0; const cs = new Set();
      for (const i in S.log[d]) {
        const e = S.log[d][i]; if (!e.done) continue; n++;
        if (e.own) s.own++; if (e.tr) { s.tr++; tn++; } if (e.st) s.stepped++;
        const c = e.c || (C.task(i) || {}).cat; if (c in cat) { cat[c]++; cs.add(c); }
        same[i] = (same[i] || 0) + 1;
        if (e.at) { times.push(e.at); if (C.dayOf(e.at) === d) { const x = new Date(e.at), h = x.getHours(), m = x.getMinutes();
          if (h >= 5 && h < 8) s.early++; if (h >= 5 && h < 9) earlyD.add(d); if (h >= 12 && h < 14) s.noon++; if (h >= 22 || h < 4) s.late++;
          if (h === 11 && m === 11) s.h1111 = 1; if (h === 0 && m <= 10) s.midnight = 1;
          const end = dt(add(d, 1), S.set.cut || 0, 0).getTime() - e.at; if (end > 0 && end <= 6e5) s.lastmin = 1; } }
      }
      s.trDay = Math.max(s.trDay, tn);
      if (!n) continue;
      dates.push(d); cnt[d] = n; s.total += n; s.maxday = Math.max(s.maxday, n); s.catsDay = Math.max(s.catsDay, cs.size);
      const md = d.slice(5); if (md === '01-01') s.newyear = 1; if (md === '05-06') s.hidrellez = 1; if (md === '02-29') s.feb29 = 1; if (md.slice(3) === '13' && dow(d) === 5) s.fri13 = 1;
      months[d.slice(0, 7)] = (months[d.slice(0, 7)] || 0) + 1;
    }
    for (const m in months) { const [y, mo] = m.split('-').map(Number); if (months[m] === new Date(y, mo, 0).getDate()) s.fullmonth = 1; }
    for (let i = 1; i < dates.length; i++) if (diff(dates[i - 1], dates[i]) >= 8) s.comeback = 1;
    for (const d of dates) if (dow(d) === 6 && cnt[add(d, 1)]) s.weekends++;
    times.sort((a, b) => a - b); for (let i = 0, j = 0; i < times.length; i++) { while (times[i] - times[j] > 6e5) j++; s.burst = Math.max(s.burst, i - j + 1); }
    for (const i in same) s.same = Math.max(s.same, same[i]);
    let cur = 0, prev = null; for (const d of dates) { let ok = false; if (prev) { let x = add(prev, 1); while (x < d && S.frozen[x]) x = add(x, 1); ok = x === d; } cur = ok ? cur + 1 : 1; prev = d; s.streak = Math.max(s.streak, cur); }
    for (const m of RUNS) s['run:' + m] = bestRun(dates, d => cnt[d] >= m);
    const pd = Object.keys(S.day).sort().filter(d => S.day[d].u >= 1 && S.day[d].n >= S.day[d].u);
    s.perfect = pd.filter(d => S.day[d].u >= 3).length; s.perfectRun = bestRun(pd.filter(d => S.day[d].u >= 2), () => true);
    s.earlyRun = bestRun([...earlyD].sort(), () => true);
    for (const k in cat) s['cat:' + k] = cat[k]; s.cats5 = Object.values(cat).filter(v => v >= 5).length;
    s.packs = S.ev.packs; s.breath = S.ev.breath; s.focusN = S.ev.focusN; s.focusMax = S.ev.focusMax; s.shared = S.ev.shared; s.overdue = S.ev.overdue;
    const fv = Object.values(S.ev.focus); s.focus = fv.reduce((a, b) => a + b, 0); s.focusDay = Math.max(0, ...fv);
    const jd = Object.keys(S.journal).sort(); s.journal = jd.filter(d => S.journal[d].t).length; s.moodRun = bestRun(jd.filter(d => S.journal[d].m), () => true);
    s.letters = S.letters.length; s.opened = S.letters.filter(l => l.opened).length; s.bought = S.buys.length; s.customs = S.custom.length; s.customDone = S.custom.filter(c => c.done).length;
    s.frozen = Object.keys(S.frozen).length ? 1 : 0;
    s.quests = 0; s.questFull = 0; for (const d in S.q) { s.quests += S.q[d].d.length; if (S.q[d].d.length >= 3) s.questFull++; }
    s.weekly = 0; s.weeklyFull = 0; for (const k in S.w) { s.weekly += S.w[k].d.length; if (S.w[k].d.length >= 3) s.weeklyFull++; }
    s.trOn = S.set.tr.on === true ? 1 : 0; s.counts = S.count.length; s.packKinds = S.ev.packIds.length; s.quitBest = Math.max(0, ...S.quit.map(q => Math.max(q.best || 0, C.clean(q))));
    s.progN = S.ev.progN; s.progDone = Object.keys(S.progDone).length; s.mine = S.mine.length; s.chests = Object.keys(S.ev.chest).length; s.listN = S.ev.listN; s.themes = Object.keys(S.own).length;
    s.unlocked = Object.keys(S.un).length; s.days = dates.length; s.cat = cat; s.cnt = cnt;
    s.xp = C.xp(s); s.level = C.level(s.xp).n;
    return s;
  };

  /* ---- puan ---- */
  const byId = {}; D.A.forEach(a => byId[a.id] = a); C.A = byId;
  const customPay = c => ({ xp: c.type === 'run' ? Math.min(300, c.days * 4 * Math.min(3, c.min)) : Math.min(300, c.goal * 2), al: c.type === 'run' ? Math.min(120, c.days * 2) : Math.min(120, c.goal) });
  C.customPay = customPay;
  const pay = s => {
    let xp = 0, al = 0;
    for (const d in s.cnt) { const n = Math.min(20, s.cnt[d]); xp += n * 10; al += n * 4; }
    for (const d in S.day) { const x = S.day[d]; if (x.u >= 3 && x.n >= x.u) { xp += 25; al += 15; } }
    for (const i in S.un) if (byId[i]) { const r = D.RAR[byId[i].r]; xp += r.xp; al += r.al; }
    for (const d in S.q) { const n = S.q[d].d.length; xp += n * 15 + (n >= 3 ? 20 : 0); al += n * 10 + (n >= 3 ? 20 : 0); }
    for (const k in S.w) { const n = S.w[k].d.length; xp += n * 60; al += n * 40; }
    for (const d in S.ev.chest) al += S.ev.chest[d];
    xp += S.ev.progN * 15; al += S.ev.progN * 6;
    for (const c of S.custom) if (c.done) { const p = customPay(c); xp += p.xp; al += p.al; }
    for (const d in S.ev.focus) xp += Math.min(180, S.ev.focus[d]);
    xp += Object.keys(S.journal).length * 5; return { xp: Math.round(xp), al: Math.round(al) };
  };
  C.xp = s => pay(s).xp;
  C.gold = s => Math.max(0, pay(s || C.stats()).al - S.spent);
  const need = n => 60 + (n - 1) * 30; // n. seviyeden sonrakine
  C.level = xp => { let n = 1, x = xp; while (x >= need(n)) { x -= need(n); n++; } let t = D.TITLES[0][1]; for (const [k, v] of D.TITLES) if (n >= k) t = v; return { n, cur: x, need: need(n), title: t }; };

  /* ---- başarımlar ---- */
  C.customVal = c => {
    if (c.done) return c.type === 'run' ? c.days : c.goal;
    if (c.type === 'run') { let best = 0, cur = 0; for (let d = c.from, t = C.today(); d <= t; d = add(d, 1)) { const n = c.cat ? Object.entries(S.log[d] || {}).filter(([i, e]) => e.done && (e.c || (C.task(i) || {}).cat) === c.cat).length : C.doneCount(d); cur = n >= c.min ? cur + 1 : 0; best = Math.max(best, cur); } return best; }
    let n = 0; for (const d in S.log) if (d >= c.from) for (const i in S.log[d]) { const e = S.log[d][i]; if (e.done && (!c.task || c.task === i) && (!c.cat || (e.c || (C.task(i) || {}).cat) === c.cat)) n++; } return n;
  };
  C.val = (a, s) => Math.min(a.goal, s[a.key] || 0);
  /* yeni kazanılanları işler, listesini döndürür */
  C.award = () => {
    const out = []; let s = C.stats();
    for (let pass = 0; pass < 6; pass++) {
      let ch = false;
      for (const a of D.A) if (!S.un[a.id] && (s[a.key] || 0) >= a.goal) { S.un[a.id] = C.now(); out.push(a); ch = true; }
      for (const c of S.custom) if (!c.done && C.customVal(c) >= (c.type === 'run' ? c.days : c.goal)) { c.done = C.now(); out.push(c); ch = true; }
      if (!ch) break; s = C.stats();
    }
    return { list: out, s };
  };

  /* ---- günün sürprizleri ---- */
  C.dayFacts = () => {
    const d = C.today(), l = C.due(d), r = { due: l.length, done: 0, am: 0, pm: 0, hour: new Date(C.now()).getHours() }, cs = new Set();
    for (const t of l) { const e = C.entry(d, t.id); if (e && e.done) { r.done++; cs.add(t.cat); const h = new Date(e.at).getHours(); if (h >= 4 && h < 12) r.am++; if (h >= 18 || h < 4) r.pm++; } }
    r.cats = cs.size; r.dueCats = new Set(l.map(t => t.cat)).size; const j = S.journal[d] || {}; r.mood = !!j.m; r.wrote = !!j.t; r.breath = S.ev.breathLog[d] || 0; r.focus = S.ev.focus[d] || 0; r.added = S.ev.created[d] || 0; return r;
  };
  C.quests = () => {
    const d = C.today();
    if (!S.q[d]) { const f = C.dayFacts(), R = G.Tile ? G.Tile.rng('q' + d + S.created) : Math.random; const pool = D.QUESTS.filter(q => !q.w || q.w(f)); const p = []; while (p.length < 3 && pool.length) { const q = pool.splice(Math.floor(R() * pool.length), 1)[0]; if (p.filter(x => D.QUESTS.find(y => y.id === x).go).length >= 2 && q.go && pool.length + p.length >= 3) continue; p.push(q.id); } S.q[d] = { p, d: [] }; }
    return S.q[d].p.map(i => Object.assign({ ok: S.q[d].d.includes(i) }, D.QUESTS.find(q => q.id === i)));
  };
  C.questCheck = () => { const d = C.today(), qs = C.quests(), f = C.dayFacts(), out = []; for (const q of qs) if (!q.ok && q.f(f)) { S.q[d].d.push(q.id); out.push(q); } return out; };

  C.chest = () => { const d = C.today(); if (S.ev.chest[d]) return 0; const R = G.Tile ? G.Tile.rng('s' + d + S.created) : Math.random; const n = 5 + Math.floor(R() * 21) + Math.min(15, C.streak()); S.ev.chest[d] = R() > .93 ? n * 3 : n; return S.ev.chest[d]; };
  C.progNow = () => { const p = S.prog && D.PROGS.find(x => x.id === S.prog.id); return p && { p, i: S.prog.i, did: S.prog.last === C.today() }; };
  C.progStep = () => { const q = C.progNow(); if (!q || q.did) return false; S.ev.progN++; S.prog.last = C.today(); S.prog.i++; if (S.prog.i >= q.p.d.length) { S.progDone[q.p.id] = S.progDone[q.p.id] || C.now(); S.prog = null; return 'end'; } return 'ok'; };

  /* ---- haftanın seferleri ---- */
  C.monday = d => add(d, -((dow(d) + 6) % 7));
  C.clean = q => Math.max(0, diff(q.from, C.today()));
  C.week = m => { const w = { total: 0, days: 0, perfect: 0, focus: 0, journal: 0, breath: 0, three: 0, best: null, moods: [], per: [] }, cs = {}; for (let i = 0; i < 7; i++) { const d = add(m, i), n = C.doneCount(d), z = S.day[d]; w.per.push(n); w.total += n; if (n) w.days++; if (n >= 3) w.three++; if (n && (!w.best || n > w.best.n)) w.best = { d, n }; if (z && z.u >= 2 && z.n >= z.u) w.perfect++; w.focus += S.ev.focus[d] || 0; w.breath += S.ev.breathLog[d] || 0; const j = S.journal[d]; if (j) { w.journal++; if (j.m) w.moods.push(j.m); } for (const k in S.log[d] || {}) { const e = S.log[d][k]; if (e.done) { const c = e.c || (C.task(k) || {}).cat; cs[c] = (cs[c] || 0) + 1; } } } w.cats = Object.keys(cs).length; w.top = Object.entries(cs).sort((a, b) => b[1] - a[1])[0]; return w; };
  C.weekly = () => {
    const m = C.monday(C.today());
    if (!S.w[m]) { let due = 0; for (let i = 0; i < 7; i++) due += S.tasks.filter(t => !t.gone && C.isDue(t, add(m, i))).length; if (!due) return []; const R = G.Tile ? G.Tile.rng('w' + m + S.created) : Math.random, pool = D.WEEKLY.slice(1), p = [['top', D.WEEKLY[0].g(due)]]; while (p.length < 3) { const q = pool.splice(Math.floor(R() * pool.length), 1)[0]; p.push([q.id, q.g(due)]); } S.w[m] = { p, d: [] }; }
    const w = C.week(m); return S.w[m].p.map(([i, g]) => { const q = D.WEEKLY.find(x => x.id === i); return { id: i, g, n: q.n(g), v: Math.min(g, q.v(w)), ok: S.w[m].d.includes(i) }; });
  };
  C.weeklyCheck = () => { const out = C.weekly().filter(q => !q.ok && q.v >= q.g); out.forEach(q => S.w[C.monday(C.today())].d.push(q.id)); return out; };

  /* ---- hatırlatıcılar ve widget için dışa aktarım ---- */
  C.at = (d, hm) => { const [h, m] = hm.split(':').map(Number); return dt(h < (S.set.cut || 0) ? add(d, 1) : d, h, m).getTime(); };
  C.alarms = () => {
    const out = [], now = C.now(), t0 = C.today();
    for (let i = 0; i < 45; i++) {
      const d = add(t0, i), l = C.due(d);
      for (const t of l) if (t.time && t.remind && !(C.entry(d, t.id) || {}).done && (i === 0 || t.rep !== 'once' || t.start === d)) out.push({ at: C.at(d, t.time), k: 'task', id: t.id, d, t: `${t.emoji} ${t.title}`, b: t.goal > 1 ? `Bugünkü hedefin: ${t.goal} ${t.unit}`.trim() : t.note || 'Tamamlayınca bir yaprak daha boyanır.', g: t.goal > 1 ? 1 : 0 });
      const left = l.filter(t => !(C.entry(d, t.id) || {}).done).length;
      const tr = S.set.tr, open = l.filter(t => !(C.entry(d, t.id) || {}).done);
      if (tr.on === true && !(tr.skip && l.length && !open.length)) tr.t.forEach((h, j) => { if (h) out.push({ at: C.at(d, h), k: 'tr', id: 't' + j, d, s: tr.s, l: tr.loud ? 1 : 0, v: tr.say ? 1 : 0, t: S.name ? `${S.name}, iş vakti!` : 'İş vakti!', b: open.length ? `${open.length} görev seni bekliyor. Sıradaki: ${open[0].emoji} ${open[0].title}` : l.length ? 'Bugünkü görevlerin tamam. İstersen bir tane daha ekle.' : 'Bugün için bir görev yaz ve başla.' }); });
      if (S.set.morning && l.length) out.push({ at: C.at(d, S.set.morning), k: 'gun', id: 'm', d, t: 'Bugünün çinisi hazır', b: `${l.length} yaprak boyanmayı bekliyor.` });
      if (S.set.evening && left) { const n = i === 0 ? C.streak() : 0, any = C.doneCount(d); out.push({ at: C.at(d, S.set.evening), k: 'gun', id: 'e', d, t: any ? 'Az kaldı' : n > 1 ? `${n} günlük serin sürüyor` : 'Gün bitmeden bir yaprak', b: any ? `Bugünün çinisinde ${left} yaprak kaldı.` : 'Tek bir görev bile bugünü saydırır.' }); }
    }
    for (const l of S.letters) if (!l.opened) out.push({ at: C.at(l.on, '10:00'), k: 'gun', id: 'l', d: l.on, t: 'Geçmişten mektubun var', b: 'Kendine yazdığın mektubun açılma günü geldi.' });
    if (S.run && S.run.end > now) out.push({ at: S.run.end, k: 'gun', id: 'f', d: t0, t: 'Odak süren doldu', b: 'Eline sağlık. Şimdi kısa bir mola ver.' });
    return out.filter(a => a.at > now + 1000).sort((a, b) => a.at - b.at).slice(0, 800);
  };
  C.widget = () => {
    const days = {}, t0 = C.today(), hex = G.Tile ? G.Tile.P : {};
    for (let i = 0; i < 14; i++) { const d = add(t0, i); days[d] = C.due(d).map(t => { const e = C.entry(d, t.id) || {}; return { i: t.id, t: t.title, e: t.emoji, c: hex[t.color] || '#2148b8', x: e.done ? 1 : 0, n: e.n || 0, g: t.goal }; }); }
    return { cut: S.set.cut || 0, streak: C.streak(), days };
  };
  /* bildirim / widget üzerinden işaretlenenler */
  C.drain = list => { let n = 0; for (const p of list || []) { const t = C.task(p.id); if (!t) continue; const e = C.entry(p.d, t.id) || {}; if (e.done) continue; if (!C.isDue(t, p.d) && !(t.rep === 'once' && !t.doneOn)) continue; C.tap(t, t.rep === 'once' ? C.dayOf(p.at) : p.d, p.at); n++; } return n; };

  C.breathDone = () => { const d = C.today(); S.ev.breath++; S.ev.breathLog[d] = (S.ev.breathLog[d] || 0) + 1; };
  C.focusDone = min => { const d = C.today(); S.ev.focus[d] = (S.ev.focus[d] || 0) + min; S.ev.focusN++; S.ev.focusMax = Math.max(S.ev.focusMax, min); };
  G.C = C;
})(typeof window !== 'undefined' ? window : globalThis);
