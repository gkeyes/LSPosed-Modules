package local.wetype.gridfont.v60201;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import java.security.MessageDigest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Check the installed distribution before any host class is resolved; then recheck PM at UI entry. */
final class Build60201 {
    static final String APP = "com.tencent.wetype", PROCESS = APP + ":hld";
    private static final String SIGNER = "9cff5c72f62319cad7a0b8515f6d788b0b462553f2db6037d4eaddfec1de9205";
    private static volatile String verifiedPatchPath;
    private static volatile String validatedInstalledPath;
    // A matching template permits inspection. The package signer, resource roles,
    // reflective interface bindings and actual view ownership are checked separately.
    private static boolean compatibleKeyboard(ZipFile zip) throws Exception {
        for (String layout : new String[]{"S1ChineseT9Keyboard", "S4NumberKeyboard"}) {
            for (String suffix : new String[]{"", "Land"}) {
                ZipEntry entry = zip.getEntry("assets/keyboard/output/" + layout + suffix + ".json");
                if (entry == null || entry.getSize() < 1 || entry.getSize() > 131072) return false;
                byte[] bytes = new byte[(int)entry.getSize()];
                try (java.io.DataInputStream input = new java.io.DataInputStream(zip.getInputStream(entry))) {
                    input.readFully(bytes);
                    if (input.read() != -1) return false;
                }
                if (!layoutMatches(new org.json.JSONObject(new String(bytes,
                        java.nio.charset.StandardCharsets.UTF_8)), layout.startsWith("S4"))) return false;
            }
        }
        return true;
    }

    private static boolean layoutMatches(org.json.JSONObject data, boolean digits) throws org.json.JSONException {
        String prefix = digits ? "S4_" : "S1_";
        String[][] required = {
                {prefix+"recycleview", prefix+"key_1", prefix+"key_2", prefix+"key_3", "delete"},
                {prefix+"key_4", prefix+"key_5", prefix+"key_6", digits ? "space" : "newline_clear"},
                {prefix+"key_7", prefix+"key_8", prefix+"key_9", "emoji"},
                digits ? new String[]{"symbol","back",prefix+"key_0","dot","enter"}
                       : new String[]{"symbol","num","space","chSwitch","enter"}
        };
        org.json.JSONArray rows = data.getJSONArray("keys");
        if (rows.length() != required.length) return false;
        for (int i = 0; i < required.length; i++) {
            org.json.JSONArray row = rows.getJSONArray(i);
            if (row.length() != required[i].length) return false;
            for (int j = 0; j < row.length(); j++) {
                org.json.JSONObject key = row.getJSONObject(j);
                String name = required[i][j];
                if (!variantsMatch(key, "id", name)) return false;
                int action = switch (name) {
                    case "delete" -> 1; case "enter" -> 2; case "symbol" -> 4; case "num" -> 5;
                    case "space" -> 6; case "chSwitch" -> 7; case "newline_clear" -> 16;
                    case "emoji" -> 22; case "back" -> 24; default -> 0;
                };
                if (!name.endsWith("recycleview") && !variantsMatch(key,"type",action == 0 ? 1 : 2)) return false;
                if ((action != 0 || key.has("touchFunctionCode")) && !variantsMatch(key,"touchFunctionCode",action))
                    return false;
            }
        }
        return true;
    }

    private static boolean variantsMatch(org.json.JSONObject key, String field, Object expected)
            throws org.json.JSONException {
        org.json.JSONArray values = key.getJSONArray(field);
        if (values.length() != 3) return false;
        for (int i = 0; i < values.length(); i++) if (!expected.equals(values.get(i))) return false;
        return true;
    }

    static boolean archive(String path) {
        if (path == null || path.isEmpty()) return false;
        // Only the ~64 KiB manifest and the central directory are read, never the 231 MB host dex payloads.
        try (ZipFile z = new ZipFile(path)) {
            verifiedPatchPath = null;
            validatedInstalledPath = null;
            if (!compatibleKeyboard(z)) return false;
            verifiedPatchPath = path;
            return true;
        } catch (Exception unavailable) { return false; }
    }
    static boolean installed(Context c) {
        if (c == null) return false;
        try {
            String cached = validatedInstalledPath;
            if (cached != null && APP.equals(c.getPackageName()) && cached.equals(c.getApplicationInfo().sourceDir)) return true;
            int flags = android.os.Build.VERSION.SDK_INT >= 28
                    ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
            PackageInfo info=c.getPackageManager().getPackageInfo(APP,flags);
            long code=android.os.Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;
            if (!APP.equals(info.packageName)) return false;
            String checked = verifiedPatchPath;
            if (checked != null && info.applicationInfo != null && checked.equals(info.applicationInfo.sourceDir)) {
                // Only these four numeric IDs are used by this renderer. A change to
                // an unrelated string, icon, or translation does not invalidate it.
                android.content.res.Resources resources = c.getResources();
                boolean supported = trustedSigner(info) && isId(resources, 0x7f0900e7, "fj") && isId(resources, 0x7f0902a4, "rl")
                        && isId(resources, 0x7f0903c3, "zd") && isId(resources, 0x7f090498, "a55");
                if (supported) validatedInstalledPath = checked;
                return supported;
            }
            return code == 60201 && "4.0.2".equals(info.versionName);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { return false; }
    }
    @SuppressWarnings("deprecation")
    private static boolean trustedSigner(PackageInfo info) {
        android.content.pm.Signature[] certificates = info.signatures;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            if (info.signingInfo == null || info.signingInfo.hasMultipleSigners()) return false;
            certificates = info.signingInfo.getSigningCertificateHistory();
        }
        if (certificates == null) return false;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (android.content.pm.Signature certificate : certificates) {
                byte[] bytes = digest.digest(certificate.toByteArray());
                StringBuilder hex = new StringBuilder(64);
                for (byte value : bytes) hex.append(Character.forDigit((value & 255) >>> 4, 16))
                        .append(Character.forDigit(value & 15, 16));
                if (SIGNER.contentEquals(hex)) return true;
            }
        } catch (java.security.NoSuchAlgorithmException unavailable) { return false; }
        return false;
    }

    private static boolean isId(android.content.res.Resources resources, int id, String entry) {
        return APP.equals(resources.getResourcePackageName(id)) && "id".equals(resources.getResourceTypeName(id))
                && entry.equals(resources.getResourceEntryName(id));
    }

    private Build60201() {}
}
