package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.PickResult;
import javafx.scene.robot.Robot;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextualWorkspaceActionsTest
{
    @Test
    void pointerKeyboardAndVisibleActionsUseTheirExactRowAndPreserveSelection()
    {
        FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            var stage = new Stage();
            try
            {
                var opened = new ArrayList<String>();
                var table = new TableView<String>();
                var column = new TableColumn<String, String>("Record");
                column.setCellValueFactory(v -> new ReadOnlyStringWrapper(v.getValue()));
                table.getColumns().add(column);
                table.getItems().setAll("First", "Second", "Third");
                table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
                var actions = RowActions.install(table, item -> List.of(new RowActions.Action("Open Record", () -> opened.add(item))));
                stage.setScene(new Scene(new VBox(table, actions), 420, 360));
                stage.show();
                table.applyCss();
                table.layout();
                table.getSelectionModel().selectIndices(0, 2);

                TableRow<?> second = table.lookupAll(".table-row-cell").stream().map(TableRow.class::cast)
                        .filter(row -> "Second".equals(row.getItem())).findFirst().orElseThrow();
                requestMenu(second, false);
                var menu = shownMenu();
                menu.getItems().get(0).fire();
                menu.hide();
                assertEquals(List.of("Second"), opened);
                assertEquals(List.of(0, 2), table.getSelectionModel().getSelectedIndices());

                TableRow<?> empty = table.lookupAll(".table-row-cell").stream().map(TableRow.class::cast)
                        .filter(TableRow::isEmpty).findFirst().orElseThrow();
                requestMenu(empty, false);
                assertFalse(Window.getWindows().stream().anyMatch(window -> window instanceof ContextMenu && window.isShowing()));

                table.getFocusModel().focus(0);
                requestMenu(table, true);
                menu = shownMenu();
                menu.getItems().get(0).fire();
                menu.hide();
                assertEquals(List.of("Second", "First"), opened);

                actions.show();
                actions.getItems().get(0).fire();
                actions.hide();
                assertEquals(List.of("Second", "First", "Third"), opened);

                requestMenu(second, false);
                menu = shownMenu();
                table.getItems().remove("Second");
                menu.getItems().get(0).fire();
                menu.hide();
                assertEquals(List.of("Second", "First", "Third"), opened);
            }
            finally
            {
                stage.close();
            }
            return null;
        });
    }

    @Test
    void secondaryMouseGestureOpensTheHoveredRowWithoutSelectingIt() throws InterruptedException
    {
        var opened = new ArrayList<String>();
        var stage = FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            var window = new Stage();
            var table = new TableView<String>();
            var column = new TableColumn<String, String>("Record");
            column.setCellValueFactory(v -> new ReadOnlyStringWrapper(v.getValue()));
            table.getColumns().add(column);
            table.getItems().setAll("Selected", "Clicked");
            table.getSelectionModel().selectFirst();
            RowActions.installContextMenu(table,
                    item -> List.of(new RowActions.Action("Open Record", () -> opened.add(item))));
            window.setScene(new Scene(table, 420, 280));
            window.show();
            return window;
        });
        try
        {
            FxTestSupport.onFx(() ->
            {
                var table = (TableView<?>) stage.getScene().getRoot();
                table.applyCss();
                table.layout();
                var row = table.lookupAll(".table-row-cell").stream().map(TableRow.class::cast)
                        .filter(candidate -> "Clicked".equals(candidate.getItem())).findFirst().orElseThrow();
                var bounds = row.localToScreen(row.getBoundsInLocal());
                var mouse = new Robot();
                mouse.mouseMove(bounds.getMinX() + 20, bounds.getCenterY());
                mouse.mouseClick(MouseButton.SECONDARY);
                return null;
            });
            for (int attempt = 0; attempt < 100; attempt++)
            {
                if (FxTestSupport.onFx(() -> Window.getWindows().stream()
                        .anyMatch(window -> window instanceof ContextMenu && window.isShowing()))) break;
                Thread.sleep(25);
            }
            FxTestSupport.onFx(() ->
            {
                var menu = shownMenu();
                menu.getItems().get(0).fire();
                menu.hide();
                assertEquals(List.of("Clicked"), opened);
                var table = (TableView<?>) stage.getScene().getRoot();
                assertEquals("Selected", table.getSelectionModel().getSelectedItem());
                return null;
            });
        }
        finally
        {
            FxTestSupport.onFx(() -> { stage.close(); return null; });
        }
    }

    @Test
    void explicitHelpRemainsAvailableWhenTheCommandIsDisabledAndUsesItsCurrentExplanation()
    {
        FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            var stage = new Stage();
            try
            {
                var command = new Button("Delete Company…");
                command.setDisable(true);
                ControlHelp.tip(command, "Select a company.");
                var pair = ControlHelp.withButton(command, "deleting a company");
                stage.setScene(new Scene(pair, 420, 100));
                stage.show();
                var help = (Button) pair.getChildren().get(1);
                ControlHelp.tip(command, "Administrator access is required.");
                assertFalse(help.isDisabled());
                assertTrue(help.isFocusTraversable());
                assertEquals("Administrator access is required.", help.getTooltip().getText());
                help.fire();
                var popup = Window.getWindows().stream().filter(Tooltip.class::isInstance).map(Tooltip.class::cast)
                        .filter(Window::isShowing).findFirst().orElseThrow();
                assertEquals("Administrator access is required.", popup.getText());
                popup.hide();
            }
            finally
            {
                stage.close();
            }
            return null;
        });
    }

    private static void requestMenu(javafx.scene.Node node, boolean keyboard)
    {
        var bounds = node.localToScreen(node.getBoundsInLocal());
        Event.fireEvent(node, new ContextMenuEvent(ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                1, 1, bounds.getMinX() + 1, bounds.getMinY() + 1, keyboard, new PickResult(node, 1, 1)));
    }

    private static ContextMenu shownMenu()
    {
        return Window.getWindows().stream().filter(ContextMenu.class::isInstance).map(ContextMenu.class::cast)
                .filter(Window::isShowing).findFirst().orElseThrow();
    }
}
