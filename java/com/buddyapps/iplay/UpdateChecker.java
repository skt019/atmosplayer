package com.buddyapps.iplay;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Checks GitHub Releases (skt019/iPlay) directly for newer APK packages,
 * prompts the user with an optional Update popup, and downloads & installs the APK.
 */
public final class UpdateChecker {
    public static final String GITHUB_OWNER = "skt019";
    public static final String GITHUB_REPO = "iPlay";
    public static final String RELEASES_URL = "https://github.com/" + GITHUB_OWNER + "/" + GITHUB_REPO + "/releases";
    private static final String LATEST_API_URL =
            "https://api.github.com/repos/" + GITHUB_OWNER + "/" + GITHUB_REPO + "/releases/latest";

    private static boolean checkedThisSession = false;

    private UpdateChecker() {}

    public static final class ReleaseInfo {
        public String tagName;
        public String versionName;
        public String notes;
        public String htmlUrl;
        public String apkUrl;
        public long sizeBytes;
    }

    public static void autoCheckOnLaunch(Activity activity) {
        if (checkedThisSession || activity == null) return;
        SettingsStore settings = new SettingsStore(activity);
        if (!settings.isAutoUpdateEnabled()) return;
        checkedThisSession = true;
        checkForUpdates(activity, false);
    }

    public static void checkForUpdates(final Activity activity, final boolean manual) {
        if (activity == null) return;
        final Handler handler = new Handler(Looper.getMainLooper());
        if (manual) {
            Toast.makeText(activity, "Checking GitHub for iPlay updates…", Toast.LENGTH_SHORT).show();
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String localVer = getInstalledVersionName(activity);
                final ReleaseInfo latest = fetchLatestRelease();
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (latest == null) {
                            if (manual) {
                                Toast.makeText(activity,
                                        "Could not reach GitHub right now", Toast.LENGTH_SHORT).show();
                            }
                            return;
                        }
                        if (compareVersions(latest.versionName, localVer) > 0
                                && latest.apkUrl != null && !latest.apkUrl.isEmpty()) {
                            showUpdateDialog(activity, localVer, latest);
                        } else if (manual) {
                            Toast.makeText(activity,
                                    "iPlay v" + localVer + " is already up to date!", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        }).start();
    }

    public static String getInstalledVersionName(Activity activity) {
        try {
            PackageInfo pi = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            if (pi != null && pi.versionName != null && !pi.versionName.isEmpty()) {
                return pi.versionName;
            }
        } catch (Throwable ignored) {}
        return "3.7";
    }

    private static ReleaseInfo fetchLatestRelease() {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(LATEST_API_URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "iPlay-Android");
            int code = conn.getResponseCode();
            if (code != 200) return null;

            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();

            JSONObject obj = new JSONObject(sb.toString());
            if (obj.optBoolean("draft", false)) return null;

            ReleaseInfo info = new ReleaseInfo();
            info.tagName = obj.optString("tag_name", "");
            info.versionName = cleanVersion(info.tagName);
            info.notes = obj.optString("body", "").trim();
            if (info.notes.isEmpty()) {
                info.notes = "A new iPlay update is ready to download from GitHub.";
            }
            info.htmlUrl = obj.optString("html_url", RELEASES_URL);

            JSONArray assets = obj.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String name = a.optString("name", "");
                    String dl = a.optString("browser_download_url", "");
                    if (name.toLowerCase().endsWith(".apk") && !dl.isEmpty()) {
                        info.apkUrl = dl;
                        info.sizeBytes = a.optLong("size", 0L);
                        break;
                    }
                }
            }
            return info;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String cleanVersion(String tag) {
        if (tag == null) return "0";
        String s = tag.trim();
        while (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1).trim();
        }
        return s.isEmpty() ? "0" : s;
    }

    /** Compares dotted/numeric version strings (e.g. "3.7" vs "3.10" -> < 0). */
    public static int compareVersions(String remote, String local) {
        String[] rp = cleanVersion(remote).split("[^0-9]+");
        String[] lp = cleanVersion(local).split("[^0-9]+");
        int len = Math.max(rp.length, lp.length);
        for (int i = 0; i < len; i++) {
            int rv = parsePart(i < rp.length ? rp[i] : "0");
            int lv = parsePart(i < lp.length ? lp[i] : "0");
            if (rv != lv) return Integer.compare(rv, lv);
        }
        return 0;
    }

    private static int parsePart(String p) {
        if (p == null || p.isEmpty()) return 0;
        try { return Integer.parseInt(p); } catch (Throwable ignored) { return 0; }
    }

    private static void showUpdateDialog(final Activity activity, String localVer, final ReleaseInfo info) {
        UiHelper.applyTheme(activity);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_MODAL, UiHelper.ACCENT_DIM, 1, 18));
        int pad = UiHelper.dp(activity, 18);
        card.setPadding(pad, pad, pad, pad);

        TextView badge = UiHelper.makeBadge(activity, "GITHUB UPDATE", UiHelper.ACCENT_DIM, UiHelper.ACCENT);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.bottomMargin = UiHelper.dp(activity, 8);
        badge.setLayoutParams(bLp);
        card.addView(badge);

        LinearLayout hdrRow = new LinearLayout(activity);
        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView logoIv = UiHelper.makeAppLogoView(activity, 30);
        LinearLayout.LayoutParams lgLp = (LinearLayout.LayoutParams) logoIv.getLayoutParams();
        lgLp.rightMargin = UiHelper.dp(activity, 10);
        logoIv.setLayoutParams(lgLp);
        hdrRow.addView(logoIv);

        TextView hdr = new TextView(activity);
        hdr.setText("iPlay v" + info.versionName + " Available");
        hdr.setTextColor(UiHelper.TEXT_PRIMARY);
        hdr.setTextSize(17);
        hdr.setTypeface(null, Typeface.BOLD);
        hdrRow.addView(hdr);
        card.addView(hdrRow);

        String sizeStr = info.sizeBytes > 0
                ? String.format("%.1f MB", info.sizeBytes / (1024f * 1024f))
                : "GitHub APK";
        TextView sub = new TextView(activity);
        sub.setText("Installed: v" + localVer + "  •  New APK: " + sizeStr);
        sub.setTextColor(UiHelper.TEXT_SECONDARY);
        sub.setTextSize(12);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = UiHelper.dp(activity, 4);
        subLp.bottomMargin = UiHelper.dp(activity, 10);
        sub.setLayoutParams(subLp);
        card.addView(sub);

        ScrollView sv = new ScrollView(activity);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(activity, 140));
        svLp.bottomMargin = UiHelper.dp(activity, 14);
        sv.setLayoutParams(svLp);

        TextView notesTv = new TextView(activity);
        notesTv.setText(info.notes);
        notesTv.setTextColor(UiHelper.TEXT_PRIMARY);
        notesTv.setTextSize(12.5f);
        notesTv.setLineSpacing(UiHelper.dp(activity, 3), 1f);
        sv.addView(notesTv);
        card.addView(sv);

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);

        final AlertDialog dlg = new AlertDialog.Builder(activity).setView(card).create();

        TextView laterBtn = new TextView(activity);
        laterBtn.setText("Not Now");
        laterBtn.setTextSize(13.5f);
        laterBtn.setTypeface(null, Typeface.BOLD);
        laterBtn.setGravity(Gravity.CENTER);
        laterBtn.setTextColor(UiHelper.TEXT_SECONDARY);
        laterBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 12));
        laterBtn.setPadding(UiHelper.dp(activity, 12), UiHelper.dp(activity, 11),
                UiHelper.dp(activity, 12), UiHelper.dp(activity, 11));
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = UiHelper.dp(activity, 8);
        laterBtn.setLayoutParams(lLp);
        laterBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        btnRow.addView(laterBtn);

        TextView updateBtn = new TextView(activity);
        updateBtn.setText("Download Update");
        updateBtn.setTextSize(13.5f);
        updateBtn.setTypeface(null, Typeface.BOLD);
        updateBtn.setGravity(Gravity.CENTER);
        updateBtn.setTextColor(UiHelper.isLightTheme(activity) ? Color.WHITE : UiHelper.BG_DARK);
        updateBtn.setBackground(UiHelper.roundRectPx(activity, UiHelper.ACCENT, 12));
        updateBtn.setPadding(UiHelper.dp(activity, 12), UiHelper.dp(activity, 11),
                UiHelper.dp(activity, 12), UiHelper.dp(activity, 11));
        updateBtn.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        updateBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dlg.dismiss();
                downloadAndInstallApk(activity, info);
            }
        });
        btnRow.addView(updateBtn);
        card.addView(btnRow);

        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    private static void downloadAndInstallApk(final Activity activity, final ReleaseInfo info) {
        // Play-Store-friendly update flow: iPlay no longer requests REQUEST_INSTALL_PACKAGES
        // or installs APKs itself (that is what triggered the repeated "install unknown
        // apps / Play Protect" prompts). The browser or Obtainium handles the download and
        // Android shows its normal one-time confirmation for a sideloaded APK.
        Toast.makeText(activity,
                "Opening download page for iPlay v" + info.versionName + "…",
                Toast.LENGTH_SHORT).show();
        String target = (info.apkUrl != null && !info.apkUrl.isEmpty()) ? info.apkUrl : info.htmlUrl;
        openInBrowser(activity, target);
    }

    private static void openInBrowser(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable ignored) {}
    }
}
