// Ekran hesaplarının testi: Türkiye günü, vakit denetimi, kıble açısı ve kıble saati.  Çalıştır: node --test testler/
import fs from 'node:fs'; import test from 'node:test'; import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
const kok = new URL('..', import.meta.url), oku = y => fs.readFileSync(new URL(y, kok), 'utf8');
const t = oku('kaynak/sablon.html');
const al = (a, b) => { const i = t.indexOf(a), j = t.indexOf(b, i); assert.ok(i >= 0 && j > i, a); return t.slice(i, j); };
const kible = new Function(al('const WMM=', '/* İlçe koordinatları') + al('function kibleHesap', 'function kibleKoy') + ';return { manyetikSapma, kibleYonu, gunesYonu, kibleSaati, kibleHesap }')();
const vakitGecerli = new Function(al('function vakitGecerli', '\nconst tarihAnahtar') + ';return vakitGecerli')();
const konum = JSON.parse(oku('veri/konum.json')), aci = JSON.parse(oku('veri/kible_aci.json'));
const dosyalar = fs.readdirSync(new URL('vakitler/', kok)).filter(f => /^\d+\.json$/.test(f)).map(f => JSON.parse(oku('vakitler/' + f)));
const fark = (a, b) => ((a - b + 540) % 360) - 180;

test('Türkiye günü telefonun saat diliminden etkilenmez', () => {
  const kod = al('const trSimdi', 'const yurtDisi') + `
    const g = s => { const d = trSimdi(new Date(s)); return [d.getFullYear(), d.getMonth() + 1, d.getDate(), d.getHours(), d.getMinutes()].join('-'); };
    console.log(g('2026-12-28T20:59:00Z') + ' ' + g('2026-12-28T21:01:00Z') + ' ' + g('2027-07-01T12:00:00Z'));`;
  for (const TZ of ['Europe/Istanbul', 'Europe/Berlin', 'America/New_York', 'Asia/Tokyo'])
    assert.equal(execFileSync(process.execPath, ['-e', kod], { env: { ...process.env, TZ } }).toString().trim(), '2026-12-28-23-59 2026-12-29-0-1 2027-7-1-15-0', TZ);
});

test('bütün vakit dosyaları sağlam, bozulmuş örnekler reddediliyor', () => {
  assert.ok(dosyalar.length >= 868);
  for (const v of dosyalar) assert.ok(vakitGecerli(v), v.id);
  const boz = is => { const v = structuredClone(dosyalar[0]); is(v, Object.keys(v.gunler).sort()); return vakitGecerli(v); };
  assert.ok(!boz((v, g) => { delete v.gunler[g[5]]; }), 'eksik gün');
  assert.ok(!boz((v, g) => { v.gunler[g[3]][2] = '05:00'; }), 'sırasız saat');
  assert.ok(!boz((v, g) => { v.gunler[g[3]].pop(); }), 'eksik vakit');
  assert.ok(!boz((v, g) => { v.gunler[g[3]][5] = '24:10'; }), 'olmayan saat');
  assert.ok(!vakitGecerli(null) && !vakitGecerli({ id: '1', gunler: {} }));
});

test('kıble açısı: ilçelerin tamamı Diyanet ile uyumlu, yalnız bilinen 18 ilçe ayrı', () => {
  const ayri = [];
  for (const id in aci) {
    const [la, lo] = konum[id], f = fark(aci[id], (kible.kibleYonu(la, lo) - kible.manyetikSapma(la, lo, 0, 2027) + 360) % 360);
    if (Math.abs(f) > 3) ayri.push(id); 
  }
  assert.equal(ayri.length, 18, ayri.join());
  assert.ok(ayri.includes('9238') && ayri.includes('16704')); // Ardahan, Hadim
});

test('kıble saati Diyanet\'in verdiği saatle uyumlu', () => {
  const gun = Object.keys(dosyalar[0].kible).sort()[3], [y, a, g] = gun.split('-').map(Number), gy = new Date(Date.UTC(y, a - 1, g) - 108e5);
  const F = [];
  for (const v of dosyalar) {
    const s = v.kible[gun]; if (!s) continue;
    const an = kible.kibleHesap(...konum[v.id], gy, new Date(gy.getTime() + 432e5)).an; assert.ok(an, v.ad);
    const dk = (an - gy) / 6e4; F.push([Math.abs(dk - (+s.slice(0, 2) * 60 + +s.slice(3))), v.ad, s, dk]);
  }
  F.sort((x, z) => z[0] - x[0]);
  console.log('ilçe', F.length, 'en büyük farklar (dk)', F.slice(0, 5).map(x => x[0] + ' ' + x[1]).join(', '), 'ortanca', F[F.length >> 1][0]);
  assert.ok(F.length > 800); assert.ok(F[Math.floor(F.length * .03)][0] <= 3, 'yüzde 97 en çok 3 dk');
});

test('kıble saati dünyanın her yerinde güneş ufkun üstündeyken ve doğru yönde', () => {
  const Y = { Ankara: [39.93, 32.85], Sidney: [-33.87, 151.2], CapeTown: [-33.92, 18.42], Buenos: [-34.6, -58.4], Londra: [51.5, -.12], NewYork: [40.7, -74], Oslo: [59.9, 10.75] };
  let bulunan = 0;
  for (const [ad, [la, lo]] of Object.entries(Y)) for (const ay of [0, 2, 5, 8, 11]) {
    const gy = new Date(Date.UTC(2027, ay, 15) - lo * 4 * 6e4), s = kible.kibleSaati(la, lo, gy); if (!s) continue; bulunan++;
    const g = kible.gunesYonu(la, lo, s);
    assert.ok(g.yukseklik > 0.5, ad + ' güneş batık'); assert.ok(Math.abs(fark(g.yon, kible.kibleYonu(la, lo))) < 1.5, ad);
  }
  assert.ok(bulunan > 15);
  assert.ok(Math.abs(kible.manyetikSapma(39.93, 32.85, 0, 2027) - 6) < 1.5);
});

test('ayet listesi ve meal kaynağı', () => {
  const a = JSON.parse(oku('veri/sirali.json'));
  assert.equal(a.length, 400); a.forEach((x, i) => assert.equal(x.gun, i + 1));
  assert.match(a[75].meal, /çok bağışlayandır\.$/); assert.equal(a[75].ref, '35:28');
  assert.ok(!t.includes('Elmalılı'));
});
