# Miro Belge Atölyesi – Android uygulaması

## APK'yı alma (bilgisayara program kurmadan)
1. github.com'da ücretsiz hesap aç, **New repository** de. **Private** seç, ad olarak `miro` yaz, oluştur.
2. Açılan sayfada **uploading an existing file** bağlantısına bas. Bu klasörün **içindeki her şeyi** (`.github` klasörü dahil) sürükleyip bırak, **Commit changes** de.
3. Üstteki **Actions** sekmesine geç. "APK yap" işinin yanında yeşil tik çıkınca işe tıkla, en alttaki **Miro-APK** dosyasını indir.
4. Zip'in içindeki `Miro.apk` dosyasını telefona gönder, dokun ve kur. Telefon "bilinmeyen kaynak" izni sorarsa ver.

`.github` klasörü yüklenmediyse Actions boş görünür. O zaman **Add file > Create new file** de, ad kutusuna `.github/workflows/apk.yml` yaz ve bu klasördeki aynı dosyanın içeriğini yapıştır.

Android Studio kullanıyorsan: klasörü aç, **Build > Build APK(s)** de.

## Kullanım
- **Birlikte aç:** WhatsApp, Telegram ya da Dosyalar'da belgeye dokun, listeden Miro'yu seç.
- **Paylaş:** Belge ya da fotoğrafta Paylaş > Miro. Fotoğrafta neye dönüştürüleceği sorulur.

## Güncelleme
Yeni sayfa sürümünü `app/src/main/assets/index.html` adıyla değiştirip yükle; yeni APK eskisinin üstüne kurulur. `app/miro.p12` imza dosyasıdır: silme ve kimseyle paylaşma, yoksa güncelleme için uygulamayı kaldırman gerekir. Depoyu bu yüzden Private tut.

Android 10 ve üstü gerekir.
