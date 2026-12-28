package org.nonprofitbookkeeping.ui;

import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import java.util.List;
import java.util.function.Function;

/** The same record-scoped actions are available from the row and the visible menu button. */
final class RowActions
{
    record Action(String label, Runnable command) { }

    private RowActions() { }

    static <T> MenuButton install(TableView<T> table, Function<T, List<Action>> actions)
    {
        var button = new MenuButton("Row actions");
        WindowsMenuStyler.install(button);
        button.setAccessibleText("Actions for the selected row");
        button.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        button.setOnShowing(event ->
        {
            var entries = items(table, table.getSelectionModel().getSelectedItem(), actions);
            if (entries.isEmpty())
            {
                var unavailable = new MenuItem("No actions available for this row");
                unavailable.setDisable(true);
                entries = List.of(unavailable);
            }
            button.getItems().setAll(entries);
        });
        button.sceneProperty().addListener((observable, previous, current) -> { if (current == null) button.hide(); });
        installContextMenu(table, actions);
        return button;
    }

    static <T> void installContextMenu(TableView<T> table, Function<T, List<Action>> actions)
    {
        var menu = new ContextMenu();
        table.sceneProperty().addListener((observable, previous, current) -> { if (current == null) menu.hide(); });
        table.addEventFilter(MouseEvent.MOUSE_PRESSED, event ->
        {
            if (secondaryRowEvent(table, event)) event.consume();
        });
        table.addEventFilter(MouseEvent.MOUSE_RELEASED, event ->
        {
            if (secondaryRowEvent(table, event)) event.consume();
        });
        table.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, event ->
        {
            Node hit = event.getPickResult().getIntersectedNode();
            if (inTextEditor(hit) || inTextEditor(event.getTarget() instanceof Node node ? node : null)) return;
            T target = event.isKeyboardTrigger() ? table.getFocusModel().getFocusedItem() : rowItem(table, hit);
            var entries = items(table, target, actions);
            menu.hide();
            if (entries.isEmpty()) return;
            WindowsMenuStyler.apply(menu);
            menu.getItems().setAll(entries);
            if (event.isKeyboardTrigger()) menu.show(table, Side.TOP, 0, 0);
            else menu.show(table, event.getScreenX(), event.getScreenY());
            event.consume();
        });
    }

    private static <T> List<MenuItem> items(TableView<T> table, T target, Function<T, List<Action>> actions)
    {
        if (target == null || table.isDisabled()) return List.of();
        var scope = CoaJsonReviewPane.Scope.current();
        return actions.apply(target).stream().map(action ->
        {
            var item = new MenuItem(action.label());
            item.setOnAction(event ->
            {
                boolean retained = table.getItems().stream().anyMatch(value -> value == target);
                if (table.getScene() != null && !table.isDisabled() && retained && scope.currentScope())
                {
                    actions.apply(target).stream().filter(current -> current.label().equals(action.label()))
                            .findFirst().ifPresent(current -> current.command().run());
                }
            });
            return item;
        }).toList();
    }

    @SuppressWarnings("unchecked")
    private static <T> T rowItem(TableView<T> table, Node node)
    {
        var row = rowAt(table, node);
        return row == null || row.isEmpty() ? null : (T) row.getItem();
    }

    private static TableRow<?> rowAt(TableView<?> table, Node node)
    {
        for (Node current = node; current != null && current != table; current = current.getParent())
        {
            if (current instanceof TableRow<?> row && row.getTableView() == table) return row;
        }
        return null;
    }

    private static boolean secondaryRowEvent(TableView<?> table, MouseEvent event)
    {
        if (event.getButton() != MouseButton.SECONDARY) return false;
        Node hit = event.getPickResult().getIntersectedNode();
        return rowAt(table, hit) != null && !inTextEditor(hit);
    }

    private static boolean inTextEditor(Node node)
    {
        for (Node current = node; current != null; current = current.getParent())
        {
            if (current instanceof TextInputControl) return true;
        }
        return false;
    }

    static Action copy(String label, Object value)
    {
        return new Action(label, () ->
        {
            var content = new ClipboardContent();
            content.putString(String.valueOf(value));
            Clipboard.getSystemClipboard().setContent(content);
        });
    }

    static List<Action> journal(Long transactionId)
    {
        if (transactionId == null) return List.of();
        return List.of(new Action("Open Journal Entry", () ->
                DrillThroughCoordinator.openTransactionEditorWithContext("Edit transaction Txn #" + transactionId)),
                copy("Copy Transaction #", transactionId));
    }

    static boolean hasText(String value)
    {
        return value != null && !value.isBlank();
    }
}
