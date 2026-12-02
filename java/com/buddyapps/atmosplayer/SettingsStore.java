package com.buddyapps.atmosplayer;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Central settings store for video, audio, Dolby Atmos, gesture, and theme preferences.
 */
public class SettingsStore {
    private static final String PREFS = "atmos_settings_prefs";
    private static final String POS_PREFS = "atmos_resume_positions";

    public static final String THEME_MIDNIGHT = "Midnight Dark";
    public static final String THEME_GLASS = "Glass Look";
    public static final String THEME_AMOLED = "AMOLED Black";
    public static final String THEME_OCEAN = "Ocean Blue";
    public static final String THEME_PURPLE = "Royal Purple";
    public static final String THEME_CRIMSON = "Crimson Cinema";
    public static final String THEME_EMERALD = "Emerald Studio";
    public static final String THEME_AMBER = "Sunset Amber";
    public static final String THEME_CYBER = "Cyber Neon";
    public static final String THEME_COBALT = "Dolby Cobalt";
    public static final String THEME_ROSEGOLD = "Rose Gold";
    public static final String THEME_LIGHT = "Light Clean";
    public static final String THEME_LAVENDER = "Soft Lavender";
    public static final String[] THEMES = {
            THEME_MIDNIGHT, THEME_GLASS, THEME_AMOLED, THEME_OCEAN, THEME_PURPLE,
            THEME_CRIMSON, THEME_EMERALD, THEME_AMBER, THEME_CYBER,
            THEME_COBALT, THEME_ROSEGOLD, THEME_LIGHT, THEME_LAVENDER
    };

    public static final String ENH_STANDARD = "Standard";
    public static final String ENH_HD_VIVID = "HD Vivid";
    public static final String ENH_HDR_BOOST = "HDR Boost";
    public static final String ENH_CINEMA = "Cinema Pro";
    public static final String ENH_SPORTS = "Sports Crisp";
    public static final String ENH_EYE_CARE = "Eye Care";
    public static final String ENH_CUSTOM = "Custom";
    public static final String[] VIDEO_ENHANCE_PRESETS = {
            ENH_STANDARD, ENH_HD_VIVID, ENH_HDR_BOOST, ENH_CINEMA,
            ENH_SPORTS, ENH_EYE_CARE, ENH_CUSTOM
    };

    public static final String ROTATE_AUTO_SENSOR = "Auto (Sensor)";
    public static final String ROTATE_MATCH_VIDEO = "Match Video";
    public static final String ROTATE_LANDSCAPE = "Landscape Lock";
    public static final String ROTATE_PORTRAIT = "Portrait Lock";
    public static final String[] ROTATE_MODES = {
            ROTATE_AUTO_SENSOR, ROTATE_MATCH_VIDEO, ROTATE_LANDSCAPE, ROTATE_PORTRAIT
    };

    public static final String REPEAT_OFF = "Off";
    public static final String REPEAT_ALL = "Repeat All";
    public static final String REPEAT_ONE = "Repeat One";
    public static final String[] REPEAT_MODES = {REPEAT_OFF, REPEAT_ALL, REPEAT_ONE};

    public static final String AUDIO_LANG_AUTO = "Auto";
    public static final String AUDIO_LANG_HINDI = "Hindi (hi)";
    public static final String AUDIO_LANG_ENGLISH = "English (en)";
    public static final String[] AUDIO_LANGS = {AUDIO_LANG_AUTO, AUDIO_LANG_HINDI, AUDIO_LANG_ENGLISH};

    public static final String[] STUDIO_COVERS = {
            "studio_music_cover.jpg",
            "covers/cover_liquid_glass.jpg",
            "covers/cover_aurora_vinyl.jpg",
            "covers/cover_cyber_wave.jpg",
            "covers/cover_crimson_cinema.jpg",
            "covers/cover_emerald_zen.jpg",
            "covers/cover_cosmic_nebula.jpg",
            "covers/cover_obsidian_gold.jpg",
            "covers/cover_sunset_synth.jpg",
            "covers/cover_midnight_sapphire.jpg",
            "covers/cover_violet_prism.jpg",
            "covers/cover_neon_tokyo.jpg",
            "covers/cover_solar_flare.jpg",
            "covers/cover_arctic_crystal.jpg",
            "covers/cover_ruby_velvet.jpg",
            "covers/cover_jade_lotus.jpg",
            "covers/cover_cobalt_atmos.jpg",
            "covers/cover_rose_quartz.jpg",
            "covers/cover_eclipse_halo.jpg",
            "covers/cover_electric_lime.jpg",
            "covers/cover_amber_lounge.jpg",
            "covers/cover_deep_ocean.jpg",
            "covers/cover_platinum_frost.jpg",
            "covers/cover_midnight_bloom.jpg",
            "covers/cover_velvet_indigo.jpg"
    };

    private final SharedPreferences prefs;
    private final SharedPreferences posPrefs;

    public SettingsStore(Context ctx) {
        Context app = ctx.getApplicationContext();
        this.prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.posPrefs = app.getSharedPreferences(POS_PREFS, Context.MODE_PRIVATE);
    }

    public String getTheme() { return prefs.getString("theme", THEME_MIDNIGHT); }
    public void setTheme(String t) { prefs.edit().putString("theme", t).apply(); }

    public String getRotateMode() { return prefs.getString("rotate_mode", ROTATE_AUTO_SENSOR); }
    public void setRotateMode(String m) { prefs.edit().putString("rotate_mode", m).apply(); }

    public boolean isResumeEnabled() { return prefs.getBoolean("resume_playback", true); }
    public void setResumeEnabled(boolean b) { prefs.edit().putBoolean("resume_playback", b).apply(); }

    public boolean isAutoPlayNext() { return prefs.getBoolean("autoplay_next", true); }
    public void setAutoPlayNext(boolean b) { prefs.edit().putBoolean("autoplay_next", b).apply(); }

    public boolean isBackgroundAudio() { return prefs.getBoolean("background_audio", true); }
    public void setBackgroundAudio(boolean b) {
        prefs.edit().putBoolean("background_audio", b).apply();
        if (b) prefs.edit().putBoolean("zero_bg_battery", false).apply();
    }

    public boolean isPauseOnBluetoothDisconnect() { return prefs.getBoolean("pause_bt_disconnect", true); }
    public void setPauseOnBluetoothDisconnect(boolean b) {
        prefs.edit().putBoolean("pause_bt_disconnect", b).apply();
    }

    public boolean isZeroBackgroundBattery() { return prefs.getBoolean("zero_bg_battery", false); }
    public void setZeroBackgroundBattery(boolean b) {
        prefs.edit().putBoolean("zero_bg_battery", b).apply();
        if (b) prefs.edit().putBoolean("background_audio", false).apply();
    }

    public boolean isSwipeGestures() { return prefs.getBoolean("swipe_gestures", true); }
    public void setSwipeGestures(boolean b) { prefs.edit().putBoolean("swipe_gestures", b).apply(); }

    public boolean isDoubleTapSeek() { return prefs.getBoolean("double_tap_seek", true); }
    public void setDoubleTapSeek(boolean b) { prefs.edit().putBoolean("double_tap_seek", b).apply(); }

    public boolean isShowClockBattery() { return prefs.getBoolean("show_clock_battery", true); }
    public void setShowClockBattery(boolean b) { prefs.edit().putBoolean("show_clock_battery", b).apply(); }

    public int getSeekStepSec() { return prefs.getInt("seek_step_sec", 10); }
    public void setSeekStepSec(int sec) { prefs.edit().putInt("seek_step_sec", sec).apply(); }

    public int getControlsHideSec() { return prefs.getInt("controls_hide_sec", 4); }
    public void setControlsHideSec(int sec) { prefs.edit().putInt("controls_hide_sec", sec).apply(); }

    public float getDefaultSpeed() { return prefs.getFloat("default_speed", 1.0f); }
    public void setDefaultSpeed(float s) { prefs.edit().putFloat("default_speed", s).apply(); }

    public int getDefaultAspect() { return prefs.getInt("default_aspect", 0); }
    public void setDefaultAspect(int a) { prefs.edit().putInt("default_aspect", a).apply(); }

    public String getPreferredAudioLang() { return prefs.getString("pref_audio_lang", AUDIO_LANG_AUTO); }
    public void setPreferredAudioLang(String l) { prefs.edit().putString("pref_audio_lang", l).apply(); }

    public String getRepeatMode() { return prefs.getString("repeat_mode", REPEAT_OFF); }
    public void setRepeatMode(String r) { prefs.edit().putString("repeat_mode", r).apply(); }

    public boolean isShuffle() { return prefs.getBoolean("shuffle_mode", false); }
    public void setShuffle(boolean b) { prefs.edit().putBoolean("shuffle_mode", b).apply(); }

    public boolean isShowShortClips() { return prefs.getBoolean("show_short_clips", true); }
    public void setShowShortClips(boolean b) { prefs.edit().putBoolean("show_short_clips", b).apply(); }

    public boolean isAllowMediaDelete() { return prefs.getBoolean("allow_media_delete", true); }
    public void setAllowMediaDelete(boolean b) { prefs.edit().putBoolean("allow_media_delete", b).apply(); }

    public boolean isAutoUpdateEnabled() { return prefs.getBoolean("auto_update_enabled", true); }
    public void setAutoUpdateEnabled(boolean b) { prefs.edit().putBoolean("auto_update_enabled", b).apply(); }

    public boolean isPipEnabled() { return prefs.getBoolean("pip_popup_video", true); }
    public void setPipEnabled(boolean b) { prefs.edit().putBoolean("pip_popup_video", b).apply(); }

    public int getLastSeenVersionCode() { return prefs.getInt("last_seen_version_code", 0); }
    public void setLastSeenVersionCode(int code) { prefs.edit().putInt("last_seen_version_code", code).apply(); }

    public int getStudioCoverIndex() { return prefs.getInt("studio_cover_idx", 0); }
    public void setStudioCoverIndex(int idx) {
        int safe = ((idx % STUDIO_COVERS.length) + STUDIO_COVERS.length) % STUDIO_COVERS.length;
        prefs.edit().putInt("studio_cover_idx", safe).apply();
    }

    public int getMusicVisStyle() { return prefs.getInt("music_vis_style", 0); }
    public void setMusicVisStyle(int style) {
        prefs.edit().putInt("music_vis_style", ((style % 4) + 4) % 4).apply();
    }

    public boolean isSpatial8dEnabled() { return prefs.getBoolean("spatial_8d_orbit", false); }
    public void setSpatial8dEnabled(boolean on) {
        prefs.edit().putBoolean("spatial_8d_orbit", on).apply();
    }

    public float getAudioPitch() { return prefs.getFloat("audio_pitch", 1.0f); }
    public void setAudioPitch(float p) {
        prefs.edit().putFloat("audio_pitch", Math.max(0.5f, Math.min(2.0f, p))).apply();
    }

    public java.util.List<String> getVideoBookmarks(String uri) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (uri == null) return out;
        String raw = posPrefs.getString("bm_" + uri.hashCode(), "[]");
        try {
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                out.add(arr.getString(i));
            }
        } catch (Exception ignored) {}
        return out;
    }

    public void addVideoBookmark(String uri, int posMs, String label) {
        if (uri == null) return;
        java.util.List<String> cur = getVideoBookmarks(uri);
        cur.add(posMs + "|" + (label != null ? label : "Bookmark"));
        org.json.JSONArray arr = new org.json.JSONArray();
        for (String s : cur) arr.put(s);
        posPrefs.edit().putString("bm_" + uri.hashCode(), arr.toString()).apply();
    }

    public void clearVideoBookmarks(String uri) {
        if (uri == null) return;
        posPrefs.edit().remove("bm_" + uri.hashCode()).apply();
    }

    public String getVideoEnhancePreset() { return prefs.getString("vid_enh_preset", ENH_STANDARD); }
    public void setVideoEnhancePreset(String p) {
        SharedPreferences.Editor ed = prefs.edit().putString("vid_enh_preset", p);
        if (ENH_STANDARD.equals(p)) {
            ed.putInt("vid_bright", 0).putInt("vid_contrast", 100).putInt("vid_sat", 100).putInt("vid_warmth", 0);
        } else if (ENH_HD_VIVID.equals(p)) {
            ed.putInt("vid_bright", 8).putInt("vid_contrast", 118).putInt("vid_sat", 125).putInt("vid_warmth", 0);
        } else if (ENH_HDR_BOOST.equals(p)) {
            ed.putInt("vid_bright", 10).putInt("vid_contrast", 128).putInt("vid_sat", 132).putInt("vid_warmth", 4);
        } else if (ENH_CINEMA.equals(p)) {
            ed.putInt("vid_bright", -4).putInt("vid_contrast", 120).putInt("vid_sat", 112).putInt("vid_warmth", 10);
        } else if (ENH_SPORTS.equals(p)) {
            ed.putInt("vid_bright", 12).putInt("vid_contrast", 115).putInt("vid_sat", 120).putInt("vid_warmth", -4);
        } else if (ENH_EYE_CARE.equals(p)) {
            ed.putInt("vid_bright", -6).putInt("vid_contrast", 96).putInt("vid_sat", 92).putInt("vid_warmth", 22);
        }
        ed.apply();
    }

    public int getVideoBrightness() { return prefs.getInt("vid_bright", 0); } // -40 .. +40
    public int getVideoContrastPct() { return prefs.getInt("vid_contrast", 100); } // 75 .. 145
    public int getVideoSaturationPct() { return prefs.getInt("vid_sat", 100); } // 60 .. 160
    public int getVideoWarmth() { return prefs.getInt("vid_warmth", 0); } // -25 .. +25

    public void setCustomVideoEnhance(int bright, int contrastPct, int satPct, int warmth) {
        prefs.edit()
                .putString("vid_enh_preset", ENH_CUSTOM)
                .putInt("vid_bright", Math.max(-40, Math.min(40, bright)))
                .putInt("vid_contrast", Math.max(75, Math.min(145, contrastPct)))
                .putInt("vid_sat", Math.max(60, Math.min(160, satPct)))
                .putInt("vid_warmth", Math.max(-25, Math.min(25, warmth)))
                .apply();
    }

    public void savePosition(String uri, int posMs, int durMs) {
        if (uri == null || durMs <= 0) return;
        if (posMs >= durMs - 3000) {
            posPrefs.edit().remove(uri).apply();
        } else if (posMs > 2000) {
            try {
                JSONObject o = new JSONObject();
                o.put("pos", posMs);
                o.put("dur", durMs);
                posPrefs.edit().putString(uri, o.toString()).apply();
            } catch (JSONException ignored) {}
        }
    }

    public int getSavedPosition(String uri) {
        if (uri == null || !isResumeEnabled()) return 0;
        String raw = posPrefs.getString(uri, null);
        if (raw == null) return 0;
        try {
            return new JSONObject(raw).optInt("pos", 0);
        } catch (JSONException e) {
            return 0;
        }
    }

    public void clearSavedPositions() {
        posPrefs.edit().clear().apply();
    }
}
