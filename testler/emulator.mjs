// Emülatörde uçtan uca deneme: sayfa gerçek köprüyle sürülür, ezan gerçek alarmla beklenir.
import { execFileSync, spawnSync } from 'node:child_process'; import fs from 'node:fs';
const P = 'net.gununayeti.app', E = `${P}/net.gununayeti.AnaEkran`;
fs.mkdirSync('ekranlar', { recursive: true });
const bekle = ms => new Promise(r => setTimeout(r, ms));
const adb = (...a) => { const r = spawnSync('adb', a, { encoding: 'utf8', maxBuffer: 1 << 28, timeout: 90000 }); return (r.stdout || '') + (r.stderr || ''); };
const sh = k => adb('shell', k).trim();
const cek = ad => { try { fs.writeFileSync(`ekranlar/${ad}.png`, execFileSync('adb', ['exec-out', 'screencap', '-p'], { maxBuffer: 1 << 28 })); } catch {} };
process.on('exit', () => { fs.writeFileSync('ekranlar/logcat.txt', adb('logcat', '-d')); if (konsol.length) console.log('sayfa hataları:', konsol.join(' ; ').slice(0, 1500)); });
setTimeout(() => { console.log('✗ deneme 25 dakikada bitmedi'); cek('takildi'); process.exit(1); }, 25 * 60000).unref();
let hata = 0; const tamam = (k, ad, ek = '') => { console.log((k ? '✓ ' : '✗ ') + ad + (ek !== '' ? '  [' + String(ek).slice(0, 300) + ']' : '')); if (!k) { hata++; cek('hata-' + hata); } return k; };
async function kadar(f, sn = 20) { for (let i = 0; i < sn * 2; i++) { try { const v = await f(); if (v) return v; } catch {} await bekle(500); } return null; }

let ws, sira = 0, bekleyen = {}, konsol = [];
async function baglan(kez = 0) {
  try { ws && ws.close(); } catch {} bekleyen = {};
  const hedef = await kadar(async () => {
    const pid = sh(`pidof ${P}`).split(' ')[0]; if (!pid) return null;
    adb('forward', '--remove-all'); adb('forward', 'tcp:9333', `localabstract:webview_devtools_remote_${pid}`);
    return (await (await fetch('http://127.0.0.1:9333/json', { signal: AbortSignal.timeout(5000), headers: { connection: 'close' } })).json()).find(x => x.type === 'page' && x.url.includes('assets/www'));
  }, 40);
  if (!hedef) { tamam(false, 'sayfaya bağlanılamadı'); console.log(adb('logcat', '-d', '-t', '200', '*:E')); process.exit(1); }
  ws = new WebSocket(hedef.webSocketDebuggerUrl);
  ws.onmessage = m => { const d = JSON.parse(m.data); if (d.id) bekleyen[d.id]?.(d); else if (d.method === 'Runtime.exceptionThrown') konsol.push(d.params.exceptionDetails.exception?.description || d.params.exceptionDetails.text); };
  try {
    await new Promise((r, j) => { ws.onopen = r; ws.onerror = j; setTimeout(() => j(new Error('bağlantı açılmadı')), 8000); });
    await gonder('Runtime.enable');
  } catch (e) { if (kez > 4) throw e; console.log('– yeniden bağlanılıyor', e.message || ''); await bekle(1500); return baglan(kez + 1); }
}
const gonder = (method, params = {}) => new Promise((r, j) => { const id = ++sira; const z = setTimeout(() => j(new Error('zaman aşımı ' + method)), 40000); bekleyen[id] = d => { clearTimeout(z); r(d.result); }; ws.send(JSON.stringify({ id, method, params })); });
async function js(expression) {
  const p = { expression, awaitPromise: true, returnByValue: true }; let r;
  try { r = await gonder('Runtime.evaluate', p); } catch (e) { // emülatörün Google hizmeti çökerse uygulamayı da kapatır: yeniden aç, bir kez daha dene
    const n = adb('logcat', '-d').split('\n').filter(l => /Killing \d+:net\.gununayeti\.app/.test(l)).pop() || ''; console.log('– yanıt yok, uygulama yeniden açılıyor', n.slice(0, 200)); if (/crash|anr/i.test(n)) throw e;
    await ac(); r = await gonder('Runtime.evaluate', p); }
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text); return r.result.value; }
async function ac() { sh('input keyevent KEYCODE_WAKEUP'); sh('wm dismiss-keyguard'); sh(`am start -W -n ${E}`); await baglan(); await kadar(() => js("document.readyState==='complete' && !!document.getElementById('metin').textContent")); }
const onde = () => /net\.gununayeti\.AnaEkran/.test(sh('dumpsys activity activities | grep -E "mResumedActivity|ResumedActivity|topResumedActivity"'));
const saatKur = iso => { sh(`date -u @${Math.floor(Date.parse(iso) / 1000)}`); };
const ekranYazi = () => { sh('uiautomator dump /sdcard/e.xml'); return sh('cat /sdcard/e.xml'); };
const bas = async re => { const m = await kadar(() => { const n = ekranYazi().match(/<node [^>]*>/g) || []; return n.find(x => re.test((x.match(/ text="([^"]*)"/) || [])[1] || '') ); }, 15); if (!m) return false; const [a, b, c, d] = m.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/).slice(1).map(Number); sh(`input tap ${(a + c) >> 1} ${(b + d) >> 1}`); await bekle(2500); return true; };
const kilitle = async ad => { sh('input keyevent KEYCODE_SLEEP'); await bekle(3000); sh('input keyevent KEYCODE_WAKEUP'); await bekle(3000); cek(ad); const k = /mDreamingLockscreen=true|isKeyguardShowing=true|mShowingLockscreen=true|showing=true/.test(sh('dumpsys window') + sh('dumpsys activity activities | grep -i keyguard')); sh('wm dismiss-keyguard'); await bekle(2000); return k; };
const alarmVar = () => { const t = sh('dumpsys alarm'); return t.includes(`${P}/net.gununayeti.EzanAlici`); };
const bildirimler = () => { const t = sh('dumpsys notification --noredact'); const b = t.indexOf('Notification List'); return b < 0 ? t : t.slice(b, b + 40000); };
const servis = () => sh(`dumpsys activity services ${P}`);

const API = +sh('getprop ro.build.version.sdk'); console.log('Android API', API, sh('date'));
adb('root'); await bekle(4000); adb('wait-for-device');
sh('settings put global auto_time 0'); sh('settings put global auto_time_zone 0');
if (!sh('getprop persist.sys.timezone').includes('Istanbul')) { sh('setprop persist.sys.timezone Europe/Istanbul'); }
sh('settings put system screen_off_timeout 1800000'); sh('svc power stayon true'); sh('input keyevent 82');

// Eski (linkten kurulan) uygulama ile yan yana
const eski = spawnSync('curl', ['-sfL', '-o', 'eski.apk', 'https://github.com/matmehmed47-cmyk/gunun-ayeti/releases/download/android/gunun-ayeti.apk']).status === 0;
if (eski) tamam(/Success/.test(adb('install', '-r', 'eski.apk')), 'eski uygulama kuruldu');
tamam(/Success/.test(adb('install', '-r', 'deneme.apk')), 'Play sürümü eskisinin yanına kuruldu');
if (API >= 33) sh(`pm grant ${P} android.permission.POST_NOTIFICATIONS`);
adb('logcat', '-c');

// 1) İnternetsiz ilk açılış
sh('svc wifi disable'); sh('svc data disable'); sh('cmd connectivity airplane-mode enable');
tamam(!!await kadar(() => !/1 received/.test(sh('ping -c1 -W2 8.8.8.8')), 40), 'internet kesildi'); await bekle(3000);
saatKur('2026-12-29T09:00:00Z'); await bekle(1500);
await ac(); await bekle(2500); cek('1-ilk-acilis-internetsiz');
tamam(await js("document.getElementById('gun').textContent") === 'Bugün · 55. gün / 400', 'internetsiz açılışta bugünün ayeti', await js("document.getElementById('gun').textContent"));
tamam(await js("(async()=>{await document.fonts.ready;return document.fonts.check('16px Literata')&&document.fonts.check('16px Figtree')&&[...document.fonts].every(f=>f.status==='loaded')})()"), 'yazı tipleri paketten geldi');
tamam(await js("document.getElementById('sehir').options.length") === 83, 'il listesi internetsiz geldi');
tamam(await js("document.documentElement.scrollWidth<=innerWidth"), 'yana taşma yok');
await js("(async()=>{const s=document.getElementById('sehir');s.value='5';s.dispatchEvent(new Event('change'));})()"); await kadar(() => js("/değişmedi|^Tamam/.test(document.getElementById('kilitNot').textContent)"), 25);
tamam(/seçimin değişmedi/.test(await js("document.getElementById('kilitNot').textContent")) && await js("document.getElementById('sehir').value") === '', 'internet yokken şehir seçimi geri alındı');

// 2) Gerçek vakit indirme
sh('cmd connectivity airplane-mode disable'); sh('svc wifi enable'); sh('svc data enable');
const net = await kadar(() => /1 received|1 packets received/.test(sh('ping -c1 -W2 8.8.8.8')) || js("fetch('https://matmehmed47-cmyk.github.io/gunun-ayeti/surum.txt').then(r=>r.ok,()=>false)"), 60);
if (tamam(!!net, 'internet geri geldi')) {
  await js("(async()=>{const i=[...document.getElementById('sehir').options].findIndex(o=>o.text==='İstanbul');const s=document.getElementById('sehir');s.selectedIndex=i;s.dispatchEvent(new Event('change'));})()");
  const g = await kadar(() => js("/^Tamam/.test(document.getElementById('kilitNot').textContent)&&document.querySelectorAll('.vk-satir').length===6"), 30);
  tamam(!!g, 'İstanbul vakitleri indi', await js("document.getElementById('kilitNot').textContent"));
  tamam((await js("JSON.parse(Android.vakitOku()).id")) === '9541', 'vakit telefona kaydedildi');
}

// Ezan denemesi için bilinen saatler: her gün 05:30 06:30 13:10 15:30 18:00 20:00
const VERI = `(()=>{const g={};for(let i=-1;i<40;i++){g[new Date(Date.UTC(2026,11,29+i)).toISOString().slice(0,10)]=['05:30','06:30','13:10','15:30','18:00','20:00'];}return JSON.stringify({id:'9541',il:'İstanbul',ad:'İstanbul',gunler:g,kible:{}})})()`;
tamam(await js(`Android.vakitKaydet(${VERI})`) === true, 'deneme vakitleri kaydedildi');
tamam(await js(`Android.vakitKaydet(${VERI}.replace('"13:10"','"04:10"'))`) === false && (await js("JSON.parse(Android.vakitOku()).gunler['2026-12-28'][2]")) === '13:10', 'bozuk vakit reddedildi, eskisi durdu');
if (API >= 31) sh(`appops set ${P} SCHEDULE_EXACT_ALARM allow`);
await bekle(1500); await ac(); await js('vakitYenilendi()');
await js("document.querySelectorAll('.vk-satir')[2].querySelector('button').click()"); await bekle(1500); cek('2-ezan-acik');
const d1 = JSON.parse(await js('Android.ezanDurum()')); console.log('durum', JSON.stringify(d1));
tamam(d1.acik[2] && d1.siradaki === 'Öğle 13:10' && d1.kesin && d1.bildirim, 'öğle ezanı açıldı');
tamam(!eski || d1.eskiUygulama, 'eski uygulama uyarısı');
tamam(alarmVar(), 'alarm kuruldu');

// 3) Kesin alarm: uygulama kapalı, ezan vaktinde çalar
sh('input keyevent KEYCODE_HOME'); await bekle(1000); sh(`am kill ${P}`);
saatKur('2026-12-29T10:09:50Z'); let calan = await kadar(() => /EzanServisi/.test(servis()) && servis(), 40);
tamam(!!calan && /isForeground=true/.test(calan), 'öğle ezanı vaktinde servisle başladı', sh('date'));
tamam(/Öğle vakti/.test(bildirimler()), 'ezan bildirimi görünüyor'); cek('3-ezan-caliyor');
tamam(!!await kadar(() => !/EzanServisi/.test(servis().replace(/Last ANR[\s\S]*/, '')), 45), 'ezan bitince servis kapandı');
tamam(alarmVar(), 'sonraki ezanın alarmı kuruldu');
await bekle(3000); tamam(!/ServiceRecord.*EzanServisi/.test(servis()), 'aynı ezan ikinci kez çalmadı');

// 4) Alarmı kaçmış ezan (saat 3 dk ileri atladı, tam o sırada yeniden kuruldu)
saatKur('2026-12-30T10:08:00Z'); await bekle(3000); saatKur('2026-12-30T10:13:00Z'); sh(`am broadcast -a android.intent.action.BOOT_COMPLETED -p ${P}`);
tamam(!!await kadar(() => /ServiceRecord.*EzanServisi/.test(servis()) || /Öğle vakti/.test(bildirimler()), 30), 'kaçan ezan 3 dk geç de olsa çaldı');
await kadar(() => !/ServiceRecord.*EzanServisi/.test(servis()), 40);

// 5) Kesin saat izni yokken
if (API >= 31) {
  sh(`appops set ${P} SCHEDULE_EXACT_ALARM deny`); await bekle(2500); tamam(alarmVar(), 'izin kapatılınca, uygulama açılmadan da yedek alarm duruyor'); await ac(); await bekle(1500);
  tamam(JSON.parse(await js('Android.ezanDurum()')).kesin === false && /Kesin saat izni kapalı/.test(await js("document.getElementById('ezanDurumu').textContent")), 'izin yokken ekranda uyarı var'); 
  await js("document.getElementById('ezanDurumu').scrollIntoView()"); cek('5-izin-yok');
  tamam(alarmVar(), 'izinsiz yaklaşık alarm kuruldu');
  sh('input keyevent KEYCODE_HOME'); saatKur('2026-12-31T10:09:55Z'); await bekle(8000); saatKur('2026-12-31T10:22:00Z');
  tamam(!!await kadar(() => /Öğle vakti/.test(bildirimler()), 60), 'izinsiz ezan bildirim olarak geldi');
  tamam(!/ServiceRecord.*EzanServisi/.test(servis()), 'izinsizken servis başlatılmadı'); cek('5b-izinsiz-bildirim');
  sh(`appops set ${P} SCHEDULE_EXACT_ALARM allow`); await bekle(1500);
}
// 6) Görüşme sırasında yalnız titreşim
await ac();
const oynayan = () => sh('dumpsys audio').split('\n').filter(l => /AudioPlaybackConfiguration/.test(l) && /USAGE_ALARM/.test(l) && /state:started/.test(l)).length;
await js('Android.ezanDene(2)'); tamam(!!await kadar(() => oynayan() > 0 || /\(deneme\)/.test(bildirimler()), 6), 'Dene düğmesi çalıyor', 'oynayan ' + oynayan());
await js('Android.ezanDurdur()'); await bekle(1500); tamam(oynayan() === 0 && !/\(deneme\)/.test(bildirimler()), 'Durdur susturuyor');
adb('emu', 'gsm', 'call', '5551234'); await bekle(5000);
const mod = sh('dumpsys audio | grep -iE "mode *[:=]|mMode" | head -5'); await js('Android.ezanDene(2)'); await bekle(1200);
if (/RINGTONE|IN_CALL|: 1|= 1/.test(mod)) tamam(oynayan() === 0, 'telefon çalarken ezan sesi çıkmadı'); else console.log('– görüşme kipi emülatörde oluşmadı, denenemedi', mod.replace(/\n/g, ' | '));
adb('emu', 'gsm', 'cancel', '5551234'); await bekle(5000);

// 7) Geri tuşu
await ac(); await js("document.getElementById('kibleAc').click()"); await bekle(3200); cek('7-kible');
console.log('kıble:', await js("document.getElementById('kibleDurum').textContent+' | '+document.getElementById('kibleBilgi').textContent+' | '+document.getElementById('kibleSaatYazi').textContent"));
sh('input keyevent KEYCODE_BACK'); await bekle(1500);
tamam(await js("document.getElementById('kiblePerde').hidden") && onde(), 'geri tuşu kıbleyi kapattı, uygulama açık');
await js("location.href='kaynaklar.html'"); await bekle(2500); cek('7-kaynaklar'); sh('input keyevent KEYCODE_BACK'); await bekle(3000); cek('7-donus'); console.log('– dönüşte önde:', onde());
if (onde()) await baglan(); else await ac(); tamam(/index\.html/.test(await js('location.href')) && onde(), 'geri tuşu alt sayfadan döndü', await js('location.href'));
sh('input keyevent KEYCODE_BACK'); await bekle(2000); tamam(!onde(), 'son geri uygulamadan çıkardı');

// 8) Kilit ekranı ve canlı duvar kağıdı
await ac(); await js('Android.otomatikAyarla(true)'); tamam(await js('Android.simdiUygula()') === 'tamam', 'ayet kilit ekranına kondu');
await js("document.getElementById('canliDuvar').click()");
const secici = await kadar(() => !onde() && sh('dumpsys activity activities | grep -E "ResumedActivity" | head -2'), 80); await bekle(3000); cek('8-canli-secici');
tamam(!!secici, 'canlı duvar kağıdı ekranı açıldı', secici || '');
sh('input keyevent KEYCODE_BACK'); await bekle(2500); await ac();
tamam(await js('Android.canliMi()') === false && await js('Android.simdiUygula()') === 'tamam', 'vazgeçince ayarlar değişmedi');
sh('locksettings set-disabled false'); await bekle(1000);
tamam(await kilitle('8-kilit-ekrani'), 'kilit ekranı görüldü');
// Bu kez gerçekten kur
await ac(); await js("document.getElementById('canliDuvar').click()"); await kadar(() => !onde(), 80); await bekle(3000);
tamam(await bas(/^set wallpaper$/i), 'canlı duvar kağıdı onaylandı'); await bas(/lock screen/i); await bekle(4000); await ac();
tamam(await js('Android.canliMi()') === true, 'canlı duvar kağıdı kilit ekranında kurulu'); tamam(await js('Android.simdiUygula()') === 'canli', 'günlük iş canlıyı ezmiyor');
sh('input keyevent KEYCODE_HOME'); await kilitle('8b-canli-kilit'); sh('input keyevent KEYCODE_HOME'); await bekle(1500); cek('8c-canli-ana-ekran');
await ac(); tamam(await js('Android.canliKapat()') === 'tamam' && await js('Android.canliMi()') === false, 'kendi fotoğrafına dönüldü'); sh('input keyevent KEYCODE_HOME'); await kilitle('8d-geri-donus');
// En uzun ayet, en büyük yazı
await ac(); saatKur('2027-02-18T09:00:00Z'); await js('tazele()'); await js('Android.boyutAyarla(4)'); tamam(await js('Android.simdiUygula()') === 'tamam' && /106\. gün/.test(await js("document.getElementById('gun').textContent")), 'en uzun ayet en büyük yazıyla kondu');
sh('service call notification 1'); sh('input keyevent KEYCODE_HOME'); await kilitle('8e-en-uzun-dev'); await ac(); await js('Android.boyutAyarla(0)');

// 9) Paylaşma ve kaydetme
await ac(); await js("document.getElementById('paylas').click()"); await bekle(6000); cek('9-paylas'); tamam(!onde(), 'paylaşma menüsü açıldı');
sh('input keyevent KEYCODE_BACK'); await bekle(1500); await ac(); await js("document.getElementById('kilitKaydet').click()"); await bekle(4000); cek('9-kaydet');
if (API >= 29) tamam(/gunun-ayeti-/.test(sh('content query --uri content://media/external/images/media --projection _display_name')), 'galeriye kaydedildi');
else { tamam(!onde(), 'Android 9: kaydetme menüsü açıldı'); sh('input keyevent KEYCODE_BACK'); }

// 10) Gece yarısı
await ac(); saatKur('2027-01-05T20:59:45Z'); await js('tazele()'); const once = await js("document.getElementById('gun').textContent"); await bekle(50000);
const sonra = await js("document.getElementById('gun').textContent"); tamam(once === 'Bugün · 62. gün / 400' && sonra === 'Bugün · 63. gün / 400', 'gece yarısı ayet kendiliğinden değişti', once + ' → ' + sonra);
// 11) Uzun ayet, eski veri
saatKur('2027-03-20T09:00:00Z'); await js('tazele()'); tamam(/günü bitti/.test(await js("document.getElementById('vkNot').textContent")), 'biten vakit açıkça yazıyor', await js("document.getElementById('vkNot').textContent")); await js('scrollTo(0,0)'); await bekle(500); cek('11-vakit-bitti');
await js("ayetGoster(105)"); await bekle(500); cek('11-en-uzun-ayet');
await js('scrollTo(0,document.body.scrollHeight)'); await bekle(500); cek('12-alt');

const log = adb('logcat', '-d'); fs.writeFileSync('ekranlar/logcat.txt', log);
const cokme = log.split('\n').map((l, i, a) => /FATAL EXCEPTION|ANR in net\.gununayeti\.app/.test(l) ? a.slice(i, i + 25).join('\n') : '').filter(x => x.includes('net.gununayeti'));
tamam(!cokme.length, 'çökme yok', cokme[0] || ''); tamam(!konsol.length, 'sayfada hata yok', konsol.join(' ; '));
console.log(hata ? `${hata} SORUN` : 'HEPSİ TAMAM'); try { ws.close(); } catch {} process.exit(hata ? 1 : 0);
