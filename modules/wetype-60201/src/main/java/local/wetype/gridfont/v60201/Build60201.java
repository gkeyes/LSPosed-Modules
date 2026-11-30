package local.wetype.gridfont.v60201;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Check the installed distribution before any host class is resolved; then recheck PM at UI entry. */
final class Build60201 {
    static final String APP = "com.tencent.wetype", PROCESS = APP + ":hld";
    private static final String MANIFEST = "377ae1d9ae862bdc3006e92c5407482a5d36c56affbef18ee0191817021419fa";
    private static final long[][] DEX = {{8591948,3714723019L},{9265784,3254351472L},
            {10689428,1996004809L},{4055532,3312635607L}};
    static boolean archive(String path) {
        if (path == null || path.isEmpty()) return false;
        // Only the ~64 KiB manifest and the central directory are read, never the 231 MB host dex payloads.
        try (ZipFile z = new ZipFile(path)) {
            ZipEntry e = z.getEntry("AndroidManifest.xml");
            if (e == null || e.getSize() != 65572) return false;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream f = z.getInputStream(e)) {
                byte[] buf = new byte[4096]; int count = 0, n;
                while ((n = f.read(buf)) != -1) { count+=n; if(count>65572)return false; md.update(buf,0,n); }
                if (count != 65572) return false;
            }
            byte[] digest = md.digest(); char[] hex="0123456789abcdef".toCharArray();
            StringBuilder s=new StringBuilder(); for(byte b:digest){s.append(hex[(b>>>4)&15]).append(hex[b&15]);}
            if (!MANIFEST.contentEquals(s)) return false;
            for (int i=0;i<DEX.length;i++) {
                ZipEntry d=z.getEntry(i==0?"classes.dex":"classes"+(i+1)+".dex");
                if(d==null || d.getSize()!=DEX[i][0] || d.getCrc()!=DEX[i][1])return false;
            }
            int dexCount=0; Enumeration<? extends ZipEntry> it=z.entries();
            while(it.hasMoreElements()){String n=it.nextElement().getName(); if(n.startsWith("classes")&&n.endsWith(".dex")&&n.indexOf('/')<0)dexCount++;}
            return dexCount==DEX.length;
        } catch (Exception unavailable) { return false; }
    }
    static boolean installed(Context c) {
        if (c == null) return false;
        try {
            PackageInfo info=c.getPackageManager().getPackageInfo(APP,0);
            long code=android.os.Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;
            return APP.equals(info.packageName) && code==60201 && "4.0.2".equals(info.versionName);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { return false; }
    }
    private Build60201() {}
}
