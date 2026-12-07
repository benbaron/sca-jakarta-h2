package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.nonprofitbookkeeping.service.FiscalPeriodRange;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ReportLibraryPeriodSynchronizationIntegrationTest
{
    @BeforeAll
    static void setupFx()
    {
        FxTestSupport.initToolkitOrSkip();
    }

    @Test
    void defaultDatesFollowShellPeriodUntilOperatorEditsThem()
    {
        FxTestSupport.onFx(() -> {
            LocalDate originalActiveDate = ActivePeriodContext.get();
            DateRange originalRange = DateRangeContext.get();
            try
            {
                DateRangeContext.set(DateRange.ALL);
                LocalDate initialPeriod = LocalDate.of(2026, 2, 1);
                ActivePeriodContext.set(initialPeriod);

                ReportLibraryPanel panel = new ReportLibraryPanel();
                FiscalPeriodRange initialRange = UiServiceRegistry.budgetPlan().fiscalRange(initialPeriod);
                assertTrue(panel.followsActivePeriodForTests());
                assertEquals(initialRange.fiscalYearStart(), panel.startDateForTests());
                assertEquals(initialRange.periodEnd(), panel.endDateForTests());

                LocalDate laterPeriod = LocalDate.of(2026, 6, 1);
                FiscalPeriodRange laterRange = UiServiceRegistry.budgetPlan().fiscalRange(laterPeriod);
                ActivePeriodContext.set(laterPeriod);
                assertEquals(laterRange.fiscalYearStart(), panel.startDateForTests());
                assertEquals(laterRange.periodEnd(), panel.endDateForTests());

                LocalDate customStart = LocalDate.of(2026, 3, 15);
                LocalDate customEnd = LocalDate.of(2026, 5, 20);
                panel.setReportDatesForTests(customStart, customEnd);
                assertFalse(panel.followsActivePeriodForTests());

                ActivePeriodContext.set(LocalDate.of(2026, 8, 1));
                assertEquals(customStart, panel.startDateForTests());
                assertEquals(customEnd, panel.endDateForTests());
            }
            finally
            {
                DateRangeContext.set(originalRange);
                ActivePeriodContext.set(originalActiveDate);
            }
            return null;
        });
    }

    @Test
    void explicitDateRangeStartsDetachedFromShellPeriod()
    {
        FxTestSupport.onFx(() -> {
            LocalDate originalActiveDate = ActivePeriodContext.get();
            DateRange originalRange = DateRangeContext.get();
            try
            {
                LocalDate customStart = LocalDate.of(2025, 11, 10);
                LocalDate customEnd = LocalDate.of(2026, 1, 20);
                DateRangeContext.set(new DateRange(customStart, customEnd));
                ActivePeriodContext.set(LocalDate.of(2026, 2, 1));

                ReportLibraryPanel panel = new ReportLibraryPanel();
                assertFalse(panel.followsActivePeriodForTests());
                assertEquals(customStart, panel.startDateForTests());
                assertEquals(customEnd, panel.endDateForTests());

                ActivePeriodContext.set(LocalDate.of(2026, 9, 1));
                assertEquals(customStart, panel.startDateForTests());
                assertEquals(customEnd, panel.endDateForTests());
            }
            finally
            {
                DateRangeContext.set(originalRange);
                ActivePeriodContext.set(originalActiveDate);
            }
            return null;
        });
    }

    @Test
    void reportEditsInvalidateVisibleResultsAndRunUsesCompanyDateFormat() throws Exception
    {
        var panel = FxTestSupport.onFx(() -> {
            Platform.setImplicitExit(false);
            var report = new ReportLibraryPanel();
            var stage = new Stage();
            stage.setScene(new Scene((Parent) report.root(), 900, 620));
            stage.show();
            ((Button) report.root().lookup("#reportLibraryRun")).fire();
            return report;
        });
        try
        {
            String prior = awaitPreview(panel);
            LocalDate end = LocalDate.of(2027, 10, 19);
            FxTestSupport.onFx(() -> {
                panel.setReportDatesForTests(end.withDayOfMonth(1), end);
                String stale = "Report parameters changed. Choose Run to refresh the preview.";
                assertEquals(stale, status(panel));
                assertEquals(stale, ((TextArea) panel.root().lookup("#reportLibraryTextPreview")).getText());
                ((Button) panel.root().lookup("#reportLibraryRun")).fire();
                return null;
            });
            String refreshed = awaitPreview(panel);
            assertTrue(refreshed.contains(CompanyUiFormat.activeCompany().formatDate(end)), refreshed);
            assertFalse(prior.equals(refreshed));
        }
        finally
        {
            FxTestSupport.onFx(() -> {
                panel.root().getScene().getWindow().hide();
                return null;
            });
        }
    }

    private static String awaitPreview(ReportLibraryPanel panel) throws Exception
    {
        for (int attempt = 0; attempt < 100; attempt++)
        {
            String text = FxTestSupport.onFx(() -> status(panel));
            if (text.startsWith("Preview ready:")) return text;
            Thread.sleep(100);
        }
        return fail(FxTestSupport.onFx(() -> status(panel)));
    }

    private static String status(ReportLibraryPanel panel)
    {
        return ((Label) panel.root().lookup("#reportLibraryStatus")).getText();
    }
}
