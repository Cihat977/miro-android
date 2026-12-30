package miro.belge;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Miro Belge Atölyesi: arayüz assets/index.html içindedir, bu sınıf onu Android'e bağlar. */
public class MainActivity extends Activity {
    // Yalnızca uygulama içinde geçerli adres; istekler internete çıkmadan aşağıda karşılanır
    private static final String HOST = "appassets.androidplatform.net";
    private static final int DOSYA_SEC = 1;

    private WebView web;
    private boolean hazir;
    private ValueCallback<Uri[]> secimBekleyen;
    private final List<Uri> bekleyen = new ArrayList<>();
    private final Map<String, Uri> gelen = new ConcurrentHashMap<>();
    private final Map<String, String[]> yazilan = new ConcurrentHashMap<>();
    private final List<Uri> topluPaylasim = new ArrayList<>();
    private int sayac;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Son uygulamalar listesinden dönülünce eski dosyayı yeniden açma
        if (b == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) dosyaAl(getIntent());
        kur();
    }

    private void kur() {
        hazir = false;
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Kopru(), "MiroApp");
        web.setWebViewClient(new Istemci());
        web.setWebChromeClient(new Secici());
        web.loadUrl("https://" + HOST + "/index.html");
    }

    /* ---------- "Birlikte aç" ve "Paylaş" ile gelen dosyalar ---------- */

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (dosyaAl(i) && hazir) web.evaluateJavascript("miroGelen()", null);
    }

    @SuppressWarnings("deprecation")
    private boolean dosyaAl(Intent i) {
        if (i == null || i.getAction() == null) return false;
        List<Uri> yeni = new ArrayList<>();
        switch (i.getAction()) {
            case Intent.ACTION_VIEW:
                ekle(yeni, i.getData());
                break;
            case Intent.ACTION_SEND:
            case Intent.ACTION_SEND_MULTIPLE:
                ClipData c = i.getClipData();
                if (c != null) for (int k = 0; k < c.getItemCount(); k++) ekle(yeni, c.getItemAt(k).getUri());
                if (yeni.isEmpty() && Intent.ACTION_SEND.equals(i.getAction())) ekle(yeni, (Uri) i.getParcelableExtra(Intent.EXTRA_STREAM));
                if (yeni.isEmpty() && Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) {
                    ArrayList<Uri> l = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                    if (l != null) for (Uri u : l) ekle(yeni, u);
                }
                break;
            default:
                return false;
        }
        if (yeni.isEmpty()) return false;
        synchronized (bekleyen) {
            bekleyen.clear();
            bekleyen.addAll(yeni);
        }
        return true;
    }

    private void ekle(List<Uri> l, Uri u) {
        // Yalnızca başka uygulamaların paylaştığı içerik; Miro'nun kendi dosyaları dışarıdan istenemez
        if (u != null && ContentResolver.SCHEME_CONTENT.equals(u.getScheme()) && !Paylasim.YETKI.equals(u.getAuthority())) l.add(u);
    }

    private String ad(Uri u, String tur) {
        String ad = null;
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) ad = c.getString(0);
        } catch (Exception ignored) { }
        if (ad == null || ad.isEmpty()) ad = u.getLastPathSegment() == null ? "belge" : u.getLastPathSegment();
        ad = temiz(ad);
        if (!ad.contains(".") && tur != null) {
            String uz = MimeTypeMap.getSingleton().getExtensionFromMimeType(tur);
            if (uz != null) ad += "." + uz;
        }
        return ad;
    }

    private static String temiz(String s) {
        s = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (s.startsWith(".")) s = s.substring(1);
        if (s.length() > 120) s = s.substring(s.length() - 120);
        return s.isEmpty() ? "belge" : s;
    }

    /* ---------- Kenardan kaydırarak geri ---------- */

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (!hazir) { moveTaskToBack(true); return; }
        // Belge, panel, arama ya da tam ekran açıksa yalnızca o kapanır; ana ekranda ikinci harekette çıkılır
        web.evaluateJavascript("window.miroGeri ? miroGeri() : 'cik'", r -> { if (r == null || !r.contains("kal")) moveTaskToBack(true); });
    }

    /* ---------- Dosya seçme ---------- */

    private class Secici extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
            if (secimBekleyen != null) secimBekleyen.onReceiveValue(null);
            secimBekleyen = cb;
            boolean foto = false;
            for (String t : p.getAcceptTypes()) if (t != null && t.startsWith("image/")) foto = true;
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(foto ? "image/*" : "*/*"); // belge türünü Miro kendisi denetler
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
            try {
                startActivityForResult(i, DOSYA_SEC);
            } catch (Exception e) {
                secimBekleyen = null;
                return false;
            }
            return true;
        }
    }

    @Override
    protected void onActivityResult(int istek, int sonuc, Intent d) {
        super.onActivityResult(istek, sonuc, d);
        if (istek != DOSYA_SEC || secimBekleyen == null) return;
        List<Uri> l = new ArrayList<>();
        if (sonuc == RESULT_OK && d != null) {
            ClipData c = d.getClipData();
            if (c != null) for (int k = 0; k < c.getItemCount(); k++) l.add(c.getItemAt(k).getUri());
            else if (d.getData() != null) l.add(d.getData());
        }
        secimBekleyen.onReceiveValue(l.isEmpty() ? null : l.toArray(new Uri[0]));
        secimBekleyen = null;
    }

    /* ---------- Sayfa istekleri ---------- */

    private class Istemci extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            if (!HOST.equals(u.getHost())) return null; // OCR yedeği için internet
            String yol = u.getPath() == null ? "" : u.getPath();
            try {
                if (yol.startsWith("/gelen/")) {
                    Uri g = gelen.get(yol.substring(7));
                    InputStream in = g == null ? null : getContentResolver().openInputStream(g);
                    if (in != null) return new WebResourceResponse("application/octet-stream", null, in);
                } else {
                    String ad = yol.substring(1);
                    String tur = ad.endsWith(".html") ? "text/html" : ad.endsWith(".js") ? "text/javascript" : "application/octet-stream";
                    return new WebResourceResponse(tur, tur.startsWith("text") ? "utf-8" : null, getAssets().open(ad));
                }
            } catch (Exception ignored) { }
            return new WebResourceResponse("text/plain", "utf-8", 404, "Yok", null, new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            if (HOST.equals(u.getHost())) return false;
            String s = u.getScheme() == null ? "" : u.getScheme();
            if (s.equals("http") || s.equals("https") || s.equals("mailto") || s.equals("tel")) {
                Intent i = new Intent(s.equals("tel") ? Intent.ACTION_DIAL : s.equals("mailto") ? Intent.ACTION_SENDTO : Intent.ACTION_VIEW, u);
                try { startActivity(i); } catch (Exception ignored) { }
            }
            return true; // belgedeki bağlantılar Miro'nun içinde değil, kendi uygulamasında açılır
        }

        @Override
        public void onPageFinished(WebView v, String url) {
            hazir = true;
            // Sayfa yüklenirken gelen dosya varsa kaçırma
            boolean var;
            synchronized (bekleyen) { var = !bekleyen.isEmpty(); }
            if (var) v.evaluateJavascript("window.miroGelen && miroGelen()", null);
        }

        @Override
        public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            v.destroy(); // çok büyük bir dosya belleği doldurduysa uygulama kapanmasın, yeniden kurulsun
            kur();
            return true;
        }
    }

    /* ---------- Sayfanın çağırdığı işlevler (başka iş parçacığında çalışır) ---------- */

    private class Kopru {
        @JavascriptInterface
        public String gelenler() {
            List<Uri> l;
            synchronized (bekleyen) {
                l = new ArrayList<>(bekleyen);
                bekleyen.clear();
            }
            JSONArray a = new JSONArray();
            gelen.clear();
            for (Uri u : l) {
                try {
                    String id = String.valueOf(++sayac), tur = getContentResolver().getType(u);
                    gelen.put(id, u);
                    a.put(new JSONObject().put("name", ad(u, tur)).put("mime", tur == null ? "" : tur).put("url", "/gelen/" + id));
                } catch (Exception ignored) { }
            }
            return a.toString();
        }

        @JavascriptInterface
        public String basla(String ad, String tur) {
            try {
                File k = new File(getCacheDir(), "paylas");
                File[] eski = k.listFiles();
                // Paylaşılan dosyayı alıcı uygulama hâlâ okuyor olabilir; yalnızca bir günden eskileri sil
                if (eski != null) for (File e : eski) if (System.currentTimeMillis() - e.lastModified() > 86400000L) sil(e);
                File d = new File(k, String.valueOf(System.nanoTime()));
                if (!d.mkdirs()) return "";
                File f = new File(d, temiz(ad));
                new FileOutputStream(f).close();
                String id = d.getName();
                yazilan.put(id, new String[]{f.getPath(), tur});
                return id;
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public boolean ekle(String id, String b64) {
            String[] y = yazilan.get(id);
            if (y == null) return false;
            try (FileOutputStream o = new FileOutputStream(y[0], true)) {
                o.write(Base64.decode(b64, Base64.DEFAULT));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        /** Başarılıysa boş metin, değilse hata iletisi döner. */
        @JavascriptInterface
        public String bitir(String id, String nasil) {
            String[] y = yazilan.remove(id);
            if (y == null) return "Dosya bulunamadı";
            File f = new File(y[0]);
            try {
                if ("paylas-ekle".equals(nasil)) { // ardından gelecek dosyayla birlikte paylaşılacak
                    topluPaylasim.add(Paylasim.adres(f));
                    return "";
                }
                if ("paylas".equals(nasil)) {
                    Uri u = Paylasim.adres(f);
                    ArrayList<Uri> hepsi = new ArrayList<>(topluPaylasim);
                    topluPaylasim.clear();
                    hepsi.add(u);
                    Intent i = new Intent(hepsi.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND).setType(y[1]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    if (hepsi.size() > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, hepsi);
                    else i.putExtra(Intent.EXTRA_STREAM, u);
                    ClipData c = ClipData.newRawUri(f.getName(), hepsi.get(0));
                    for (int k = 1; k < hepsi.size(); k++) c.addItem(new ClipData.Item(hepsi.get(k)));
                    i.setClipData(c);
                    Intent s = Intent.createChooser(i, "Paylaş");
                    runOnUiThread(() -> startActivity(s));
                    return "";
                }
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
                v.put(MediaStore.MediaColumns.MIME_TYPE, y[1]);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u == null) return "İndirilenler klasörüne yazılamadı";
                try (InputStream in = new FileInputStream(f); OutputStream o = getContentResolver().openOutputStream(u)) {
                    byte[] t = new byte[65536];
                    for (int n; (n = in.read(t)) > 0; ) o.write(t, 0, n);
                } catch (Exception e) {
                    getContentResolver().delete(u, null, null);
                    throw e;
                }
                v.clear();
                v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(u, v, null, null);
                sil(f.getParentFile());
                return "";
            } catch (Exception e) {
                return String.valueOf(e.getMessage());
            }
        }

        @SuppressWarnings("deprecation")
        @JavascriptInterface
        public void renk(String c, boolean koyu) {
            runOnUiThread(() -> {
                try {
                    int r = Color.parseColor(c);
                    getWindow().setStatusBarColor(r);
                    getWindow().setNavigationBarColor(r);
                    web.setBackgroundColor(r);
                    if (!tam) getWindow().getDecorView().setSystemUiVisibility(acik = koyu ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
                } catch (Exception ignored) { }
            });
        }

        @SuppressWarnings("deprecation")
        @JavascriptInterface
        public void tamEkran(boolean ac) {
            runOnUiThread(() -> {
                tam = ac;
                setRequestedOrientation(ac ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                getWindow().getDecorView().setSystemUiVisibility(ac ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION : acik);
                if (ac) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }
    }

    private boolean tam;
    private int acik;

    private static void sil(File f) {
        File[] l = f.listFiles();
        if (l != null) for (File x : l) sil(x);
        f.delete();
    }
}
