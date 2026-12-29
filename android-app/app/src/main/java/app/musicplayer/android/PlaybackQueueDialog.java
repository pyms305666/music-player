package app.musicplayer.android;

import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;

import java.util.ArrayList;

/** 直接展示后台会话的真实队列。按行号操作，同一文件在独立歌单中的重复项也能单独移动。 */
final class PlaybackQueueDialog extends BaseAdapter implements Player.Listener {
    private final AppCompatActivity activity;
    private final Player player;
    private final Runnable useOrderedQueue;
    private final AlertDialog dialog;
    private final int currentColor;

    static void show(AppCompatActivity activity, Player player, Runnable useOrderedQueue) {
        var queue = new PlaybackQueueDialog(activity, player, useOrderedQueue);
        queue.dialog.show();
        queue.dialog.getListView().setSelection(player.getCurrentMediaItemIndex());
        queue.dialog.getListView().setOnItemClickListener((parent, view, index, id) -> queue.edit(index));
        player.addListener(queue);
        queue.dialog.setOnDismissListener(d -> player.removeListener(queue));
    }

    private PlaybackQueueDialog(AppCompatActivity activity, Player player, Runnable useOrderedQueue) {
        this.activity = activity;
        this.player = player;
        this.useOrderedQueue = useOrderedQueue;
        var builder = new GlassDialogBuilder(activity);
        currentColor = builder.accentText;
        dialog = builder
                .setTitle("播放队列 · " + getCount())
                .setAdapter(this, null)
                .setPositiveButton("完成", null)
                .create();
    }

    @Override public int getCount() { return player.getMediaItemCount(); }
    @Override public MediaItem getItem(int position) { return player.getMediaItemAt(position); }
    @Override public long getItemId(int position) { return position; }

    @Override
    public View getView(int index, View recycled, ViewGroup parent) {
        View row = recycled == null
                ? activity.getLayoutInflater().inflate(android.R.layout.simple_list_item_2, parent, false)
                : recycled;
        boolean current = index == player.getCurrentMediaItemIndex();
        var metadata = getItem(index).mediaMetadata;
        TextView title = row.findViewById(android.R.id.text1);
        TextView artist = row.findViewById(android.R.id.text2);
        title.setSingleLine();
        title.setText((current ? "当前  " : (index + 1) + "  ") + metadata.title);
        title.setTextColor(current ? currentColor : activity.getColor(R.color.text_primary));
        artist.setSingleLine();
        artist.setText(metadata.artist);
        artist.setTextColor(activity.getColor(R.color.glass_secondary));
        return row;
    }

    @Override
    public void onTimelineChanged(Timeline timeline, int reason) {
        if (timeline.isEmpty()) dialog.dismiss();
        else {
            dialog.setTitle("播放队列 · " + getCount());
            notifyDataSetChanged();
        }
    }

    @Override
    public void onMediaItemTransition(MediaItem item, int reason) {
        notifyDataSetChanged();
    }

    /** 原地调整 Media3 队列，不重新 prepare 整个列表，保留当前项进度及暂停状态。 */
    private void edit(int index) {
        MediaItem selected = getItem(index);
        var options = new ArrayList<String>();
        options.add("立即播放");
        if (index != player.getCurrentMediaItemIndex()) options.add("下一首播放（顺序）");
        if (index > 0) options.add("上移");
        if (index + 1 < getCount()) options.add("下移");
        options.add("从队列移除");
        new GlassDialogBuilder(activity)
                .setTitle(selected.mediaMetadata.title)
                .setItems(options.toArray(new String[0]), (d, which) -> {
                    if (index >= getCount() || !selected.equals(getItem(index))) return;
                    switch (options.get(which)) {
                        case "立即播放" -> {
                            player.seekToDefaultPosition(index);
                            if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
                            player.play();
                            dialog.dismiss();
                        }
                        case "下一首播放（顺序）" -> {
                            int current = player.getCurrentMediaItemIndex();
                            if (index == current) return;
                            useOrderedQueue.run();
                            // 从当前曲之前移过来时，当前曲本身会向前移一位。
                            player.moveMediaItem(index, index < current ? current : current + 1);
                        }
                        case "上移" -> player.moveMediaItem(index, index - 1);
                        case "下移" -> player.moveMediaItem(index, index + 1);
                        case "从队列移除" -> remove(player, index);
                    }
                })
                .show();
    }

    /** 删除当前末项时先回绕到首项，避免剩余队列落入播放结束状态。 */
    static void remove(Player player, int index) {
        if (player.getMediaItemCount() == 1) {
            player.pause();
            player.clearMediaItems();
            return;
        }
        if (index == player.getCurrentMediaItemIndex() && index == player.getMediaItemCount() - 1) {
            player.seekToDefaultPosition(0);
        }
        player.removeMediaItem(index);
    }
}
