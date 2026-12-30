package miro.belge;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;

/** Miro'nun hazırladığı dosyayı, yalnızca okunmak üzere, seçilen uygulamaya verir. */
public class Paylasim extends ContentProvider {
    static final String YETKI = "miro.belge.paylasim";

    static Uri adres(File f) {
        return new Uri.Builder().scheme("content").authority(YETKI).appendPath(f.getParentFile().getName()).appendPath(f.getName()).build();
    }

    private File dosya(Uri u) throws FileNotFoundException {
        List<String> p = u.getPathSegments();
        if (p.size() != 2) throw new FileNotFoundException();
        try {
            File kok = new File(getContext().getCacheDir(), "paylas").getCanonicalFile();
            File f = new File(new File(kok, p.get(0)), p.get(1)).getCanonicalFile();
            if (!f.getPath().startsWith(kok.getPath() + File.separator) || !f.isFile()) throw new FileNotFoundException();
            return f;
        } catch (IOException e) {
            throw new FileNotFoundException();
        }
    }

    @Override
    public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mod) throws FileNotFoundException {
        return ParcelFileDescriptor.open(dosya(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri u) {
        String s = u.getLastPathSegment();
        String t = s == null ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(s.substring(s.lastIndexOf('.') + 1).toLowerCase());
        return t == null ? "application/octet-stream" : t;
    }

    @Override
    public Cursor query(Uri u, String[] istenen, String sec, String[] arg, String sira) {
        try {
            File f = dosya(u);
            String[] k = istenen != null ? istenen : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            Object[] v = new Object[k.length];
            for (int i = 0; i < k.length; i++) v[i] = OpenableColumns.DISPLAY_NAME.equals(k[i]) ? f.getName() : OpenableColumns.SIZE.equals(k[i]) ? (Object) f.length() : null;
            MatrixCursor c = new MatrixCursor(k, 1);
            c.addRow(v);
            return c;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri u, ContentValues v) { return null; }

    @Override
    public int delete(Uri u, String s, String[] a) { return 0; }

    @Override
    public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
