package app.musicplayer.android.ui;

import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import app.musicplayer.android.R;
import app.musicplayer.android.data.TrackEntry;
import app.musicplayer.util.DynamicThemeColors;

import java.util.Locale;

/** 曲库行和播放页共用文件格式标签。容器扩展名无法证明内部编码，M4A 等只显示容器名。 */
public record AudioFormatBadge(String label, boolean accented) {
    public static AudioFormatBadge of(TrackEntry entry) {
        String name = entry.fileName();
        if (name == null || name.isBlank()) name = entry.track().path().getFileName().toString();
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toUpperCase(Locale.ROOT);
        return switch (ext) {
            case "FLAC", "WAV", "APE", "AIFF", "AIF", "ALAC" -> new AudioFormatBadge(ext, true);
            case "MP3", "M4A", "AAC", "OGG", "OPUS", "WMA", "MP4", "WEBM", "MKA" ->
                    new AudioFormatBadge(ext, false);
            default -> new AudioFormatBadge("", false);
        };
    }

    /** 将颜色样式与格式文字分开，切换封面配色时不会把格式改成其他编码。 */
    public void bind(TextView view, int accent) {
        view.setVisibility(label.isEmpty() ? View.GONE : View.VISIBLE);
        if (label.isEmpty()) return;
        view.setText(label);
        if (accented) {
            var background = new GradientDrawable();
            background.setCornerRadius(4f * view.getResources().getDisplayMetrics().density);
            background.setColor(DynamicThemeColors.withAlpha(accent, 0.16f));
            view.setBackground(background);
            view.setTextColor(accent);
        } else {
            view.setBackgroundResource(R.drawable.badge_std_background);
            view.setTextColor(ContextCompat.getColor(view.getContext(), R.color.badge_std_text));
        }
    }
}
