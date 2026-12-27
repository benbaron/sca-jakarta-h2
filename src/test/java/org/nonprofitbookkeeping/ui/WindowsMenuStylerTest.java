package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TableView;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.PickResult;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.nonprofitbookkeeping.model.AppPreferencesState;
import org.nonprofitbookkeeping.model.UiThemePreference;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock("ui-service-registry")
class WindowsMenuStylerTest
{
    @Test
    void rightClickMenuUsesCurrentFluentThemeEvenWhenTheSameMenuReopens()
    {
        FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            var session = MainWindow.sharedSessionState();
            var original = session.preferences();
            var table = new TableView<String>();
            table.getItems().add("Operating Checking");
            table.getFocusModel().focus(0);
            RowActions.installContextMenu(table, item -> List.of(new RowActions.Action("Review account", () -> {})));
            Stage stage = new Stage();
            try
            {
                var workspace = new VBox(table);
                workspace.getStyleClass().add("production-workspace");
                var scene = new Scene(workspace, 600, 300);
                scene.getStylesheets().add(getClass().getResource("/ui/styles.css").toExternalForm());
                stage.setScene(scene);
                stage.show();
                for (var theme : List.of(UiThemePreference.FLUENT_LIGHT, UiThemePreference.FLUENT_DARK))
                {
                    session.setPreferences(new AppPreferencesState(theme, true, true, original.defaultPrivilege()));
                    AtlantaFxThemeManager.apply(theme);
                    AtlantaFxThemeManager.styleWorkspace(workspace, theme);
                    workspace.applyCss();
                    table.getFocusModel().focus(0);
                    Event.fireEvent(table, new ContextMenuEvent(ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                            5, 5, stage.getX() + 5, stage.getY() + 5, true, new PickResult(table, 5, 5)));
                    var menu = Window.getWindows().stream().filter(ContextMenu.class::isInstance)
                            .map(ContextMenu.class::cast).filter(window -> window.getOwnerWindow() == stage)
                            .findFirst().orElseThrow();
                    try
                    {
                        var root = menu.getScene().getRoot();
                        root.applyCss();
                        assertTrue(root.getStyleClass().contains("theme-fluent"));
                        assertEquals(theme == UiThemePreference.FLUENT_DARK, root.getStyleClass().contains("theme-dark"));
                        assertEquals("Review account", menu.getItems().get(0).getText());
                        SurfaceContrastAssertions.assertReadable((Label) root.lookup(".menu-item .label"));
                    }
                    finally
                    {
                        menu.hide();
                    }
                }
            }
            finally
            {
                stage.close();
                session.setPreferences(original);
                AtlantaFxThemeManager.apply(original.themePreference());
            }
            return null;
        });
    }

    @Test
    void detachedMenusAndSubmenusUseReadableLightAndDarkPalettes()
    {
        FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            var session = MainWindow.sharedSessionState();
            var original = session.preferences();
            Menu database = new Menu("Database", null, new MenuItem("Select Database File…"));
            Menu file = new Menu("File", null, database);
            MenuBar bar = new MenuBar(file);
            WindowsMenuStyler.install(bar);
            Stage stage = new Stage();
            try
            {
                Scene scene = new Scene(new VBox(bar), 600, 300);
                scene.getStylesheets().add(getClass().getResource("/ui/styles.css").toExternalForm());
                stage.setScene(scene);
                stage.show();
                for (UiThemePreference theme : new UiThemePreference[] { UiThemePreference.LIGHT, UiThemePreference.DARK })
                {
                    session.setPreferences(new AppPreferencesState(theme, true, true, original.defaultPrivilege()));
                    file.show();
                    var node = database.getStyleableNode();
                    assertNotNull(node);
                    var root = node.getScene().getRoot();
                    root.applyCss();
                    assertEquals(theme == UiThemePreference.DARK, root.getStyleClass().contains("windows-menu-dark"));
                    Label label = (Label) node.lookup(".label");
                    assertNotNull(label);
                    assertEquals(theme == UiThemePreference.DARK ? Color.WHITE : Color.web("#1a1a1a"), label.getTextFill());
                    assertNotNull(database.getOnShown(), "Cascading submenus receive the same popup styling");
                    file.hide();
                }
            }
            finally
            {
                stage.close();
                session.setPreferences(original);
            }
            return null;
        });
    }
}
