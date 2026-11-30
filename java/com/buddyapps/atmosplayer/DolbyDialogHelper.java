package com.buddyapps.atmosplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.Gravity;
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
                activity, UiHelper.BG_CARD, UiHelper.ACCENT_DIM, 1, 16));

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

        final Switch masterSwitch = new Switch(activity);
        masterSwitch.setChecked(engine.isAtmosEnabled());
        header.addView(masterSwitch);
        root.addView(header);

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

        Button sysBtn = new Button(activity);
        sysBtn.setText("Phone Dolby EQ");
        sysBtn.setAllCaps(false);
        sysBtn.setTextSize(12);
        sysBtn.setTextColor(UiHelper.TEXT_PRIMARY);
        sysBtn.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_ELEVATED, UiHelper.ACCENT, 1, 10));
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
                activity, UiHelper.BG_CARD, UiHelper.ACCENT_DIM, 1, 16));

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
        subTv.setText(engine.getSpeakerSummary() + " • Tap diagram speaker to mute/unmute");
        subTv.setTextSize(11);
        subTv.setTextColor(UiHelper.ACCENT);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.bottomMargin = UiHelper.dp(activity, 10);
        subTv.setLayoutParams(sLp);
        root.addView(subTv);

        // Visual 7.1 Surround Soundstage Diagram
        LinearLayout stageBox = new LinearLayout(activity);
        stageBox.setOrientation(LinearLayout.VERTICAL);
        stageBox.setBackground(UiHelper.borderedRectPx(
                activity, UiHelper.BG_DARK, UiHelper.BORDER_SUBTLE, 1, 12));
        int stPad = UiHelper.dp(activity, 10);
        stageBox.setPadding(stPad, stPad, stPad, stPad);

        final TextView[] stageTiles = new TextView[DolbyAudioEngine.SPEAKER_COUNT];
        final SeekBar[] spkBars = new SeekBar[DolbyAudioEngine.SPEAKER_COUNT];
        final TextView[] spkPctTvs = new TextView[DolbyAudioEngine.SPEAKER_COUNT];
        final TextView[] presetBtns = new TextView[DolbyAudioEngine.SPEAKER_PRESETS.length];

        int[][] gridIdx = {
                {0, 2, 1},   // Front: FL, C, FR
                {4, 3, 5},   // Mid:   SL, LFE, SR
                {6, -1, 7}   // Rear:  RL, [Listener], RR
        };
        for (int r = 0; r < gridIdx.length; r++) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            if (r > 0) {
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.topMargin = UiHelper.dp(activity, 6);
                row.setLayoutParams(rLp);
            }
            for (int c = 0; c < 3; c++) {
                final int chIdx = gridIdx[r][c];
                TextView cell = new TextView(activity);
                cell.setGravity(Gravity.CENTER);
                cell.setTextSize(11);
                cell.setTypeface(null, Typeface.BOLD);
                cell.setPadding(UiHelper.dp(activity, 4), UiHelper.dp(activity, 7),
                        UiHelper.dp(activity, 4), UiHelper.dp(activity, 7));
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) cLp.leftMargin = UiHelper.dp(activity, 6);
                cell.setLayoutParams(cLp);
                if (chIdx < 0) {
                    cell.setText("🎧 You");
                    cell.setTextColor(UiHelper.TEXT_SECONDARY);
                    cell.setBackground(UiHelper.roundRectPx(activity, UiHelper.BG_ELEVATED, 8));
                } else {
                    stageTiles[chIdx] = cell;
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            int cur = engine.getSpeakerLevel(chIdx);
                            int next = cur > 0 ? 0 : 100;
                            engine.setSpeakerLevel(chIdx, next);
                            syncSpeakerUi(activity, engine, stageTiles, spkBars, spkPctTvs, presetBtns, subTv);
                            if (onChanged != null) onChanged.run();
                        }
                    });
                }
                row.addView(cell);
            }
            stageBox.addView(row);
        }
        root.addView(stageBox);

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
                    syncSpeakerUi(activity, engine, stageTiles, spkBars, spkPctTvs, presetBtns, subTv);
                    if (onChanged != null) onChanged.run();
                }
            });
            if (i < 3) presetRow1.addView(pill);
            else presetRow2.addView(pill);
        }
        root.addView(presetRow1);
        root.addView(presetRow2);

        // Individual 7.1 Channel Sliders
        addSectionLabel(activity, root, "Individual 7.1 Speaker Levels (0% - 100%)");
        for (int i = 0; i < DolbyAudioEngine.SPEAKER_COUNT; i++) {
            final int chIdx = i;
            LinearLayout chRow = new LinearLayout(activity);
            chRow.setOrientation(LinearLayout.HORIZONTAL);
            chRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            crLp.topMargin = UiHelper.dp(activity, 4);
            chRow.setLayoutParams(crLp);

            TextView nameTv = new TextView(activity);
            nameTv.setText(DolbyAudioEngine.SPEAKER_CODES[i] + " · " + DolbyAudioEngine.SPEAKER_NAMES[i]);
            nameTv.setTextColor(UiHelper.TEXT_SECONDARY);
            nameTv.setTextSize(11);
            nameTv.setSingleLine(true);
            nameTv.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 128), ViewGroup.LayoutParams.WRAP_CONTENT));
            chRow.addView(nameTv);

            SeekBar bar = new SeekBar(activity);
            bar.setMax(100);
            bar.setProgress(engine.getSpeakerLevel(i));
            bar.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            spkBars[i] = bar;
            chRow.addView(bar);

            final TextView pctTv = new TextView(activity);
            pctTv.setTextColor(UiHelper.ACCENT);
            pctTv.setTextSize(11);
            pctTv.setGravity(Gravity.END);
            pctTv.setLayoutParams(new LinearLayout.LayoutParams(
                    UiHelper.dp(activity, 40), ViewGroup.LayoutParams.WRAP_CONTENT));
            spkPctTvs[i] = pctTv;
            chRow.addView(pctTv);

            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        engine.setSpeakerLevel(chIdx, progress);
                        syncSpeakerUi(activity, engine, stageTiles, spkBars, spkPctTvs, presetBtns, subTv);
                        if (onChanged != null) onChanged.run();
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
            root.addView(chRow);
        }

        syncSpeakerUi(activity, engine, stageTiles, spkBars, spkPctTvs, presetBtns, subTv);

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
                syncSpeakerUi(activity, engine, stageTiles, spkBars, spkPctTvs, presetBtns, subTv);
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
            TextView[] stageTiles,
            SeekBar[] spkBars,
            TextView[] spkPctTvs,
            TextView[] presetBtns,
            TextView subTv) {
        String activePreset = engine.getSpeakerPreset();
        subTv.setText(engine.getSpeakerSummary() + " • Tap diagram speaker to mute/unmute");
        for (int i = 0; i < DolbyAudioEngine.SPEAKER_COUNT; i++) {
            int lvl = engine.getSpeakerLevel(i);
            boolean active = lvl > 0;
            if (stageTiles[i] != null) {
                stageTiles[i].setText(DolbyAudioEngine.SPEAKER_CODES[i] + " " + (active ? lvl + "%" : "OFF"));
                stageTiles[i].setTextColor(active ? UiHelper.TEXT_PRIMARY : UiHelper.TEXT_SECONDARY);
                stageTiles[i].setBackground(active
                        ? UiHelper.borderedRectPx(a, UiHelper.ACCENT_DIM, UiHelper.ACCENT, 1, 8)
                        : UiHelper.borderedRectPx(a, UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, 8));
            }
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
}
