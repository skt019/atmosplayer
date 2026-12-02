package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.Spatializer;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.BassBoost;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.PresetReverb;
import android.media.audiofx.Virtualizer;
import android.os.Build;

/**
 * Expanded Digital Dolby Atmos 7.1 Spatializer + Virtualizer + DynamicsProcessing (MBC/Limiter)
 * + 5-Band EQ + BassBoost + Crystal Clarity + Loudness/Night Mode + 3D Room Reverb engine.
 */
public class DolbyAudioEngine {
    public static final String PROFILE_DYNAMIC = "Dynamic";
    public static final String PROFILE_MOVIE = "Movie";
    public static final String PROFILE_MUSIC = "Music";
    public static final String PROFILE_CINEMA71 = "Cinema 7.1";
    public static final String PROFILE_VOICE = "Voice";
    public static final String PROFILE_CUSTOM = "Custom";

    public static final String[] PROFILES = {
            PROFILE_DYNAMIC, PROFILE_MOVIE, PROFILE_MUSIC, PROFILE_CINEMA71, PROFILE_VOICE, PROFILE_CUSTOM
    };

    public static final String[] VIRTUAL_MODES = {
            "Auto 3D", "Binaural 7.1", "Transaural Stage"
    };

    public static final String[] REVERB_LABELS = {
            "Off", "Room", "Hall", "Cinema", "Plate"
    };
    private static final short[] REVERB_PRESETS = {
            PresetReverb.PRESET_NONE,
            PresetReverb.PRESET_SMALLROOM,
            PresetReverb.PRESET_MEDIUMHALL,
            PresetReverb.PRESET_LARGEHALL,
            PresetReverb.PRESET_PLATE
    };

    private static final String PREFS = "atmos_audio_prefs";
    private static final String KEY_ENABLED = "atmos_enabled";
    private static final String KEY_PROFILE = "atmos_profile";
    private static final String KEY_SURROUND = "atmos_surround";
    private static final String KEY_BASS = "atmos_bass";
    private static final String KEY_DIALOGUE = "atmos_dialogue";
    private static final String KEY_VOL_BOOST = "atmos_vol_boost";
    private static final String KEY_NIGHT = "atmos_night_mode";
    private static final String KEY_REVERB = "atmos_reverb_idx";
    private static final String KEY_ATMOS_71 = "atmos_71_surround";
    private static final String KEY_SPEAKER_PRESET = "atmos_speaker_preset";
    private static final String KEY_VIRTUAL_MODE = "atmos_virtual_mode";
    private static final String KEY_CLARITY = "atmos_crystal_clarity";
    private static final String KEY_STUDIO_MBC = "atmos_studio_mbc";
    private static final String KEY_BT_ATMOS = "atmos_bt_optimize";
    private static final int EFFECT_PRIORITY = 10;

    public static class OutputRouteInfo {
        public boolean isBluetooth;
        public boolean isHeadphones;
        public boolean isSpeaker;
        public String deviceName = "Phone Speaker";
        public String shortBadge = "🔊 Speaker";
        public String fullStatus = "Phone Speaker";
    }

    public static final int SPEAKER_COUNT = 8;
    public static final String[] SPEAKER_CODES = {
            "FL", "FR", "C", "LFE", "SL", "SR", "RL", "RR"
    };
    public static final String[] SPEAKER_NAMES = {
            "Front Left", "Front Right", "Center (Dialogue)", "Subwoofer (LFE)",
            "Side Surround L", "Side Surround R", "Rear Back L", "Rear Back R"
    };
    public static final String SPK_CINEMA = "Cinema 7.1";
    public static final String SPK_THEATER = "Home Theater";
    public static final String SPK_HEADPHONES = "Headphones 3D";
    public static final String SPK_PHONE = "Phone Stereo";
    public static final String SPK_CUSTOM = "Custom";
    public static final String[] SPEAKER_PRESETS = {
            SPK_CINEMA, SPK_THEATER, SPK_HEADPHONES, SPK_PHONE, SPK_CUSTOM
    };
    private static final int[] DEFAULT_SPEAKER_LEVELS = {100, 100, 100, 100, 90, 90, 85, 85};

    private final Context context;
    private final SharedPreferences prefs;

    private int currentSessionId = 0;
    private Virtualizer virtualizer;
    private Equalizer equalizer;
    private BassBoost bassBoost;
    private LoudnessEnhancer loudnessEnhancer;
    private PresetReverb presetReverb;
    private DynamicsProcessing dynamicsProcessing;

    public DolbyAudioEngine(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean isAtmosEnabled() { return prefs.getBoolean(KEY_ENABLED, true); }
    public void setAtmosEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
        applyCurrentSettings();
    }

    public String getProfile() { return prefs.getString(KEY_PROFILE, PROFILE_MOVIE); }
    public void setProfile(String profile) {
        prefs.edit().putString(KEY_PROFILE, profile).apply();
        applyCurrentSettings();
    }

    public int getSurroundStrength() { return prefs.getInt(KEY_SURROUND, 850); }
    public void setSurroundStrength(int strength) {
        prefs.edit().putInt(KEY_SURROUND, Math.max(0, Math.min(1000, strength))).apply();
        applyCurrentSettings();
    }

    public int getBassStrength() { return prefs.getInt(KEY_BASS, 500); }
    public void setBassStrength(int strength) {
        prefs.edit().putInt(KEY_BASS, Math.max(0, Math.min(1000, strength))).apply();
        applyCurrentSettings();
    }

    public int getDialogueBoost() { return prefs.getInt(KEY_DIALOGUE, 450); }
    public void setDialogueBoost(int boost) {
        prefs.edit().putInt(KEY_DIALOGUE, Math.max(0, Math.min(1000, boost))).apply();
        applyCurrentSettings();
    }

    public int getVolumeBoostPct() { return prefs.getInt(KEY_VOL_BOOST, 100); }
    public void setVolumeBoostPct(int pct) {
        prefs.edit().putInt(KEY_VOL_BOOST, Math.max(100, Math.min(150, pct))).apply();
        applyCurrentSettings();
    }

    public boolean isNightMode() { return prefs.getBoolean(KEY_NIGHT, false); }
    public void setNightMode(boolean on) {
        prefs.edit().putBoolean(KEY_NIGHT, on).apply();
        applyCurrentSettings();
    }

    public boolean isAtmos71Enabled() { return prefs.getBoolean(KEY_ATMOS_71, true); }
    public void setAtmos71Enabled(boolean on) {
        prefs.edit().putBoolean(KEY_ATMOS_71, on).apply();
        applyCurrentSettings();
    }

    public String getSpeakerPreset() {
        return prefs.getString(KEY_SPEAKER_PRESET, SPK_CINEMA);
    }

    public void applySpeakerPreset(String preset) {
        int[] levels = presetLevelsFor(preset);
        SharedPreferences.Editor ed = prefs.edit().putString(KEY_SPEAKER_PRESET, preset);
        if (levels != null) {
            for (int i = 0; i < SPEAKER_COUNT; i++) {
                ed.putInt("spk_level_" + i, levels[i]);
            }
        }
        ed.apply();
        applyCurrentSettings();
    }

    public int getSpeakerLevel(int channelIdx) {
        if (channelIdx < 0 || channelIdx >= SPEAKER_COUNT) return 100;
        return Math.max(0, Math.min(100,
                prefs.getInt("spk_level_" + channelIdx, DEFAULT_SPEAKER_LEVELS[channelIdx])));
    }

    public void setSpeakerLevel(int channelIdx, int level) {
        if (channelIdx < 0 || channelIdx >= SPEAKER_COUNT) return;
        int clamped = Math.max(0, Math.min(100, level));
        prefs.edit()
                .putInt("spk_level_" + channelIdx, clamped)
                .putString(KEY_SPEAKER_PRESET, SPK_CUSTOM)
                .apply();
        applyCurrentSettings();
    }

    public void resetSpeakers() {
        applySpeakerPreset(SPK_CINEMA);
    }

    public int getActiveSpeakerCount() {
        int count = 0;
        for (int i = 0; i < SPEAKER_COUNT; i++) {
            if (getSpeakerLevel(i) > 0) count++;
        }
        return count;
    }

    public String getSpeakerSummary() {
        return getSpeakerPreset() + " • " + getActiveSpeakerCount() + "/8 ch";
    }

    private static int[] presetLevelsFor(String preset) {
        if (SPK_CINEMA.equals(preset)) return new int[]{100, 100, 100, 100, 90, 90, 85, 85};
        if (SPK_THEATER.equals(preset)) return new int[]{95, 95, 100, 100, 95, 95, 90, 90};
        if (SPK_HEADPHONES.equals(preset)) return new int[]{100, 100, 95, 85, 100, 100, 95, 95};
        if (SPK_PHONE.equals(preset)) return new int[]{100, 100, 100, 70, 50, 50, 40, 40};
        return null;
    }

    public void applySpeakerBalance(MediaPlayer mp) {
        if (mp == null) return;
        try {
            if (!isAtmosEnabled() || !isAtmos71Enabled()) {
                mp.setVolume(1.0f, 1.0f);
                return;
            }
            float left = (getSpeakerLevel(0) * 0.55f + getSpeakerLevel(4) * 0.25f + getSpeakerLevel(6) * 0.20f) / 100f;
            float right = (getSpeakerLevel(1) * 0.55f + getSpeakerLevel(5) * 0.25f + getSpeakerLevel(7) * 0.20f) / 100f;
            // If left/right are balanced, keep unity gain (1.0f, 1.0f) cleanly
            if (Math.abs(left - right) < 0.04f && left > 0.75f && right > 0.75f) {
                mp.setVolume(1.0f, 1.0f);
                return;
            }
            float centerBoost = getSpeakerLevel(2) / 100f * 0.15f;
            float lVol = Math.max(0.05f, Math.min(1.0f, left + centerBoost));
            float rVol = Math.max(0.05f, Math.min(1.0f, right + centerBoost));
            if (getSpeakerLevel(0) == 0 && getSpeakerLevel(4) == 0 && getSpeakerLevel(6) == 0) lVol = 0f;
            if (getSpeakerLevel(1) == 0 && getSpeakerLevel(5) == 0 && getSpeakerLevel(7) == 0) rVol = 0f;
            mp.setVolume(lVol, rVol);
        } catch (Throwable ignored) {}
    }

    public int getReverbIndex() { return prefs.getInt(KEY_REVERB, 0); }
    public void setReverbIndex(int idx) {
        int clamped = Math.max(0, Math.min(REVERB_PRESETS.length - 1, idx));
        prefs.edit().putInt(KEY_REVERB, clamped).apply();
        applyCurrentSettings();
    }

    public int getVirtualModeIndex() { return prefs.getInt(KEY_VIRTUAL_MODE, 0); }
    public void setVirtualModeIndex(int idx) {
        prefs.edit().putInt(KEY_VIRTUAL_MODE, Math.max(0, Math.min(2, idx))).apply();
        applyCurrentSettings();
    }

    public int getCrystalClarity() { return prefs.getInt(KEY_CLARITY, 600); }
    public void setCrystalClarity(int val) {
        prefs.edit().putInt(KEY_CLARITY, Math.max(0, Math.min(1000, val))).apply();
        applyCurrentSettings();
    }

    public boolean isStudioMbcEnabled() { return prefs.getBoolean(KEY_STUDIO_MBC, true); }
    public void setStudioMbcEnabled(boolean on) {
        prefs.edit().putBoolean(KEY_STUDIO_MBC, on).apply();
        applyCurrentSettings();
    }

    public boolean isBluetoothAtmosBoostEnabled() { return prefs.getBoolean(KEY_BT_ATMOS, true); }
    public void setBluetoothAtmosBoostEnabled(boolean on) {
        prefs.edit().putBoolean(KEY_BT_ATMOS, on).apply();
        applyCurrentSettings();
    }

    @SuppressWarnings("deprecation")
    public OutputRouteInfo getActiveOutputRoute() {
        OutputRouteInfo info = new OutputRouteInfo();
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) {
                info.isSpeaker = true;
                return info;
            }
            AudioDeviceInfo[] devs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            AudioDeviceInfo btDev = null;
            AudioDeviceInfo wiredDev = null;
            boolean btSpeaker = false;
            for (AudioDeviceInfo d : devs) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        || t == 26 /* TYPE_BLE_HEADSET */
                        || t == 27 /* TYPE_BLE_SPEAKER */
                        || t == AudioDeviceInfo.TYPE_HEARING_AID) {
                    btDev = d;
                    btSpeaker = (t == 27);
                    break;
                } else if (t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                        || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        || t == AudioDeviceInfo.TYPE_USB_HEADSET) {
                    if (wiredDev == null) wiredDev = d;
                }
            }
            if (btDev != null || am.isBluetoothA2dpOn()) {
                info.isBluetooth = true;
                info.isHeadphones = !btSpeaker;
                info.isSpeaker = btSpeaker;
                CharSequence pn = btDev != null ? btDev.getProductName() : null;
                String rawName = pn != null ? pn.toString().trim() : "";
                if (rawName.isEmpty()) rawName = btSpeaker ? "Bluetooth Speaker" : "Bluetooth Audio";
                info.deviceName = rawName;
                info.shortBadge = "🎧 BT: " + (rawName.length() > 14 ? rawName.substring(0, 13) + "…" : rawName);
                info.fullStatus = "Bluetooth (" + rawName + ")";
                return info;
            }
            if (wiredDev != null || am.isWiredHeadsetOn()) {
                info.isHeadphones = true;
                CharSequence pn = wiredDev != null ? wiredDev.getProductName() : null;
                String rawName = pn != null ? pn.toString().trim() : "";
                info.deviceName = rawName.isEmpty() ? "Wired Headphones" : rawName;
                info.shortBadge = "🎧 Wired";
                info.fullStatus = info.deviceName;
                return info;
            }
        } catch (Throwable ignored) {}
        info.isSpeaker = true;
        info.deviceName = "Phone Speaker";
        info.shortBadge = "🔊 Speaker";
        info.fullStatus = "Phone Speaker";
        return info;
    }

    public int getCustomBandLevel(int bandIndex) {
        return prefs.getInt("eq_band_" + bandIndex, 0);
    }

    public void setCustomBandLevel(int bandIndex, int levelMb) {
        prefs.edit()
                .putInt("eq_band_" + bandIndex, levelMb)
                .putString(KEY_PROFILE, PROFILE_CUSTOM)
                .apply();
        applyCurrentSettings();
    }

    public int getEffectiveBandLevel(int bandIndex) {
        if (PROFILE_CUSTOM.equals(getProfile())) {
            return getCustomBandLevel(bandIndex);
        }
        int[] defaults = {300, 150, 220, 260, 340};
        String prof = getProfile();
        if (PROFILE_MOVIE.equals(prof)) defaults = new int[]{360, 140, 260, 340, 420};
        else if (PROFILE_MUSIC.equals(prof)) defaults = new int[]{420, 120, 180, 260, 440};
        else if (PROFILE_CINEMA71.equals(prof)) defaults = new int[]{460, 200, 300, 380, 460};
        else if (PROFILE_VOICE.equals(prof)) defaults = new int[]{-220, 180, 480, 420, 180};
        else if (PROFILE_DYNAMIC.equals(prof)) defaults = new int[]{300, 180, 240, 300, 360};
        return defaults[Math.min(bandIndex, defaults.length - 1)];
    }

    public static AudioAttributes buildMediaAudioAttributes(boolean isAudio) {
        AudioAttributes.Builder b = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(isAudio ? AudioAttributes.CONTENT_TYPE_MUSIC : AudioAttributes.CONTENT_TYPE_MOVIE);
        if (Build.VERSION.SDK_INT >= 32) {
            b.setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_AUTO);
        }
        return b.build();
    }

    public String getSystemSpatialStatus() {
        String ch = isAtmos71Enabled() ? " 7.1" : "";
        String base = isAtmosEnabled() ? "Atmos" + ch + " ON (" + getProfile() + ")" : "Atmos Bypass";
        OutputRouteInfo route = getActiveOutputRoute();
        String routeTag = route.isBluetooth
                ? " • 🎧 " + route.deviceName
                : (route.isHeadphones ? " • 🎧 Wired" : "");
        if (Build.VERSION.SDK_INT >= 32) {
            try {
                AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    Spatializer sp = am.getSpatializer();
                    if (sp != null && sp.getImmersiveAudioLevel() != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE) {
                        if (sp.isAvailable() && sp.isEnabled()) {
                            return base + routeTag + " • System Spatial";
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        return base + routeTag + (isNightMode() ? " • Night" : "");
    }

    public boolean hasActiveEffects() {
        return virtualizer != null || equalizer != null || bassBoost != null || dynamicsProcessing != null;
    }

    public synchronized void reattachSession() {
        if (currentSessionId <= 0) return;
        int sid = currentSessionId;
        releaseEffects();
        attachToSession(sid);
    }

    public synchronized void attachToSession(int audioSessionId) {
        if (audioSessionId <= 0) return;
        if (this.currentSessionId == audioSessionId && hasActiveEffects()) {
            applyCurrentSettings();
            return;
        }
        releaseEffects();
        this.currentSessionId = audioSessionId;
        try { virtualizer = new Virtualizer(EFFECT_PRIORITY, audioSessionId); } catch (Throwable ignored) { virtualizer = null; }
        try { equalizer = new Equalizer(EFFECT_PRIORITY, audioSessionId); } catch (Throwable ignored) { equalizer = null; }
        try { bassBoost = new BassBoost(EFFECT_PRIORITY, audioSessionId); } catch (Throwable ignored) { bassBoost = null; }
        try { loudnessEnhancer = new LoudnessEnhancer(audioSessionId); } catch (Throwable ignored) { loudnessEnhancer = null; }
        try { presetReverb = new PresetReverb(EFFECT_PRIORITY, audioSessionId); } catch (Throwable ignored) { presetReverb = null; }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        2, false, 0, true, 3, true, 5, true
                ).build();
                dynamicsProcessing = new DynamicsProcessing(EFFECT_PRIORITY, audioSessionId, cfg);
            } catch (Throwable ignored) {
                dynamicsProcessing = null;
            }
        }
        applyCurrentSettings();
    }

    private boolean isSystemSpatializerActive() {
        if (Build.VERSION.SDK_INT >= 32) {
            try {
                AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    Spatializer sp = am.getSpatializer();
                    if (sp != null && sp.isAvailable() && sp.isEnabled()
                            && sp.getImmersiveAudioLevel() != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public synchronized void applyCurrentSettings() {
        boolean enabled = isAtmosEnabled();
        String profile = getProfile();
        int surround = getSurroundStrength();
        int bass = getBassStrength();
        int dialogue = getDialogueBoost();
        int volBoost = getVolumeBoostPct();
        boolean night = isNightMode();
        int reverbIdx = getReverbIndex();

        OutputRouteInfo route = getActiveOutputRoute();
        boolean isBt = route.isBluetooth;
        boolean btTune = isBt && isBluetoothAtmosBoostEnabled();
        boolean sysSpatialOn = isSystemSpatializerActive();
        boolean atmos71 = isAtmos71Enabled();
        int vModeIdx = getVirtualModeIndex();
        int clarity = getCrystalClarity();
        boolean studioMbc = isStudioMbcEnabled();
        float surroundScale = atmos71
                ? (getSpeakerLevel(4) + getSpeakerLevel(5) + getSpeakerLevel(6) + getSpeakerLevel(7)) / 400f
                : 1.0f;
        float lfeScale = atmos71 ? (getSpeakerLevel(3) / 100f) : 1.0f;
        float centerScale = atmos71 ? (getSpeakerLevel(2) / 100f) : 1.0f;

        // 1) Virtualizer: avoid double-spatializing with system BT Spatializer and cap BT HRTF strength
        //    to prevent phase comb-filtering ("blurred" audio over AAC/SBC).
        if (virtualizer != null) {
            try {
                boolean virtOn = enabled && surround > 30 && !(isBt && sysSpatialOn);
                virtualizer.setEnabled(virtOn);
                if (virtOn) {
                    int preferredMode;
                    if (vModeIdx == 1) {
                        preferredMode = Virtualizer.VIRTUALIZATION_MODE_BINAURAL;
                    } else if (vModeIdx == 2) {
                        preferredMode = Virtualizer.VIRTUALIZATION_MODE_TRANSAURAL;
                    } else {
                        preferredMode = isBt
                                ? Virtualizer.VIRTUALIZATION_MODE_AUTO
                                : (route.isHeadphones
                                        ? Virtualizer.VIRTUALIZATION_MODE_BINAURAL
                                        : Virtualizer.VIRTUALIZATION_MODE_TRANSAURAL);
                    }
                    int[] modeFallbacks = new int[]{
                            preferredMode,
                            Virtualizer.VIRTUALIZATION_MODE_AUTO,
                            Virtualizer.VIRTUALIZATION_MODE_BINAURAL,
                            Virtualizer.VIRTUALIZATION_MODE_TRANSAURAL
                    };
                    for (int m : modeFallbacks) {
                        try {
                            if (m == Virtualizer.VIRTUALIZATION_MODE_AUTO
                                    || virtualizer.canVirtualize(AudioFormat.CHANNEL_OUT_STEREO, m)) {
                                virtualizer.forceVirtualizationMode(m);
                                break;
                            }
                        } catch (Throwable ignored) {}
                    }
                    if (virtualizer.getStrengthSupported()) {
                        float cap = isBt ? (btTune ? 380f : 320f) : (route.isHeadphones ? 680f : 620f);
                        float rawRatio = Math.max(0f, Math.min(1f, surround / 1000f));
                        if (PROFILE_VOICE.equals(profile)) cap *= 0.45f;
                        else if (!atmos71) cap *= 0.72f;
                        short s = (short) Math.max(0, Math.min(1000, Math.round(rawRatio * cap * surroundScale)));
                        virtualizer.setStrength(s);
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 2) DynamicsProcessing (single clean mastering stage with negative headroom so BT never clips)
        boolean dpActive = false;
        if (Build.VERSION.SDK_INT >= 28 && dynamicsProcessing != null) {
            try {
                boolean wantDp = enabled && studioMbc && !PROFILE_CUSTOM.equals(profile);
                dynamicsProcessing.setEnabled(wantDp);
                dpActive = wantDp && dynamicsProcessing.getEnabled();
                if (dpActive) {
                    float maxBassDb = isBt ? 2.4f : 3.4f;
                    float maxClarityDb = isBt ? 2.8f : 3.8f;
                    float bassDb = PROFILE_VOICE.equals(profile) ? -1.5f
                            : (bass / 1000f) * maxBassDb * lfeScale;
                    float midDb = (dialogue / 1000f) * (isBt ? 1.8f : 2.2f) * centerScale;
                    float clarityDb = (clarity / 1000f) * maxClarityDb;
                    if (night) { bassDb = -2.0f; midDb += 2.0f; }

                    // Negative input headroom prevents AAC/SBC encoder saturation & transient blur
                    dynamicsProcessing.setInputGainAllChannelsTo(isBt ? -1.5f : -0.5f);

                    // Disable heavy MBC pumping on Bluetooth so vocals & instruments stay clean and crisp
                    DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(!isBt, !isBt, 3);
                    if (!isBt) {
                        float[] ratios = {1.5f, 1.4f, 1.5f};
                        float[] thresh = {-20f, -18f, -18f};
                        float[] cutoffs = {260f, 2800f, 16000f};
                        for (int b = 0; b < 3; b++) {
                            DynamicsProcessing.MbcBand band = new DynamicsProcessing.MbcBand(
                                    true, cutoffs[b], 8f, 80f, ratios[b], thresh[b],
                                    4f, -55f, 1.0f, 0f, 0.5f);
                            mbc.setBand(b, band);
                        }
                    }
                    dynamicsProcessing.setMbcAllChannelsTo(mbc);

                    float lowShelf = bassDb * (PROFILE_MUSIC.equals(profile) || PROFILE_CINEMA71.equals(profile) ? 1.0f : 0.75f);
                    DynamicsProcessing.Eq postEq = new DynamicsProcessing.Eq(true, true, 5);
                    float[] eqCutoffs = {90f, 320f, 1200f, 4500f, 12000f};
                    float[] eqGains = {
                            lowShelf,
                            0.2f,
                            PROFILE_VOICE.equals(profile) ? (midDb + 1.5f) : (midDb * 0.55f),
                            clarityDb * 0.75f,
                            clarityDb * 0.90f
                    };
                    for (int b = 0; b < 5; b++) {
                        postEq.setBand(b, new DynamicsProcessing.EqBand(true, eqCutoffs[b], eqGains[b]));
                    }
                    dynamicsProcessing.setPostEqAllChannelsTo(postEq);

                    DynamicsProcessing.Limiter lim = new DynamicsProcessing.Limiter(
                            true, true, 0, 2.0f, 60f, 2.2f, -0.5f, 0f);
                    dynamicsProcessing.setLimiterAllChannelsTo(lim);
                }
            } catch (Throwable ignored) {
                dpActive = false;
            }
        }

        // 3) Legacy Equalizer: only runs if DynamicsProcessing PostEq is NOT already active (prevents double-EQ clipping)
        if (equalizer != null) {
            try {
                boolean eqOn = enabled && !dpActive;
                equalizer.setEnabled(eqOn);
                if (eqOn) {
                    int effectiveDialogue = Math.round(dialogue * (0.4f + 0.6f * centerScale));
                    applyProfileEq(equalizer, profile, effectiveDialogue, clarity, night, isBt);
                }
            } catch (Throwable ignored) {}
        }

        // 4) BassBoost: keep tight & clean (on Bluetooth + DP active, skip redundant sub-bass boost)
        if (bassBoost != null) {
            try {
                int bassStrength = isBt
                        ? (dpActive ? 0 : Math.round(bass * 0.26f * lfeScale))
                        : Math.round(bass * (dpActive ? 0.35f : 0.70f) * lfeScale);
                boolean bassOn = enabled && !night && !PROFILE_VOICE.equals(profile) && bassStrength > 25;
                bassBoost.setEnabled(bassOn);
                if (bassOn && bassBoost.getStrengthSupported()) {
                    bassBoost.setStrength((short) Math.max(0, Math.min(1000, bassStrength)));
                }
            } catch (Throwable ignored) {}
        }

        // 5) LoudnessEnhancer: ONLY engage when user raises Volume Boost > 100% or Night Mode is ON
        if (loudnessEnhancer != null) {
            try {
                int extraBoostMb = (volBoost - 100) * 20;
                int nightMb = night ? 420 : 0;
                int totalMb = extraBoostMb + nightMb;
                boolean boostOn = enabled && totalMb > 40;
                loudnessEnhancer.setEnabled(boostOn);
                if (boostOn) {
                    loudnessEnhancer.setTargetGain(Math.min(1500, totalMb));
                }
            } catch (Throwable ignored) {}
        }

        if (presetReverb != null) {
            try {
                boolean revOn = enabled && reverbIdx > 0 && reverbIdx < REVERB_PRESETS.length;
                presetReverb.setEnabled(revOn);
                if (revOn) {
                    presetReverb.setPreset(REVERB_PRESETS[reverbIdx]);
                }
            } catch (Throwable ignored) {}
        }

        MusicPlaybackService svc = MusicPlaybackService.getInstance();
        if (svc != null && svc.getAtmosEngine() != this) {
            svc.refreshDolbyEffects();
        }
    }

    private void applyProfileEq(Equalizer eq, String profile, int dialogueBoost, int clarity,
                                boolean night, boolean isBt) {
        short bands = eq.getNumberOfBands();
        short[] range = eq.getBandLevelRange();
        short min = range[0];
        short max = range[1];
        float btAtten = isBt ? 0.72f : 1.0f;
        int midBoost = Math.round((dialogueBoost / 1000f) * 260f * btAtten);
        int trebleBoost = Math.round((clarity / 1000f) * 240f * btAtten);

        for (short b = 0; b < bands; b++) {
            int targetMb;
            if (PROFILE_CUSTOM.equals(profile)) {
                targetMb = getCustomBandLevel(b);
            } else {
                int centerHz = eq.getCenterFreq(b) / 1000;
                if (PROFILE_MOVIE.equals(profile) || PROFILE_CINEMA71.equals(profile)) {
                    boolean c71 = PROFILE_CINEMA71.equals(profile);
                    if (centerHz <= 120) targetMb = Math.round((c71 ? 290 : 240) * btAtten);
                    else if (centerHz <= 400) targetMb = 60;
                    else if (centerHz <= 2500) targetMb = Math.round((c71 ? 210 : 180) * btAtten) + midBoost;
                    else targetMb = Math.round((c71 ? 290 : 250) * btAtten) + trebleBoost;
                } else if (PROFILE_MUSIC.equals(profile)) {
                    if (centerHz <= 120) targetMb = Math.round(300 * btAtten);
                    else if (centerHz <= 500) targetMb = 50;
                    else if (centerHz <= 2500) targetMb = 120 + (midBoost / 2);
                    else targetMb = Math.round(280 * btAtten) + trebleBoost;
                } else if (PROFILE_VOICE.equals(profile)) {
                    if (centerHz <= 150) targetMb = -220;
                    else if (centerHz <= 600) targetMb = 120;
                    else if (centerHz <= 4000) targetMb = 320 + midBoost;
                    else targetMb = 150 + (trebleBoost / 2);
                } else {
                    if (centerHz <= 120) targetMb = Math.round(240 * btAtten);
                    else if (centerHz <= 1000) targetMb = 120 + (midBoost / 2);
                    else targetMb = Math.round(250 * btAtten) + trebleBoost;
                }
            }
            if (night) {
                int centerHz = eq.getCenterFreq(b) / 1000;
                if (centerHz <= 150) targetMb -= 240;
                else if (centerHz >= 600 && centerHz <= 3500) targetMb += 180;
            }
            short clamped = (short) Math.max(min, Math.min(max, targetMb));
            eq.setBandLevel(b, clamped);
        }
    }

    public synchronized void releaseEffects() {
        if (virtualizer != null) { try { virtualizer.release(); } catch (Throwable ignored) {} virtualizer = null; }
        if (equalizer != null) { try { equalizer.release(); } catch (Throwable ignored) {} equalizer = null; }
        if (bassBoost != null) { try { bassBoost.release(); } catch (Throwable ignored) {} bassBoost = null; }
        if (loudnessEnhancer != null) { try { loudnessEnhancer.release(); } catch (Throwable ignored) {} loudnessEnhancer = null; }
        if (presetReverb != null) { try { presetReverb.release(); } catch (Throwable ignored) {} presetReverb = null; }
        if (dynamicsProcessing != null) { try { dynamicsProcessing.release(); } catch (Throwable ignored) {} dynamicsProcessing = null; }
        currentSessionId = 0;
    }

    public static boolean openSystemDolbyEq(Activity activity, int audioSessionId) {
        Intent[] candidates = new Intent[] {
                new Intent("miui.intent.action.DOLBY_GEQ_SETTING"),
                buildControlPanelIntent(activity, audioSessionId),
                new Intent("miui.intent.action.HEADSET_SETTINGS")
        };
        for (Intent intent : candidates) {
            try {
                if (intent.resolveActivity(activity.getPackageManager()) != null) {
                    if (AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL.equals(intent.getAction())) {
                        activity.startActivityForResult(intent, 1001);
                    } else {
                        activity.startActivity(intent);
                    }
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static Intent buildControlPanelIntent(Activity activity, int audioSessionId) {
        Intent i = new Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL);
        i.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, activity.getPackageName());
        i.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MOVIE);
        if (audioSessionId > 0) i.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId);
        return i;
    }
}
