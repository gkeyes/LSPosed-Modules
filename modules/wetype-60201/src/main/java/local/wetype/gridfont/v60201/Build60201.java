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
    private static volatile String verifiedPatchPath;
    private static boolean entryMatches(ZipFile zip, String name, long size, long crc) {
        ZipEntry entry = zip.getEntry(name);
        return entry != null && entry.getSize() == size && entry.getCrc() == crc;
    }

    // Same keyboard implementation and resource map with a repackaged manifest or
    // an unrelated app update. No guessing when the obfuscated keyboard code moves.
    private static boolean compatibleKeyboard(ZipFile zip) {
        String layouts = "assets/keyboard/output/";
        return entryMatches(zip, "classes2.dex", DEX[1][0], DEX[1][1])
                && entryMatches(zip, "classes3.dex", DEX[2][0], DEX[2][1])
                && entryMatches(zip, layouts + "S1ChineseT9Keyboard.json", 28910, 3385141111L)
                && entryMatches(zip, layouts + "S1ChineseT9KeyboardLand.json", 28920, 1825799418L)
                && entryMatches(zip, layouts + "S4NumberKeyboard.json", 25552, 4166866733L)
                && entryMatches(zip, layouts + "S4NumberKeyboardLand.json", 25441, 4069530022L);
    }

    static boolean archive(String path) {
        if (path == null || path.isEmpty()) return false;
        // Only the ~64 KiB manifest and the central directory are read, never the 231 MB host dex payloads.
        try (ZipFile z = new ZipFile(path)) {
            if (compatibleKeyboard(z)) {
                verifiedPatchPath = path;
                return true;
            }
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
            if (!APP.equals(info.packageName)) return false;
            String checked = verifiedPatchPath;
            if (checked != null && info.applicationInfo != null && checked.equals(info.applicationInfo.sourceDir)) {
                // Only these four numeric IDs are used by this renderer. A change to
                // an unrelated string, icon, or translation does not invalidate it.
                android.content.res.Resources resources = c.getResources();
                return isId(resources, 0x7f0900e7, "fj") && isId(resources, 0x7f0902a4, "rl")
                        && isId(resources, 0x7f0903c3, "zd") && isId(resources, 0x7f090498, "a55");
            }
            return code == 60201 && "4.0.2".equals(info.versionName);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { return false; }
    }
    private static boolean isId(android.content.res.Resources resources, int id, String entry) {
        return APP.equals(resources.getResourcePackageName(id)) && "id".equals(resources.getResourceTypeName(id))
                && entry.equals(resources.getResourceEntryName(id));
    }

    private Build60201() {}
}
