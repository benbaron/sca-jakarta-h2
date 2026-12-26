package org.nonprofitbookkeeping.ui;

import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Context tabs above two resizable work areas. The first area stays in view as context changes. */
final class SplitWorkspace extends VBox
{
    static final String FIXED_CONTEXT_STYLE = "split-workspace-context";
    private final WorkPaneTabs contexts;
    private final StackPane views = new StackPane();

    SplitWorkspace(String id, SplitPane split, Node shared)
    {
        contexts = new WorkPaneTabs(id);
        contexts.setMinHeight(USE_PREF_SIZE);
        contexts.setMaxHeight(USE_PREF_SIZE);
        views.setMinSize(0, 0);
        split.getItems().setAll(shared, views);
        setMinSize(0, 0);
        VBox.setVgrow(split, Priority.ALWAYS);
        getChildren().setAll(contexts, split);
    }

    static WorkPaneTabs fixed(String id, String context, SplitPane split)
    {
        WorkPaneTabs tabs = new WorkPaneTabs(id).addPane(context, split);
        tabs.getStyleClass().add(FIXED_CONTEXT_STYLE);
        return tabs;
    }

    SplitWorkspace addContext(String title, Node content)
    {
        Tab tab = new Tab(title);
        Node view = content instanceof ScrollPane ? content : PanelViewport.section(content);
        view.visibleProperty().bind(tab.selectedProperty());
        view.managedProperty().bind(tab.selectedProperty());
        views.getChildren().add(view);
        contexts.getTabs().add(tab);
        return this;
    }

    void select(int index)
    {
        contexts.getSelectionModel().select(index);
    }
}
