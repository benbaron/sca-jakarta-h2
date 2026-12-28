package org.nonprofitbookkeeping.ui;

import javafx.scene.Node;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PopupControl;

/** Shares the workspace palette with detached menus and submenus. */
final class WindowsMenuStyler
{
    private static final String WORKSPACE_CSS = WindowsMenuStyler.class.getResource("/ui/styles.css").toExternalForm();

    private WindowsMenuStyler()
    {
    }

    static void install(MenuBar menuBar)
    {
        menuBar.getMenus().forEach(WindowsMenuStyler::install);
    }

    static void install(MenuButton button)
    {
        button.setOnShown(event -> styleItems(button.getItems()));
    }

    static void apply(PopupControl popup)
    {
        var root = popup.getScene().getRoot();
        var preference = MainWindow.sharedSessionState().preferences().themePreference();
        AtlantaFxThemeManager.styleWorkspace(root, preference);
        if (!root.getStylesheets().contains(WORKSPACE_CSS))
        {
            root.getStylesheets().add(WORKSPACE_CSS);
        }
        root.getStyleClass().remove("windows-menu-dark");
        popup.getStyleClass().remove("windows-menu-dark");
        if (AtlantaFxThemeManager.isDark(preference))
        {
            root.getStyleClass().add("windows-menu-dark");
            popup.getStyleClass().add("windows-menu-dark");
        }
    }

    private static void install(Menu menu)
    {
        menu.setOnShown(event -> styleItems(menu.getItems()));
        menu.getItems().stream().filter(Menu.class::isInstance).map(Menu.class::cast)
                .forEach(WindowsMenuStyler::install);
    }

    private static void styleItems(java.util.List<MenuItem> items)
    {
        for (MenuItem item : items)
        {
            Node node = item.getStyleableNode();
            if (node != null && node.getScene() != null
                    && node.getScene().getWindow() instanceof PopupControl popup)
            {
                apply(popup);
                return;
            }
        }
    }
}
