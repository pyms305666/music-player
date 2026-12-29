package app.musicplayer.ui;

import app.musicplayer.model.Track;
import app.musicplayer.playback.DesktopSound;
import app.musicplayer.playback.TrackDetails;
import app.musicplayer.util.EqualizerPresets;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.IntConsumer;

/** 播放工具只负责显示和收集用户选择，所有功能均操作主播放器。 */
public final class PlaybackTools {
    private PlaybackTools() {}

    static Dialog<Void> dialog(Stage owner, String title, Region body) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(title);
        DialogPane pane = dialog.getDialogPane();
        pane.getStyleClass().addAll("playlist-root", "playlist-dialog", "playback-tools");
        pane.getStylesheets().addAll(PlaybackTools.class.getResource("/styles.css").toExternalForm(),
                PlaybackTools.class.getResource("/styles-playlists.css").toExternalForm());
        ButtonType done = new ButtonType("完成", ButtonBar.ButtonData.CANCEL_CLOSE);
        pane.getButtonTypes().add(done);
        pane.lookupButton(done).getStyleClass().add("glass-action");
        pane.setContent(body);
        body.setPadding(new Insets(6, 8, 8, 8));
        return dialog;
    }

    static Button action(String text, Runnable handler) {
        Button button = new Button(text);
        button.setOnAction(e -> handler.run());
        return button;
    }

    /** 拖动任一频段即转为自定义，选择预设时一次性更新全组滑块，不触发反向写入。 */
    public static void sound(Stage owner, DesktopSound sound) {
        ComboBox<String> presets = new ComboBox<>();
        presets.getItems().addAll(EqualizerPresets.NAMES);
        presets.getSelectionModel().select(sound.preset());
        presets.setId("eq-presets");
        HBox bands = new HBox(22);
        bands.setAlignment(Pos.CENTER);
        bands.getStyleClass().add("glass-card");
        int[] values = sound.gains();
        Slider[] sliders = new Slider[values.length];
        boolean[] applying = {false};
        for (int i = 0; i < values.length; i++) {
            int index = i;
            Slider slider = new Slider(-10, 10, values[i]);
            sliders[i] = slider;
            slider.setOrientation(Orientation.VERTICAL);
            slider.setPrefHeight(130);
            int hz = EqualizerPresets.FREQUENCIES[i];
            String frequency = hz < 1000 ? hz + " Hz" : (hz / 1000.0) + " kHz";
            slider.setAccessibleText(frequency);
            Label gain = new Label();
            gain.textProperty().bind(slider.valueProperty().asString("%+.0f dB"));
            slider.valueProperty().addListener((obs, old, value) -> {
                if (applying[0]) return;
                values[index] = (int) Math.round(value.doubleValue());
                applying[0] = true;
                presets.getSelectionModel().selectLast();
                applying[0] = false;
                sound.equalize(presets.getSelectionModel().getSelectedIndex(), values);
            });
            VBox column = new VBox(10, gain, slider, new Label(frequency));
            column.setAlignment(Pos.CENTER);
            column.setPrefWidth(60);
            bands.getChildren().add(column);
        }
        presets.setOnAction(event -> {
            if (applying[0]) return;
            sound.equalize(presets.getSelectionModel().getSelectedIndex(), null);
            int[] selected = sound.gains();
            applying[0] = true;
            for (int i = 0; i < selected.length; i++) sliders[i].setValue(values[i] = selected[i]);
            applying[0] = false;
        });
        CheckBox level = new CheckBox("音量均衡 · 降低较响歌曲的音量");
        level.setSelected(sound.leveling());
        ComboBox<DesktopSound.TransitionMode> transitions = new ComboBox<>();
        transitions.getItems().addAll(DesktopSound.TransitionMode.values());
        transitions.setValue(sound.mode());
        ComboBox<Integer> seconds = new ComboBox<>();
        seconds.getItems().addAll(1, 2, 3, 4, 5, 6, 7, 8);
        seconds.setValue(sound.seconds());
        Runnable update = () -> {
            seconds.setDisable(transitions.getValue() == DesktopSound.TransitionMode.OFF);
            sound.configure(level.isSelected(), transitions.getValue(), seconds.getValue());
        };
        seconds.setDisable(sound.mode() == DesktopSound.TransitionMode.OFF);
        level.setOnAction(e -> update.run());
        transitions.setOnAction(e -> update.run());
        seconds.setOnAction(e -> update.run());
        HBox eq = new HBox(16, new Label("五段均衡器"), presets);
        HBox mix = new HBox(12, new Label("曲间过渡"), transitions, seconds, new Label("秒"));
        eq.setAlignment(Pos.CENTER_LEFT);
        mix.setAlignment(Pos.CENTER_LEFT);
        dialog(owner, "音效与过渡", new VBox(18, eq, bands, new Separator(), level, mix)).show();
    }

    public static void timer(Stage owner, DesktopSound sound, Runnable pause) {
        Label current = new Label("当前设置　" + sound.sleepStatus());
        HBox quick = new HBox(8);
        HBox manual = new HBox(8);
        HBox other = new HBox(8);
        var dialog = dialog(owner, "睡眠定时", new VBox(16, current, quick, manual, other));
        IntConsumer choose = minutes -> {
            sound.setSleep(minutes, pause);
            dialog.close();
        };
        for (int time : new int[]{15, 30, 60}) {
            quick.getChildren().add(action(time + " 分钟", () -> choose.accept(time)));
        }
        TextField minutes = new TextField("45");
        minutes.setAccessibleText("定时分钟数，1 至 1440");
        minutes.setPrefWidth(95);
        manual.getChildren().addAll(minutes, action("分钟后停止", () -> {
            String input = minutes.getText().trim();
            int value = input.matches("[0-9]{1,4}") ? Integer.parseInt(input) : 0;
            if (value >= 1 && value <= 1440) {
                choose.accept(value);
            } else current.setText("请输入 1 至 1440 分钟");
        }));
        other.getChildren().addAll(action("本曲结束后停止", () -> choose.accept(-1)),
                action("取消定时", () -> choose.accept(0)));
        dialog.show();
    }

    /** 校准按钮即时生效，选中歌曲始终是打开对话框时的歌曲。 */
    public static void syncLyrics(Stage owner, Track track, int delay, IntConsumer onChange) {
        Label value = new Label();
        HBox controls = new HBox(8);
        int[] current = {delay};
        Runnable refresh = () -> value.setText(current[0] == 0 ? "与歌词文件同步" :
                "%s %.1f 秒".formatted(current[0] < 0 ? "提前" : "延后", Math.abs(current[0]) / 1000.0));
        refresh.run();
        for (int delta : new int[]{-500, -100, 0, 100, 500}) {
            String name = delta == 0 ? "重置" : "%+.1f 秒".formatted(delta / 1000.0);
            controls.getChildren().add(action(name, () -> {
                current[0] = delta == 0 ? 0 : current[0] + delta;
                onChange.accept(current[0]);
                refresh.run();
            }));
        }
        Label title = new Label(track.toString());
        title.setMaxWidth(430);
        dialog(owner, "歌词校准", new VBox(14, title, value, controls)).show();
    }

    /** 只在打开详情时读取文件头，避免扫描整个曲库。 */
    public static void details(Stage owner, Track track, double seconds, Executor io) {
        Label name = new Label(track.toString());
        name.setWrapText(true);
        name.setMaxWidth(420);
        GridPane rows = new GridPane(20, 10);
        // 后台读取完成前就确定两列宽度，避免系统按一行“正在读取”锁定对话框尺寸。
        rows.setPrefWidth(440);
        rows.getColumnConstraints().addAll(new ColumnConstraints(70), new ColumnConstraints(350));
        rows.add(new Label("正在读取音频信息…"), 0, 0, 2, 1);
        var dialog = dialog(owner, "歌曲详情", new VBox(16, name, rows));
        dialog.show();
        CompletableFuture.supplyAsync(() -> TrackDetails.read(track.path(), seconds), io)
                .whenComplete((fields, error) -> Platform.runLater(() -> {
                    if (!dialog.isShowing()) return;
                    rows.getChildren().clear();
                    if (error != null) {
                        rows.add(new Label("读取失败，请检查音频文件是否可用"), 0, 0, 2, 1);
                        return;
                    }
                    fields.forEach((key, text) -> {
                        Label label = new Label(key);
                        label.getStyleClass().add("muted-label");
                        Label value = new Label(text);
                        value.setMaxWidth(350);
                        value.setWrapText(true);
                        if ("路径".equals(key)) {
                            // 长路径常常没有空格，用 Text 按实际可用宽度换行，避免 Label 截断文件名。
                            var path = new javafx.scene.text.Text(text);
                            path.setWrappingWidth(350);
                            path.fillProperty().bind(value.textFillProperty());
                            value.setText(null);
                            value.setGraphic(path);
                            MenuItem copy = new MenuItem("复制路径");
                            copy.setOnAction(e -> {
                                var content = new javafx.scene.input.ClipboardContent();
                                content.putString(text);
                                javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
                            });
                            value.setContextMenu(new ContextMenu(copy));
                        }
                        rows.addRow(rows.getRowCount(), label, value);
                    });
                    dialog.getDialogPane().getScene().getWindow().sizeToScene();
                }));
    }

    /** 独立置顶窗口复用主控制栏的数据和命令，关闭时恢复主窗口，绝不创建第二个音频会话。 */
    public static void mini(Stage main, PlaybackControls controls, Runnable previous, Runnable next) {
        Stage mini = new Stage();
        mini.setTitle("ZA音乐 · 迷你播放");
        mini.getIcons().setAll(main.getIcons());
        mini.setAlwaysOnTop(true);
        Label title = new Label();
        title.textProperty().bind(controls.trackCaption());
        title.getStyleClass().add("mini-caption");
        title.setMaxWidth(345);
        Label clock = new Label();
        clock.textProperty().bind(controls.timeLabel().textProperty());
        clock.getStyleClass().add("muted-label");
        Button play = action("", controls.playPauseButton()::fire);
        play.getStyleClass().add("glass-action");
        play.textProperty().bind(javafx.beans.binding.Bindings.when(controls.playingProperty())
                .then("暂停").otherwise("播放"));
        Slider volume = new Slider(0, 1, controls.volumeSlider().getValue());
        volume.setPrefWidth(92);
        volume.setAccessibleText("音量");
        volume.valueProperty().bindBidirectional(controls.volumeSlider().valueProperty());
        HBox buttons = new HBox(8, action("上一首", previous), play, action("下一首", next), volume);
        buttons.setAlignment(Pos.CENTER_LEFT);
        HBox footer = new HBox(20, clock, action("返回主窗口", mini::close));
        footer.setAlignment(Pos.CENTER_LEFT);
        VBox root = new VBox(10, title, buttons, footer);
        root.getStyleClass().addAll("playlist-root", "playback-tools", "mini-player");
        root.setPadding(new Insets(14, 18, 14, 18));
        Scene scene = new Scene(root);
        scene.getStylesheets().add(PlaybackTools.class.getResource("/styles-playlists.css").toExternalForm());
        mini.setScene(scene);
        mini.setResizable(false);
        mini.setOnHidden(e -> {
            volume.valueProperty().unbindBidirectional(controls.volumeSlider().valueProperty());
            main.show();
            main.toFront();
        });
        mini.show();
        main.hide();
    }
}
