package org.nonprofitbookkeeping.ui;

import javafx.scene.control.Label;

/** Status text with an explicit severity selected by the operation reporting it. */
final class PanelStatus extends Label
{
    PanelStatus()
    {
        this("");
    }

    PanelStatus(String text)
    {
        super(text);
        setWrapText(true);
        textProperty().addListener((obs, old, current) -> mark(false, false));
    }

    void error(String text)
    {
        setText(text);
        mark(true, false);
    }

    void warning(String text)
    {
        setText(text);
        mark(false, true);
    }

    private void mark(boolean error, boolean warning)
    {
        mark(this, error, warning);
    }

    static void mark(Label label, boolean error, boolean warning)
    {
        label.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, error);
        label.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.WARNING_TEXT, warning);
        var graphic = label.getGraphic();
        boolean statusGraphic = graphic != null && graphic.getStyleClass().contains("status-icon");
        if (error || warning)
        {
            if (!label.getStyleClass().contains("workspace-message")) label.getStyleClass().add("workspace-message");
            String severity = error ? "error" : "warning";
            if (graphic == null || statusGraphic && !graphic.getStyleClass().contains(severity))
                label.setGraphic(UiIcons.icon(error ? UiIcons.Glyph.ERROR : UiIcons.Glyph.WARNING, 16, "status-icon", severity));
        }
        else if (statusGraphic)
        {
            label.setGraphic(null);
        }
    }
}
