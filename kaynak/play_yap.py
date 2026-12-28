# Play sürümünün ekranlarını üretir: android/app/src/main/assets/www (hepsi uygulamanın içinden açılır).
# Kullanım: python3 kaynak/play_yap.py   (depo kökünden ya da herhangi bir yerden)
import html, json, os, re, shutil, sys

KOK = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BASLANGIC = '2026-11-05'   # asla değişmez: günün ayeti sırası buradan sayılır, link sürümüyle aynıdır
VERI_KOK = 'https://matmehmed47-cmyk.github.io/gunun-ayeti/'
MEAL = 'Ali Özek ve diğerleri meali · QuranEnc.com, sürüm 1.0.1'
W = os.path.join(KOK, 'android/app/src/main/assets/www')
yol = lambda *p: os.path.join(KOK, *p)
oku = lambda *p: open(yol(*p), encoding='utf-8').read()

def yaz(ad, metin):
    open(os.path.join(W, ad), 'w', encoding='utf-8', newline='\n').write(metin)
js = lambda v: json.dumps(v, ensure_ascii=False, separators=(',', ':')).replace('</', '<\\/')

ayetler = json.loads(oku('veri/sirali.json'))
esmalar = [s.split('|') for s in oku('veri/esmalar.txt').splitlines() if s.strip()]
konum = json.loads(oku('veri/konum.json'))
iller = json.loads(oku('vakitler/iller.json'))
assert len(ayetler) == 400 and [a['gun'] for a in ayetler] == list(range(1, 401)), 'ayet sırası bozuk'
assert len({a['ref'] for a in ayetler}) == 400 and all(a['meal'].strip() for a in ayetler)
assert len(esmalar) == 99 and all(len(e) == 2 and all(e) for e in esmalar), 'esma listesi bozuk'
assert len(iller) == 81 and all(x['id'] in konum for i in iller for x in i['ilceler']), 'konumu olmayan ilçe var'
assert re.search(r'const BASLANGIC = "([0-9-]+)"', oku('index.html'))[1] == BASLANGIC, 'başlangıç günü link sürümüyle aynı değil'

shutil.rmtree(W, ignore_errors=True)
os.makedirs(W)
shutil.copytree(yol('kaynak/yazitipi'), os.path.join(W, 'yazitipi'))

t = oku('kaynak/sablon.html')
def koy(eski, yeni):
    global t
    assert t.count(eski) == 1, eski
    t = t.replace(eski, yeni)
koy('/*VERI*/[]', js([{k: a[k] for k in ('ref', 'sure', 'konu', 'meal')} for a in ayetler]))
koy('/*ESMA*/[]', js(esmalar))
koy('/*KONUM*/{}', js(konum))
koy('/*BASLANGIC*/"2026-11-01"', js(BASLANGIC))
koy("/*VERI_KOK*/'https://matmehmed47-cmyk.github.io/gunun-ayeti/'", js(VERI_KOK))
assert f"'{MEAL}'" in t, 'meal kaynağı ekranla aynı değil'
BAS = '''<!doctype html>
<html lang="tr">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<style>body{margin:0}[hidden]{display:none!important}</style>
'''
t = t.replace('<meta name="claude:viewport-fit-sides" content="cover">\n', '')
i = t.index('<div class="sayfa">')
yaz('index.html', BAS + t[:i] + '</head>\n<body>\n' + t[i:] + '\n</body>\n</html>\n')

STIL = '''<style>
@font-face{font-family:Literata;src:url(yazitipi/literata.woff2);font-weight:200 900}
@font-face{font-family:Figtree;src:url(yazitipi/figtree.woff2);font-weight:300 900}
body{background:#f3f6f5;color:#16272b;font:1rem/1.6 Figtree,system-ui,sans-serif;padding:20px 18px 60px}
main{max-width:36rem;margin:0 auto}h1{font:600 1.6rem/1.3 Literata,Georgia,serif}h2{font:600 1.15rem/1.4 Literata,Georgia,serif;margin:28px 0 6px}
a{color:#11706f;overflow-wrap:anywhere}li{margin:6px 0}.geri{display:inline-block;padding:10px 0}.k{color:#5b6f73;font-size:.88rem}
</style>'''
def sayfa(ad, baslik, govde, geri=True):
    ust = '<a class="geri" href="index.html">← Geri</a>' if geri else ''
    return BAS + f'<title>{baslik}</title>\n{STIL}\n</head>\n<body><main>{ust}<h1>{baslik}</h1>\n{govde}\n</main></body>\n</html>\n'

GIZLILIK = '''<p class="k">Günün Ayeti · Son güncelleme: 28 Aralık 2026</p>
<p>Günün Ayeti'nde hesap açılmaz, reklam yoktur ve kullanımın izlenmez. Uygulamayı yapan kişi senden kişisel bilgi almaz, saklamaz ve satmaz.</p>
<h2>Telefonunda kalanlar</h2>
<ul><li><b>Seçtiğin fotoğraf</b> ve <b>ezan sesi</b> yalnız telefonunda saklanır, hiçbir yere gönderilmez.</li>
<li><b>Konum</b>: Kıble ekranında "Konumumu kullan"a basarsan yaklaşık konumun yalnız o an, telefonunun içinde kıble yönünü hesaplamak için kullanılır. Kaydedilmez ve gönderilmez. İzin vermezsen ilçe seçerek de kıbleyi görebilirsin.</li>
<li><b>Ayarların, favorilerin ve seçtiğin ilçe</b> telefonunda durur. Uygulamayı silersen hepsi silinir. Telefon yedeğine dahil edilmez.</li></ul>
<h2>İnternetten alınanlar</h2>
<p>Namaz vakitleri ve canlı duvar kağıdı fotoğrafları GitHub'ın (GitHub Pages) sunucusundan indirilir. Her internet bağlantısında olduğu gibi GitHub, IP adresini ve indirilen dosyanın adını görebilir. Vakit dosyasının adından seçtiğin ilçe anlaşılabilir. Ayrıntı: <a href="https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement">GitHub gizlilik bildirimi</a>.</p>
<h2>İzinler</h2>
<ul><li><b>Bildirim</b>: ezan çalarken "Durdur" düğmesini ve vakit uyarılarını göstermek için.</li>
<li><b>Alarmlar ve hatırlatıcılar</b>: açtığın ezanın tam vaktinde çalması için.</li>
<li><b>Yaklaşık konum</b>: yalnız kıble için, yalnız sen istersen.</li>
<li><b>Duvar kağıdı</b>: ayeti kilit ekranına koymak için.</li>
<li><b>Ön planda çalışma, titreşim, telefon açılınca başlama</b>: ezanı çalmak ve telefon yeniden başlayınca alarmı yeniden kurmak için.</li></ul>
<h2>Paylaşma</h2>
<p>"Paylaş"a bastığında ayet kartı yalnız senin seçtiğin uygulamaya gider.</p>
<h2>Çocuklar</h2>
<p>Uygulamayı yapan kişi hiç kimseden, çocuklardan da, kişisel bilgi almaz ve saklamaz.</p>
<h2>İletişim</h2>
<p>Soruların için Google Play'deki uygulama sayfasında yazan geliştirici e-posta adresini kullanabilirsin.</p>'''
yaz('gizlilik.html', sayfa('gizlilik', 'Gizlilik', GIZLILIK))
os.makedirs(yol('play'), exist_ok=True)
gz = sayfa('gizlilik', 'Günün Ayeti gizlilik politikası', GIZLILIK, False)
gz = re.sub(r'@font-face\{.*?\}\n', '', gz)   # internetteki kopya yazı tipi dosyası istemez
open(yol('play/gizlilik.html'), 'w', encoding='utf-8', newline='\n').write(gz)

LISANS = {'CC0': 'https://creativecommons.org/publicdomain/zero/1.0/deed.tr'}
def lisans_url(l):
    m = re.match(r'CC (BY(?:-SA)?) (\d\.\d)(?: (\w\w))?$', l)
    if m: return f'https://creativecommons.org/licenses/{m[1].lower()}/{m[2]}/' + (f'{m[3].lower()}/' if m[3] else '')
    return LISANS.get(l, '')
foto = json.loads(oku('fotograflar/liste.json'))
satir, bilinmeyen = [], set()
for f in foto:
    u = lisans_url(f['lisans'])
    if not u: bilinmeyen.add(f['lisans'])
    ad = html.escape(re.sub(r'_', ' ', re.sub(r'^.*File:|\.\w+$', '', __import__('urllib.parse').parse.unquote(f['kaynak']))))
    l = html.escape(f['lisans'])
    satir.append(f'<li><a href="{html.escape(f["kaynak"])}">{ad}</a> · {html.escape(f["sanatci"])} · ' + (f'<a href="{u}">{l}</a>' if u else l) + '</li>')
print('lisans bağlantısı olmayan:', bilinmeyen or 'yok')
KAYNAK = f'''<h2>Ayet mealleri</h2>
<p>{MEAL.split(' · ')[0]}. Rowad Tercüme Merkezi gözetiminde geliştirilmiştir. Yayımlayan: <a href="https://quranenc.com/tr/browse/turkish_shahin">QuranEnc.com</a>, sürüm 1.0.1. Meal metni kaynakta yazdığı gibi, değiştirilmeden verilir. Bir mealde yanlışlık görürsen lütfen bize ve QuranEnc'e bildir.</p>
<h2>Esmâü'l-Hüsnâ</h2><p>Sıra: Tirmizî rivayeti. Anlamlar için TDV İslâm Ansiklopedisi'nden yararlanıldı.</p>
<h2>Namaz vakitleri</h2><p>Diyanet İşleri Başkanlığı verisidir. Bu uygulama bağımsızdır, Diyanet'in resmî uygulaması değildir. Bulunduğun yerde kısa farklar olabilir; şüphede kalırsan yerel müftülüğe danış.</p>
<h2>Kıble</h2><p>Yön, ilçenin ya da bulunduğun yerin koordinatından hesaplanır. Pusula farkı Dünya Manyetik Modeli (WMM2025, NOAA/BGS) ile düzeltilir. İlçe koordinatları: <a href="https://www.wikidata.org/">Wikidata</a> (CC0).</p>
<h2>Yazı tipleri</h2><p>Literata ve Figtree, <a href="https://openfontlicense.org/">SIL Open Font License 1.1</a>: <a href="yazitipi/literata-OFL.txt">Literata lisansı</a>, <a href="yazitipi/figtree-OFL.txt">Figtree lisansı</a>.</p>
<h2>Duvar kağıdı fotoğrafları</h2><p>Fotoğraflar ekrana göre kırpılır ve üstlerine yazı eklenir. CC BY-SA lisanslı olanların bu halleri de aynı lisansla kullanılabilir.</p>
<ol>{''.join(satir)}</ol>'''
yaz('kaynaklar.html', sayfa('kaynaklar', 'Kaynaklar ve lisanslar', KAYNAK))

yaz('iller.json', js(iller))
yaz('sirali.json', js([{k: a[k] for k in ('ref', 'sure', 'meal')} for a in ayetler]))
yaz('esmalar.json', js(esmalar))
yaz('ayar.json', js({'baslangic': BASLANGIC, 'veri': VERI_KOK}))
hepsi = ''.join(open(os.path.join(W, f), encoding='utf-8').read() for f in os.listdir(W) if os.path.isfile(os.path.join(W, f)))
for yasak in ('.apk', 'android-surum', 'releases/download', 'fonts.googleapis', 'fonts.gstatic', 'Elmalılı Hamdi', 'surum.txt'):
    assert yasak not in hepsi, 'Play paketinde olmamalı: ' + yasak
print('tamam', sum(os.path.getsize(os.path.join(d, f)) for d, _, fs in os.walk(W) for f in fs) // 1024, 'KB', len(ayetler), 'ayet', len(foto), 'fotoğraf')
