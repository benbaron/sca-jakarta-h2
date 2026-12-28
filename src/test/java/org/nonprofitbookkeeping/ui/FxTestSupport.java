package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Control;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import org.junit.jupiter.api.Assumptions;
import org.nonprofitbookkeeping.model.AppPreferencesState;

import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * FxTestSupport component.
 */
final class FxTestSupport
{
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static volatile boolean available = false;
    private static volatile String unavailableReason = "JavaFX toolkit unavailable";

    private FxTestSupport()
    {
    }

    static void setPeriodCloseEnabled(UiSessionState session, boolean enabled)
    {
        AppPreferencesState p = session.preferences();
        session.setPreferences(new AppPreferencesState(p.themePreference(), p.useNativeWindowDecorations(),
                p.rememberWindowState(), p.defaultPrivilege(), p.correctionMethod(), p.closedPeriodPolicy(),
                p.requireReopenReason(), p.defaultReopenScope(), p.confirmEnteredTransactionDeletion(),
                p.periodStartDayOfMonth(), enabled));
    }

    static void initToolkitOrSkip()
    {
        if (!INITIALIZED.compareAndSet(false, true))
        {
            Assumptions.assumeTrue(available, unavailableReason);
            return;
        }

        if (isHeadlessLinuxWithoutDisplay())
        {
            available = false;
            unavailableReason = "Skipping JavaFX tests: DISPLAY is unavailable in this environment.";
            Assumptions.assumeTrue(false, unavailableReason);
            return;
        }

        try
        {
            JavaFxRenderingPolicy.configure(System.getProperties());
            Platform.startup(() -> { });
            available = true;
        }
        catch (Throwable ex)
        {
            available = false;
            unavailableReason = "Skipping JavaFX tests: " + ex.getMessage();
            Assumptions.assumeTrue(false, unavailableReason);
        }
    }

    /** Searches logical work panes as well as the currently mounted tab content. */
    static Node findById(Node node, String id)
    {
        if (node == null || id.equals(node.getId())) return node;
        java.util.stream.Stream<Node> children;
        if (node instanceof TabPane tabs) children = tabs.getTabs().stream().map(Tab::getContent);
        else if (node instanceof SplitPane split) children = split.getItems().stream();
        else if (node instanceof ScrollPane scroll) return findById(scroll.getContent(), id);
        else if (node instanceof Parent container && !(node instanceof Control))
            children = container.getChildrenUnmodifiable().stream();
        else return null;
        return children.map(child -> findById(child, id)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    static Node findImportControl(ImportPreviewPanel panel, String id)
    {
        Node inline = findById(panel.root(), id);
        if (inline != null) return inline;
        return panel.workflowViews().stream().map(view -> findById(view, id))
                .filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    static Node findOwnedControl(javafx.stage.Window owner, String id)
    {
        return javafx.stage.Window.getWindows().stream()
                .filter(window -> window instanceof javafx.stage.Stage stage && stage.getOwner() == owner)
                .filter(window -> window.getScene() != null)
                .map(window -> findById(window.getScene().getRoot(), id))
                .filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    static <T> T onFx(Callable<T> callable)
    {
        initToolkitOrSkip();
        Assumptions.assumeTrue(available, unavailableReason);

        CompletableFuture<T> future = new CompletableFuture<>();
        Platform.runLater(() -> {
            try
            {
                future.complete(callable.call());
            }
            catch (Throwable failure)
            {
                future.completeExceptionally(failure);
            }
        });
        return future.join();
    }

    private static boolean isHeadlessLinuxWithoutDisplay()
    {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("linux"))
        {
            return false;
        }
        String display = System.getenv("DISPLAY");
        return display == null || display.isBlank();
    }
}
