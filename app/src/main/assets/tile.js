/* Çini üreteci: her tohumdan (seed) kendine özgü, yan yana gelince birleşen bir çini çizer. */
(function (G) {
  const P = { k: '#2148b8', t: '#13a3b0', r: '#e2482d', g: '#1c8f5b', w: '#fcfdff', y: '#f2b430', n: '#13235e', m: '#6b3fa0' };

  function hash(s) { let h = 2166136261; for (let i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); } return h >>> 0; }
  function rng(s) { let a = hash(String(s)); return () => { a = (a + 0x6d2b79f5) | 0; let t = Math.imul(a ^ (a >>> 15), 1 | a); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; }; }
  const f = n => +n.toFixed(2);

  /* Yukarı bakan tek yaprak */
  function petal(type, r0, r1, w) {
    const L = r1 - r0, y = k => f(-(r0 + L * k));
    if (type === 1) return `M0 ${y(0)}C${f(w * .5)} ${y(.12)} ${f(w * 1.35)} ${y(.45)} ${f(w * .95)} ${y(.72)}C${f(w * .7)} ${y(.88)} ${f(w * .2)} ${y(.86)} 0 ${y(1)}C${f(-w * .2)} ${y(.86)} ${f(-w * .7)} ${y(.88)} ${f(-w * .95)} ${y(.72)}C${f(-w * 1.35)} ${y(.45)} ${f(-w * .5)} ${y(.12)} 0 ${y(0)}Z`;
    if (type === 2) return `M0 ${y(0)}C${f(w * 1.1)} ${y(.08)} ${f(w * 1.25)} ${y(.5)} ${f(w * .95)} ${y(.97)}C${f(w * .75)} ${y(.85)} ${f(w * .5)} ${y(.76)} ${f(w * .42)} ${y(.68)}C${f(w * .35)} ${y(.82)} ${f(w * .12)} ${y(.92)} 0 ${y(1)}C${f(-w * .12)} ${y(.92)} ${f(-w * .35)} ${y(.82)} ${f(-w * .42)} ${y(.68)}C${f(-w * .5)} ${y(.76)} ${f(-w * .75)} ${y(.85)} ${f(-w * .95)} ${y(.97)}C${f(-w * 1.25)} ${y(.5)} ${f(-w * 1.1)} ${y(.08)} 0 ${y(0)}Z`;
    if (type === 3) return `M0 ${y(0)}L${f(w)} ${y(.7)}Q${f(w * 1.05)} ${y(.9)} ${f(w * .66)} ${y(.86)}Q${f(w * .6)} ${y(1.02)} ${f(w * .3)} ${y(.93)}Q0 ${y(1.1)} ${f(-w * .3)} ${y(.93)}Q${f(-w * .6)} ${y(1.02)} ${f(-w * .66)} ${y(.86)}Q${f(-w * 1.05)} ${y(.9)} ${f(-w)} ${y(.7)}Z`;
    return `M0 ${y(0)}C${f(w * 1.2)} ${y(.25)} ${f(w * 1.05)} ${y(.7)} 0 ${y(1)}C${f(-w * 1.05)} ${y(.7)} ${f(-w * 1.2)} ${y(.25)} 0 ${y(0)}Z`;
  }
  function ring(n, d, attr, off) { let s = ''; for (let i = 0; i < n; i++) s += `<path d="${d}" transform="rotate(${f((i + (off || 0)) * 360 / n)})" ${attr}/>`; return s; }
  function star(r, k, n) { n = n || 8; let p = ''; for (let i = 0; i < n * 2; i++) { const a = Math.PI * i / n - Math.PI / 2, R = i % 2 ? r * k : r; p += (i ? 'L' : 'M') + f(Math.cos(a) * R) + ' ' + f(Math.sin(a) * R); } return p + 'Z'; }
  const STAR8 = star(10, .7654);

  function corners(c1, c2, line, lw, kind) {
    let s = '';
    const one = kind % 2
      ? ring(8, petal(0, 6, 22, 5), `fill="${c1}" stroke="${line}" stroke-width="${lw}"`, .5) + `<circle r="7.5" fill="${c2}" stroke="${line}" stroke-width="${lw}"/>`
      : `<path d="${star(21, .7654)}" fill="${c1}" stroke="${line}" stroke-width="${lw}"/>` + ring(8, petal(0, 2, 13, 3.4), `fill="${c2}"`, 0);
    for (const [x, y] of [[-50, -50], [50, -50], [50, 50], [-50, 50]]) s += `<g transform="translate(${x} ${y})">${one}</g>`;
    return s;
  }

  /* Sembol çizimleri, 24x24 */
  const GL = {
    star: 'M12 1.5l2.6 4.2 4.8-1.1-1.1 4.8L22.5 12l-4.2 2.6 1.1 4.8-4.8-1.1L12 22.500l-2.600-4.200-4.800 1.100 1.100-4.800L1.500 12l4.200-2.600-1.100-4.800 4.800 1.100z',
    flame: 'M12.500 1.500c.6 3.700 6.500 6.300 6.500 12.700A7 7 0 0 1 12 21.500a7 7 0 0 1-7-7.200c0-3 1.700-5 3-6.700.4 1.500 1 2.300 2 2.700C9.700 7 10.600 3.700 12.500 1.500zM12 19.300c1.700 0 2.900-1.200 2.900-2.900 0-1.900-1.600-2.800-2.400-4.400-1.300 1.300-3.400 2.500-3.400 4.600 0 1.600 1.300 2.700 2.900 2.700z',
    sun: 'M12 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10zM10.900 1.500h2.200v3.500h-2.200zM10.900 19h2.200v3.500h-2.200zM1.500 10.900H5v2.200H1.500zM19 10.900h3.500v2.200H19zM4 5.500 5.500 4 8 6.500 6.500 8zM16 17.500l1.500-1.500 2.500 2.500-1.500 1.500zM16 6.500 18.500 4 20 5.500 17.500 8zM4 18.500 6.500 16 8 17.500 5.500 20z',
    moon: 'M20.500 14.800A9 9 0 1 1 9.200 3.500a7.200 7.200 0 0 0 11.300 11.300z',
    drop: 'M12 2c3.500 4.500 6.500 8 6.500 12a6.500 6.500 0 0 1-13 0c0-4 3-7.500 6.500-12z',
    leaf: 'M20.500 3.500c.5 9-3 14.500-9.500 14.500-1.600 0-3-.4-4-1.100L4.500 20.500 3 19l3-3.300C3 10 8.500 3.500 20.500 3.500zM8 15.500c2-3.500 4.700-6 8.500-8-4.500 1.200-7.500 3.700-9.300 7z',
    heart: 'M12 21C5 15.500 2 12 2 8.300A5.300 5.300 0 0 1 7.300 3C9.300 3 11 4 12 5.700 13 4 14.700 3 16.700 3A5.300 5.300 0 0 1 22 8.300C22 12 19 15.500 12 21z',
    book: 'M2 4.500c3.500-1 6.800-.7 9.200 1V20c-2.500-1.500-5.700-1.800-9.200-1zM22 4.500c-3.500-1-6.800-.7-9.200 1V20c2.500-1.500 5.700-1.800 9.200-1z',
    check: 'M9.500 19.500 2.500 12.500 5.300 9.700l4.200 4.200L18.700 4.700l2.800 2.800z',
    crown: 'M2.500 6l5 4.500L12 3l4.500 7.500 5-4.500L19.500 17h-15zM4.500 18.700h15V21h-15z',
    clock: 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM13.200 6v5.500l4 2.400-1.200 2-5.200-3.100V6z',
    peak: 'M9 4l5 8.500L16 9.500 23 20H1zM9 8.300 6.800 12.400l2.200-1 2.300 1.100z',
    bolt: 'M13.500 1.500 4 13.500h6.500L9.500 22.500 20 9.800h-7z',
    pen: 'M4 20l1-5L16.500 3.500a2.500 2.500 0 0 1 4 4L9 19zM6.700 15.900 8.100 17.300 17 8.400 15.600 7z',
    wind: 'M2 8.300h12.500a2 2 0 1 0-2-2.200h-2.200a4.200 4.200 0 1 1 4.200 4.400H2zM2 12h16.500a3.800 3.800 0 1 1-3.800 4h2.200a1.600 1.600 0 1 0 1.600-1.800H2zM2 15.900h8.500a3 3 0 1 1-3 3.200h2.200c0 .5.400.9.900.9a.9.9 0 0 0 0-1.900H2z',
    key: 'M8 6a6 6 0 1 0 5.700 7.800H16V17h3v-3.200h3V10.200h-8.300A6 6 0 0 0 8 6zM8 9.500a2.500 2.500 0 1 1 0 5 2.500 2.500 0 0 1 0-5z',
    gift: 'M3 8h18v4H3zM4.500 13.500H11V21H4.500zM13 13.500h6.500V21H13zM12 7.500C8 7.500 6 6 6 4.300 6 1.500 10.500 1.500 12 5c1.500-3.500 6-3.500 6-.7 0 1.700-2 3.200-6 3.200z',
    tulip: 'M12 2.500c1.200 1.300 2 2.700 2.300 4.200C15.500 5 17 4 18.500 3.800 19.500 10 17.500 14 13 14.700V17c1.500-2 3.700-3 6.500-3-.5 4.500-3 7.500-6.500 7.500h-2C7.500 21.500 5 18.500 4.500 14c2.800 0 5 1 6.500 3v-2.300C6.500 14 4.500 10 5.500 3.800 7 4 8.500 5 9.700 6.700 10 5.200 10.800 3.800 12 2.500z',
    eye: 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM12 5a7 7 0 1 1 0 14 7 7 0 0 1 0-14zM12 8.500a3.500 3.500 0 1 0 0 7 3.500 3.500 0 0 0 0-7z',
    cal: 'M7 2h2.200v2.500h5.600V2H17v2.500h4V21H3V4.500h4zM5.200 9.500v9.300h13.600V9.500zM7 11.500h3v2.700H7zM12 11.500h3v2.700h-3z',
    glass: 'M5 2h14v2.500h-1.500c0 3.500-2 5.500-4 7.500 2 2 4 4 4 7.500H19V22H5v-2.500h1.500c0-3.500 2-5.500 4-7.500-2-2-4-4-4-7.500H5z',
    mail: 'M2 5.500 12 13l10-7.500V19H2zM3.500 4h17L12 10.500z',
    gem: 'M6.500 3h11L22 9 12 21.500 2 9zM5.500 9l6.500 8 6.500-8z',
    loop: 'M7 7c2.200 0 3.700 1.500 5 3.200C13.300 8.500 14.800 7 17 7a5 5 0 0 1 0 10c-2.200 0-3.700-1.500-5-3.200C10.700 15.500 9.200 17 7 17A5 5 0 0 1 7 7zM7 9.600a2.400 2.400 0 0 0 0 4.800c1.200 0 2.200-1 3.300-2.400C9.200 10.600 8.200 9.600 7 9.600zM17 9.600c-1.200 0-2.200 1-3.300 2.400 1.100 1.400 2.100 2.400 3.300 2.400a2.400 2.400 0 0 0 0-4.800z',
    target: 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM12 4.800a7.200 7.200 0 1 1 0 14.400 7.200 7.200 0 0 1 0-14.400zM12 7.800a4.200 4.200 0 1 0 0 8.400 4.200 4.200 0 0 0 0-8.400z',
    sprout: 'M13.100 21.500h-2.200v-8C5.500 13.500 3 10.500 2.500 5.500c4.500 0 7.700 1.500 9 5C12.500 6 15.700 3.500 21.500 3.500c0 6-2.700 9.500-8.400 9.900z',
    coin: 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM12 6l1.800 4.200L18 12l-4.200 1.800L12 18l-1.800-4.200L6 12l4.200-1.800z',
    run: 'M15 1.800a2.300 2.300 0 1 1 0 4.600 2.300 2.300 0 0 1 0-4.600zM8 6.500l5.500.5 2.800 3.500H20v2.300h-4.800l-1.700-2-1.500 3.700 3.500 2.700-1 5.800h-2.400l.8-4.600-3.400-2.200L7.500 20H2v-2.300h4L9.500 9 7.700 8.900 5.500 12l-1.900-1.300z',
    home: 'M12 2.500 22.500 11.500H19.500V21H14v-6h-4v6H4.500V11.500H1.500z',
    brush: 'M20.500 2c1 .8 1.200 1.700.5 2.700L13.500 15 10 12 18 2.300c.8-.9 1.600-1 2.500-.3zM8.800 13.300l3.400 3C12 20 9 22 3 21.500c1.500-1 2-2.200 2.200-4 .3-2.500 1.600-4 3.600-4.200z',
    case: 'M8.500 3h7v3.500H21V12h-7v-1.500h-4V12H3V6.500h5.500zM10.500 5v1.500h3V5zM3 13.800h7V15.500h4v-1.700h7V20H3z',
    people: 'M8 3.500a4 4 0 1 1 0 8 4 4 0 0 1 0-8zM16.700 5.500a3.200 3.200 0 1 1 0 6.400 3.200 3.200 0 0 1 0-6.400zM1 20c0-4.500 3-7 7-7s7 2.500 7 7zM16.700 20h6.300c0-4-2.200-6.500-6-6.500-.8 0-1.500.1-2.100.3 1.200 1.500 1.800 3.700 1.800 6.200z',
    shield: 'M12 1.800 21 5v6.500c0 5-3.500 8.700-9 10.700-5.500-2-9-5.700-9-10.700V5zM10.700 16 17.500 9.200l-1.800-1.800-5 5-2.400-2.400L6.500 11.800z',
    rocket: 'M13 2c4.500 0 7.500 1 9 0-.5 6-3 10-7.500 12.500L13 20l-3.500 2-1-4.500-2-2L2 14.500 4 11l5.500-1.500C10.500 6.500 11.500 4 13 2zM15.500 6.500a2 2 0 1 0 0 4 2 2 0 0 0 0-4z',
    horn: 'M22 4v13c-3-3-6-4-9.500-4.200V15.500a3.500 3.500 0 0 1-7 0V12.700H1.500V8.300H12.500C16 8 19 7 22 4zM7.800 12.800v2.700a1.200 1.200 0 0 0 2.400 0v-2.700zM6 5h1.800v2.500H6zM9.300 5h1.800v2.500H9.300z',
    question: 'M12 2.500c3.800 0 6.500 2.300 6.500 5.600 0 4-4.700 4.600-4.700 7.400h-3.500c0-4.300 4.400-4.700 4.400-7.200 0-1.400-1.100-2.400-2.800-2.400-1.800 0-2.900 1.100-3 2.900H5.500C5.600 5 8.200 2.500 12 2.500zM10 17.500h4v4h-4z'
  };

  /* Atölye: kullanıcının kendi tasarımı */
  function own(o) {
    const c = k => P[k] || P.k, s = `stroke="${P.n}" stroke-width="1" stroke-linejoin="round"`, n = +o.n || 8, w = { 6: 11, 8: 9, 10: 7.2, 12: 6 }[n] || 9;
    return wrap(`<rect x="-50" y="-50" width="100" height="100" fill="${c(o.g)}"/>` + corners(c(o.c), c(o.b), P.n, 1, +o.k || 0) + ring(n, petal(0, 24, 46, w * .42), `fill="${c(o.c)}" ${s}`, .5) + ring(n, petal(+o.t || 0, 17, 43, w), `fill="${c(o.a)}" ${s}`) + ring(n, petal(0, 22, 36, w * .5), `fill="${c(o.b)}"`) + `<circle r="18.500" fill="${P.w}" ${s}/><g transform="translate(-13 -13) scale(1.083)"><path d="${GL[o.s] || GL.star}" fill="${c(o.a === 'w' ? 'k' : o.a)}" fill-rule="evenodd"/></g>`);
  }
  const GROUND = {
    1: { g: P.w, a: [P.k, P.t], b: [P.r, P.k], c: [P.t, P.k], cc: P.r, line: P.n },
    2: { g: P.t, a: [P.w, P.k], b: [P.k, P.w], c: [P.k, P.w], cc: P.y, line: P.n },
    3: { g: P.k, a: [P.w, P.t], b: [P.r, P.t], c: [P.t, P.w], cc: P.w, line: P.n },
    4: { g: P.r, a: [P.w, P.k], b: [P.k, P.y], c: [P.k, P.w], cc: P.w, line: P.n },
    5: { g: P.y, a: [P.k, P.r], b: [P.w, P.r], c: [P.r, P.k], cc: P.w, line: P.n }
  };

  const wrap = (inner, extra) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="-50 -50 100 100" ${extra || ''}>${inner}</svg>`;

  /* Başarım çinisi. mode: 'glaze' (kazanılmış) | 'raw' (sırsız) */
  function ach(id, rar, glyph, mode, dark) {
    const R = rng('c' + id), pick = a => a[Math.floor(R() * a.length)];
    let G0 = GROUND[rar];
    const n = pick([6, 8, 8, 10, 12]), type = pick([0, 1, 2, 3]), type2 = pick([0, 1]), ck = Math.floor(R() * 2);
    const A = pick(G0.a), B = pick(G0.b), C = pick(G0.c);
    const w = { 6: 11, 8: 9, 10: 7.2, 12: 6 }[n];
    const outer = petal(type, 17, 43, w), inner = petal(type2, 22, 36, w * .5), gap = petal(0, 24, 46, w * .42);
    if (mode === 'raw') {
      const l = dark ? '#5468ad' : '#a9b7d3', bg = dark ? '#1a2759' : '#e9eff7', a = `fill="none" stroke="${l}" stroke-width="1"`;
      return wrap(`<rect x="-50" y="-50" width="100" height="100" fill="${bg}"/>${corners('none', 'none', l, 1, ck)}${ring(n, gap, a, .5)}${ring(n, outer, `fill="${bg}" stroke="${l}" stroke-width="1"`)}<circle r="18.500" fill="${bg}" stroke="${l}" stroke-width="1.200"/><g transform="translate(-13 -13) scale(1.083)"><path d="${GL[glyph] || GL.star}" fill="${l}" fill-rule="evenodd"/></g>`);
    }
    const s = `stroke="${G0.line}" stroke-width="1" stroke-linejoin="round"`;
    let x = `<rect x="-50" y="-50" width="100" height="100" fill="${G0.g}"/>` + corners(C, G0.cc, G0.line, 1, ck) + ring(n, gap, `fill="${C === A ? B : C}" ${s}`, .5) + ring(n, outer, `fill="${A}" ${s}`) + ring(n, inner, `fill="${B === A ? G0.cc : B}"`);
    if (rar >= 3) x += `<g fill="${G0.cc}">` + Array.from({ length: n }, (_, i) => { const a = (i + .5) * 2 * Math.PI / n; return `<circle cx="${f(Math.sin(a) * 22.500)}" cy="${f(-Math.cos(a) * 22.500)}" r="1.500"/>`; }).join('') + '</g>';
    x += `<circle r="18.500" fill="${P.w}" ${s}/><g transform="translate(-13 -13) scale(1.083)"><path d="${GL[glyph] || GL.star}" fill="${rar === 4 || rar === 5 ? P.r : P.k}" fill-rule="evenodd"/></g>`;
    return wrap(x);
  }

  /* Günün çinisi. items:[{c,done,frac}], canlı (hareketli) SVG */
  function dayParts(n) { // yaprak halkaları: 12'ye kadar tek halka, fazlası ikinci halka
    if (n <= 12) return [n]; const a = Math.min(12, Math.ceil(n * .4)); return [a, n - a];
  }
  function day(items, opt) {
    opt = opt || {};
    const dark = opt.dark, n = items.length, full = n > 0 && items.every(i => i.done), seed = opt.seed || 'd', R = rng(seed), type = Math.floor(R() * 4), ck = Math.floor(R() * 2);
    const bg = full ? P.w : (dark ? '#1a2a68' : '#f3f7fc'), l = full ? P.n : (dark ? '#5a70c0' : '#9fb0d4');
    let x = `<rect x="-50" y="-50" width="100" height="100" fill="${bg}"/>`;
    x += full ? corners([P.t, P.k, P.r][Math.floor(R() * 3)], P.y, P.n, 1, ck) : corners('none', 'none', l, .8, ck);
    if (!n) return wrap(x + ring(8, petal(type, 12, 40, 9), `fill="none" stroke="${l}" stroke-width=".9" stroke-dasharray="2 2"`) + `<path d="${star(11, .7654)}" fill="none" stroke="${l}" stroke-width="1"/>`, opt.attr);
    const rings = dayParts(Math.max(n, 1)); let idx = 0;
    const order = rings.length > 1 ? [1, 0] : [0]; const start = [0, rings[0]];
    for (const ri of order) {
      const m = rings[ri], spots = Math.max(m, ri === 0 ? 5 : 8);
      const two = rings.length > 1, r0 = two ? (ri ? 27 : 9) : 11, r1 = two ? (ri ? 45 : 28) : 43;
      const w = Math.min(15, Math.PI * (r0 + r1) / 2 / spots * .82);
      const d = petal(type, r0, r1, w), d2 = petal(type === 3 ? 0 : type, r0 + (r1 - r0) * .28, r0 + (r1 - r0) * .74, w * .42);
      const cnt = m;
      if (!two && m <= 8) x += ring(m, petal(0, 16, 34, 4.2), full ? `fill="${P.t}" stroke="${P.n}" stroke-width=".9"` : `fill="none" stroke="${l}" stroke-width=".9"`, .5);
      for (let i = 0; i < m; i++) {
        const it = items[start[ri] + i], ang = f(i * 360 / cnt);
        x += `<g transform="rotate(${ang})"><path d="${d}" fill="${dark ? '#22347a' : '#ffffff'}" stroke="${l}" stroke-width="1"/>`;
        if (it.done || it.frac) x += `<g class="ptl${opt.pop === it.id ? ' pop' : ''}" ${it.done ? '' : `opacity="${f(.25 + it.frac * .4)}"`}><path d="${d}" fill="${it.c}" stroke="${P.n}" stroke-width="1" stroke-linejoin="round"/><path d="${d2}" fill="#fff" opacity=".85"/></g>`;
        x += '</g>';
      }
    }
    x += `<path d="${star(rings.length > 1 ? 9 : 12, .7654)}" fill="${full ? P.y : (dark ? '#22347a' : '#fff')}" stroke="${full ? P.n : l}" stroke-width="1"/>`;
    if (full) x += `<circle r="3.500" fill="${P.r}" stroke="${P.n}" stroke-width=".8"/>`;
    return wrap(x, opt.attr);
  }
  /* Takvim için küçük çini: q = 0..1 doluluk */
  function mini(d, q, n, frozen, dark) {
    const R = rng(d), type = [0, 1, 3][Math.floor(R() * 3)], ck = Math.floor(R() * 2);
    if (frozen && !n) return wrap(`<rect x="-50" y="-50" width="100" height="100" fill="${dark ? '#1a2759' : '#e3ecf8'}"/><circle r="34" fill="${P.k}"/><circle r="22" fill="#fff"/><circle r="14" fill="${P.t}"/><circle r="7" fill="${P.n}"/>`);
    if (!n) { const l = dark ? '#33458c' : '#ccd7e8'; return wrap(`<rect x="-50" y="-50" width="100" height="100" fill="${dark ? '#16224f' : '#eef3f9'}"/><path d="${star(16, .7654)}" fill="none" stroke="${l}" stroke-width="3"/>`); }
    const cols = [P.k, P.t, P.r, P.g], c = cols[Math.floor(R() * 4)], c2 = cols[(cols.indexOf(c) + 1 + Math.floor(R() * 3)) % 4];
    if (q >= 1) return wrap(`<rect x="-50" y="-50" width="100" height="100" fill="${P.w}"/>` + corners(c2, P.y, P.n, 1.500, ck) + ring(8, petal(type, 8, 44, 12), `fill="${c}" stroke="${P.n}" stroke-width="1.500"`) + `<path d="${star(13, .7654)}" fill="${P.y}" stroke="${P.n}" stroke-width="1.500"/>`);
    const k = Math.max(1, Math.min(7, Math.round(q * 8))); let s = '';
    for (let i = 0; i < 8; i++) s += `<path d="${petal(type, 8, 42, 11)}" transform="rotate(${i * 45})" fill="${i < k ? c : 'none'}" stroke="${i < k ? P.n : (dark ? '#40539e' : '#b8c6de')}" stroke-width="1.800"/>`;
    return wrap(`<rect x="-50" y="-50" width="100" height="100" fill="${dark ? '#1a2759' : '#f3f7fc'}"/>${s}`);
  }
  const uri = svg => 'data:image/svg+xml,' + encodeURIComponent(svg);
  const cache = {};
  function img(key, fn) { return cache[key] || (cache[key] = uri(fn())); }

  G.Tile = {
    P, GL, STAR8, star, petal, ring, wrap, uri, rng, hash,
    ach: (id, r, g, mode, dark) => img('a' + id + r + g + mode + !!dark, () => ach(id, r, g, mode, dark)), achSvg: ach, own,
    day, mini: (d, q, n, fz, dark) => img('m' + d + Math.round(q * 8) + (q >= 1) + !!n + !!fz + !!dark, () => mini(d, q, n, fz, dark)),
    glyph: (g, s) => `<svg viewBox="0 0 24 24" width="${s || 24}" height="${s || 24}" aria-hidden="true"><path d="${GL[g]}" fill="currentColor" fill-rule="evenodd"/></svg>`,
    /* başlık zemini için tekrar eden çizgi desen */
    pattern: c => uri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="-50 -50 100 100" width="92" height="92">${corners('none', 'none', c, 1, 1)}${ring(8, petal(1, 12, 42, 9), `fill="none" stroke="${c}" stroke-width="1"`)}<path d="${star(12, .7654)}" fill="none" stroke="${c}" stroke-width="1"/></svg>`)
  };
})(typeof window !== 'undefined' ? window : globalThis);
