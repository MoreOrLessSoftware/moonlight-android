package com.limelight.update;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A release that can be installed, read from GitHub's releases API or a file in the same format.
 */
class AppRelease {
    private static final Pattern VERSION = Pattern.compile("[0-9]+(?:[.][0-9]+)*");

    final String version;
    final String apkUrl;
    final long apkSize;
    // Lowercase hex, or null if the release doesn't say
    final String apkSha256;
    // null if the release doesn't have one
    final String pageUrl;

    private AppRelease(String version, JSONObject apk, String pageUrl) throws JSONException {
        this.version = version;
        this.apkUrl = apk.getString("browser_download_url");
        this.apkSize = apk.optLong("size", -1);
        String digest = apk.optString("digest", "");
        this.apkSha256 = digest.startsWith("sha256:") ? digest.substring(7).toLowerCase() : null;
        this.pageUrl = pageUrl.isEmpty() ? null : pageUrl;
    }

    /**
     * Finds the newest release with an APK for this flavor.
     *
     * @param json   a list of releases, or a single one
     * @param flavor the build flavor, which has to be in the APK's name if there are several
     * @return null if there is none
     */
    static AppRelease findNewest(String json, String flavor) throws JSONException {
        Object root = new JSONTokener(json).nextValue();
        JSONArray releases;
        if (root instanceof JSONArray) {
            releases = (JSONArray) root;
        }
        else if (root instanceof JSONObject && ((JSONObject) root).has("tag_name")) {
            releases = new JSONArray().put(root);
        }
        else {
            throw new JSONException("Not a release or a list of releases");
        }

        AppRelease newest = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.getJSONObject(i);
            String version = parseVersion(release.optString("tag_name", ""));
            if (version == null || release.optBoolean("draft", false)) {
                continue;
            }
            // Without an APK, it's still being put together
            JSONObject apk = findApk(release.optJSONArray("assets"), flavor);
            if (apk != null && (newest == null || compareVersions(version, newest.version) > 0)) {
                newest = new AppRelease(version, apk, release.optString("html_url", ""));
            }
        }
        return newest;
    }

    private static JSONObject findApk(JSONArray assets, String flavor) throws JSONException {
        List<JSONObject> apks = new ArrayList<>();
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String name = asset.optString("name", "");
            if (name.endsWith(".apk")) {
                if (name.contains(flavor)) {
                    return asset;
                }
                apks.add(asset);
            }
        }
        return apks.size() == 1 ? apks.get(0) : null;
    }

    // "0.12.0" from a tag like "v0.12.0", or null if there's no number in it
    private static String parseVersion(String tag) {
        Matcher matcher = VERSION.matcher(tag);
        return matcher.find() ? matcher.group() : null;
    }

    boolean isNewerThan(String installedVersion) {
        String installed = parseVersion(installedVersion);
        return installed != null && compareVersions(version, installed) > 0;
    }

    static int compareVersions(String a, String b) {
        String[] as = a.split("[.]");
        String[] bs = b.split("[.]");
        for (int i = 0; i < Math.max(as.length, bs.length); i++) {
            long left = i < as.length ? Long.parseLong(as[i]) : 0;
            long right = i < bs.length ? Long.parseLong(bs[i]) : 0;
            if (left != right) {
                return left < right ? -1 : 1;
            }
        }
        return 0;
    }
}
