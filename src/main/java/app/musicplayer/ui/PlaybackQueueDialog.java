package app.musicplayer.ui;

import app.musicplayer.model.Track;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

/** 队列行以位置区分，同一首歌在歌单出现多次时可分别移动和删除。 */
public final class PlaybackQueueDialog {
    private final ListView<Track> rows = new ListView<>();
    private final Label summary = new Label();
    private final Dialog<Void> dialog;
    private int current = -1;

    public PlaybackQueueDialog(Stage owner, IntConsumer play, BiConsumer<Integer, Integer> move,
                               IntConsumer remove, IntConsumer playNext, Runnable reset) {
        rows.getStyleClass().add("playlist-entries");
        rows.setPrefSize(460, 310);
        rows.setPlaceholder(new Label("先导入音乐，再编辑播放队列"));
        rows.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(Track track, boolean empty) {
                super.updateItem(track, empty);
                setText(empty ? null : (getIndex() == current ? "▶   " : (getIndex()+1) + "    ") + track);
                // 复用列表行时重置当前曲标记，由主题决定对应的文字颜色。
                pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("playing"),
                        !empty && getIndex() == current);
            }
        });
        var selected = rows.getSelectionModel();
        Button start = PlaybackTools.action("播放", () -> play.accept(selected.getSelectedIndex()));
        Button next = PlaybackTools.action("下一首播", () -> playNext.accept(selected.getSelectedIndex()));
        Button up = PlaybackTools.action("上移", () -> move.accept(selected.getSelectedIndex(), -1));
        Button down = PlaybackTools.action("下移", () -> move.accept(selected.getSelectedIndex(), 1));
        Button delete = PlaybackTools.action("移除", () -> remove.accept(selected.getSelectedIndex()));
        Button restore = PlaybackTools.action("恢复曲库顺序", reset);
        start.disableProperty().bind(selected.selectedIndexProperty().lessThan(0));
        up.disableProperty().bind(selected.selectedIndexProperty().lessThanOrEqualTo(0));
        Runnable update = () -> {
            int i = selected.getSelectedIndex();
            down.setDisable(i < 0 || i + 1 >= rows.getItems().size());
            delete.setDisable(i < 0 || i == current || rows.getItems().size() < 2);
            next.setDisable(i < 0 || i == current || current < 0);
        };
        selected.selectedIndexProperty().addListener(obs -> update.run());
        update.run();
        rows.setOnMouseClicked(e -> { if (e.getClickCount() == 2) start.fire(); });
        var actions = new HBox(8, start, next, up, down, delete);
        var note = new Label("“下一首播”切换到顺序模式。移除当前曲请先切歌，曲库文件保留。");
        note.getStyleClass().add("muted-label");
        dialog = PlaybackTools.dialog(owner, "播放队列", new VBox(12, summary, rows, actions, restore, note));
    }

    public void show(List<Track> queue, int index) {
        dialog.show();
        refresh(queue, index, Math.max(index, 0));
    }

    /** 播放器自动切歌时也同步标记，选中正在编辑的行。 */
    public void refresh(List<Track> queue, int index, int selected) {
        if (!dialog.isShowing()) return;
        current = index;
        rows.getSelectionModel().clearSelection();
        rows.getItems().setAll(queue);
        rows.refresh();
        if (!queue.isEmpty()) {
            int focus = Math.clamp(selected, 0, queue.size() - 1);
            rows.getSelectionModel().select(focus);
            rows.scrollTo(focus);
        }
        summary.setText(queue.size() + " 首" + (current >= 0 ? "　当前第 " + (current + 1) + " 首" : ""));
    }
}
