package org.nonprofitbookkeeping.ui;

import javafx.animation.Interpolator;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** Shared frame and navigation for an inline workspace wizard. */
abstract class Wizard implements AppPanel
{
    protected final VBox page = new VBox(8);
    protected final Label stepTitle = label("");
    protected final Label status = label("");
    protected final Button back = new Button("Back");
    protected final Button next = new Button("Next");
    protected final Button finish = new Button("Finish");
    protected final Button cancel = new Button("Cancel");
    protected final ScrollPane root;
    private final FlowPane navigation = new FlowPane(8, 6, back, next, finish, cancel);
    private final VBox content;
    private Node view;

    protected Wizard(String id)
    {
        content = new VBox(10, stepTitle, page, navigation, status);
        content.getStyleClass().add("wizard-content");
        navigation.getStyleClass().add("wizard-navigation");
        content.setPadding(new Insets(12));
        root = new ScrollPane(content);
        view = root;
        root.setId(id + "Wizard");
        root.setFitToWidth(true);
        root.setMinSize(0, 0);
        stepTitle.getStyleClass().add("panel-title");
        next.getStyleClass().add("primary-action");
        finish.getStyleClass().add("primary-action");
        installStepMotion();
        status.setId(id + "Status");
        back.setId(id + "Back");
        next.setId(id + "Next");
        finish.setId(id + "Finish");
        cancel.setId(id + "Cancel");
        back.setOnAction(event -> previousPage());
        next.setOnAction(event -> nextPage());
        finish.setOnAction(event -> finishWizard());
        cancel.setOnAction(event -> cancelWizard());
    }

    protected abstract void previousPage();
    protected abstract void nextPage();
    protected abstract void finishWizard();
    protected abstract void cancelWizard();

    private void installStepMotion()
    {
        if (Boolean.getBoolean("sca.ui.reduceMotion")) return;

        TranslateTransition reveal = new TranslateTransition(Duration.millis(120), stepTitle);
        reveal.setFromY(4);
        reveal.setToY(0);
        reveal.setInterpolator(Interpolator.SPLINE(0.1, 0.9, 0.2, 1));
        stepTitle.textProperty().addListener((observable, previous, current) ->
        {
            var scene = root.getScene();
            if (scene != null && scene.getWindow() != null && scene.getWindow().isShowing()
                    && scene.getRoot().getStyleClass().contains("theme-fluent"))
            {
                reveal.playFromStart();
            }
        });
    }

    protected final void navigation(boolean first, boolean last)
    {
        show(back, !first);
        show(next, !last);
        show(finish, last);
        root.setVvalue(0);
    }

    protected final void keepNavigationVisible()
    {
        root.setFitToHeight(true);
        VBox.setVgrow(page, Priority.ALWAYS);
        content.getChildren().removeAll(navigation, status);
        VBox footer = new VBox(6, navigation, status);
        footer.setPadding(new Insets(8, 12, 12, 12));
        BorderPane layout = new BorderPane(root, null, null, footer, null);
        layout.setMinSize(0, 0);
        view = layout;
    }

    protected final void addFooter(Node node)
    {
        content.getChildren().add(node);
    }

    protected static Label label(String text)
    {
        Label label = new Label(text);
        label.setWrapText(true);
        return label;
    }

    protected static void show(Node node, boolean visible)
    {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    @Override public final Node root() { return view; }
}
