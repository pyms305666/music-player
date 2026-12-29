package app.musicplayer.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.SystemClock;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.session.MediaController;

import app.musicplayer.android.ui.AndroidThemeControls;
import app.musicplayer.util.DynamicThemeColors;
import app.musicplayer.util.EqualizerPresets;

/**
 * 播放工具的前台入口。一次“应用”才提交整组调音值，取消不会影响正在播放的音频。
 * 定时只向后台播放服务提交截止时间，页面关闭不影响计时。
 */
final class PlaybackTools {
    static final String TIMER = "sleepUntil";
    static final long END_OF_TRACK = -1L;
    static final int CROSSFADE = 2;

    private PlaybackTools() {}

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("playback-tools", Context.MODE_PRIVATE);
    }

    /** 保存独立手调曲线，切换预设不会改动它。五段增益均为 -10 至 +10 dB。 */
    record Settings(int preset, int[] custom, boolean normalize, int fade, int seconds) {
        static Settings read(SharedPreferences prefs) {
            int[] custom = new int[EqualizerPresets.FREQUENCIES.length];
            for (int i = 0; i < custom.length; i++) custom[i] = prefs.getInt("band" + i, 0);
            return new Settings(
                    prefs.getInt("preset", 0), custom, prefs.getBoolean("normalize", false),
                    prefs.getInt("fade", 0), prefs.getInt("seconds", 3));
        }

        int[] gains() {
            return preset == EqualizerPresets.GAINS.length ? custom : EqualizerPresets.GAINS[preset];
        }
    }

    static void showEffects(AppCompatActivity activity, MediaController player) {
        if (player == null || !player.isConnected()) {
            Toast.makeText(activity, "播放服务连接中，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }
        var prefs = preferences(activity);
        Settings current = Settings.read(prefs);
        GlassDialogBuilder builder = new GlassDialogBuilder(activity);
        LinearLayout panel = panel(activity);
        caption(panel, "五段均衡器");
        Spinner preset = selector(panel, builder.primary, EqualizerPresets.NAMES, current.preset());
        SeekBar[] bands = new SeekBar[current.custom().length];
        int customIndex = EqualizerPresets.GAINS.length;
        for (int i = 0; i < bands.length; i++) {
            final int band = i;
            int frequency = EqualizerPresets.FREQUENCIES[i];
            String hz = frequency >= 1000 ? frequency / 1000.0 + " kHz" : frequency + " Hz";
            TextView label = caption(panel, "");
            bands[i] = slider(panel, builder.primary, 20, hz, (progress, user) -> {
                int db = progress - 10;
                label.setText(hz + "     " + (db > 0 ? "+" : "") + db + " dB");
                if (!user) return;
                // 手动修改任一频段时，以整个可见预设为起点，避免另外四段跳回旧曲线。
                if (preset.getSelectedItemPosition() != customIndex) {
                    for (int j = 0; j < bands.length; j++) {
                        current.custom()[j] = bands[j].getProgress() - 10;
                    }
                    preset.setSelection(customIndex);
                }
                current.custom()[band] = db;
            });
            bands[i].setProgress(10 + current.gains()[i]);
        }
        preset.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int index, long id) {
                int[] gains = index == customIndex ? current.custom() : EqualizerPresets.GAINS[index];
                for (int i = 0; i < bands.length; i++) bands[i].setProgress(10 + gains[i]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        CheckBox normalize = new CheckBox(activity);
        normalize.setText("均衡不同歌曲的音量");
        normalize.setTextColor(activity.getColor(R.color.text_primary));
        normalize.setButtonTintList(ColorStateList.valueOf(builder.accentText));
        normalize.setChecked(current.normalize());
        panel.addView(normalize);
        caption(panel, "曲间过渡");
        Spinner fade = selector(panel, builder.primary, new String[]{"关闭", "淡入淡出", "交叉淡化"}, current.fade());
        TextView duration = caption(panel, "");
        SeekBar seconds = slider(panel, builder.primary, 7, "过渡时长", (value, user) ->
                duration.setText("过渡时长   " + (value + 1) + " 秒"));
        seconds.setProgress(current.seconds() - 1);
        caption(panel, "交叉淡化会让相邻两首歌短暂重叠。单曲循环或下一首未就绪时使用淡入淡出。");

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(panel);
        builder
                .setTitle("音效与过渡")
                .setView(scroll)
                .setPositiveButton("应用", (dialog, which) -> {
                    var edit = prefs.edit()
                            .putInt("preset", preset.getSelectedItemPosition())
                            .putBoolean("normalize", normalize.isChecked())
                            .putInt("fade", fade.getSelectedItemPosition())
                            .putInt("seconds", seconds.getProgress() + 1);
                    for (int i = 0; i < bands.length; i++) edit.putInt("band" + i, current.custom()[i]);
                    edit.apply();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    static void showSleepTimer(AppCompatActivity activity, MediaController player) {
        if (player == null || !player.isConnected()) {
            Toast.makeText(activity, "播放服务连接中，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }
        var prefs = preferences(activity);
        long deadline = prefs.getLong(TIMER, 0L);
        long left = deadline - SystemClock.elapsedRealtime();
        String status = deadline == END_OF_TRACK ? "本曲结束时暂停"
                : left > 0 ? "约 " + ((left + 59_999) / 60_000) + " 分钟后暂停" : "未开启";
        var timer = new GlassDialogBuilder(activity)
                .setTitle("睡眠定时 · " + status)
                .setItems(new String[]{"15 分钟", "30 分钟", "60 分钟", "自定义分钟数",
                        "播完当前歌曲"}, (dialog, index) -> {
                    if (index == 3) {
                        customTimer(activity, prefs);
                        return;
                    }
                    if (index == 4 && player.getCurrentMediaItem() == null) {
                        Toast.makeText(activity, "请先播放一首歌", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    long minutes = switch (index) {
                        case 0 -> 15;
                        case 1 -> 30;
                        case 2 -> 60;
                        default -> END_OF_TRACK;
                    };
                    setTimer(activity, prefs, minutes);
                })
                .setNegativeButton("返回", null);
        // 小屏设备上把取消已有定时的操作固定在底部，避免被滚动列表遮住。
        if (deadline == END_OF_TRACK || left > 0) {
            timer.setNeutralButton("关闭定时", (dialog, which) -> setTimer(activity, prefs, 0));
        }
        timer.show();
    }

    private static void customTimer(AppCompatActivity activity, SharedPreferences prefs) {
        LinearLayout panel = panel(activity);
        EditText minutes = new EditText(activity);
        minutes.setInputType(InputType.TYPE_CLASS_NUMBER);
        minutes.setHint("1–1440 分钟");
        minutes.setTextColor(activity.getColor(R.color.text_primary));
        minutes.setHintTextColor(activity.getColor(R.color.glass_secondary));
        minutes.setBackgroundResource(R.drawable.field_background);
        int inset = Math.round(12 * activity.getResources().getDisplayMetrics().density);
        minutes.setPadding(inset, inset, inset, inset);
        panel.addView(minutes);
        var dialog = new GlassDialogBuilder(activity)
                .setTitle("自定义睡眠定时")
                .setView(panel)
                .setPositiveButton("开始", null)
                .setNegativeButton("取消", null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = minutes.getText().toString().trim();
            int count = text.matches("[0-9]{1,4}") ? Integer.parseInt(text) : 0;
            if (count < 1 || count > 1440) {
                minutes.setError("请输入 1–1440 之间的整数");
                return;
            }
            setTimer(activity, prefs, count);
            dialog.dismiss();
        });
    }

    private static void setTimer(Context context, SharedPreferences prefs, long minutes) {
        long deadline = minutes > 0 ? SystemClock.elapsedRealtime() + minutes * 60_000 : minutes;
        prefs.edit().putLong(TIMER, deadline).apply();
        String status = minutes == END_OF_TRACK ? "本曲结束时暂停"
                : minutes == 0 ? "已关闭定时" : minutes + " 分钟后暂停";
        Toast.makeText(context, status, Toast.LENGTH_SHORT).show();
    }

    private static LinearLayout panel(Context context) {
        int inset = Math.round(20 * context.getResources().getDisplayMetrics().density);
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(inset, inset / 2, inset, inset / 2);
        return panel;
    }

    private static TextView caption(LinearLayout panel, String text) {
        TextView label = new TextView(panel.getContext());
        label.setTextColor(panel.getContext().getColor(R.color.text_primary));
        label.setText(text);
        label.setTextSize(14);
        panel.addView(label);
        return label;
    }

    private static Spinner selector(LinearLayout panel, int primary, String[] items, int current) {
        Spinner spinner = new Spinner(panel.getContext(), Spinner.MODE_DROPDOWN);
        GlassDialogBuilder.styleDropdown(spinner, primary);
        spinner.setMinimumHeight(Math.round(44 * panel.getResources().getDisplayMetrics().density));
        var adapter = new ArrayAdapter<>(panel.getContext(), R.layout.item_spinner, items);
        adapter.setDropDownViewResource(R.layout.item_spinner_dropdown);
        spinner.setAdapter(adapter);
        spinner.setSelection(current);
        panel.addView(spinner);
        return spinner;
    }

    /** 无论初始值是否恰好为零，都先给滑条设置可访问名称和可见数字。 */
    private static SeekBar slider(LinearLayout panel, int primary, int max, String label,
            java.util.function.BiConsumer<Integer, Boolean> update) {
        SeekBar bar = new SeekBar(panel.getContext());
        // 与播放页进度条共用渐变轨道和发光圆点，数值仍由原生 SeekBar 处理。
        new AndroidThemeControls.DynamicSeekBarStyle(bar).updateColors(
                DynamicThemeColors.deriveAccent(primary), DynamicThemeColors.deriveAccentGlow(primary));
        bar.setContentDescription(label);
        bar.setMax(max);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                update.accept(value, user);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        update.accept(0, false);
        panel.addView(bar);
        return bar;
    }
}
