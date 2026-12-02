package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Full-featured Dolby Atmos Studio panel (Profiles, Night Mode, Surround,
 * Bass Boost, Dialogue Clarity, Volume Boost 100-150%, 3D Reverb, 5-Band EQ).
 */
public class DolbyDialogHelper {
    private static final String[] EQ_LABELS = {"60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz"};

    public static ScrollView buildPanelView(
            final Activity activity,
            final DolbyAudioEngine engine,
            final int audioSessionId,
            final Runnable onStateChanged,
            final Runnable onClose) {

        ScrollView scroll = new ScrollView(activity);
        scroll.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_MODAL, UiHelper.ACCENT_DIM, 1, 16));

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(activity, 16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        // Header
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleBox = new LinearLayout(activity);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(activity);
        title.setText("Dolby Atmos Studio");
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(UiHelper.TEXT_PRIMARY);
        titleBox.addView(title);

        final TextView statusTv = new TextView(activity);
        statusTv.setText(engine.getSystemSpatialStatus());
        statusTv.setTextSize(12);
        statusTv.setTextColor(UiHelper.ACCENT);
        titleBox.addView(statusTv);
        header.addView(titleBox);

        Switch masterSwitch = new Switch(activity);
        masterSwitch.setChecked(engine.isAtmosEnabled());
        header.addView(masterSwitch);
        root.addView(header);

        DolbyAudioEngine.OutputRouteInfo routeInfo = engine.getActiveOutputRoute();
        TextView routeBanner = new TextView(activity);
        routeBanner.setText(routeInfo.isBluetooth
                ? "🎧 Bluetooth Active: " + routeInfo.deviceName + " (Clear 3D Tuned)"
                : (routeInfo.isHeadphones
                        ? "🎧 Wired Audio: " + routeInfo.deviceName
                        : "🔊 Output: " + routeInfo.deviceName));
        routeBanner.setTextSize(11.5f);
        routeBanner.setTypeface(null, Typeface.BOLD);
        routeBanner.setTextColor(routeInfo.isBluetooth ? UiHelper.GREEN : UiHelper.TEXT_SECONDARY);
        routeBanner.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED,
                routeInfo.isBluetooth ? UiHelper.GREEN : UiHelper.BORDER_SUBTLE, 1, 10));
        routeBanner.setPadding(UiHelper.dp(activity, 10), UiHelper.dp(activity, 7),
                UiHelper.dp(activity, 10), UiHelper.dp(activity, 7));
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rbLp.topMargin = UiHelper.dp(activity, 10);
        routeBanner.setLayoutParams(rbLp);
        root.addView(routeBanner);

        // Sound Profile chips (2 rows of 3 for crisp spacing)
        addSectionLabel(activity, root, "Sound Profile");
        LinearLayout profileRow1 = new LinearLayout(activity);
        profileRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout profileRow2 = new LinearLayout(activity);
        profileRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams pr2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pr2Lp.topMargin = UiHelper.dp(activity, 5);
        profileRow2.setLayoutParams(pr2Lp);

        final TextView[] profileButtons = new TextView[DolbyAudioEngine.PROFILES.length];
        final SeekBar[] eqBars = new SeekBar[5];
        final TextView[] eqValTvs = new TextView[5];

        for (int i = 0; i < DolbyAudioEngine.PROFILES.length; i++) {
            final String prof = DolbyAudioEngine.PROFILES[i];
            boolean selected = prof.equals(engine.getProfile());
            TextView pill = UiHelper.makePill(activity, prof, selected);
            pill.setTextSize(11);
            pill.setPadding(UiHelper.dp(activity, 4), UiHelper.dp(activity, 6),
                    UiHelper.dp(activity, 4), UiHelper.dp(activity, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % 3 > 0) lp.leftMargin = UiHelper.dp(activity, 5);
            pill.setLayoutParams(lp);
            profileButtons[i] = pill;
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    engine.setProfile(prof);
                    updateProfilePills(activity, profileButtons, prof);
                    syncEqSliders(engine, eqBars, eqValTvs);
                    statusTv.setText(engine.getSystemSpatialStatus());
                    if (onStateChanged != null) onStateChanged.run();
                }
            });
            if (i < 3) profileRow1.addView(pill);
            else profileRow2.addView(pill);
        }
        root.addView(profileRow1);
        root.addView(profileRow2);

        // Dolby Atmos 7.1 Surround toggle
        LinearLayout atmos71Row = new LinearLayout(activity);
        atmos71Row.setOrientation(LinearLayout.HORIZONTAL);
        atmos71Row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams a71Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        a71Lp.topMargin = UiHelper.dp(activity, 12);
        atmos71Row.setLayoutParams(a71Lp);

        LinearLayout a71Col = new LinearLayout(activity);
        a71Col.setOrientation(LinearLayout.VERTICAL);
        a71Col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView a71Title = new TextView(activity);
        a71Title.setText("Dolby Atmos 7.1 Surround");
        a71Title.setTextColor(UiHelper.TEXT_PRIMARY);
        a71Title.setTextSize(13);
        a71Col.addView(a71Title);
        TextView a71Sub = new TextView(activity);
        a71Sub.setText("7.1 channel wide cinema virtual soundstage");
        a71Sub.setTextColor(UiHelper.TEXT_SECONDARY);
        a71Sub.setTextSize(11);
        a71Col.addView(a71Sub);
        atmos71Row.addView(a71Col);

        Switch a71Switch = new Switch(activity);
        a71Switch.setChecked(engine.isAtmos71Enabled());
        atmos71Row.addView(a71Switch);
        root.addView(atmos71Row);

        // 7.1 Speaker Setup Card
        LinearLayout spkCard = new LinearLayout(activity);
        spkCard.setOrientation(LinearLayout.HORIZONTAL);
        spkCard.setGravity(Gravity.CENTER_VERTICAL);
        spkCard.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        int spPad = UiHelper.dp(activity, 10);
        spkCard.setPadding(spPad, spPad, spPad, spPad);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.topMargin = UiHelper.dp(activity, 8);
        spkCard.setLayoutParams(spLp);

        LinearLayout spkCol = new LinearLayout(activity);
        spkCol.setOrientation(LinearLayout.VERTICAL);
        spkCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView spkTitle = new TextView(activity);
        spkTitle.setText("7.1 Speaker Setup");
        spkTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        spkTitle.setTextSize(13);
        spkTitle.setTypeface(null, Typeface.BOLD);
        spkCol.addView(spkTitle);
        final TextView spkSub = new TextView(activity);
        spkSub.setText(engine.getSpeakerSummary());
        spkSub.setTextColor(UiHelper.ACCENT);
        spkSub.setTextSize(11);
        spkCol.addView(spkSub);
        spkCard.addView(spkCol);

        TextView spkAction = new TextView(activity);
        spkAction.setText("Set Speakers ›");
        spkAction.setTextColor(UiHelper.ACCENT);
        spkAction.setTextSize(12);
        spkAction.setTypeface(null, Typeface.BOLD);
        spkCard.addView(spkAction);

        spkCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSpeakerSetupDialog(activity, engine, new Runnable() {
                    @Override
                    public void run() {
                        spkSub.setText(engine.getSpeakerSummary());
                        statusTv.setText(engine.getSystemSpatialStatus());
                        if (onStateChanged != null) onStateChanged.run();
                    }
                });
            }
        });
        root.addView(spkCard);

        // 7.1 Virtual Effect Mode
        addSectionLabel(activity, root, "7.1 Virtual Effect Mode");
        LinearLayout vModeRow = new LinearLayout(activity);
        vModeRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] vModeBtns = new TextView[DolbyAudioEngine.VIRTUAL_MODES.length];
        for (int i = 0; i < DolbyAudioEngine.VIRTUAL_MODES.length; i++) {
            final int idx = i;
            TextView pill = UiHelper.makePill(
                    activity, DolbyAudioEngine.VIRTUAL_MODES[i], engine.getVirtualModeIndex() == i);
            pill.setTextSize(11);
            pill.setPadding(UiHelper.dp(activity, 4), UiHelper.dp(activity, 6),
                    UiHelper.dp(activity, 4), UiHelper.dp(activity, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiHelper.dp(activity, 5);
            pill.setLayoutParams(lp);
            vModeBtns[i] = pill;
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    engine.setVirtualModeIndex(idx);
                    for (int j = 0; j < vModeBtns.length; j++) {
                        boolean sel = j == idx;
                        vModeBtns[j].setTextColor(sel
                                ? (UiHelper.isLightTheme(activity) ? 0xFFFFFFFF : UiHelper.BG_DARK)
                                : UiHelper.TEXT_SECONDARY);
                        vModeBtns[j].setBackground(sel
                                ? UiHelper.roundRectPx(activity, UiHelper.ACCENT, 18)
                                : UiHelper.borderedRectPx(activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
                    }
                    if (onStateChanged != null) onStateChanged.run();
                }
            });
            vModeRow.addView(pill);
        }
        root.addView(vModeRow);

        // Digital Multi-Band Mastering (DynamicsProcessing MBC + Limiter)
        LinearLayout mbcRow = new LinearLayout(activity);
        mbcRow.setOrientation(LinearLayout.HORIZONTAL);
        mbcRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mbcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mbcLp.topMargin = UiHelper.dp(activity, 10);
        mbcRow.setLayoutParams(mbcLp);

        LinearLayout mbcCol = new LinearLayout(activity);
        mbcCol.setOrientation(LinearLayout.VERTICAL);
        mbcCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView mbcTitle = new TextView(activity);
        mbcTitle.setText("Digital Studio Mastering (MBC + Limiter)");
        mbcTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        mbcTitle.setTextSize(13);
        mbcCol.addView(mbcTitle);
        TextView mbcSub = new TextView(activity);
        mbcSub.setText("3-band dynamics enhancer & anti-distortion limiter");
        mbcSub.setTextColor(UiHelper.TEXT_SECONDARY);
        mbcSub.setTextSize(11);
        mbcCol.addView(mbcSub);
        mbcRow.addView(mbcCol);

        Switch mbcSwitch = new Switch(activity);
        mbcSwitch.setChecked(engine.isStudioMbcEnabled());
        mbcSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                engine.setStudioMbcEnabled(isChecked);
                if (onStateChanged != null) onStateChanged.run();
            }
        });
        mbcRow.addView(mbcSwitch);
        root.addView(mbcRow);

        // Bluetooth Binaural & Acoustic Optimizer toggle
        LinearLayout btRow = new LinearLayout(activity);
        btRow.setOrientation(LinearLayout.HORIZONTAL);
        btRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btLp.topMargin = UiHelper.dp(activity, 10);
        btRow.setLayoutParams(btLp);

        LinearLayout btCol = new LinearLayout(activity);
        btCol.setOrientation(LinearLayout.VERTICAL);
        btCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView btTitle = new TextView(activity);
        btTitle.setText("Bluetooth 3D Binaural Tuning");
        btTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        btTitle.setTextSize(13);
        btCol.addView(btTitle);
        TextView btSub = new TextView(activity);
        btSub.setText("Auto-engages Binaural 3D, bass & clarity over Bluetooth");
        btSub.setTextColor(UiHelper.TEXT_SECONDARY);
        btSub.setTextSize(11);
        btCol.addView(btSub);
        btRow.addView(btCol);

        Switch btSwitch = new Switch(activity);
        btSwitch.setChecked(engine.isBluetoothAtmosBoostEnabled());
        btSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                engine.setBluetoothAtmosBoostEnabled(isChecked);
                statusTv.setText(engine.getSystemSpatialStatus());
                if (onStateChanged != null) onStateChanged.run();
            }
        });
        btRow.addView(btSwitch);
        root.addView(btRow);

        a71Switch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                engine.setAtmos71Enabled(isChecked);
                statusTv.setText(engine.getSystemSpatialStatus());
                if (onStateChanged != null) onStateChanged.run();
            }
        });

        // Night Mode toggle
        LinearLayout nightRow = new LinearLayout(activity);
        nightRow.setOrientation(LinearLayout.HORIZONTAL);
        nightRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams nrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nrLp.topMargin = UiHelper.dp(activity, 12);
        nightRow.setLayoutParams(nrLp);

        LinearLayout nightCol = new LinearLayout(activity);
        nightCol.setOrientation(LinearLayout.VERTICAL);
        nightCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView nightTitle = new TextView(activity);
        nightTitle.setText("Night Mode (Volume Leveler)");
        nightTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        nightTitle.setTextSize(13);
        nightCol.addView(nightTitle);
        TextView nightSub = new TextView(activity);
        nightSub.setText("Softens loud booms & boosts quiet dialogue");
        nightSub.setTextColor(UiHelper.TEXT_SECONDARY);
        nightSub.setTextSize(11);
        nightCol.addView(nightSub);
        nightRow.addView(nightCol);

        Switch nightSwitch = new Switch(activity);
        nightSwitch.setChecked(engine.isNightMode());
        nightSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                engine.setNightMode(isChecked);
                statusTv.setText(engine.getSystemSpatialStatus());
                if (onStateChanged != null) onStateChanged.run();
            }
        });
        nightRow.addView(nightSwitch);
        root.addView(nightRow);

        // Spatial Surround
        addSliderRow(activity, root, "Spatial Surround", engine.getSurroundStrength() / 10 + "%",
                1000, engine.getSurroundStrength(), new SliderCallback() {
                    @Override public String onChanged(int p, boolean fromUser) {
                        if (fromUser) engine.setSurroundStrength(p);
                        return (p / 10) + "%";
                    }
                });

        // Bass Boost
        addSliderRow(activity, root, "Deep Bass Boost", engine.getBassStrength() / 10 + "%",
                1000, engine.getBassStrength(), new SliderCallback() {
                    @Override public String onChanged(int p, boolean fromUser) {
                        if (fromUser) engine.setBassStrength(p);
                        return (p / 10) + "%";
                    }
                });

        // Dialogue Clarity
        addSliderRow(activity, root, "Dialogue Clarity", engine.getDialogueBoost() / 10 + "%",
                1000, engine.getDialogueBoost(), new SliderCallback() {
                    @Override public String onChanged(int p, boolean fromUser) {
                        if (fromUser) engine.setDialogueBoost(p);
                        return (p / 10) + "%";
                    }
                });

        // Crystal Clarity (Treble & Vocal Sparkle)
        addSliderRow(activity, root, "Crystal Clarity", engine.getCrystalClarity() / 10 + "%",
                1000, engine.getCrystalClarity(), new SliderCallback() {
                    @Override public String onChanged(int p, boolean fromUser) {
                        if (fromUser) engine.setCrystalClarity(p);
                        return (p / 10) + "%";
                    }
                });

        // Volume Boost (100% - 150%)
        addSliderRow(activity, root, "Volume Boost", engine.getVolumeBoostPct() + "%",
                50, engine.getVolumeBoostPct() - 100, new SliderCallback() {
                    @Override public String onChanged(int p, boolean fromUser) {
                        int pct = 100 + p;
                        if (fromUser) engine.setVolumeBoostPct(pct);
                        return pct + "%";
                    }
                });

        // 3D Room Acoustics (Reverb)
        addSectionLabel(activity, root, "3D Room Acoustics");
        LinearLayout reverbRow = new LinearLayout(activity);
        reverbRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] revBtns = new TextView[DolbyAudioEngine.REVERB_LABELS.length];
        for (int i = 0; i < DolbyAudioEngine.REVERB_LABELS.length; i++) {
            final int idx = i;
            TextView p = UiHelper.makePill(activity, DolbyAudioEngine.REVERB_LABELS[i], engine.getReverbIndex() == i);
            p.setTextSize(11);
            p.setPadding(UiHelper.dp(activity, 4), UiHelper.dp(activity, 6),
                    UiHelper.dp(activity, 4), UiHelper.dp(activity, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiHelper.dp(activity, 4);
            p.setLayoutParams(lp);
            revBtns[i] = p;
            p.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    engine.setReverbIndex(idx);
                    for (int j = 0; j < revBtns.length; j++) {
                        boolean sel = j == idx;
                        revBtns[j].setTextColor(sel ? (UiHelper.isLightTheme(activity) ? 0xFFFFFFFF : UiHelper.BG_DARK) : UiHelper.TEXT_SECONDARY);
                        revBtns[j].setBackground(sel
                                ? UiHelper.roundRectPx(activity, UiHelper.ACCENT, 18)
                                : UiHelper.borderedRectPx(activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
                    }
                }
            });
            reverbRow.addView(p);
        }
        root.addView(reverbRow);

        // 5-Band Equalizer
        addSectionLabel(activity, root, "5-Band Equalizer (-10 dB to +10 dB)");
        for (int b = 0; b < 5; b++) {
            final int bandIdx = b;
            LinearLayout eqRow = new LinearLayout(activity);
            eqRow.setOrientation(LinearLayout.HORIZONTAL);
            eqRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView fTv = new TextView(activity);
            fTv.setText(EQ_LABELS[b]);
            fTv.setTextColor(UiHelper.TEXT_SECONDARY);
            fTv.setTextSize(11);
            fTv.setLayoutParams(new LinearLayout.LayoutParams(UiHelper.dp(activity, 48), ViewGroup.LayoutParams.WRAP_CONTENT));
            eqRow.addView(fTv);

            SeekBar bar = new SeekBar(activity);
            bar.setMax(2000); // -1000mB .. +1000mB
            int lvl = Math.max(-1000, Math.min(1000, engine.getEffectiveBandLevel(b)));
            bar.setProgress(lvl + 1000);
            bar.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            eqBars[b] = bar;
            eqRow.addView(bar);

            final TextView valTv = new TextView(activity);
            valTv.setText(formatDb(lvl));
            valTv.setTextColor(UiHelper.ACCENT);
            valTv.setTextSize(11);
            valTv.setGravity(Gravity.END);
            valTv.setLayoutParams(new LinearLayout.LayoutParams(UiHelper.dp(activity, 46), ViewGroup.LayoutParams.WRAP_CONTENT));
            eqValTvs[b] = valTv;
            eqRow.addView(valTv);

            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    int mb = progress - 1000;
                    valTv.setText(formatDb(mb));
                    if (fromUser) {
                        engine.setCustomBandLevel(bandIdx, mb);
                        updateProfilePills(activity, profileButtons, DolbyAudioEngine.PROFILE_CUSTOM);
                        statusTv.setText(engine.getSystemSpatialStatus());
                        if (onStateChanged != null) onStateChanged.run();
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {}
                @Override public void onStopTrackingTouch(SeekBar sb) {}
            });
            root.addView(eqRow);
        }

        masterSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                engine.setAtmosEnabled(isChecked);
                statusTv.setText(engine.getSystemSpatialStatus());
                if (onStateChanged != null) onStateChanged.run();
            }
        });

        // Bottom Buttons
        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiHelper.dp(activity, 14);
        btnRow.setLayoutParams(brLp);

        final Button[] testBtnHolder = new Button[1];
        final android.media.MediaPlayer[] testMpHolder = new android.media.MediaPlayer[1];

        Button testBtn = new Button(activity);
        testBtn.setText("🎧 7.1 Test");
        testBtn.setAllCaps(false);
        testBtn.setTextSize(11.5f);
        testBtn.setTextColor(UiHelper.ACCENT);
        testBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.ACCENT, 1, 10));
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, UiHelper.dp(activity, 40));
        tbLp.rightMargin = UiHelper.dp(activity, 8);
        testBtn.setPadding(UiHelper.dp(activity, 12), 0, UiHelper.dp(activity, 12), 0);
        testBtn.setLayoutParams(tbLp);
        testBtnHolder[0] = testBtn;
        testBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (testMpHolder[0] != null) {
                    try { testMpHolder[0].stop(); } catch (Throwable ignored) {}
                    try { testMpHolder[0].release(); } catch (Throwable ignored) {}
                    testMpHolder[0] = null;
                    if (audioSessionId > 0) engine.attachToSession(audioSessionId);
                    testBtnHolder[0].setText("🎧 7.1 Test");
                    return;
                }
                try {
                    final android.media.MediaPlayer mp = new android.media.MediaPlayer();
                    mp.setAudioAttributes(DolbyAudioEngine.buildMediaAudioAttributes(true));
                    DolbyAudioEngine.setMediaDataSource(
                            activity, mp, DolbyAudioEngine.ASSET_PREFIX + "ambient/dolby_71_test.wav");
                    mp.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
                        @Override public void onPrepared(android.media.MediaPlayer prepared) {
                            engine.attachToSession(prepared.getAudioSessionId());
                            prepared.start();
                            testBtnHolder[0].setText("⏹ Stop Test");
                        }
                    });
                    mp.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() {
                        @Override public void onCompletion(android.media.MediaPlayer finished) {
                            try { finished.release(); } catch (Throwable ignored) {}
                            testMpHolder[0] = null;
                            if (audioSessionId > 0) engine.attachToSession(audioSessionId);
                            if (testBtnHolder[0] != null) testBtnHolder[0].setText("🎧 7.1 Test");
                        }
                    });
                    mp.prepareAsync();
                    testMpHolder[0] = mp;
                } catch (Throwable t) {
                    Toast.makeText(activity, "Could not start 7.1 test", Toast.LENGTH_SHORT).show();
                }
            }
        });
        btnRow.addView(testBtn);

        Button sysBtn = new Button(activity);
        sysBtn.setText("Phone EQ");
        sysBtn.setAllCaps(false);
        sysBtn.setTextSize(11.5f);
        sysBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        sysBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 10));
        sysBtn.setLayoutParams(new LinearLayout.LayoutParams(0, UiHelper.dp(activity, 40), 1f));
        sysBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!DolbyAudioEngine.openSystemDolbyEq(activity, audioSessionId)) {
                    Toast.makeText(activity,
                            "In-app Dolby Atmos engine active.", Toast.LENGTH_SHORT).show();
                }
            }
        });
        btnRow.addView(sysBtn);

        scroll.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                if (testMpHolder[0] != null) {
                    try { testMpHolder[0].stop(); } catch (Throwable ignored) {}
                    try { testMpHolder[0].release(); } catch (Throwable ignored) {}
                    testMpHolder[0] = null;
                    if (audioSessionId > 0) engine.attachToSession(audioSessionId);
                }
            }
        });

        if (onClose != null) {
            Button closeBtn = new Button(activity);
            closeBtn.setText("Done");
            closeBtn.setAllCaps(false);
            closeBtn.setTextSize(12);
            closeBtn.setTextColor(UiHelper.isLightTheme(activity) ? 0xFFFFFFFF : UiHelper.BG_DARK);
            closeBtn.setBackground(UiHelper.roundRectPx(activity, UiHelper.ACCENT, 10));
            LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 90), UiHelper.dp(activity, 40));
            cbLp.leftMargin = UiHelper.dp(activity, 8);
            closeBtn.setLayoutParams(cbLp);
            closeBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { onClose.run(); }
            });
            btnRow.addView(closeBtn);
        }
        root.addView(btnRow);
        return scroll;
    }

    private static void addSectionLabel(Activity a, LinearLayout root, String text) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(UiHelper.TEXT_SECONDARY);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiHelper.dp(a, 12);
        lp.bottomMargin = UiHelper.dp(a, 6);
        tv.setLayoutParams(lp);
        root.addView(tv);
    }

    private interface SliderCallback {
        String onChanged(int progress, boolean fromUser);
    }

    private static void addSliderRow(Activity a, LinearLayout root, final String label,
                                     String initVal, int max, int cur, final SliderCallback cb) {
        final TextView tv = new TextView(a);
        tv.setText(label + ": " + initVal);
        tv.setTextSize(12);
        tv.setTextColor(UiHelper.TEXT_SECONDARY);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiHelper.dp(a, 10);
        tv.setLayoutParams(lp);
        root.addView(tv);

        SeekBar sb = new SeekBar(a);
        sb.setMax(max);
        sb.setProgress(Math.max(0, Math.min(max, cur)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                tv.setText(label + ": " + cb.onChanged(progress, fromUser));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(sb);
    }

    private static void updateProfilePills(Activity a, TextView[] buttons, String activeProf) {
        for (int j = 0; j < DolbyAudioEngine.PROFILES.length; j++) {
            boolean sel = DolbyAudioEngine.PROFILES[j].equals(activeProf);
            buttons[j].setTextColor(sel ? (UiHelper.isLightTheme(a) ? 0xFFFFFFFF : UiHelper.BG_DARK) : UiHelper.TEXT_SECONDARY);
            buttons[j].setBackground(sel
                    ? UiHelper.roundRectPx(a, UiHelper.ACCENT, 18)
                    : UiHelper.borderedRectPx(a, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
        }
    }

    private static void syncEqSliders(DolbyAudioEngine engine, SeekBar[] bars, TextView[] vals) {
        for (int b = 0; b < 5; b++) {
            int lvl = Math.max(-1000, Math.min(1000, engine.getEffectiveBandLevel(b)));
            bars[b].setProgress(lvl + 1000);
            vals[b].setText(formatDb(lvl));
        }
    }

    private static String formatDb(int mb) {
        int db = Math.round(mb / 100f);
        return (db >= 0 ? "+" : "") + db + "dB";
    }

    public static void showDialog(Activity activity, DolbyAudioEngine engine, int sessionId, Runnable onChanged) {
        final AlertDialog[] holder = new AlertDialog[1];
        ScrollView panel = buildPanelView(activity, engine, sessionId, onChanged, new Runnable() {
            @Override
            public void run() {
                if (holder[0] != null) holder[0].dismiss();
            }
        });
        AlertDialog dlg = new AlertDialog.Builder(activity)
                .setView(panel)
                .create();
        holder[0] = dlg;
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    public static void showSpeakerSetupDialog(
            final Activity activity,
            final DolbyAudioEngine engine,
            final Runnable onChanged) {
        final AlertDialog[] holder = new AlertDialog[1];

        ScrollView scroll = new ScrollView(activity);
        scroll.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_MODAL, UiHelper.ACCENT_DIM, 1, 16));

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(activity, 16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(activity);
        title.setText("Dolby Atmos 7.1 Speaker Setup");
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(UiHelper.TEXT_PRIMARY);
        root.addView(title);

        final TextView subTv = new TextView(activity);
        subTv.setText(engine.getSpeakerSummary() + " • Tap any speaker in room to adjust its volume");
        subTv.setTextSize(11);
        subTv.setTextColor(UiHelper.ACCENT);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.bottomMargin = UiHelper.dp(activity, 10);
        subTv.setLayoutParams(sLp);
        root.addView(subTv);

        // Animated 7.1 Surround Soundstage Room Graphic (Person in center + 7 speakers + Sub emitting waves)
        final SeekBar[] spkBars = new SeekBar[DolbyAudioEngine.SPEAKER_COUNT];
        final TextView[] spkPctTvs = new TextView[DolbyAudioEngine.SPEAKER_COUNT];
        final TextView[] presetBtns = new TextView[DolbyAudioEngine.SPEAKER_PRESETS.length];
        final SurroundStageView[] stageCanvasRef = new SurroundStageView[1];
        final int[] selectedCh = new int[]{0};

        // Focused Speaker On-Spot Volume Card widgets (shown directly below the 7.1 diagram)
        final TextView focusTitleTv = new TextView(activity);
        final TextView focusPctTv = new TextView(activity);
        final SeekBar focusBar = new SeekBar(activity);
        final TextView focusHintTv = new TextView(activity);

        final Runnable refreshAllUi = new Runnable() {
            @Override
            public void run() {
                syncSpeakerUi(activity, engine, stageCanvasRef[0], spkBars, spkPctTvs, presetBtns, subTv,
                        selectedCh[0], focusTitleTv, focusPctTv, focusBar, focusHintTv);
            }
        };

        final SurroundStageView stageView = new SurroundStageView(activity, engine, new SurroundStageView.SpeakerTapCb() {
            @Override
            public void onSpeakerTapped(int chIdx) {
                selectedCh[0] = chIdx;
                if (stageCanvasRef[0] != null) stageCanvasRef[0].setSelectedChannel(chIdx);
                refreshAllUi.run();
                if (onChanged != null) onChanged.run();
            }
        });
        stageView.setSelectedChannel(0);
        stageCanvasRef[0] = stageView;
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiHelper.dp(activity, 250));
        stageView.setLayoutParams(stLp);
        root.addView(stageView);

        // Interactive Selected-Speaker On-Spot Volume Card (adjust tapped speaker directly!)
        LinearLayout focusCard = new LinearLayout(activity);
        focusCard.setOrientation(LinearLayout.VERTICAL);
        int fcPad = UiHelper.dp(activity, 10);
        focusCard.setPadding(fcPad, fcPad, fcPad, fcPad);
        focusCard.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.ACCENT_DIM, 1, 12));
        LinearLayout.LayoutParams fcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fcLp.topMargin = UiHelper.dp(activity, 8);
        focusCard.setLayoutParams(fcLp);

        LinearLayout focusHeader = new LinearLayout(activity);
        focusHeader.setOrientation(LinearLayout.HORIZONTAL);
        focusHeader.setGravity(Gravity.CENTER_VERTICAL);

        focusTitleTv.setTextColor(UiHelper.TEXT_PRIMARY);
        focusTitleTv.setTextSize(12.5f);
        focusTitleTv.setTypeface(null, Typeface.BOLD);
        focusTitleTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        focusHeader.addView(focusTitleTv);

        focusPctTv.setTextColor(UiHelper.ACCENT);
        focusPctTv.setTextSize(13f);
        focusPctTv.setTypeface(null, Typeface.BOLD);
        focusPctTv.setPadding(0, 0, UiHelper.dp(activity, 8), 0);
        focusHeader.addView(focusPctTv);

        TextView testBtn = UiHelper.makePill(activity, "Test Ch", true);
        testBtn.setTextSize(10.5f);
        testBtn.setPadding(UiHelper.dp(activity, 10), UiHelper.dp(activity, 5),
                UiHelper.dp(activity, 10), UiHelper.dp(activity, 5));
        testBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playSpeakerTestChime(activity, selectedCh[0], engine.getSpeakerLevel(selectedCh[0]));
            }
        });
        focusHeader.addView(testBtn);
        focusCard.addView(focusHeader);

        focusBar.setMax(100);
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbLp.topMargin = UiHelper.dp(activity, 4);
        focusBar.setLayoutParams(fbLp);
        focusBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    engine.setSpeakerLevel(selectedCh[0], progress);
                    refreshAllUi.run();
                    if (onChanged != null) onChanged.run();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        focusCard.addView(focusBar);

        LinearLayout quickRow = new LinearLayout(activity);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qrLp.topMargin = UiHelper.dp(activity, 4);
        quickRow.setLayoutParams(qrLp);

        String[] qLabels = {"Mute", "-15%", "50%", "+15%", "100%"};
        final int[] qDeltas = {0, -15, 50, 15, 100};
        final boolean[] qAbs = {true, false, true, false, true};
        for (int q = 0; q < qLabels.length; q++) {
            final int qIdx = q;
            TextView qBtn = UiHelper.makePill(activity, qLabels[q], false);
            qBtn.setTextSize(10f);
            qBtn.setPadding(UiHelper.dp(activity, 2), UiHelper.dp(activity, 4),
                    UiHelper.dp(activity, 2), UiHelper.dp(activity, 4));
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (q > 0) qlp.leftMargin = UiHelper.dp(activity, 4);
            qBtn.setLayoutParams(qlp);
            qBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    int ch = selectedCh[0];
                    int next = qAbs[qIdx]
                            ? qDeltas[qIdx]
                            : Math.max(0, Math.min(100, engine.getSpeakerLevel(ch) + qDeltas[qIdx]));
                    engine.setSpeakerLevel(ch, next);
                    refreshAllUi.run();
                    if (onChanged != null) onChanged.run();
                }
            });
            quickRow.addView(qBtn);
        }
        focusCard.addView(quickRow);

        focusHintTv.setTextSize(10f);
        focusHintTv.setTextColor(UiHelper.TEXT_SECONDARY);
        LinearLayout.LayoutParams fhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fhLp.topMargin = UiHelper.dp(activity, 5);
        focusHintTv.setLayoutParams(fhLp);
        focusCard.addView(focusHintTv);
        root.addView(focusCard);

        // Live Virtual Effect Switch + Mode Pills + Surround Strength directly in 7.1 Dialog
        LinearLayout vRow = new LinearLayout(activity);
        vRow.setOrientation(LinearLayout.HORIZONTAL);
        vRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vrLp.topMargin = UiHelper.dp(activity, 10);
        vRow.setLayoutParams(vrLp);

        TextView vLbl = new TextView(activity);
        vLbl.setText("7.1 Virtual Surround Effect");
        vLbl.setTextColor(UiHelper.TEXT_PRIMARY);
        vLbl.setTextSize(12.5f);
        vLbl.setTypeface(null, Typeface.BOLD);
        vLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        vRow.addView(vLbl);

        Switch vSwitch = new Switch(activity);
        vSwitch.setChecked(engine.isAtmosEnabled() && engine.isAtmos71Enabled());
        vSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                engine.setAtmos71Enabled(isChecked);
                if (isChecked && !engine.isAtmosEnabled()) engine.setAtmosEnabled(true);
                stageView.invalidate();
                if (onChanged != null) onChanged.run();
            }
        });
        vRow.addView(vSwitch);
        root.addView(vRow);

        LinearLayout vModeRow = new LinearLayout(activity);
        vModeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vmLp.topMargin = UiHelper.dp(activity, 6);
        vModeRow.setLayoutParams(vmLp);
        final TextView[] vModeBtns = new TextView[DolbyAudioEngine.VIRTUAL_MODES.length];
        for (int i = 0; i < DolbyAudioEngine.VIRTUAL_MODES.length; i++) {
            final int idx = i;
            TextView pill = UiHelper.makePill(
                    activity, DolbyAudioEngine.VIRTUAL_MODES[i], engine.getVirtualModeIndex() == i);
            pill.setTextSize(10.5f);
            pill.setPadding(UiHelper.dp(activity, 4), UiHelper.dp(activity, 5),
                    UiHelper.dp(activity, 4), UiHelper.dp(activity, 5));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = UiHelper.dp(activity, 5);
            pill.setLayoutParams(lp);
            vModeBtns[i] = pill;
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    engine.setVirtualModeIndex(idx);
                    for (int j = 0; j < vModeBtns.length; j++) {
                        boolean sel = j == idx;
                        vModeBtns[j].setTextColor(sel
                                ? (UiHelper.isLightTheme(activity) ? 0xFFFFFFFF : UiHelper.BG_DARK)
                                : UiHelper.TEXT_SECONDARY);
                        vModeBtns[j].setBackground(sel
                                ? UiHelper.roundRectPx(activity, UiHelper.ACCENT, 18)
                                : UiHelper.borderedRectPx(activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
                    }
                    stageView.invalidate();
                    if (onChanged != null) onChanged.run();
                }
            });
            vModeRow.addView(pill);
        }
        root.addView(vModeRow);

        addSliderRow(activity, root, "Virtual Effect Strength",
                (engine.getSurroundStrength() / 10) + "%", 1000, engine.getSurroundStrength(),
                new SliderCallback() {
                    @Override
                    public String onChanged(int p, boolean fromUser) {
                        if (fromUser) {
                            engine.setSurroundStrength(p);
                            stageView.invalidate();
                            if (onChanged != null) onChanged.run();
                        }
                        return (p / 10) + "%";
                    }
                });

        // Speaker Presets
        addSectionLabel(activity, root, "Speaker Configuration Preset");
        LinearLayout presetRow1 = new LinearLayout(activity);
        presetRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout presetRow2 = new LinearLayout(activity);
        presetRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams pr2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pr2Lp.topMargin = UiHelper.dp(activity, 6);
        presetRow2.setLayoutParams(pr2Lp);

        for (int i = 0; i < DolbyAudioEngine.SPEAKER_PRESETS.length; i++) {
            final String preset = DolbyAudioEngine.SPEAKER_PRESETS[i];
            boolean sel = preset.equals(engine.getSpeakerPreset());
            TextView pill = UiHelper.makePill(activity, preset, sel);
            pill.setTextSize(11);
            pill.setPadding(UiHelper.dp(activity, 4), UiHelper.dp(activity, 6),
                    UiHelper.dp(activity, 4), UiHelper.dp(activity, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            boolean firstInRow = (i == 0 || i == 3);
            if (!firstInRow) lp.leftMargin = UiHelper.dp(activity, 4);
            pill.setLayoutParams(lp);
            presetBtns[i] = pill;
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    engine.applySpeakerPreset(preset);
                    refreshAllUi.run();
                    if (onChanged != null) onChanged.run();
                }
            });
            if (i < 3) presetRow1.addView(pill);
            else presetRow2.addView(pill);
        }
        root.addView(presetRow1);
        root.addView(presetRow2);

        // Individual 7.1 Channel Sliders (Tap label to select speaker + individual - / + / Test buttons)
        addSectionLabel(activity, root, "All 8 Speakers · Individual Volume & Test");
        for (int i = 0; i < DolbyAudioEngine.SPEAKER_COUNT; i++) {
            final int chIdx = i;
            LinearLayout chRow = new LinearLayout(activity);
            chRow.setOrientation(LinearLayout.HORIZONTAL);
            chRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            crLp.topMargin = UiHelper.dp(activity, 5);
            chRow.setLayoutParams(crLp);

            TextView nameTv = new TextView(activity);
            nameTv.setText(DolbyAudioEngine.SPEAKER_CODES[i] + " · " + DolbyAudioEngine.SPEAKER_NAMES[i]);
            nameTv.setTextColor(UiHelper.TEXT_SECONDARY);
            nameTv.setTextSize(10.5f);
            nameTv.setSingleLine(true);
            nameTv.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 112), ViewGroup.LayoutParams.WRAP_CONTENT));
            nameTv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedCh[0] = chIdx;
                    stageView.setSelectedChannel(chIdx);
                    refreshAllUi.run();
                }
            });
            chRow.addView(nameTv);

            TextView minusBtn = new TextView(activity);
            minusBtn.setText("-");
            minusBtn.setGravity(Gravity.CENTER);
            minusBtn.setTextSize(12);
            minusBtn.setTypeface(null, Typeface.BOLD);
            minusBtn.setTextColor(UiHelper.TEXT_PRIMARY);
            minusBtn.setBackground(UiHelper.borderedRectPx(
                    activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 7));
            minusBtn.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 24), UiHelper.dp(activity, 24)));
            minusBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedCh[0] = chIdx;
                    stageView.setSelectedChannel(chIdx);
                    int next = Math.max(0, engine.getSpeakerLevel(chIdx) - 10);
                    engine.setSpeakerLevel(chIdx, next);
                    refreshAllUi.run();
                    if (onChanged != null) onChanged.run();
                }
            });
            chRow.addView(minusBtn);

            SeekBar bar = new SeekBar(activity);
            bar.setMax(100);
            bar.setProgress(engine.getSpeakerLevel(i));
            bar.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            spkBars[i] = bar;
            chRow.addView(bar);

            TextView plusBtn = new TextView(activity);
            plusBtn.setText("+");
            plusBtn.setGravity(Gravity.CENTER);
            plusBtn.setTextSize(12);
            plusBtn.setTypeface(null, Typeface.BOLD);
            plusBtn.setTextColor(UiHelper.TEXT_PRIMARY);
            plusBtn.setBackground(UiHelper.borderedRectPx(
                    activity, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 7));
            plusBtn.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 24), UiHelper.dp(activity, 24)));
            plusBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedCh[0] = chIdx;
                    stageView.setSelectedChannel(chIdx);
                    int next = Math.min(100, engine.getSpeakerLevel(chIdx) + 10);
                    engine.setSpeakerLevel(chIdx, next);
                    refreshAllUi.run();
                    if (onChanged != null) onChanged.run();
                }
            });
            chRow.addView(plusBtn);

            final TextView pctTv = new TextView(activity);
            pctTv.setTextColor(UiHelper.ACCENT);
            pctTv.setTextSize(10.5f);
            pctTv.setGravity(Gravity.END);
            pctTv.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 36), ViewGroup.LayoutParams.WRAP_CONTENT));
            spkPctTvs[i] = pctTv;
            chRow.addView(pctTv);

            TextView chTestBtn = new TextView(activity);
            chTestBtn.setText("\u25B6");
            chTestBtn.setGravity(Gravity.CENTER);
            chTestBtn.setTextSize(9.5f);
            chTestBtn.setTextColor(UiHelper.ACCENT);
            chTestBtn.setBackground(UiHelper.borderedRectPx(
                    activity, UiHelper.BG_ELEVATED, UiHelper.ACCENT_DIM, 1, 7));
            LinearLayout.LayoutParams ctLp = new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 24), UiHelper.dp(activity, 24));
            ctLp.leftMargin = UiHelper.dp(activity, 4);
            chTestBtn.setLayoutParams(ctLp);
            chTestBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedCh[0] = chIdx;
                    stageView.setSelectedChannel(chIdx);
                    refreshAllUi.run();
                    playSpeakerTestChime(activity, chIdx, engine.getSpeakerLevel(chIdx));
                }
            });
            chRow.addView(chTestBtn);

            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        selectedCh[0] = chIdx;
                        stageView.setSelectedChannel(chIdx);
                        engine.setSpeakerLevel(chIdx, progress);
                        refreshAllUi.run();
                        if (onChanged != null) onChanged.run();
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
            root.addView(chRow);
        }

        refreshAllUi.run();

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiHelper.dp(activity, 14);
        btnRow.setLayoutParams(brLp);

        Button resetBtn = new Button(activity);
        resetBtn.setText("Reset 7.1");
        resetBtn.setAllCaps(false);
        resetBtn.setTextSize(12);
        resetBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        resetBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.ACCENT, 1, 10));
        resetBtn.setLayoutParams(new LinearLayout.LayoutParams(0, UiHelper.dp(activity, 40), 1f));
        resetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                engine.resetSpeakers();
                refreshAllUi.run();
                if (onChanged != null) onChanged.run();
            }
        });
        btnRow.addView(resetBtn);

        Button doneBtn = new Button(activity);
        doneBtn.setText("Done");
        doneBtn.setAllCaps(false);
        doneBtn.setTextSize(12);
        doneBtn.setTextColor(UiHelper.isLightTheme(activity) ? 0xFFFFFFFF : UiHelper.BG_DARK);
        doneBtn.setBackground(UiHelper.roundRectPx(activity, UiHelper.ACCENT, 10));
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(
                UiHelper.dp(activity, 100), UiHelper.dp(activity, 40));
        dbLp.leftMargin = UiHelper.dp(activity, 8);
        doneBtn.setLayoutParams(dbLp);
        doneBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (holder[0] != null) holder[0].dismiss();
            }
        });
        btnRow.addView(doneBtn);
        root.addView(btnRow);

        AlertDialog dlg = new AlertDialog.Builder(activity)
                .setView(scroll)
                .create();
        holder[0] = dlg;
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    private static void syncSpeakerUi(
            Activity a,
            DolbyAudioEngine engine,
            SurroundStageView stageView,
            SeekBar[] spkBars,
            TextView[] spkPctTvs,
            TextView[] presetBtns,
            TextView subTv,
            int selectedCh,
            TextView focusTitleTv,
            TextView focusPctTv,
            SeekBar focusBar,
            TextView focusHintTv) {
        String activePreset = engine.getSpeakerPreset();
        subTv.setText(engine.getSpeakerSummary() + " • Tap any speaker in room to select & control");
        if (stageView != null) stageView.invalidate();
        if (selectedCh >= 0 && selectedCh < DolbyAudioEngine.SPEAKER_COUNT) {
            int fLvl = engine.getSpeakerLevel(selectedCh);
            focusTitleTv.setText(DolbyAudioEngine.SPEAKER_CODES[selectedCh]
                    + " · " + DolbyAudioEngine.SPEAKER_NAMES[selectedCh]);
            focusPctTv.setText(fLvl > 0 ? fLvl + "%" : "MUTED");
            focusPctTv.setTextColor(fLvl > 0 ? UiHelper.ACCENT : UiHelper.TEXT_SECONDARY);
            if (focusBar.getProgress() != fLvl) focusBar.setProgress(fLvl);
            String hint;
            if (selectedCh == 2) hint = "Controls clear vocal & dialogue presence (450Hz-3.5kHz)";
            else if (selectedCh == 3) hint = "Controls deep sub-bass punch (<=180Hz + Bass Boost)";
            else if (selectedCh == 0 || selectedCh == 4 || selectedCh == 6) {
                hint = "Shapes Left acoustic field & surround projection";
            } else {
                hint = "Shapes Right acoustic field & surround projection";
            }
            focusHintTv.setText(hint);
        }
        for (int i = 0; i < DolbyAudioEngine.SPEAKER_COUNT; i++) {
            int lvl = engine.getSpeakerLevel(i);
            boolean active = lvl > 0;
            if (spkBars[i] != null && spkBars[i].getProgress() != lvl) {
                spkBars[i].setProgress(lvl);
            }
            if (spkPctTvs[i] != null) {
                spkPctTvs[i].setText(active ? lvl + "%" : "OFF");
                spkPctTvs[i].setTextColor(active ? UiHelper.ACCENT : UiHelper.TEXT_SECONDARY);
            }
        }
        for (int i = 0; i < DolbyAudioEngine.SPEAKER_PRESETS.length; i++) {
            boolean sel = DolbyAudioEngine.SPEAKER_PRESETS[i].equals(activePreset);
            presetBtns[i].setTextColor(sel
                    ? (UiHelper.isLightTheme(a) ? 0xFFFFFFFF : UiHelper.BG_DARK)
                    : UiHelper.TEXT_SECONDARY);
            presetBtns[i].setBackground(sel
                    ? UiHelper.roundRectPx(a, UiHelper.ACCENT, 18)
                    : UiHelper.borderedRectPx(a, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 18));
        }
    }

    /** Synthesize a localized stereo chime/thump for an individual 7.1 speaker at its current volume. */
    private static void playSpeakerTestChime(final Context ctx, final int chIdx, final int levelPct) {
        if (levelPct <= 0) {
            Toast.makeText(ctx, DolbyAudioEngine.SPEAKER_CODES[chIdx]
                    + " is muted (0%) — raise slider to hear test", Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                AudioTrack track = null;
                try {
                    int sr = 44100;
                    int frames = (int) (sr * 0.42f);
                    short[] pcm = new short[frames * 2];
                    float gain = Math.max(0.05f, Math.min(1f, (float) Math.pow(levelPct / 100f, 1.15)));

                    // Stereo pan weights matched cleanly to physical 7.1 speaker placement
                    float panL = 0.7f, panR = 0.7f;
                    double fStart = 520.0, fEnd = 780.0;
                    boolean pulse = false;
                    if (chIdx == 0) { panL = 1.0f; panR = 0.06f; fStart = 440; fEnd = 660; }
                    else if (chIdx == 1) { panL = 0.06f; panR = 1.0f; fStart = 440; fEnd = 660; }
                    else if (chIdx == 2) { panL = 0.85f; panR = 0.85f; fStart = 540; fEnd = 810; }
                    else if (chIdx == 3) { panL = 0.95f; panR = 0.95f; fStart = 92; fEnd = 52; }
                    else if (chIdx == 4) { panL = 1.0f; panR = 0.0f; fStart = 760; fEnd = 1040; }
                    else if (chIdx == 5) { panL = 0.0f; panR = 1.0f; fStart = 760; fEnd = 1040; }
                    else if (chIdx == 6) { panL = 1.0f; panR = 0.0f; fStart = 620; fEnd = 900; pulse = true; }
                    else if (chIdx == 7) { panL = 0.0f; panR = 1.0f; fStart = 620; fEnd = 900; pulse = true; }

                    double phase = 0.0;
                    for (int i = 0; i < frames; i++) {
                        float t = (float) i / frames;
                        float env = (t < 0.08f) ? (t / 0.08f) : (float) Math.pow(1.0 - (t - 0.08f) / 0.92f, 1.35);
                        if (pulse && t > 0.36f && t < 0.48f) env *= 0.15f;
                        double freq = fStart + (fEnd - fStart) * t;
                        phase += (2.0 * Math.PI * freq) / sr;
                        double wave = Math.sin(phase) * (chIdx == 3 ? 0.95 : 0.72)
                                + (chIdx == 3 ? Math.sin(phase * 0.5) * 0.25 : Math.sin(phase * 2.0) * 0.16);
                        float sample = (float) (wave * env * gain * 21000.0);
                        pcm[i * 2] = (short) Math.max(-32767, Math.min(32767, Math.round(sample * panL)));
                        pcm[i * 2 + 1] = (short) Math.max(-32767, Math.min(32767, Math.round(sample * panR)));
                    }

                    int minBuf = AudioTrack.getMinBufferSize(
                            sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
                    int bufBytes = Math.max(minBuf, pcm.length * 2);
                    if (Build.VERSION.SDK_INT >= 23) {
                        track = new AudioTrack.Builder()
                                .setAudioAttributes(new AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                        .build())
                                .setAudioFormat(new AudioFormat.Builder()
                                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                        .setSampleRate(sr)
                                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                                        .build())
                                .setBufferSizeInBytes(bufBytes)
                                .setTransferMode(AudioTrack.MODE_STATIC)
                                .build();
                    } else {
                        track = new AudioTrack(
                                AudioManager.STREAM_MUSIC, sr,
                                AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT,
                                bufBytes, AudioTrack.MODE_STATIC);
                    }
                    track.write(pcm, 0, pcm.length);
                    track.play();
                    Thread.sleep(460);
                } catch (Throwable ignored) {
                } finally {
                    if (track != null) {
                        try { track.stop(); } catch (Throwable ignored) {}
                        try { track.release(); } catch (Throwable ignored) {}
                    }
                }
            }
        }).start();
    }

    /**
     * Interactive 7.1 Surround Stage graphic: a person seated in the center surrounded
     * by 7 directional speakers + LFE subwoofer producing animated sound wavefronts.
     */
    private static final class SurroundStageView extends View {
        interface SpeakerTapCb {
            void onSpeakerTapped(int channelIndex);
        }

        // Angles in degrees around the seated listener (0=Right, -90=Top/Front, 180=Left, +90=Bottom)
        // Indices match DolbyAudioEngine.SPEAKER_CODES: FL(0), FR(1), C(2), LFE(3), SL(4), SR(5), RL(6), RR(7)
        private static final float[] SPEAKER_ANGLES = {
                -136f, // 0: FL
                -44f,  // 1: FR
                -90f,  // 2: C
                90f,   // 3: LFE Subwoofer
                180f,  // 4: SL
                0f,    // 5: SR
                136f,  // 6: RL
                44f    // 7: RR
        };

        private final DolbyAudioEngine engine;
        private final SpeakerTapCb tapCb;
        private final float density;
        private float animPhase = 0f;
        private int selectedChannel = 0;

        private final float[] spkX = new float[DolbyAudioEngine.SPEAKER_COUNT];
        private final float[] spkY = new float[DolbyAudioEngine.SPEAKER_COUNT];

        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint seatPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint personPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint speakerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF boxRect = new RectF();
        private final RectF arcRect = new RectF();
        private final Path conePath = new Path();

        SurroundStageView(Context ctx, DolbyAudioEngine engine, SpeakerTapCb tapCb) {
            super(ctx);
            this.engine = engine;
            this.tapCb = tapCb;
            this.density = ctx.getResources().getDisplayMetrics().density;

            bgPaint.setColor(Color.parseColor("#070B16"));
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(dp(1.2f));
            borderPaint.setColor(Color.argb(95, 56, 189, 248));

            ringPaint.setStyle(Paint.Style.STROKE);
            wavePaint.setStyle(Paint.Style.STROKE);
            wavePaint.setStrokeCap(Paint.Cap.ROUND);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        }

        private float dp(float v) { return v * density; }

        void setSelectedChannel(int ch) {
            this.selectedChannel = ch;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_UP && tapCb != null) {
                float tx = event.getX();
                float ty = event.getY();
                float bestDist = dp(34f);
                int bestIdx = -1;
                for (int i = 0; i < DolbyAudioEngine.SPEAKER_COUNT; i++) {
                    float d = (float) Math.hypot(tx - spkX[i], ty - spkY[i]);
                    if (d < bestDist) {
                        bestDist = d;
                        bestIdx = i;
                    }
                }
                if (bestIdx >= 0) {
                    tapCb.onSpeakerTapped(bestIdx);
                    return true;
                }
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            animPhase = (animPhase + 0.045f) % 628.318f;

            boxRect.set(dp(1f), dp(1f), w - dp(1f), h - dp(1f));
            canvas.drawRoundRect(boxRect, dp(14f), dp(14f), bgPaint);
            canvas.drawRoundRect(boxRect, dp(14f), dp(14f), borderPaint);

            float cx = w * 0.5f;
            float cy = h * 0.53f;
            float rx = w * 0.37f;
            float ry = h * 0.35f;

            // Acoustic room radar rings centered on the seated listener
            ringPaint.setStrokeWidth(dp(1f));
            for (int r = 1; r <= 3; r++) {
                float f = r * 0.32f;
                ringPaint.setColor(Color.argb(r == 3 ? 55 : 35, 148, 163, 184));
                boxRect.set(cx - rx * f, cy - ry * f, cx + rx * f, cy + ry * f);
                canvas.drawOval(boxRect, ringPaint);
            }

            // Front screen indicator bar
            ringPaint.setStrokeWidth(dp(2.5f));
            ringPaint.setColor(Color.argb(140, 56, 189, 248));
            canvas.drawLine(cx - dp(44f), dp(10f), cx + dp(44f), dp(10f), ringPaint);
            textPaint.setTextSize(dp(8.5f));
            textPaint.setColor(Color.parseColor("#64748B"));
            canvas.drawText("SCREEN · " + DolbyAudioEngine.VIRTUAL_MODES[engine.getVirtualModeIndex()].toUpperCase(),
                    cx, dp(21f), textPaint);

            boolean surroundOn = engine.isAtmosEnabled() && engine.isAtmos71Enabled();
            float vStrength = 0.45f + 0.55f * (engine.getSurroundStrength() / 1000f);

            // LFE Subwoofer low-frequency floor ripples
            int lfeLvl = engine.getSpeakerLevel(3);
            if (surroundOn && lfeLvl > 0) {
                float lfeFrac = (lfeLvl / 100f) * vStrength;
                for (int k = 0; k < 2; k++) {
                    float t = ((animPhase * 0.28f) + k * 0.5f) % 1f;
                    float rad = dp(18f) + t * Math.min(rx, ry) * 0.85f;
                    wavePaint.setStrokeWidth(dp(2.2f));
                    wavePaint.setColor(Color.argb(Math.round((1f - t) * 95 * lfeFrac), 236, 72, 153));
                    canvas.drawCircle(cx, cy + ry * 0.88f * (1f - t * 0.7f), rad * 0.45f, wavePaint);
                }
            }

            // Draw all 8 speakers around the listener + animated sound wavefronts heading inward
            for (int i = 0; i < DolbyAudioEngine.SPEAKER_COUNT; i++) {
                double rad = Math.toRadians(SPEAKER_ANGLES[i]);
                float sx = cx + (float) Math.cos(rad) * rx;
                float sy = cy + (float) Math.sin(rad) * ry;
                spkX[i] = sx;
                spkY[i] = sy;

                int lvl = engine.getSpeakerLevel(i);
                boolean active = lvl > 0;
                float amp = (lvl / 100f) * vStrength;
                boolean isSub = (i == 3);
                int spkColor = !active
                        ? Color.parseColor("#475569")
                        : (isSub ? Color.parseColor("#F472B6") : Color.parseColor("#22D3EE"));

                // Vector from speaker toward listener center
                float dx = cx - sx;
                float dy = cy - sy;
                float dist = Math.max(1f, (float) Math.hypot(dx, dy));
                float aimDeg = (float) Math.toDegrees(Math.atan2(dy, dx));

                // Animated directional sound waves traveling from speaker -> listener
                if (active && surroundOn) {
                    // Subtle cone energy beam
                    wavePaint.setStrokeWidth(dp(1.2f));
                    wavePaint.setColor(Color.argb(Math.round(45 * amp),
                            Color.red(spkColor), Color.green(spkColor), Color.blue(spkColor)));
                    canvas.drawLine(sx, sy, cx + (sx - cx) * 0.28f, cy + (sy - cy) * 0.28f, wavePaint);

                    for (int wv = 0; wv < 3; wv++) {
                        float t = ((animPhase * 0.35f) + wv * 0.333f + i * 0.08f) % 1f;
                        float travel = dp(14f) + t * (dist - dp(36f));
                        float waveR = dp(7f) + t * dp(18f);
                        int alpha = Math.round((1f - t) * 210 * amp);
                        wavePaint.setStrokeWidth(dp(2.0f));
                        wavePaint.setColor(Color.argb(alpha,
                                Color.red(spkColor), Color.green(spkColor), Color.blue(spkColor)));
                        float wx = sx + (dx / dist) * travel;
                        float wy = sy + (dy / dist) * travel;
                        arcRect.set(wx - waveR, wy - waveR, wx + waveR, wy + waveR);
                        canvas.drawArc(arcRect, aimDeg - 34f, 68f, false, wavePaint);
                    }
                }

                // Highlight selected speaker with glowing selection halo
                boolean isSel = (i == selectedChannel);
                if (isSel) {
                    ringPaint.setStrokeWidth(dp(2.0f));
                    ringPaint.setColor(Color.argb(215, 251, 191, 36));
                    canvas.drawCircle(sx, sy, dp(16f), ringPaint);
                }

                // Draw speaker box + horn cone aimed directly at seated listener
                canvas.save();
                canvas.translate(sx, sy);
                canvas.rotate(aimDeg);
                speakerPaint.setStyle(Paint.Style.FILL);
                speakerPaint.setColor(active ? Color.parseColor("#0F172A") : Color.parseColor("#1E293B"));
                boxRect.set(-dp(9f), -dp(7.5f), dp(2f), dp(7.5f));
                canvas.drawRoundRect(boxRect, dp(2.5f), dp(2.5f), speakerPaint);

                speakerPaint.setStyle(Paint.Style.STROKE);
                speakerPaint.setStrokeWidth(dp(isSel ? 2.2f : 1.5f));
                speakerPaint.setColor(isSel ? Color.parseColor("#FBBF24") : spkColor);
                canvas.drawRoundRect(boxRect, dp(2.5f), dp(2.5f), speakerPaint);

                conePath.reset();
                conePath.moveTo(dp(2f), -dp(4.5f));
                conePath.lineTo(dp(8.5f), -dp(8.5f));
                conePath.lineTo(dp(8.5f), dp(8.5f));
                conePath.lineTo(dp(2f), dp(4.5f));
                conePath.close();
                speakerPaint.setStyle(Paint.Style.FILL);
                speakerPaint.setColor(Color.argb(active ? 190 : 75,
                        Color.red(spkColor), Color.green(spkColor), Color.blue(spkColor)));
                canvas.drawPath(conePath, speakerPaint);
                canvas.restore();

                // Speaker label + percentage + mini volume bar right on each speaker
                textPaint.setTextSize(dp(9.5f));
                textPaint.setColor(isSel ? Color.parseColor("#FDE68A") : (active ? Color.WHITE : Color.parseColor("#64748B")));
                float lblOffY = (sy < cy - ry * 0.45f) ? -dp(15f) : dp(19f);
                String lbl = (isSub ? "SUB" : DolbyAudioEngine.SPEAKER_CODES[i])
                        + " " + (active ? lvl + "%" : "OFF");
                canvas.drawText(lbl, sx, sy + lblOffY, textPaint);

                float barW = dp(24f);
                float barY = sy + lblOffY + dp(3f);
                speakerPaint.setStyle(Paint.Style.FILL);
                speakerPaint.setColor(Color.argb(120, 30, 41, 59));
                boxRect.set(sx - barW * 0.5f, barY, sx + barW * 0.5f, barY + dp(2.5f));
                canvas.drawRoundRect(boxRect, dp(1.2f), dp(1.2f), speakerPaint);
                if (lvl > 0) {
                    speakerPaint.setColor(isSel ? Color.parseColor("#FBBF24") : spkColor);
                    boxRect.set(sx - barW * 0.5f, barY, sx - barW * 0.5f + barW * (lvl / 100f), barY + dp(2.5f));
                    canvas.drawRoundRect(boxRect, dp(1.2f), dp(1.2f), speakerPaint);
                }
            }

            // Seated Listener Graphic in Center (Chair + Shoulders + Head + Headphones facing Screen)
            // Soft listening zone halo
            seatPaint.setStyle(Paint.Style.FILL);
            seatPaint.setColor(Color.argb(surroundOn ? 38 : 16, 56, 189, 248));
            canvas.drawCircle(cx, cy, dp(28f), seatPaint);

            // Cinema seat backrest + armrests
            seatPaint.setColor(Color.parseColor("#1E293B"));
            boxRect.set(cx - dp(18f), cy - dp(5f), cx + dp(18f), cy + dp(16f));
            canvas.drawRoundRect(boxRect, dp(7f), dp(7f), seatPaint);
            seatPaint.setStyle(Paint.Style.STROKE);
            seatPaint.setStrokeWidth(dp(1.3f));
            seatPaint.setColor(Color.parseColor("#38BDF8"));
            canvas.drawRoundRect(boxRect, dp(7f), dp(7f), seatPaint);

            // Person's shoulders
            personPaint.setStyle(Paint.Style.FILL);
            personPaint.setColor(Color.parseColor("#6366F1"));
            boxRect.set(cx - dp(15f), cy - dp(6f), cx + dp(15f), cy + dp(9f));
            canvas.drawRoundRect(boxRect, dp(8f), dp(8f), personPaint);

            // Person's head & headphones
            personPaint.setColor(Color.parseColor("#E2E8F0"));
            canvas.drawCircle(cx, cy - dp(4f), dp(7.8f), personPaint);

            // Headphone band & earcups
            ringPaint.setStrokeWidth(dp(2.2f));
            ringPaint.setColor(Color.parseColor("#22D3EE"));
            arcRect.set(cx - dp(10.5f), cy - dp(14f), cx + dp(10.5f), cy + dp(6f));
            canvas.drawArc(arcRect, 195f, 150f, false, ringPaint);
            canvas.drawRoundRect(new RectF(cx - dp(12f), cy - dp(7f), cx - dp(7.5f), cy), dp(2f), dp(2f), ringPaint);
            canvas.drawRoundRect(new RectF(cx + dp(7.5f), cy - dp(7f), cx + dp(12f), cy), dp(2f), dp(2f), ringPaint);

            textPaint.setTextSize(dp(8.5f));
            textPaint.setColor(Color.parseColor("#CBD5E1"));
            canvas.drawText("LISTENER", cx, cy + dp(27f), textPaint);

            if (surroundOn && isAttachedToWindow()) {
                postInvalidateDelayed(36);
            }
        }
    }
}
