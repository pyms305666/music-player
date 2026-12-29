package app.musicplayer.android;

import android.content.res.ColorStateList;
import android.os.Build;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.Spinner;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import app.musicplayer.android.ui.AndroidThemeControls.DynamicGlassPanelStyle;
import app.musicplayer.util.DynamicThemeColors;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** 复用播放页的圆角玻璃材质，保留 Material 的窗口边距、列表操作、焦点与返回行为。 */
final class GlassDialogBuilder extends MaterialAlertDialogBuilder {
    final int primary;
    final int accentText;

    GlassDialogBuilder(AppCompatActivity activity) {
        super(activity, R.style.GlassDialogTheme);
        // 打开时取当前封面色。歌单页沿用进页时播放器传入的色调。
        primary = activity instanceof MainActivity main
                ? main.ambientPrimary()
                : activity.getIntent().getIntExtra(
                        PlaylistActivity.EXTRA_AMBIENT_PRIMARY, DynamicThemeColors.DEFAULT_AMBIENT_RGB);
        accentText = DynamicThemeColors.interpolateColor(
                DynamicThemeColors.deriveAccentGlow(primary), 0xFFFFFFFF, 0.44f);
        var glass = new DynamicGlassPanelStyle(activity, 22f, 0.88f, 0.96f);
        glass.updateColors(primary, DynamicThemeColors.deriveAccent(primary));
        setBackground(glass.background());
    }

    @Override
    public AlertDialog create() {
        AlertDialog dialog = super.create();
        Window window = dialog.getWindow();
        window.setDimAmount(0.44f);
        // 支持跨窗口模糊的设备只模糊弹层后面的内容，文字和触控控件始终清晰。
        // 低版本或系统禁用模糊时，较深的半透明渐变仍足以压住下面的歌词。
        if (Build.VERSION.SDK_INT >= 31) {
            var params = window.getAttributes();
            params.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            params.setBlurBehindRadius(Math.round(12f * getContext().getResources().getDisplayMetrics().density));
            window.setAttributes(params);
        }
        dialog.setOnShowListener(ignored -> {
            // 用明亮的封面色给操作按钮着色，禁用时仍清楚地区分状态。
            ColorStateList text = new ColorStateList(
                    new int[][] {{-android.R.attr.state_enabled}, {}},
                    new int[] {0x80E0EBFB, accentText});
            for (int id : new int[] {
                    AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
                Button button = dialog.getButton(id);
                if (button != null) button.setTextColor(text);
            }
        });
        return dialog;
    }

    /** 下拉项会覆盖其下方的曲名和数值，采用比对话框更实的底色，并保留原生勾选和键盘导航。 */
    static DynamicGlassPanelStyle styleDropdown(Spinner spinner, int primary) {
        var popup = new DynamicGlassPanelStyle(spinner.getContext(), 15f, 0.995f, 1.0f);
        popup.updateColors(primary, DynamicThemeColors.deriveAccent(primary));
        spinner.setPopupBackgroundDrawable(popup.background());
        return popup;
    }
}
