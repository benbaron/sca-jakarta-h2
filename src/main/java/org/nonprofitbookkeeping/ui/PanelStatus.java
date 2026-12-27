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
        ErrorAction.mark(this, error);
        pseudoClassStateChanged(WorkspaceTextContrastEnforcer.WARNING_TEXT, warning);
    }
}
