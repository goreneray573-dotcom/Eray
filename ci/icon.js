// Uygulama simgesini çini üretecinden çıkarır
require('../app/src/main/assets/tile.js'); const fs = require('fs'), T = Tile, P = T.P, R = __dirname + '/../app/src/main/res/drawable/';
const vec = (w, b) => `<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="${w}dp" android:height="${w}dp" android:viewportWidth="${w === 24 ? 24 : 108}" android:viewportHeight="${w === 24 ? 24 : 108}">${b}</vector>\n`;
const path = (d, f, s, sw) => `<path android:pathData="${d}" ${f ? `android:fillColor="${f}"` : ''} ${s ? `android:strokeColor="${s}" android:strokeWidth="${sw}" android:strokeLineJoin="round"` : ''}/>`;
const ring = (n, d, f, s, sw, off) => Array.from({ length: n }, (_, i) => `<group android:rotation="${(i + (off || 0)) * 360 / n}">${path(d, Array.isArray(f) ? f[i % f.length] : f, s, sw)}</group>`).join('');
const mid = (b, k) => `<group android:translateX="54" android:translateY="54" android:scaleX="${k}" android:scaleY="${k}">${b}</group>`;
fs.writeFileSync(R + 'ic_bg.xml', vec(108, path('M0 0h108v108h-108z', P.k) + mid(ring(8, T.petal(0, 40, 74, 10), null, '#3A60CD', 1.2, .5), 1)));
const fl = c => mid(ring(8, T.petal(0, 14, 34, 4.5), c ? c : P.y, c ? null : P.n, 1.1, .5) + ring(8, T.petal(1, 9, 35, 7.4), c ? c : ['#FFFFFF', P.t, P.r, P.t], c ? null : P.n, 1.1) + path(T.star(9.5, .7654), c || P.y, c ? null : P.n, 1.1), .92);
fs.writeFileSync(R + 'ic_fg.xml', vec(108, fl())); fs.writeFileSync(R + 'ic_mono.xml', vec(108, fl('#FFFFFF')));
fs.writeFileSync(R + 'ic_stat.xml', vec(24, `<group android:translateX="12" android:translateY="12" android:scaleX="1.05" android:scaleY="1.05">${ring(8, T.petal(1, 3.4, 10, 2.3), '#FFFFFF')}</group>`));
