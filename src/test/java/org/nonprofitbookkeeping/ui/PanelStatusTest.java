package org.nonprofitbookkeeping.ui;

import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PanelStatusTest
{
    @Test
    void paintsErrorsAndWarningsWithContrastAndClearsSeverityForNormalStatus()
    {
        FxTestSupport.onFx(() -> {
            var status = new PanelStatus();
            var root = new StackPane(status);
            new Scene(root, 400, 200);

            for (boolean dark : new boolean[] {false, true})
            {
                root.setStyle(dark ? "-fx-background-color: #222222;" : "-fx-background-color: #ffffff;");
                status.error("Could not save the record.");
                assertStatusPaint(root, status, dark ? "#ff8c85" : "#b42318");
                status.warning("Select a saved record first.");
                assertStatusPaint(root, status, dark ? "#ffd659" : "#775700");
                status.setText("Record saved.");
                assertStatusPaint(root, status, dark ? "#ffffff" : "#000000");
            }
            return null;
        });
    }

    @Test
    void paintsBothListFailureMessagesRedAndClearsThemOnReload()
    {
        FxTestSupport.onFx(() -> {
            var feedback = new MaintenanceListFeedback("maintenance", "Records", "the selected company", "New");
            var root = new StackPane(feedback.summary(), feedback.placeholder());
            root.setStyle("-fx-background-color: #ffffff;");
            new Scene(root, 400, 200);

            feedback.failed();
            assertStatusPaint(root, feedback.summary(), "#b42318");
            assertStatusPaint(root, feedback.placeholder(), "#b42318");

            feedback.loading();
            assertStatusPaint(root, feedback.summary(), "#000000");
            assertStatusPaint(root, feedback.placeholder(), "#000000");
            return null;
        });
    }

    private static void assertStatusPaint(StackPane root, Label status, String color)
    {
        root.applyCss();
        WorkspaceTextContrastEnforcer.refresh(root);
        root.applyCss();
        assertEquals(Color.web(color), status.getTextFill());
        SurfaceContrastAssertions.assertReadable(status);
    }
}
