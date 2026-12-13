package app.musicplayer.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

/** 桌面端浮动磨砂状态提示气泡，替代顶栏长文本提示，自动淡入停留并淡出。 */
public final class ToastOverlay extends StackPane {
    private final Circle dot = new Circle(4.0);
    private final Label messageLabel = new Label();
    private final HBox pill = new HBox(8, dot, messageLabel);
    private SequentialTransition activeAnimation;

    /** 创建覆盖在主窗口之上的非阻塞浮动提示层。 */
    public ToastOverlay() {
        setPickOnBounds(false);
        setMouseTransparent(true);

        dot.getStyleClass().add("toast-dot");
        messageLabel.getStyleClass().add("toast-text");
        messageLabel.setMaxWidth(420);

        pill.getStyleClass().add("toast-pill");
        pill.setAlignment(Pos.CENTER_LEFT);
        pill.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        pill.setVisible(false);
        pill.setOpacity(0.0);

        StackPane.setAlignment(pill, Pos.BOTTOM_CENTER);
        StackPane.setMargin(pill, new Insets(0, 0, 114, 0));
        getChildren().add(pill);
    }

    /** 弹出一条状态提示，短暂停留后自动淡出；错误提示停留稍久并高亮警示状态。 */
    public void show(String message, boolean error) {
        if (message == null || message.isBlank()) {
            return;
        }
        stop();

        pill.getStyleClass().remove("toast-pill-error");
        if (error) {
            pill.getStyleClass().add("toast-pill-error");
        }
        messageLabel.setText(message);
        pill.setVisible(true);
        pill.setOpacity(0.0);
        pill.setTranslateY(10.0);

        FadeTransition fadeIn = new FadeTransition(Duration.millis(200), pill);
        fadeIn.setFromValue(0.0);
        fadeIn.setToValue(1.0);
        fadeIn.setInterpolator(Interpolator.EASE_OUT);

        TranslateTransition slideIn = new TranslateTransition(Duration.millis(200), pill);
        slideIn.setFromY(10.0);
        slideIn.setToY(0.0);
        slideIn.setInterpolator(Interpolator.EASE_OUT);

        PauseTransition hold = new PauseTransition(Duration.seconds(error ? 4.0 : 2.6));

        FadeTransition fadeOut = new FadeTransition(Duration.millis(260), pill);
        fadeOut.setFromValue(1.0);
        fadeOut.setToValue(0.0);
        fadeOut.setInterpolator(Interpolator.EASE_IN);

        TranslateTransition slideOut = new TranslateTransition(Duration.millis(260), pill);
        slideOut.setFromY(0.0);
        slideOut.setToY(-6.0);
        slideOut.setInterpolator(Interpolator.EASE_IN);

        activeAnimation =
                new SequentialTransition(
                        new ParallelTransition(fadeIn, slideIn),
                        hold,
                        new ParallelTransition(fadeOut, slideOut));
        activeAnimation.setOnFinished(
                event -> {
                    pill.setVisible(false);
                    pill.setTranslateY(0.0);
                });
        activeAnimation.play();
    }

    /** 停止当前通知动画，供应用退出时清理。 */
    public void stop() {
        if (activeAnimation != null) {
            activeAnimation.stop();
            activeAnimation = null;
        }
        pill.setVisible(false);
        pill.setOpacity(0.0);
        pill.setTranslateY(0.0);
    }
}
