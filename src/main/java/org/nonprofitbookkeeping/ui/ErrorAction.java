package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import org.nonprofitbookkeeping.service.ConfigurationFailure;

/** A route from feedback to a correction in the current database and company. */
final class ErrorAction extends Hyperlink
{
    static final PseudoClass INVALID_FIELD = PseudoClass.getPseudoClass("workspace-invalid");

    ErrorAction(String id)
    {
        setId(id);
        setWrapText(true);
        visibleProperty().bind(onActionProperty().isNotNull());
        managedProperty().bind(visibleProperty());
    }

    void offer(String label, Runnable action)
    {
        var scope = CoaJsonReviewPane.Scope.current();
        setText(label);
        setOnAction(event -> {
            if (scope.currentScope()) action.run();
            else clear();
        });
    }

    void clear()
    {
        setOnAction(null);
    }

    static void focus(Node field)
    {
        Platform.runLater(field::requestFocus);
    }

    static void mark(Label label, boolean error)
    {
        PanelStatus.mark(label, error, false);
    }

    static void configuration(ErrorAction choose, ErrorAction open, Throwable failure,
                              java.util.function.Function<String, Node> field)
    {
        choose.clear();
        open.clear();
        if (!(failure instanceof ConfigurationFailure problem)) return;
        var reference = problem.reference();
        Node selector = field.apply(reference.field());
        if (selector != null && selector.isVisible() && !selector.isDisabled())
            choose.offer("Review " + reference.field().toLowerCase(java.util.Locale.ROOT), () -> focus(selector));
        if (reference.id() == null) return;
        if (reference.kind() == ConfigurationFailure.Kind.ACCOUNT)
            open.offer("Open account", () -> DrillThroughCoordinator.openPanelWithContext(
                    AppPanelId.CHART_OF_ACCOUNTS, "chart:account=" + reference.id()));
        else
            open.offer("Open fund", () -> DrillThroughCoordinator.openPanelWithContext(
                    AppPanelId.FUNDS, "fund:record=" + reference.id()));
    }
}
