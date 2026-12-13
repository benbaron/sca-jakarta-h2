package org.nonprofitbookkeeping.ui;

import javafx.geometry.Pos;
import javafx.beans.value.ChangeListener;
import javafx.scene.control.Button;
import javafx.scene.control.Control;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;

/** Short field or command help, with explicit access for selected consequential controls. */
final class ControlHelp
{
    private ControlHelp() { }

    static void tip(Control control, String text)
    {
        control.setTooltip(tooltip(text));
    }

    static HBox withButton(Control control, String name)
    {
        var pair = new HBox(4, control, button(control, name));
        pair.setAlignment(Pos.CENTER_LEFT);
        pair.visibleProperty().bind(control.visibleProperty());
        pair.managedProperty().bind(control.managedProperty());
        return pair;
    }

    static Button button(Control control, String name)
    {
        var button = new Button("ⓘ");
        button.setAccessibleText("Help for " + name);
        var hover = tooltip("");
        button.setTooltip(hover);
        button.accessibleHelpProperty().bind(hover.textProperty());
        ChangeListener<Tooltip> refresh = (observable, previous, current) ->
        {
            hover.textProperty().unbind();
            if (current == null) hover.setText(button.getAccessibleText());
            else hover.textProperty().bind(current.textProperty());
        };
        refresh.changed(control.tooltipProperty(), null, control.getTooltip());
        control.tooltipProperty().addListener(refresh);
        var popup = tooltip("");
        popup.setAutoHide(true);
        popup.setHideOnEscape(true);
        button.setOnAction(event ->
        {
            var bounds = button.localToScreen(button.getBoundsInLocal());
            if (bounds == null || control.getTooltip() == null) return;
            if (popup.isShowing()) popup.hide();
            else
            {
                hover.hide();
                popup.setText(hover.getText());
                popup.show(button, bounds.getMinX(), bounds.getMaxY());
            }
        });
        button.sceneProperty().addListener((observable, previous, current) -> { if (current == null) popup.hide(); });
        return button;
    }

    private static Tooltip tooltip(String text)
    {
        var tip = new Tooltip(text);
        tip.setWrapText(true);
        tip.setMaxWidth(320);
        return tip;
    }
}
