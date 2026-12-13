package app.musicplayer.android.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import app.musicplayer.android.R;
import app.musicplayer.android.data.TrackEntry;
import app.musicplayer.util.DynamicThemeColors;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Android 本地歌曲 RecyclerView 适配器。基于 TrackRow 差异刷新，支持当前播放行渐变底、音浪律动与封面同色主题高亮。 */
public final class TrackAdapter extends ListAdapter<TrackRow, TrackAdapter.Holder> {
    private final Consumer<TrackEntry> onClick;
    private final Set<Holder> activeHolders = Collections.newSetFromMap(new WeakHashMap<>());
    private String selectedKey;
    private String playingKey;
    private boolean playing;
    private int accentStart = DynamicThemeColors.DEFAULT_AMBIENT_RGB;
    private int accentEnd = DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB;
    private float audioEnergy;

    private static final DiffUtil.ItemCallback<TrackRow> DIFF =
            new DiffUtil.ItemCallback<>() {
                /** 比较列表行的稳定身份，决定是否代表同一歌曲。 */
                @Override
                public boolean areItemsTheSame(@NonNull TrackRow old, @NonNull TrackRow next) {
                    return old.key().equals(next.key());
                }

                /** 比较不可变显示内容，决定列表行是否需要重绘。 */
                @Override
                public boolean areContentsTheSame(@NonNull TrackRow old, @NonNull TrackRow next) {
                    return Objects.equals(old.title(), next.title())
                            && Objects.equals(old.artist(), next.artist())
                            && Objects.equals(old.fileName(), next.fileName());
                }
            };

    /** 初始化本类型的状态和依赖；生命周期与资源归属见类型说明。 */
    public TrackAdapter(Consumer<TrackEntry> onClick) {
        super(DIFF);
        this.onClick = onClick;
    }

    /** 提交后台工作并返回结果句柄，完成或失败由句柄通知调用者。 */
    public void submit(List<TrackRow> values, Runnable committed) {
        submitList(values, committed);
    }

    /** 返回当前选择的歌曲或任务，没有选择时返回空值。 */
    public TrackEntry selected() {
        return getCurrentList().stream()
                .filter(row -> Objects.equals(row.key(), selectedKey))
                .map(TrackRow::entry)
                .findFirst()
                .orElse(null);
    }

    /** 更新当前正在播放的歌曲键，原地刷新可见行高亮与音浪。 */
    public void setPlayingTrackKey(@Nullable String key) {
        if (Objects.equals(playingKey, key)) {
            return;
        }
        playingKey = key;
        refreshVisibleHolders();
    }

    /** 同步当前播放状态到所有可见行的三柱音浪动画。 */
    public void setPlaying(boolean playing) {
        if (this.playing == playing) {
            return;
        }
        this.playing = playing;
        if (!playing) {
            this.audioEnergy = 0f;
        }
        refreshVisibleHolders();
    }

    /** 同步封面派生主题色到当前播放行渐变、高亮竖条、音浪与无损角标。 */
    public void setAccentColors(int startColor, int endColor) {
        if (this.accentStart == startColor && this.accentEnd == endColor) {
            return;
        }
        this.accentStart = startColor;
        this.accentEnd = endColor;
        refreshVisibleHolders();
    }

    /** 更新实时低中频能量以调节正在播放行的三柱音浪幅度。 */
    public void setAudioEnergy(float energy) {
        this.audioEnergy = Float.isFinite(energy) ? Math.max(0f, Math.min(1f, energy)) : 0f;
        for (Holder holder : activeHolders) {
            if (holder.boundRow != null && Objects.equals(holder.boundRow.key(), playingKey)) {
                holder.equalizer.setEnergy(this.audioEnergy);
            }
        }
    }

    /** 创建并缓存歌曲行控件，供 RecyclerView 重复使用。 */
    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(
                LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_track, parent, false));
    }

    /** 将当前歌曲快照绑定到复用行，并更新点击目标及主题高亮。 */
    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        TrackRow row = getItem(position);
        holder.boundRow = row;
        activeHolders.add(holder);

        holder.title.setText(row.title());
        Context context = holder.itemView.getContext();
        holder.subtitle.setText(
                context.getString(R.string.track_subtitle, row.artist(), row.fileName()));

        String fileName = row.fileName();
        String lower = fileName != null ? fileName.toLowerCase(Locale.ROOT) : "";
        holder.lossless =
                lower.endsWith(".flac")
                        || lower.endsWith(".wav")
                        || lower.endsWith(".ape")
                        || lower.endsWith(".aiff")
                        || lower.endsWith(".aif")
                        || lower.endsWith(".alac");
        holder.standard =
                !holder.lossless
                        && (lower.endsWith(".mp3")
                                || lower.endsWith(".m4a")
                                || lower.endsWith(".aac")
                                || lower.endsWith(".ogg"));

        applyRowTheme(holder);

        holder.itemView.setOnClickListener(
                view -> {
                    int next = holder.getBindingAdapterPosition();
                    if (next == RecyclerView.NO_POSITION) return;
                    selectedKey = getItem(next).key();
                    refreshVisibleHolders();
                    onClick.accept(getItem(next).entry());
                });
    }

    @Override
    public void onViewRecycled(@NonNull Holder holder) {
        holder.equalizer.stop();
        holder.boundRow = null;
        super.onViewRecycled(holder);
    }

    private void refreshVisibleHolders() {
        for (Holder holder : activeHolders) {
            if (holder.boundRow != null) {
                applyRowTheme(holder);
            }
        }
    }

    private void applyRowTheme(Holder holder) {
        TrackRow row = holder.boundRow;
        if (row == null) {
            return;
        }
        Context context = holder.itemView.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        boolean isPlayingRow = Objects.equals(row.key(), playingKey);
        boolean isSelected = Objects.equals(row.key(), selectedKey);

        if (holder.lossless) {
            holder.itemBadge.setText("FLAC");
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setShape(GradientDrawable.RECTANGLE);
            badgeBg.setCornerRadius(4f * density);
            badgeBg.setColor(DynamicThemeColors.withAlpha(accentEnd, 0.16f));
            holder.itemBadge.setBackground(badgeBg);
            holder.itemBadge.setTextColor(accentEnd);
            holder.itemBadge.setVisibility(View.VISIBLE);
        } else if (holder.standard) {
            holder.itemBadge.setText("MP3");
            holder.itemBadge.setBackgroundResource(R.drawable.badge_std_background);
            holder.itemBadge.setTextColor(ContextCompat.getColor(context, R.color.badge_std_text));
            holder.itemBadge.setVisibility(View.VISIBLE);
        } else {
            holder.itemBadge.setVisibility(View.GONE);
        }

        if (isPlayingRow) {
            GradientDrawable bg =
                    new GradientDrawable(
                            GradientDrawable.Orientation.LEFT_RIGHT,
                            new int[] {
                                DynamicThemeColors.withAlpha(accentStart, 0.18f),
                                DynamicThemeColors.withAlpha(accentEnd, 0.06f)
                            });
            bg.setCornerRadius(8f * density);
            if (isSelected) {
                bg.setStroke(Math.max(1, Math.round(density)), DynamicThemeColors.withAlpha(accentStart, 0.55f));
            }
            holder.itemView.setBackground(bg);

            GradientDrawable barBg = new GradientDrawable();
            barBg.setShape(GradientDrawable.RECTANGLE);
            barBg.setCornerRadius(2f * density);
            barBg.setColor(accentStart);
            holder.accentBar.setBackground(barBg);
            holder.accentBar.setVisibility(View.VISIBLE);

            holder.equalizer.setVisibility(View.VISIBLE);
            holder.equalizer.setAccentColor(accentEnd);
            holder.equalizer.setEnergy(audioEnergy);
            holder.equalizer.setPlaying(playing);

            holder.title.setTextColor(Color.WHITE);
            holder.title.setTypeface(null, Typeface.BOLD);
        } else {
            holder.accentBar.setVisibility(View.GONE);
            holder.equalizer.setPlaying(false);
            holder.equalizer.setVisibility(View.GONE);

            holder.title.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            holder.title.setTypeface(null, Typeface.NORMAL);

            if (isSelected) {
                GradientDrawable selectedBg = new GradientDrawable();
                selectedBg.setShape(GradientDrawable.RECTANGLE);
                selectedBg.setCornerRadius(8f * density);
                selectedBg.setColor(DynamicThemeColors.withAlpha(accentStart, 0.12f));
                selectedBg.setStroke(
                        Math.max(1, Math.round(density)),
                        DynamicThemeColors.withAlpha(accentStart, 0.45f));
                holder.itemView.setBackground(selectedBg);
            } else {
                holder.itemView.setBackgroundResource(R.drawable.track_item_background);
            }
        }
    }

    /** 缓存单行控件与点击目标。 */
    static final class Holder extends RecyclerView.ViewHolder {
        final View accentBar;
        final MiniEqualizerView equalizer;
        final TextView title;
        final TextView subtitle;
        final TextView itemBadge;
        TrackRow boundRow;
        boolean lossless;
        boolean standard;

        /** 初始化本类型的状态和依赖；生命周期与资源归属见类型说明。 */
        Holder(View view) {
            super(view);
            accentBar = view.findViewById(R.id.itemAccentBar);
            equalizer = view.findViewById(R.id.itemEqualizer);
            title = view.findViewById(R.id.itemTitle);
            subtitle = view.findViewById(R.id.itemSubtitle);
            itemBadge = view.findViewById(R.id.itemBadge);
        }
    }
}
