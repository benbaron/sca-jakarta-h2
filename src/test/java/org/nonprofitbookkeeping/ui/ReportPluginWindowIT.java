package org.nonprofitbookkeeping.ui;

import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TabPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Tests the plugin tab on a standard installation without an external provider. */
class ReportPluginWindowIT
{
    /** Checks the production route and button restrictions as the user's role changes. */
    @Test void verifyPluginAdministration()
    {
        FxTestSupport.initToolkitOrSkip();
        FxTestSupport.onFx(() ->
        {
            var session = MainWindow.sharedSessionState();
            var previous = session.authenticatedUser();
            var window = new Stage();
            try
            {
                session.setAuthenticatedUser(UiPermissionTestSessions.admin());
                var panel = new AdministrationPanel();
                window.setScene(new Scene((Parent) panel.root(), 960, 640));
                window.show();
                var tabs = (TabPane) panel.root().lookup("#administrationTabs");
                var plugins = tabs.getTabs().stream().filter(tab -> "Plugins".equals(tab.getText()))
                        .findFirst().orElseThrow();
                tabs.getSelectionModel().select(plugins);
                window.getScene().getRoot().applyCss();
                var content = plugins.getContent();
                var install = (Button) content.lookup("#reportPluginInstall");
                assertFalse(install.isDisabled());
                assertTrue(content.lookup("#reportPluginUpdate").isDisabled());
                assertTrue(content.lookup("#reportPluginUninstall").isDisabled());
                assertTrue(((CheckBox) content.lookup("#reportPluginEnabled")).isDisabled());
                session.setAuthenticatedUser(UiPermissionTestSessions.viewer());
                assertTrue(install.isDisabled());
            }
            finally
            {
                window.close();
                previous.ifPresentOrElse(session::setAuthenticatedUser, session::clearAuthenticatedUser);
            }
            return null;
        });
    }
}
