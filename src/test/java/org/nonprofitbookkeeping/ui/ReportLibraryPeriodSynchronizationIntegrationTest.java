package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ListView;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nonprofitbookkeeping.model.AppPreferencesState;
import org.nonprofitbookkeeping.model.UiThemePreference;
import org.nonprofitbookkeeping.report.ReportDefinition;
import org.nonprofitbookkeeping.service.FinancialReportExportFormat;

import java.nio.file.Path;
import java.nio.file.Files;
import org.nonprofitbookkeeping.service.FiscalPeriodRange;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
        var session = MainWindow.sharedSessionState();
        var savedPreferences = session.preferences();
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
            var originalWindow = FxTestSupport.onFx(() -> (Stage) previewRoot(panel).getScene().getWindow());
            LocalDate end = LocalDate.of(2027, 10, 19);
            FxTestSupport.onFx(() -> {
                assertFalse(panel.root().getScene().getWindow() == originalWindow);
                assertTrue(originalWindow.isResizable());
                assertEquals(javafx.stage.Modality.NONE, originalWindow.getModality());
                assertEquals(panel.root().getScene().getWindow(), originalWindow.getOwner());
                assertNotNull(panel.root().lookup("#reportLibraryParameters"));
                assertTrue(panel.root().lookup("#reportLibraryPreviewWindow") == null);
                for (var theme : new UiThemePreference[]{UiThemePreference.FLUENT_LIGHT, UiThemePreference.FLUENT_DARK})
                {
                    session.setPreferences(new AppPreferencesState(theme, true, true, savedPreferences.defaultPrivilege()));
                    assertTrue(previewRoot(panel).getStyleClass().contains("theme-fluent"));
                    assertEquals(theme == UiThemePreference.FLUENT_DARK,
                            previewRoot(panel).getStyleClass().contains("theme-dark"));
                }
                panel.setReportDatesForTests(end.withDayOfMonth(1), end);
                String stale = "Report parameters changed. Choose Preview Report to refresh.";
                assertEquals(stale, status(panel));
                assertEquals(stale, ((TextArea) previewRoot(panel).lookup("#reportLibraryTextPreview")).getText());
                ((Button) panel.root().lookup("#reportLibraryRun")).fire();
                return null;
            });
            String refreshed = awaitPreview(panel);
            assertTrue(refreshed.contains(CompanyUiFormat.activeCompany().formatDate(end)), refreshed);
            assertFalse(prior.equals(refreshed));
            FxTestSupport.onFx(() -> {
                assertEquals(originalWindow, previewRoot(panel).getScene().getWindow());
                panel.onPanelClosed();
                assertFalse(originalWindow.isShowing());
                return null;
            });
        }
        finally
        {
            FxTestSupport.onFx(() -> {
                panel.onPanelClosed();
                panel.root().getScene().getWindow().hide();
                session.setPreferences(savedPreferences);
                return null;
            });
        }
    }

    @Test
    void workbookLayoutUsesReportLibraryPreviewAndPdfExport(@TempDir Path directory) throws Exception
    {
        var panel = FxTestSupport.onFx(() -> {
            Platform.setImplicitExit(false);
            var report = new ReportLibraryPanel();
            var stage = new Stage();
            stage.setScene(new Scene((Parent) report.root(), 1000, 720));
            stage.show();
            @SuppressWarnings("unchecked")
            var catalog = (ListView<ReportDefinition>) report.root().lookup("#reportLibraryReportList");
            catalog.getSelectionModel().select(ReportDefinition.BALANCE_SHEET);
            ((Button) report.root().lookup("#reportLibraryRun")).fire();
            return report;
        });
        try
        {
            awaitPreview(panel);
            Path destination = directory.resolve("balance-form.pdf");
            FxTestSupport.onFx(() -> {
                var toggle = (CheckBox) panel.root().lookup("#reportLibraryWorkbookLayout");
                assertTrue(toggle.isVisible());
                toggle.fire();
                Parent previewScene = previewRoot(panel);
                previewScene.applyCss();
                previewScene.layout();
                assertNotNull(previewScene.lookup("#reportLibraryWorkbookForm"));
                panel.setExportFormatForTests(FinancialReportExportFormat.PDF);
                panel.exportReportToPathForTests(destination);
                return null;
            });
            var reader = new com.lowagie.text.pdf.PdfReader(Files.readAllBytes(destination));
            try
            {
                assertTrue(reader.getPageSizeWithRotation(1).getHeight() > reader.getPageSize(1).getWidth());
            }
            finally
            {
                reader.close();
            }
        }
        finally
        {
            FxTestSupport.onFx(() -> {
                panel.root().getScene().getWindow().hide();
                return null;
            });
        }
    }

    @Test
    void headerEditsRefreshSemanticPreviewAndCarryIntoExports(@TempDir Path directory) throws Exception
    {
        var panel = FxTestSupport.onFx(() -> {
            Platform.setImplicitExit(false);
            var report = new ReportLibraryPanel();
            var stage = new Stage();
            stage.setScene(new Scene((Parent) report.root(), 960, 640));
            stage.show();
            @SuppressWarnings("unchecked")
            var catalog = (ListView<ReportDefinition>) report.root().lookup("#reportLibraryReportList");
            catalog.getSelectionModel().select(ReportDefinition.WORKBOOK_SUMMARY);
            ((Button) report.root().lookup("#reportLibraryRun")).fire();
            return report;
        });
        try
        {
            awaitPreview(panel);
            FxTestSupport.onFx(() -> {
                var root = (Parent) panel.root();
                root.applyCss();
                root.layout();
                ((TextField) root.lookup("#reportLibraryCompanyHeading")).setText("Example Foundation");
                ((TextArea) root.lookup("#reportLibraryHeaderLines")).setText("Finance Committee\nReview Copy");
                assertEquals("Report parameters changed. Choose Preview Report to refresh.", status(panel));
                ((Button) root.lookup("#reportLibraryRun")).fire();
                return null;
            });
            awaitPreview(panel);
            var xlsx = directory.resolve("summary.xlsx");
            var pdf = directory.resolve("summary.pdf");
            var csv = directory.resolve("summary.csv");
            FxTestSupport.onFx(() -> {
                previewRoot(panel).applyCss();
                assertTrue(previewRoot(panel).lookupAll(".formatted-report-metadata-primary").stream()
                        .anyMatch(node -> node instanceof Label label && label.getText().equals("Example Foundation")));
                panel.setExportFormatForTests(FinancialReportExportFormat.XLSX);
                panel.exportReportToPathForTests(xlsx);
                panel.setExportFormatForTests(FinancialReportExportFormat.PDF);
                panel.exportReportToPathForTests(pdf);
                panel.setExportFormatForTests(FinancialReportExportFormat.CSV);
                panel.exportReportToPathForTests(csv);
                return null;
            });
            try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(Files.newInputStream(xlsx)))
            {
                var sheet = workbook.getSheetAt(0);
                assertEquals("Example Foundation", sheet.getRow(0).getCell(0).getStringCellValue());
                assertEquals("Finance Committee", sheet.getRow(1).getCell(0).getStringCellValue());
                assertEquals("Review Copy", sheet.getRow(2).getCell(0).getStringCellValue());
            }
            var reader = new com.lowagie.text.pdf.PdfReader(Files.readAllBytes(pdf));
            try
            {
                String printed = new com.lowagie.text.pdf.parser.PdfTextExtractor(reader).getTextFromPage(1);
                assertTrue(printed.contains("Example Foundation"), printed);
                assertTrue(printed.contains("Finance Committee"), printed);
                assertTrue(printed.contains("Review Copy"), printed);
            }
            finally
            {
                reader.close();
            }
            assertFalse(Files.readString(csv).contains("Review Copy"));
        }
        finally
        {
            FxTestSupport.onFx(() -> {
                panel.root().getScene().getWindow().hide();
                return null;
            });
        }
    }

    @Test
    void workbookTablesOpenEachScheduleInItsOwnTab(@TempDir Path directory) throws Exception
    {
        var panel = FxTestSupport.onFx(() -> {
            Platform.setImplicitExit(false);
            DateRange original = DateRangeContext.get();
            try
            {
                DateRangeContext.set(new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)));
                var report = new ReportLibraryPanel();
                var stage = new Stage();
                stage.setScene(new Scene((Parent) report.root(), 960, 620));
                stage.show();
                @SuppressWarnings("unchecked")
                var catalog = (ListView<ReportDefinition>) report.root().lookup("#reportLibraryReportList");
                catalog.getSelectionModel().select(ReportDefinition.WORKBOOK_TABLES);
                ((Button) report.root().lookup("#reportLibraryRun")).fire();
                return report;
            }
            finally
            {
                DateRangeContext.set(original);
            }
        });
        try
        {
            awaitPreview(panel);
            var destination = directory.resolve("schedules.xlsx");
            FxTestSupport.onFx(() -> {
                var root = previewRoot(panel);
                root.applyCss();
                var tabs = (TabPane) root.lookup("#reportLibraryWorkbookSchedules");
                assertNotNull(tabs);
                assertEquals("Schedules", tabs.getSelectionModel().getSelectedItem().getText());
                var inventory = tabs.getTabs().stream().filter(tab -> tab.getText().equals("Inventory"))
                        .findFirst().orElseThrow();
                tabs.getSelectionModel().select(inventory);
                root.applyCss();
                root.layout();
                assertNotNull(root.lookup("#report-table-inventory-on-hand-valuation"));
                panel.setExportFormatForTests(FinancialReportExportFormat.XLSX);
                panel.exportReportToPathForTests(destination);
                return null;
            });
            try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(Files.newInputStream(destination)))
            {
                assertNotNull(workbook.getSheet("Inventory"));
                assertNotNull(workbook.getSheet("Expense Detail"));
            }
        }
        finally
        {
            FxTestSupport.onFx(() -> {
                panel.root().getScene().getWindow().hide();
                return null;
            });
        }
    }

    private static Parent previewRoot(ReportLibraryPanel panel)
    {
        return javafx.stage.Window.getWindows().stream()
                .filter(window -> window instanceof Stage stage && stage.getOwner() == panel.root().getScene().getWindow())
                .map(window -> window.getScene().getRoot())
                .filter(root -> "reportLibraryPreviewWindow".equals(root.getId()))
                .findFirst().orElseThrow();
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
