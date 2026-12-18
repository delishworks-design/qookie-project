package com.kapetid.pos;

import android.content.Context;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

@CapacitorPlugin(name = "KapetidUpdater")
public class KapetidUpdaterPlugin extends Plugin {

    private volatile boolean busy = false;

    private void emit(String stage, int percent, long received, long total) {
        JSObject o = new JSObject();
        o.put("stage", stage);
        o.put("percent", percent);
        o.put("received", received);
        o.put("total", total);
        new Handler(Looper.getMainLooper()).post(() -> { try { notifyListeners("progress", o); } catch (Exception ignored) {} });
    }

    @PluginMethod
    public void installApk(PluginCall call) {
        String url = call.getString("url");
        if (url == null || url.isEmpty()) { call.reject("Missing APK url"); return; }
        if (busy) { call.reject("Update already in progress"); return; }
        busy = true;
        final String wantSha = call.getString("sha256");
        final Context ctx = getContext();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ctx.getPackageManager().canRequestPackageInstalls()) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            } catch (Exception ignored) {}
            busy = false;
            call.reject("Allow installs from KAPEtid in Settings, then try again.");
            return;
        }

        new Thread(() -> {
            try {
                File dir = new File(ctx.getCacheDir(), "updates");
                if (!dir.exists()) dir.mkdirs();
                File out = new File(dir, "KAPEtid-update.apk");
                if (out.exists()) out.delete();
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", "KAPEtidUpdater/1.0 (Android)");
                c.setRequestProperty("Accept", "application/octet-stream");
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                c.connect();
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
                long len = c.getContentLength();
                long total = 0, lastAt = 0;
                int lastPct = -1;
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                emit("downloading", len > 0 ? 0 : -1, 0, len);
                try (InputStream in = c.getInputStream(); FileOutputStream fo = new FileOutputStream(out)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        fo.write(buf, 0, n); total += n; md.update(buf, 0, n);
                        int pct = len > 0 ? (int) Math.min(100, total * 100 / len) : -1;
                        long now = System.currentTimeMillis();
                        if (pct != lastPct && (now - lastAt > 150 || pct == 100)) {
                            lastPct = pct; lastAt = now;
                            emit("downloading", pct, total, len);
                        }
                    }
                }
                if (total < 500000) throw new Exception("Download too small (" + total + " bytes)");
                try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(out, "r")) {
                    int b1 = raf.read(); int b2 = raf.read();
                    if (b1 != 'P' || b2 != 'K') throw new Exception("Downloaded file is not an APK");
                }
                if (wantSha != null && wantSha.length() == 64) {
                    byte[] dg = md.digest();
                    StringBuilder hx = new StringBuilder();
                    for (byte b : dg) hx.append(String.format("%02x", b));
                    if (!wantSha.equalsIgnoreCase(hx.toString())) throw new Exception("Download corrupted (SHA-256 mismatch). Please retry.");
                }
                emit("installing", 100, total, total > 0 ? total : len);
                Uri apkUri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", out);
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
                intent.setClipData(ClipData.newRawUri("apk", apkUri));
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                intent.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);
                for (ResolveInfo ri : ctx.getPackageManager().queryIntentActivities(intent, 0)) {
                    try { ctx.grantUriPermission(ri.activityInfo.packageName, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
                }
                ctx.startActivity(intent);
                JSObject ret = new JSObject();
                ret.put("ok", true);
                call.resolve(ret);
            } catch (Exception e) {
                call.reject("Update failed: " + e.getMessage());
            } finally {
                busy = false;
            }
        }).start();
    }
}
