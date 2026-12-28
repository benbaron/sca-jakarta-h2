package org.nonprofitbookkeeping.ui;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FinancialViewComplianceSourceTest
{
    @Test
    void scopedFinancialViewsUseCompanyFormattingAndUnconstrainedTables() throws Exception
    {
        for (String filename : new String[]{
                "DashboardHomePanel.java",
                "BudgetVsActualPanel.java",
                "DepreciationRunsPanel.java",
                "InventoryPanel.java",
                "ReconciliationRunsPanel.java",
                "PeriodCloseRunsPanel.java",
                "ApprovalAuditPanel.java",
                "BankTransactionsPanel.java"})
        {
            String source = source(filename);
            assertTrue(source.contains("CompanyUiFormat"), filename);
            assertFalse(source.contains("TableView.CONSTRAINED_RESIZE_POLICY"), filename);
        }
        assertFalse(source("ImportPreviewPanel.java").contains("TableView.CONSTRAINED_RESIZE_POLICY"));
    }

    @Test
    void multiRegionViewsPersistTopBottomDividerState() throws Exception
    {
        assertSplit("DashboardHomePanel.java", "dashboard-");
        assertTrue(source("BudgetVsActualPanel.java").contains("root.setCenter(table)"));
        assertFalse(source("BudgetVsActualPanel.java").contains("new SplitPane"));
        assertTrue(source("DepreciationRunsPanel.java").contains("previewRegion, \"depreciation-runs\""));
        assertTrue(source("InventoryPanel.java").contains("ResizablePanelHeader.split(header, controlsScroll, \"inventory-movement-workspace\""));
        assertSplit("ReconciliationRunsPanel.java", "reconciliation-review");
        assertSplit("PeriodCloseRunsPanel.java", "period-close-tables");
        var importSource = source("ImportPreviewPanel.java");
        assertTrue(importSource.contains("ResizablePanelHeader.split(controls, PanelViewport.section(windows), \"import-workspace-pages\""));
        var headerSource = source("ResizablePanelHeader.java");
        assertTrue(headerSource.contains("split.setOrientation(Orientation.VERTICAL)"));
        assertTrue(headerSource.contains("CompanySplitPaneStateBinder.bindHeader"));
    }

    @Test
    void companyFormatSupportsDatesTimesAndLenientMoney() throws Exception
    {
        String source = source("CompanyUiFormat.java");
        assertTrue(source.contains("formatDateTime(LocalDateTime value)"));
        assertTrue(source.contains("formatDateTime(Instant value)"));
        assertTrue(source.contains("parseMoneyLenient"));
    }

    private static void assertSplit(String filename, String stateKey) throws Exception
    {
        String source = source(filename);
        assertTrue(source.contains("setOrientation(Orientation.VERTICAL)")
                        || source.contains("setOrientation(javafx.geometry.Orientation.VERTICAL)")
                        || source.contains("setOrientation(javafx.geometry.Orientation.HORIZONTAL)"),
                filename);
        assertTrue(source.contains("CompanySplitPaneStateBinder.bind"), filename);
        assertTrue(source.contains(stateKey), filename);
    }

    private static String source(String filename) throws Exception
    {
        return Files.readString(Path.of("src/main/java/org/nonprofitbookkeeping/ui", filename));
    }
}
