// The app's own recipe art (ui/theme/LowPoly.kt), ported: same seed, palettes, facets and contrast ceilings,
// so a recipe here has the colours it has on the phone.
const LowPoly = (() => {
  const P = ['0D3140 15596A 1F7E88 3C9293 8DAE7A E6B84C EE8540', '1B1840 2E2A6B 4B3A8F 7A4597 B5528E E57A78 F4A96A', '10301F 1A5232 2A7443 4A8C45 8DB24A D3CF4E F2D35A',
    '0E2140 173B6B 225C92 3D7FB0 7FA9C4 F0A08A F0715E', '2E1230 4E1D4C 73305F 994466 C86A6A E8A35A F2C94C', '35111A 5A1A24 84262C A83A2E D0602F EB9338 F5BE4A',
    '1A2633 24404F 2B6068 2F8078 4FA88A 8FD1A0 D5EEA8', '231338 3A1F5C 56307F 7243A0 9B5FBF D27FC6 F4A3C0'];
  const AT = [0, .3, .55, .7, .8, .89, 1];
  const hash = s => { let h = 0; for (const c of s) h = (Math.imul(h, 31) + c.charCodeAt(0)) | 0; return h; };
  const lin = v => v <= .04045 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4;
  const lum = c => .2126 * lin(c[0]) + .7152 * lin(c[1]) + .0722 * lin(c[2]);
  const hsv = (h, s, v) => { const f = n => { const k = (n + h / 60) % 6; return v - v * s * Math.max(0, Math.min(k, 4 - k, 1)); }; return [f(5), f(3), f(1)]; };
  const richer = (hex, at) => {
    const n = parseInt(hex, 16), r = (n >> 16) / 255, g = (n >> 8 & 255) / 255, b = (n & 255) / 255;
    const mx = Math.max(r, g, b), d = mx - Math.min(r, g, b);
    let h = d === 0 ? 0 : mx === r ? ((g - b) / d + 6) % 6 : mx === g ? (b - r) / d + 2 : (r - g) / d + 4; h *= 60;
    const s = Math.min(1, (mx ? d / mx : 0) * 1.25), top = at <= .7 ? .13 : .26; let v = Math.min(1, mx * 1.6);
    while (v > .05 && lum(hsv(h, s, v)) > top) v -= .01;
    return hsv(h, s, v);
  };
  const rng = seed => { // kotlin.random.XorWowRandom
    let x = seed | 0, y = seed >> 31, z = 0, w = 0, v = ~seed, add = (seed << 10) ^ ((seed >> 31) >>> 4);
    const int = () => { let t = x; t ^= t >>> 2; x = y; y = z; z = w; const v0 = v; w = v0; t = (t ^ (t << 1)) ^ v0 ^ (v0 << 4); v = t; add = (add + 362437) | 0; return (t + add) | 0; };
    for (let i = 0; i < 64; i++) int();
    return { f: () => (int() >>> 8) / (1 << 24), b: () => (int() >>> 31) !== 0 };
  };
  const mix = (a, b, t) => a.map((p, i) => p + (b[i] - p) * t);
  return (seed, W, H, cell = 44) => {
    const sd = hash(seed), pal = P[(((Math.imul(sd, 31) + 7) % 8) + 8) % 8].split(' ').map((c, i) => [AT[i], richer(c, AT[i])]);
    const R = rng(sd), cols = Math.max(2, Math.ceil(W / cell)), rows = Math.max(2, Math.ceil(H / cell)), dx = W / cols, dy = H / rows, pts = [];
    for (let r = 0; r <= rows; r++) { pts.push([]); for (let c = 0; c <= cols; c++) { const jx = c > 0 && c < cols ? (R.f() - .5) * dx * .66 : 0, jy = r > 0 && r < rows ? (R.f() - .5) * dy * .66 : 0; pts[r].push([c * dx + jx, r * dy + jy]); } }
    const tilt = (R.f() - .5) * .7, X = Math.cos(tilt), Y = Math.sin(tilt), reach = .1 * R.f(); let out = '';
    for (let r = 0; r < rows; r++) for (let c = 0; c < cols; c++) {
      const a = pts[r][c], b = pts[r][c + 1], d = pts[r + 1][c], e = pts[r + 1][c + 1];
      for (const t of R.b() ? [[a, b, e], [a, e, d]] : [[a, b, d], [b, e, d]]) {
        const cx = (t[0][0] + t[1][0] + t[2][0]) / 3 / W, cy = (t[0][1] + t[1][1] + t[2][1]) / 3 / H;
        const al = Math.max(0, Math.min(1, cx * X + (cy - .5) * Y * .6 - reach + (R.f() - .5) * .06)), sh = (R.f() - .5) * .1;
        let i = pal.length - 2; while (i > 0 && pal[i][0] > al) i--;
        let col = mix(pal[i][1], pal[i + 1][1], Math.max(0, Math.min(1, (al - pal[i][0]) / (pal[i + 1][0] - pal[i][0]))));
        col = sh >= 0 ? mix(col, [1, 1, 1], sh) : mix(col, [0, 0, 0], -sh);
        const q = 'rgb(' + col.map(p => Math.round(p * 255)).join() + ')';
        out += `<path d="M${t.map(p => p.map(n => n.toFixed(1)).join(' ')).join('L')}Z" fill="${q}" stroke="${q}"/>`;
      }
    }
    return out;
  };
})();
