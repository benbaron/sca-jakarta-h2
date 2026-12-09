package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.layout.GridPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.nonprofitbookkeeping.service.dashboard.DashboardSnapshot;
import org.nonprofitbookkeeping.service.dashboard.DashboardSnapshot.FirstMonth;
import org.nonprofitbookkeeping.service.dashboard.DashboardSnapshot.OpeningReview;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock("ui-service-registry")
class DashboardFirstMonthPanelTest
{
    private static final LocalDate PERIOD = LocalDate.of(2026, 1, 1);

    @Test
    void opensNextWorkspacesAndRefreshesMilestonesOnReturn() throws InterruptedException
    {
        var saved = new AtomicReference<>(new FirstMonth(false, false, false, OpeningReview.NOT_APPLICABLE,
                false, false, false));
        var panel = FxTestSupport.onFx(() -> new DashboardHomePanel((date, limit) -> snapshot(date, saved.get()),
                () -> PERIOD, () -> "NEW-COMPANY"));
        var stage = FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            Stage window = new Stage();
            window.setScene(new Scene((Parent) panel.root(), 440, 460));
            window.show();
            return window;
        });
        try
        {
            await(() -> shortcut(panel).isVisible());
            var routes = new ArrayList<Route>();
            FxTestSupport.onFx(() ->
            {
                assertTrue(shortcut(panel).getText().contains("0 of 6"));
                shortcut(panel).fire();
                var tabs = (TabPane) panel.root().lookup("#dashboardWorkPanes");
                assertEquals("First month", tabs.getSelectionModel().getSelectedItem().getText());
                ((Parent) panel.root()).applyCss();
                ((Parent) panel.root()).layout();
                assertEquals("0 of 6 milestones complete", progress(panel));
                assertFalse(steps(panel).stream().anyMatch(link -> link.getText().equals("Review opening balances")));
                DrillThroughCoordinator.configureOpener(id -> routes.add(new Route(id, DrillThroughCoordinator.consumeContext(id))));
                steps(panel).forEach(Hyperlink::fire);
                ((Hyperlink) panel.root().lookup("#dashboardFirstMonthReports")).fire();
                assertEquals(List.of(
                        new Route(AppPanelId.CHART_OF_ACCOUNTS, ""),
                        new Route(AppPanelId.CHART_OF_ACCOUNTS, ""),
                        new Route(AppPanelId.FUNDS, ""),
                        new Route(AppPanelId.JOURNAL_PANE, "Dashboard: new transaction"),
                        new Route(AppPanelId.BANKING, "banking:accounts"),
                        new Route(AppPanelId.BANKING, "banking:reconcile"),
                        new Route(AppPanelId.REPORT_LIBRARY, "Dashboard link: Run first reports")), routes);
                saved.set(new FirstMonth(true, true, true, OpeningReview.TO_REVIEW, true, true, true));
                panel.onPanelShown();
                return null;
            });
            await(() -> progress(panel).equals("6 of 7 milestones complete"));
            FxTestSupport.onFx(() ->
            {
                var opening = steps(panel).stream().filter(link -> link.getText().equals("Review opening balances"))
                        .findFirst().orElseThrow();
                assertEquals("Review opening balances · To do", opening.getAccessibleText());
                opening.fire();
                assertEquals(AppPanelId.OPENING_CONVERSION, routes.get(routes.size() - 1).destination());
                saved.set(new FirstMonth(true, true, true, OpeningReview.SIGNED_OFF, true, true, true));
                panel.onPanelShown();
                return null;
            });
            await(() -> progress(panel).equals("7 of 7 milestones complete"));
            FxTestSupport.onFx(() ->
            {
                var tabs = (TabPane) panel.root().lookup("#dashboardWorkPanes");
                tabs.getSelectionModel().select(0);
                ((Parent) panel.root()).applyCss();
                assertFalse(shortcut(panel).isVisible());
                return null;
            });
        }
        finally
        {
            FxTestSupport.onFx(() ->
            {
                DrillThroughCoordinator.configureOpener(null);
                stage.close();
                return null;
            });
        }
    }

    private static DashboardSnapshot snapshot(LocalDate date, FirstMonth saved)
    {
        return new DashboardSnapshot(date, BigDecimal.ZERO, Optional.empty(), Optional.empty(), BigDecimal.ZERO,
                Map.of(), List.of(), List.of(), DashboardSnapshot.OpenItemSummary.unavailable(), List.of(), List.of(),
                DashboardSnapshot.OrganizationSummary.unavailable("NEW-COMPANY"), DashboardSnapshot.PeriodSummary.unavailable(),
                List.of(), Optional.of(saved));
    }

    private static Hyperlink shortcut(DashboardHomePanel panel)
    {
        return (Hyperlink) panel.root().lookup("#dashboardFirstMonthShortcut");
    }

    private static String progress(DashboardHomePanel panel)
    {
        return ((Label) panel.root().lookup("#dashboardFirstMonthProgress")).getText();
    }

    private static List<Hyperlink> steps(DashboardHomePanel panel)
    {
        var grid = (GridPane) panel.root().lookup("#dashboardFirstMonthSteps");
        return grid.getChildren().stream().filter(Hyperlink.class::isInstance).map(Hyperlink.class::cast).toList();
    }

    private static void await(BooleanSupplier check) throws InterruptedException
    {
        for (int attempt = 0; attempt < 120; attempt++)
        {
            if (FxTestSupport.onFx(check::getAsBoolean)) return;
            Thread.sleep(25);
        }
        assertTrue(FxTestSupport.onFx(check::getAsBoolean), "Dashboard did not display the updated milestone state");
    }

    private record Route(AppPanelId destination, String context) { }
}
