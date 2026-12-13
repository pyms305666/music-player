package app.musicplayer.ui;

import static org.junit.jupiter.api.Assertions.*;

import javafx.scene.Group;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;

import org.junit.jupiter.api.Test;

import java.util.List;

/** 验证桌面端矢量 SVG 图标工厂能够正确构建全部图标节点。 */
class UiIconsTest {

    @Test
    void allIconFactoriesProduceFixedSizeVectorContainers() {
        List<StackPane> icons =
                List.of(
                        UiIcons.play(18),
                        UiIcons.pause(18),
                        UiIcons.previous(16),
                        UiIcons.next(16),
                        UiIcons.volumeHigh(15),
                        UiIcons.volumeLow(15),
                        UiIcons.volumeMute(15),
                        UiIcons.reload(14),
                        UiIcons.lock(13),
                        UiIcons.unlock(13),
                        UiIcons.zoomIn(14),
                        UiIcons.zoomOut(14),
                        UiIcons.expand(14),
                        UiIcons.collapse(14),
                        UiIcons.musicNote(42),
                        UiIcons.sortAscending(14),
                        UiIcons.sortDescending(14),
                        UiIcons.close(14),
                        UiIcons.waveform(14),
                        UiIcons.lyricsPicker(14));

        assertEquals(20, icons.size());
        for (StackPane box : icons) {
            assertTrue(box.isMouseTransparent());
            assertEquals(1, box.getChildren().size());
            Group group = assertInstanceOf(Group.class, box.getChildren().get(0));
            SVGPath path = assertInstanceOf(SVGPath.class, group.getChildren().get(0));
            assertNotNull(path.getContent());
            assertFalse(path.getContent().isBlank());
            assertTrue(path.getStyleClass().contains(UiIcons.STYLE_CLASS));
        }
    }

    @Test
    void allNamedSvgPathsAreNonBlank() {
        assertFalse(UiIcons.iconNames().isEmpty());
        for (String name : UiIcons.iconNames()) {
            String path = UiIcons.svgContent(name);
            assertNotNull(path, "Missing path for " + name);
            assertFalse(path.isBlank(), "Blank path for " + name);
        }
    }
}
