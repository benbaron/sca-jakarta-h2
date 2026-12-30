package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.nonprofitbookkeeping.model.DatabaseSelectionState;
import org.nonprofitbookkeeping.model.MultiCompanyState;
import org.nonprofitbookkeeping.service.ActivityCommand;
import org.nonprofitbookkeeping.service.ActivityView;
import org.nonprofitbookkeeping.service.AuthenticatedUserSession;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock("ui-service-registry")
class JournalPaymentReferencesTest
{
    @TempDir Path directory;
    private DatabaseSelectionState previousDatabase;
    private MultiCompanyState previousCompany;
    private Optional<AuthenticatedUserSession> previousUser;
    private org.nonprofitbookkeeping.model.AppPreferencesState previousPreferences;
    private Stage stage;
    private JournalWorkspaceCompliancePanel panel;
    private org.nonprofitbookkeeping.service.FundTransferTestFixture fixture;

    @BeforeEach
    void setup()
    {
        FxTestSupport.initToolkitOrSkip();
        UiSessionState session = MainWindow.sharedSessionState();
        previousDatabase = session.databaseSelection();
        previousCompany = session.multiCompany();
        previousUser = session.authenticatedUser();
        previousPreferences = session.preferences();
        Path database = directory.resolve("journal-tags");
        session.setDatabaseSelection(new DatabaseSelectionState(database.toString(), List.of(database.toString())));
        session.setMultiCompany(new MultiCompanyState("DEFAULT", List.of("DEFAULT")));
        UiServiceRegistry.reconnectToDatabase(database);
        try (var jpa = new org.nonprofitbookkeeping.persistence.Jpa(database))
        {
            fixture = org.nonprofitbookkeeping.service.FundTransferTestFixture.seed(jpa);
        }
        FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            session.setAuthenticatedUser(UiPermissionTestSessions.manager());
            return null;
        });
    }

    @AfterEach
    void cleanup() throws Exception
    {
        if (previousDatabase == null)
        {
            return;
        }
        FxTestSupport.onFx(() ->
        {
            if (stage != null)
            {
                stage.close();
            }
            return null;
        });
        // Let the existing debounced layout saves finish before restoring authentication.
        Thread.sleep(600);
        FxTestSupport.onFx(() ->
        {
            DrillThroughCoordinator.configureOpener(null);
            UiSessionState session = MainWindow.sharedSessionState();
            session.setDatabaseSelection(previousDatabase);
            session.setMultiCompany(previousCompany);
            session.setPreferences(previousPreferences);
            if (previousUser.isPresent())
            {
                session.setAuthenticatedUser(previousUser.get());
            }
            else
            {
                session.clearAuthenticatedUser();
            }
            return null;
        });
        UiServiceRegistry.reconnectToDatabase(Path.of(previousDatabase.activeDatabasePath()));
    }

    @Test
    void informationalHeaderEditorsSaveReloadAndClearWithNewWithoutChangingBankClearance() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            panel = new JournalWorkspaceCompliancePanel();
            stage = new Stage();
            stage.setScene(new Scene(new VBox(panel.root()), 950, 700));
            stage.show();
            return null;
        });
        await(() -> choices("journalSelectedFund").getItems().size() >= 2);
        FxTestSupport.onFx(() ->
        {
            ((DatePicker) FxTestSupport.findById(panel.root(), "journalEntryDate")).setValue(java.time.LocalDate.of(2026, 2, 1));
            var bank = table().getItems().get(0);
            var income = table().getItems().get(1);
            bank.setAccount(new TransactionLineEditorModel.Option(fixture.bank(), "1000", "Bank"));
            bank.setFund(new TransactionLineEditorModel.Option(fixture.source(), "GENERAL", "General"));
            bank.setDebit("10");
            income.setAccount(new TransactionLineEditorModel.Option(fixture.income(), "4000", "Income"));
            income.setFund(bank.getFund());
            income.setCredit("10");
            ((TabPane) panel.root().lookup("#journalWorkPanes")).getSelectionModel().select(3);
            panel.root().applyCss();
            ((javafx.scene.Parent) panel.root()).layout();
            field("journalTransferCheckReference").setText("000042");
            ((DatePicker) panel.root().lookup("#journalInformationStatementDate")).setValue(java.time.LocalDate.of(2026, 2, 6));
            ((DatePicker) panel.root().lookup("#journalInformationIncomingDate")).setValue(java.time.LocalDate.of(2026, 1, 30));
            ((DatePicker) panel.root().lookup("#journalAdditionalTransactionDate")).setValue(java.time.LocalDate.of(2026, 2, 2));
            assertTrue(panel.hasUnsavedChanges());
            panel.onSave();
            return null;
        });
        await(() -> !panel.hasUnsavedChanges());
        long id = UiServiceRegistry.transactionEntry().search(null, null, "000042", 100).get(0).id();
        var saved = UiServiceRegistry.transactionEntry().load(id);
        assertEquals(java.time.LocalDate.of(2026, 2, 2), saved.date());
        assertEquals("000042", saved.information().transferOrCheckReference());
        assertEquals(java.time.LocalDate.of(2026, 2, 6), saved.information().statementDate());
        assertTrue(saved.lines().stream().noneMatch(line -> line.bankCleared() || line.bankClearedOn() != null));
        FxTestSupport.onFx(() ->
        {
            panel.onNew();
            ((TabPane) panel.root().lookup("#journalWorkPanes")).getSelectionModel().select(3);
            panel.root().applyCss();
            ((javafx.scene.Parent) panel.root()).layout();
            assertEquals("", field("journalTransferCheckReference").getText());
            assertNull(((DatePicker) panel.root().lookup("#journalInformationStatementDate")).getValue());
            DrillThroughCoordinator.openTransactionEditorWithContext("Edit transaction Txn #" + id);
            panel.onPanelShown();
            return null;
        });
        await(() ->
        {
            ((TabPane) panel.root().lookup("#journalWorkPanes")).getSelectionModel().select(3);
            panel.root().applyCss();
            ((javafx.scene.Parent) panel.root()).layout();
            return field("journalTransferCheckReference") != null && "000042".equals(field("journalTransferCheckReference").getText());
        });
        FxTestSupport.onFx(() ->
        {
            ((TabPane) panel.root().lookup("#journalWorkPanes")).getSelectionModel().select(3);
            panel.root().applyCss();
            ((javafx.scene.Parent) panel.root()).layout();
            assertEquals("000042", field("journalTransferCheckReference").getText());
            assertEquals(java.time.LocalDate.of(2026, 1, 30), ((DatePicker) panel.root().lookup("#journalInformationIncomingDate")).getValue());
            return null;
        });
    }

    @Test
    void closedDateSaveOffersExactRangeNavigationAndRetainsAccountingDraft() throws Exception
    {
        org.nonprofitbookkeeping.service.PeriodCloseRangeView closed;
        Path database = Path.of(MainWindow.sharedSessionState().databaseSelection().activeDatabasePath());
        try (var jpa = new org.nonprofitbookkeeping.persistence.Jpa(database))
        {
            closed = org.nonprofitbookkeeping.service.PeriodCloseTestFixture.historical(jpa, "DEFAULT",
                    java.time.LocalDate.of(2026, 2, 1), java.time.LocalDate.of(2026, 2, 28), "CUSTOM", "tester", "Closed February");
        }
        FxTestSupport.onFx(() ->
        {
            FxTestSupport.setPeriodCloseEnabled(MainWindow.sharedSessionState(), false);
            panel = new JournalWorkspaceCompliancePanel();
            stage = new Stage(); stage.setScene(new Scene(new VBox(panel.root()), 950, 700)); stage.show();
            return null;
        });
        await(() -> choices("journalSelectedFund").getItems().size() >= 2);
        int before = UiServiceRegistry.transactionEntry().search(null, null, "", 100).size();
        var context = new java.util.concurrent.atomic.AtomicReference<String>();
        FxTestSupport.onFx(() ->
        {
            ((DatePicker) FxTestSupport.findById(panel.root(), "journalEntryDate")).setValue(java.time.LocalDate.of(2026, 2, 10));
            var bank = table().getItems().get(0); var income = table().getItems().get(1);
            bank.setAccount(new TransactionLineEditorModel.Option(fixture.bank(), "1000", "Bank"));
            bank.setFund(new TransactionLineEditorModel.Option(fixture.source(), "GENERAL", "General")); bank.setDebit("12.00");
            income.setAccount(new TransactionLineEditorModel.Option(fixture.income(), "4000", "Income"));
            income.setFund(bank.getFund()); income.setCredit("12.00");
            DrillThroughCoordinator.configureOpener(id ->
            {
                assertEquals(AppPanelId.PERIOD_CLOSE_RUNS, id);
                context.set(DrillThroughCoordinator.consumeContext(id));
            });
            button("journalWorkspaceSaveButton").fire();
            return null;
        });
        await(() -> ((Label) panel.root().lookup("#journalWorkspaceStatusLabel")).getText().contains("closed"));
        FxTestSupport.onFx(() ->
        {
            assertFalse(panel.root().lookup("#journalClosedRangeLink").isVisible());
            FxTestSupport.setPeriodCloseEnabled(MainWindow.sharedSessionState(), true);
            return null;
        });
        await(() -> {
            var link = (Hyperlink) panel.root().lookup("#journalClosedRangeLink");
            return link.isVisible() && link.getHeight() > 0;
        });
        FxTestSupport.onFx(() ->
        {
            var link = (Hyperlink) panel.root().lookup("#journalClosedRangeLink");
            panel.root().applyCss();
            ((javafx.scene.Parent) panel.root()).layout();
            var clip = panel.root().localToScene(panel.root().getLayoutBounds());
            var bounds = link.localToScene(link.getBoundsInLocal());
            assertTrue(bounds.getMinY() >= clip.getMinY() - 1 && bounds.getMaxY() <= clip.getMaxY() + 1,
                    "Affected-range navigation must be reachable from Entry");
            link.fire();
            assertTrue(panel.hasUnsavedChanges());
            assertEquals("12.00", table().getItems().get(0).getDebit());
            assertEquals("12.00", table().getItems().get(1).getCredit());
            assertEquals(java.time.LocalDate.of(2026, 2, 10), ((DatePicker) FxTestSupport.findById(panel.root(), "journalEntryDate")).getValue());
            assertEquals(closed.id(), PeriodCloseNavigation.parse(context.get()).orElseThrow().rangeId());
            return null;
        });
        assertEquals(before, UiServiceRegistry.transactionEntry().search(null, null, "", 100).size());
        assertTrue(UiServiceRegistry.periodCloseRangeService().loadRange(closed.id()).closed());
    }

    @Test
    @SuppressWarnings("unchecked")
    void expenseFunctionChoiceIsExposedInTheRealSharedJournal() throws Exception
    {
        var event = UiServiceRegistry.activityAdmin().save(new ActivityCommand(null, "FUNC_EVENT", "Functional event", true));
        FxTestSupport.onFx(() ->
        {
            panel = new JournalWorkspaceCompliancePanel();
            stage = new Stage(); stage.setScene(new Scene(new VBox(panel.root()), 950, 700)); stage.show();
            panel.onPanelShown(); return null;
        });
        await(() -> choices("journalSelectedFund").getItems().size() >= 2);
        FxTestSupport.onFx(() ->
        {
            assertTrue(table().getColumns().stream().anyMatch(c -> "Expense function".equals(c.getText())),
                    "The adopted independent function must be explicitly selectable in Entry Lines");
            ((DatePicker)FxTestSupport.findById(panel.root(), "journalEntryDate")).setValue(java.time.LocalDate.of(2026, 2, 1));
            var expense = table().getItems().get(0); var bank = table().getItems().get(1);
            expense.setAccount(new TransactionLineEditorModel.Option(fixture.expense(), "5000", "Expense"));
            expense.setFund(new TransactionLineEditorModel.Option(fixture.source(), "GENERAL", "General")); expense.setDebit("10.1200");
            expense.setActivity(new TransactionLineEditorModel.Option(event.id(), event.code(), event.name()));
            bank.setAccount(new TransactionLineEditorModel.Option(fixture.bank(), "1000", "Bank")); bank.setFund(expense.getFund()); bank.setCredit("10.1200");
            assertEquals("", expense.expenseFunction.get(), "Expense purpose must not be inferred from Event/account");
            openEntryLines();
            commitExactMoneyCell(0, "debit", "$10.1200");
            commitExactMoneyCell(1, "credit", "10.1200");
            editExpenseFunction("AR"); assertTrue(panel.hasUnsavedChanges());
            button("journalWorkspaceSaveButton").fire(); return null;
        });
        await(() -> !panel.hasUnsavedChanges());
        var saved = UiServiceRegistry.transactionEntry().search(null, null, "", 20).stream()
                .filter(t -> t.lines().stream().anyMatch(l -> l.expenseFunction() != null)).findFirst().orElseThrow();
        assertEquals(org.nonprofitbookkeeping.model.ExpenseFunction.AR, saved.lines().get(0).expenseFunction());
        assertEquals("10.1200", saved.lines().get(0).debit().toPlainString()); assertNull(saved.lines().get(1).expenseFunction());
        FxTestSupport.onFx(() ->
        {
            editExpenseFunction("OA"); assertTrue(panel.hasUnsavedChanges(), "Function-only commits must protect the shared draft");
            panel.onPanelShown(); assertEquals("OA", table().getItems().get(0).expenseFunction.get());
            panel.onSave(); return null;
        });
        await(() -> !panel.hasUnsavedChanges());
        assertEquals(org.nonprofitbookkeeping.model.ExpenseFunction.OA, UiServiceRegistry.transactionEntry().load(saved.id()).lines().get(0).expenseFunction());
        assertEquals("10.1200", UiServiceRegistry.transactionEntry().load(saved.id()).lines().get(0).debit().toPlainString());
        assertEquals(2, UiServiceRegistry.transactionEntry().search(null, null, "", 20).size());
        FxTestSupport.onFx(() ->
        {
            panel.root().setStyle("-fx-font-size: 20px;");
            stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
            var column = table().getColumns().stream().filter(c -> "Expense function".equals(c.getText())).findFirst().orElseThrow();
            assertTrue(column.isResizable()); assertTrue(column.isSortable()); assertTrue(column.isReorderable());
            table().scrollToColumn(column); table().applyCss(); table().layout();
            assertTrue(table().lookupAll(".scroll-bar").stream().map(ScrollBar.class::cast)
                    .anyMatch(b -> b.getOrientation() == javafx.geometry.Orientation.HORIZONTAL && b.isVisible() && b.getMax() > b.getMin()));
            var cell = table().lookupAll(".table-cell").stream().map(TableCell.class::cast)
                    .filter(c -> c.getIndex() == 0 && c.getTableColumn() == column).findFirst().orElseThrow();
            var bounds = cell.localToScene(cell.getBoundsInLocal()); var tableBounds = table().localToScene(table().getBoundsInLocal());
            assertTrue(bounds.getMinX() >= tableBounds.getMinX() - 1 && bounds.getMaxX() <= tableBounds.getMaxX() + 1,
                    "Expense purpose must remain reachable in the actual table viewport at laptop size and larger text");
            MainWindow.sharedSessionState().setAuthenticatedUser(UiPermissionTestSessions.viewer());
            assertTrue(button("journalWorkspaceSaveButton").isDisabled());
            MainWindow.sharedSessionState().setAuthenticatedUser(UiPermissionTestSessions.manager()); return null;
        });
        // Another purpose-unknown expense must disappear under the explicit Event filter.
        UiServiceRegistry.transactionEntry().enter(new org.nonprofitbookkeeping.service.TransactionCommand(java.time.LocalDate.of(2026, 2, 1), null, "Unknown purpose", null,
                List.of(org.nonprofitbookkeeping.service.FundTransferTestFixture.line(fixture.expense(), fixture.source(), "20", "0"),
                        org.nonprofitbookkeeping.service.FundTransferTestFixture.line(fixture.bank(), fixture.source(), "0", "20"))));
        var report = FxTestSupport.onFx(() ->
        {
            var reports = new ReportLibraryPanel(); stage.setScene(new Scene(new VBox(reports.root()), 950, 700)); stage.show(); return reports;
        });
        FxTestSupport.onFx(() ->
        {
            ((DatePicker)report.root().lookup("#reportLibraryStartDate")).setValue(java.time.LocalDate.of(2026, 2, 1));
            ((DatePicker)report.root().lookup("#reportLibraryEndDate")).setValue(java.time.LocalDate.of(2026, 2, 1));
            ((ListView<org.nonprofitbookkeeping.report.ReportDefinition>)report.root().lookup("#reportLibraryReportList"))
                    .getSelectionModel().select(org.nonprofitbookkeeping.report.ReportDefinition.FUNCTIONAL_EXPENSES); return null;
        });
        await(() -> ((ComboBox<org.nonprofitbookkeeping.report.AssetInventoryReportQueryService.FilterOption>)
                report.root().lookup("#reportLibrarySubject")).getItems().stream()
                .anyMatch(option -> option != null && event.id().equals(option.id())), "Report event filter did not load");
        FxTestSupport.onFx(() ->
        {
            var events = (ComboBox<org.nonprofitbookkeeping.report.AssetInventoryReportQueryService.FilterOption>)report.root().lookup("#reportLibrarySubject");
            assertTrue(events.isVisible());
            events.getSelectionModel().select(events.getItems().stream().filter(o -> o != null && o.id().equals(event.id())).findFirst().orElseThrow());
            ((Button)report.root().lookup("#reportLibraryRun")).fire(); return null;
        });
        await(() ->
        {
            var rows = functionalExpensePreview();
            return rows != null && rows.getItems().stream().anyMatch(r -> "GL CONTROL".equals(r.value("record"))
                    && new java.math.BigDecimal("10.1200").equals(r.value("net")));
        }, "Filtered functional-expense preview did not show the expected total");
        FxTestSupport.onFx(() ->
        {
            var rows = functionalExpensePreview();
            rows.getSelectionModel().select(rows.getItems().stream().filter(r -> "DETAIL".equals(r.value("record"))).findFirst().orElseThrow());
            var opened = new java.util.concurrent.atomic.AtomicReference<String>();
            DrillThroughCoordinator.configureOpener(id -> opened.set(DrillThroughCoordinator.consumeContext(id)));
            ((Button)rows.getScene().lookup("#supplementalReportRepair")).fire();
            assertTrue(opened.get().contains("Txn #" + saved.id()));
            var events = (ComboBox<?>)report.root().lookup("#reportLibrarySubject"); events.getSelectionModel().selectFirst();
            ((Button)report.root().lookup("#reportLibraryRun")).fire(); return null;
        });
        await(() ->
        {
            var rows = functionalExpensePreview();
            return rows != null && rows.getItems().stream().anyMatch(r -> "GL CONTROL".equals(r.value("record")) && new java.math.BigDecimal("30.1200").equals(r.value("net")));
        }, "Unfiltered functional-expense preview did not show the expected total");
    }

    @SuppressWarnings("unchecked")
    private TableView<org.nonprofitbookkeeping.report.ReportTableModel.Row> functionalExpensePreview()
    {
        return javafx.stage.Window.getWindows().stream()
                .filter(window -> window instanceof Stage preview && preview.getOwner() == stage)
                .filter(window -> "reportLibraryPreviewWindow".equals(window.getScene().getRoot().getId()))
                .map(window -> (TableView<org.nonprofitbookkeeping.report.ReportTableModel.Row>)
                        window.getScene().lookup("#report-table-functional-expenses"))
                .filter(java.util.Objects::nonNull)
                .findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private void commitExactMoneyCell(int row, String id, String text)
    {
        var column = (TableColumn<JournalWorkspacePanel.EditorLine, String>)table().getColumns().stream()
                .filter(c -> id.equals(c.getId())).findFirst().orElseThrow();
        table().scrollToColumn(column); table().applyCss(); table().layout(); table().edit(row, column);
        var cell = table().lookupAll(".table-cell").stream().map(TableCell.class::cast)
                .filter(c -> c.getIndex() == row && c.getTableColumn() == column).findFirst().orElseThrow();
        var editor = (TextField)cell.getGraphic();
        assertEquals("10.1200", editor.getText());
        editor.setText(text); editor.fireEvent(new javafx.event.ActionEvent());
    }

    @SuppressWarnings("unchecked")
    private void editExpenseFunction(String code)
    {
        var column = (TableColumn<JournalWorkspacePanel.EditorLine, String>)table().getColumns().stream()
                .filter(c -> "Expense function".equals(c.getText())).findFirst().orElseThrow();
        table().scrollToColumn(column); table().applyCss(); table().layout(); table().edit(0, column);
        var cell = table().lookupAll(".table-cell").stream().map(TableCell.class::cast)
                .filter(c -> c.getIndex() == 0 && c.getTableColumn() == column).findFirst().orElseThrow();
        assertTrue(cell.isEditing(), "Initializing the choice must not prematurely commit it");
        var editor = (ComboBox<String>)cell.getGraphic(); assertTrue(editor.getItems().containsAll(List.of("", "AR", "OA", "FR")));
        editor.getSelectionModel().select(code); assertEquals(code, table().getItems().get(0).expenseFunction.get());
    }

    @Test
    void bankLineFactsSaveReloadAndProtectAnUnsavedPaymentOnlyChange() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            panel = new JournalWorkspaceCompliancePanel();
            stage = new Stage(); stage.setScene(new Scene(new VBox(panel.root()), 950, 700)); stage.show();
            panel.onPanelShown(); return null;
        });
        await(() -> choices("journalSelectedFund").getItems().size() >= 2);
        FxTestSupport.onFx(() ->
        {
            var expense = table().getItems().get(0); var bank = table().getItems().get(1);
            expense.setAccount(new TransactionLineEditorModel.Option(fixture.expense(), "5000", "Expense"));
            expense.setFund(new TransactionLineEditorModel.Option(fixture.source(), "GENERAL", "General")); expense.setDebit("10");
            bank.setAccount(new TransactionLineEditorModel.Option(fixture.bank(), "1000", "Bank"));
            bank.setFund(expense.getFund()); bank.setCredit("10");
            bank.paymentMethod.set("CHECK"); bank.paymentReference.set("000123");
            bank.paymentIssued.set("2026-02-01"); bank.paymentDelivered.set("2026-02-02");
            button("journalWorkspaceSaveButton").fire(); return null;
        });
        await(() -> !panel.hasUnsavedChanges());
        var saved = UiServiceRegistry.transactionEntry().search(null, null, "000123", 20).get(0);
        assertEquals("000123", saved.lines().get(1).payment().reference());
        FxTestSupport.onFx(() ->
        {
            openEntryLines();
            var method = (TableColumn<JournalWorkspacePanel.EditorLine, String>) table().getColumns().stream()
                    .filter(c -> "Payment method".equals(c.getText())).findFirst().orElseThrow();
            table().scrollToColumn(method); table().applyCss(); table().layout(); table().edit(1, method);
            var cell = table().lookupAll(".table-cell").stream().map(TableCell.class::cast)
                    .filter(c -> c.getIndex() == 1 && c.getTableColumn() == method).findFirst().orElseThrow();
            assertTrue(cell.isEditing(), "Initialization must not commit the method cell");
            ((ComboBox<String>) cell.getGraphic()).getSelectionModel().select("EFT");
            assertEquals("EFT", table().getItems().get(1).paymentMethod.get());
            assertTrue(panel.hasUnsavedChanges());
            table().getItems().get(1).paymentReference.set("000124");
            assertTrue(panel.hasUnsavedChanges(), "Reference-only changes must protect the draft");
            panel.onPanelShown(); return null;
        });
        await(() -> choices("journalSelectedFund").getItems().size() >= 2);
        FxTestSupport.onFx(() ->
        {
            assertEquals("000124", table().getItems().get(1).paymentReference.get());
            assertTrue(panel.hasUnsavedChanges());
            assertNotNull(field("journalPaymentBankFilter"));
            assertTrue(table().getColumns().stream().anyMatch(c -> "Check / Reference".equals(c.getText())));
            MainWindow.sharedSessionState().setAuthenticatedUser(UiPermissionTestSessions.viewer());
            assertTrue(button("journalWorkspaceSaveButton").isDisabled());
            return null;
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void explicitNmrRecipientUsesRealJournalSaveReloadAndProtectsRecipientOnlyDraft() throws Exception
    {
        var session = MainWindow.sharedSessionState();
        org.nonprofitbookkeeping.service.NmrItemTestFixture nmr;
        try (var jpa = new org.nonprofitbookkeeping.persistence.Jpa(Path.of(session.databaseSelection().activeDatabasePath())))
        {
            nmr = org.nonprofitbookkeeping.service.NmrItemTestFixture.seed(jpa);
        }
        FxTestSupport.onFx(() ->
        {
            session.setMultiCompany(new MultiCompanyState("NMR_DETAIL", List.of("DEFAULT", "NMR_DETAIL")));
            var now = java.time.Instant.now();
            session.setAuthenticatedUser(new AuthenticatedUserSession(9001L, "operator", "Operator", "NMR_DETAIL",
                    java.util.Set.of(org.nonprofitbookkeeping.service.ReservedSecurityRole.ACCOUNTANT), now, now));
            panel = new JournalWorkspaceCompliancePanel();
            stage = new Stage(); stage.setScene(new Scene(new VBox(panel.root()), 950, 700)); stage.show();
            panel.onPanelShown(); return null;
        });
        await(() -> choices("journalSelectedFund").getItems().stream().anyMatch(o -> o.id().equals(nmr.fund())));
        FxTestSupport.onFx(() ->
        {
            ((DatePicker)FxTestSupport.findById(panel.root(), "journalEntryDate")).setValue(org.nonprofitbookkeeping.service.NmrItemTestFixture.DATE);
            var cash = table().getItems().get(0); var liability = table().getItems().get(1);
            cash.setAccount(new TransactionLineEditorModel.Option(nmr.cash(), "1000", "Cash"));
            cash.setFund(new TransactionLineEditorModel.Option(nmr.fund(), "GENERAL", "General")); cash.setDebit("20");
            liability.setAccount(new TransactionLineEditorModel.Option(nmr.liability(), "2300", "Liability"));
            liability.setFund(cash.getFund()); liability.setCredit("20");
            liability.setActivity(new TransactionLineEditorModel.Option(nmr.event(), "EVENT", "Synthetic event"));
            ((CheckBox)panel.root().lookup("#journalSupplementalOTHER_LIABILITY")).fire();
            TabPane tabs = (TabPane)panel.root().lookup("#journalSupplementalTabs");
            tabs.getSelectionModel().select(tabs.getTabs().stream().filter(t -> t.getText().equals("Other Liabilities")).findFirst().orElseThrow());
            stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
            var details = (TableView<JournalWorkspacePanel.SupplementalRow>)panel.root().lookup("#journalWorkspaceSupplementalOTHER_LIABILITYTable");
            var row = new JournalWorkspacePanel.SupplementalRow();
            row.setItemId(java.util.UUID.randomUUID().toString()); row.setItemEffect("INCREASE"); row.setTransactionLine("2");
            row.setDescription("Explicit NMR item"); row.setAmount("20"); details.getItems().add(row);
            var column = (TableColumn<JournalWorkspacePanel.SupplementalRow, TransactionLineEditorModel.Option>)details.getColumns().stream()
                    .filter(c -> "NMR recipient".equals(c.getText())).findFirst().orElseThrow();
            details.scrollToColumn(column); details.applyCss(); details.layout(); details.edit(0, column);
            var cell = details.lookupAll(".table-cell").stream().map(TableCell.class::cast)
                    .filter(c -> c.getIndex() == 0 && c.getTableColumn() == column).findFirst().orElseThrow();
            assertTrue(cell.isEditing());
            var combo = (ComboBox<TransactionLineEditorModel.Option>)cell.getGraphic();
            combo.getSelectionModel().select(combo.getItems().stream().filter(o -> o != null && o.id().equals(nmr.recipient())).findFirst().orElseThrow());
            assertEquals(nmr.recipient(), row.nmrRecipient.get().id());
            var movementColumn = (TableColumn<JournalWorkspacePanel.SupplementalRow, String>)details.getColumns().stream()
                    .filter(c -> "NMR movement".equals(c.getText())).findFirst().orElseThrow();
            details.scrollToColumn(movementColumn); details.applyCss(); details.layout(); details.edit(0, movementColumn);
            var movementCell = details.lookupAll(".table-cell").stream().map(TableCell.class::cast)
                    .filter(c -> c.getIndex() == 0 && c.getTableColumn() == movementColumn).findFirst().orElseThrow();
            assertTrue(movementCell.isEditing());
            ((ComboBox<String>)movementCell.getGraphic()).getSelectionModel().select("COLLECTION");
            assertEquals("COLLECTION", row.nmrMovement.get());
            editNmrEvidence(details, "external/collection/001");
            var capabilityChanges = new java.util.concurrent.atomic.AtomicInteger();
            panel.setCommandCapabilitiesChangedListener(capabilityChanges::incrementAndGet);
            button("journalWorkspaceSaveButton").fire();
            assertTrue(button("journalWorkspaceSaveButton").isDisabled());
            assertTrue(button("journalWorkspaceNewButton").isDisabled());
            assertFalse(panel.commandCapabilities().contains(AppCommand.SAVE_ACTIVE));
            assertEquals(1, capabilityChanges.get());
            panel.onSave(); panel.onNew(); return null;
        });
        await(() -> !panel.hasUnsavedChanges());
        await(() -> Thread.getAllStackTraces().keySet().stream()
                .noneMatch(t -> t.isAlive() && t.getName().equals("journal-workspace-save")));
        assertEquals(1, UiServiceRegistry.transactionEntry().search(null, null, "", 20).size(),
                "Repeated button/File Save commands must represent one NMR receipt");
        FxTestSupport.onFx(() ->
        {
            assertFalse(button("journalWorkspaceSaveButton").isDisabled());
            assertTrue(panel.commandCapabilities().contains(AppCommand.SAVE_ACTIVE)); return null;
        });
        var saved = UiServiceRegistry.transactionEntry().search(null, null, "", 20).get(0);
        assertEquals(nmr.recipient(), saved.supplementalLines().get(0).nmrRecipientId());
        assertEquals("COLLECTION", saved.supplementalLines().get(0).nmrMovement());
        assertEquals("external/collection/001", saved.supplementalLines().get(0).nmrEvidenceReference());
        FxTestSupport.onFx(() ->
        {
            var details = (TableView<JournalWorkspacePanel.SupplementalRow>)panel.root().lookup("#journalWorkspaceSupplementalOTHER_LIABILITYTable");
            editNmrEvidence(details, "external/collection/002");
            assertTrue(panel.hasUnsavedChanges(), "Evidence-only cell commits protect the shared Journal draft");
            button("journalWorkspaceSaveButton").fire(); return null;
        });
        await(() -> !panel.hasUnsavedChanges());
        assertEquals("external/collection/002", UiServiceRegistry.transactionEntry().load(saved.id()).supplementalLines().get(0).nmrEvidenceReference());
        assertEquals("20.0000", UiServiceRegistry.supplementalOpenItems().queryNmr(org.nonprofitbookkeeping.service.NmrItemTestFixture.DATE)
                .items().get(0).openBalance().toPlainString());
        FxTestSupport.onFx(() ->
        {
            var details = (TableView<JournalWorkspacePanel.SupplementalRow>)panel.root().lookup("#journalWorkspaceSupplementalOTHER_LIABILITYTable");
            assertEquals(nmr.recipient(), details.getItems().get(0).nmrRecipient.get().id(), "Save reload retains stable recipient");
            var column = (TableColumn<JournalWorkspacePanel.SupplementalRow, TransactionLineEditorModel.Option>)details.getColumns().stream()
                    .filter(c -> "NMR recipient".equals(c.getText())).findFirst().orElseThrow();
            details.scrollToColumn(column); details.applyCss(); details.layout(); details.edit(0, column);
            var cell = details.lookupAll(".table-cell").stream().map(TableCell.class::cast)
                    .filter(c -> c.getIndex() == 0 && c.getTableColumn() == column).findFirst().orElseThrow();
            ((ComboBox<?>)cell.getGraphic()).getSelectionModel().select(0);
            assertTrue(panel.hasUnsavedChanges(), "Recipient-only edits protect the transaction draft");
            for (int index = 0; index < 60; index++) details.getItems().add(new JournalWorkspacePanel.SupplementalRow());
            stage.setWidth(520);
            stage.setHeight(550);
            panel.root().setStyle("-fx-font-size: 20px;");
            ((TabPane)panel.root().lookup("#journalWorkPanes")).getSelectionModel().select(4);
            stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
            assertCompactSupplementalControls(details);
            assertEquals(0, details.getMinWidth()); assertEquals(0, details.getMinHeight());
            return null;
        });
        // Let JavaFX pulse the table VirtualFlow after the font and window changes.
        await(() ->
        {
            var details = (TableView<?>)panel.root().lookup("#journalWorkspaceSupplementalOTHER_LIABILITYTable");
            details.applyCss(); details.layout();
            return details.lookupAll(".scroll-bar").stream().map(ScrollBar.class::cast).filter(ScrollBar::isVisible).count() >= 2;
        });
        FxTestSupport.onFx(() ->
        {
            var details = (TableView<?>)panel.root().lookup("#journalWorkspaceSupplementalOTHER_LIABILITYTable");
            for (var orientation : javafx.geometry.Orientation.values())
            {
                assertTrue(details.lookupAll(".scroll-bar").stream().map(ScrollBar.class::cast)
                        .anyMatch(bar -> bar.getOrientation() == orientation && bar.isVisible()), "Supplemental table overflows in " + orientation);
            }
            assertCompactSupplementalControls(details);
            var now = java.time.Instant.now();
            session.setAuthenticatedUser(new AuthenticatedUserSession(9001L, "operator", "Operator", "NMR_DETAIL",
                    java.util.Set.of(org.nonprofitbookkeeping.service.ReservedSecurityRole.VIEWER), now, now));
            assertTrue(button("journalWorkspaceSaveButton").isDisabled());
            return null;
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void merchantFactsUseSharedJournalSavePreservePrecisionAndExposeRealScrolling() throws Exception
    {
        var session = MainWindow.sharedSessionState();
        org.nonprofitbookkeeping.service.MerchantSettlementTestFixture merchant;
        long transaction;
        try (var jpa = new org.nonprofitbookkeeping.persistence.Jpa(Path.of(session.databaseSelection().activeDatabasePath())))
        {
            merchant = org.nonprofitbookkeeping.service.MerchantSettlementTestFixture.seed(jpa);
            var entry = merchant.nmr().base().entry(jpa);
            entry.enter(merchant.receipt());
            transaction = entry.enter(merchant.payout(null)).id();
        }
        FxTestSupport.onFx(() ->
        {
            session.setMultiCompany(new MultiCompanyState("NMR_DETAIL", List.of("DEFAULT", "NMR_DETAIL")));
            var now = java.time.Instant.now();
            session.setAuthenticatedUser(new AuthenticatedUserSession(9001L, "operator", "Operator", "NMR_DETAIL",
                    java.util.Set.of(org.nonprofitbookkeeping.service.ReservedSecurityRole.ACCOUNTANT), now, now));
            panel = new JournalWorkspaceCompliancePanel();
            stage = new Stage(); stage.setScene(new Scene(new VBox(panel.root()), 950, 700)); stage.show();
            DrillThroughCoordinator.openTransactionEditorWithContext("Edit transaction Txn #" + transaction);
            panel.onPanelShown(); return null;
        });
        await(() ->
        {
            var details = (TableView<?>)panel.root().lookup("#journalWorkspaceSupplementalRECEIVABLETable");
            return details != null && details.getItems().size() == 1;
        });
        FxTestSupport.onFx(() ->
        {
            var tabs = (TabPane)panel.root().lookup("#journalSupplementalTabs");
            tabs.getSelectionModel().select(tabs.getTabs().stream().filter(t -> t.getText().equals("Receivables")).findFirst().orElseThrow());
            stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
            var details = (TableView<JournalWorkspacePanel.SupplementalRow>)panel.root().lookup("#journalWorkspaceSupplementalRECEIVABLETable");
            var column = (TableColumn<JournalWorkspacePanel.SupplementalRow, String>)details.getColumns().stream().filter(c -> "Merchant role".equals(c.getText())).findFirst().orElseThrow();
            details.scrollToColumn(column); details.applyCss(); details.layout(); details.edit(0, column);
            var cell = details.lookupAll(".table-cell").stream().map(TableCell.class::cast)
                    .filter(c -> c.getIndex() == 0 && c.getTableColumn() == column).findFirst().orElseThrow();
            assertTrue(cell.isEditing()); ((ComboBox<String>)cell.getGraphic()).getSelectionModel().select("SETTLEMENT");
            editMerchantText(details, "Observed withholding", "30.1234");
            editMerchantText(details, "Observation / settlement evidence", "processor/observed/001");
            editMerchantText(details, "Payout lines", "1"); editMerchantText(details, "Fee lines", "2");
            assertTrue(panel.hasUnsavedChanges()); button("journalWorkspaceSaveButton").fire(); return null;
        });
        await(() -> !panel.hasUnsavedChanges());
        var facts = UiServiceRegistry.transactionEntry().load(transaction).supplementalLines().get(0).merchantSettlement();
        assertNotNull(facts); assertEquals("SETTLEMENT", facts.role()); assertEquals("30.1234", facts.withheldUnconfirmed().toPlainString()); assertEquals(2, facts.components().size());
        FxTestSupport.onFx(() ->
        {
            var details = (TableView<JournalWorkspacePanel.SupplementalRow>)panel.root().lookup("#journalWorkspaceSupplementalRECEIVABLETable");
            editMerchantText(details, "Observation / settlement evidence", "processor/observed/002");
            assertTrue(panel.hasUnsavedChanges(), "Evidence-only commits protect the shared draft");
            panel.onSave(); return null;
        });
        await(() -> !panel.hasUnsavedChanges());
        facts = UiServiceRegistry.transactionEntry().load(transaction).supplementalLines().get(0).merchantSettlement();
        assertEquals("30.1234", facts.withheldUnconfirmed().toPlainString(), "Display formatting must not round unchanged stored precision");
        assertEquals("processor/observed/002", facts.evidenceReference());
        FxTestSupport.onFx(() ->
        {
            var details = (TableView<JournalWorkspacePanel.SupplementalRow>)panel.root().lookup("#journalWorkspaceSupplementalRECEIVABLETable");
            editMerchantText(details, "Observed withholding", ""); panel.onSave(); return null;
        });
        await(() -> !panel.hasUnsavedChanges());
        assertNull(UiServiceRegistry.transactionEntry().load(transaction).supplementalLines().get(0).merchantSettlement().withheldUnconfirmed(), "Blank remains unknown rather than an invented zero");
        FxTestSupport.onFx(() ->
        {
            var details = (TableView<JournalWorkspacePanel.SupplementalRow>)panel.root().lookup("#journalWorkspaceSupplementalRECEIVABLETable");
            for (int index = 0; index < 60; index++) details.getItems().add(new JournalWorkspacePanel.SupplementalRow());
            stage.setWidth(520);
            stage.setHeight(550);
            panel.root().setStyle("-fx-font-size: 20px;");
            ((TabPane)panel.root().lookup("#journalWorkPanes")).getSelectionModel().select(4);
            stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
            assertCompactSupplementalControls(details);
            assertEquals(0, details.getMinWidth()); assertEquals(0, details.getMinHeight()); return null;
        });
        await(() ->
        {
            var details = (TableView<?>)panel.root().lookup("#journalWorkspaceSupplementalRECEIVABLETable"); details.applyCss(); details.layout();
            return details.lookupAll(".scroll-bar").stream().map(ScrollBar.class::cast).filter(ScrollBar::isVisible).count() >= 2;
        });
        FxTestSupport.onFx(() ->
        {
            var details = (TableView<?>)panel.root().lookup("#journalWorkspaceSupplementalRECEIVABLETable");
            for (var orientation : javafx.geometry.Orientation.values())
            {
                assertTrue(details.lookupAll(".scroll-bar").stream().map(ScrollBar.class::cast).anyMatch(bar -> bar.getOrientation() == orientation && bar.isVisible()));
            }
            assertCompactSupplementalControls(details);
            var now = java.time.Instant.now();
            session.setAuthenticatedUser(new AuthenticatedUserSession(9001L, "operator", "Operator", "NMR_DETAIL",
                    java.util.Set.of(org.nonprofitbookkeeping.service.ReservedSecurityRole.VIEWER), now, now));
            assertTrue(button("journalWorkspaceSaveButton").isDisabled()); return null;
        });
    }

    private static void assertCompactSupplementalControls(TableView<?> table)
    {
        VBox content = assertInstanceOf(VBox.class, table.getParent());
        assertEquals(2, content.getChildren().size(), "Only local actions and the table occupy the editor");
        var actions = assertInstanceOf(javafx.scene.layout.FlowPane.class, content.getChildren().get(0));
        assertTrue(table.getHeight() > actions.getHeight(),
                () -> "Supplemental table height " + table.getHeight() + " must exceed the action bar height " + actions.getHeight());
        assertEquals(3, actions.getChildren().size());
        for (var node : actions.getChildren())
        {
            Button action = assertInstanceOf(Button.class, node);
            assertTrue(action.isVisible());
            assertNotNull(action.getTooltip());
            assertTrue(action.getTooltip().getText().length() <= 100, "Hover instructions stay concise");
        }
    }

    @SuppressWarnings("unchecked")
    private static void editMerchantText(TableView<JournalWorkspacePanel.SupplementalRow> table, String title, String value)
    {
        var column = (TableColumn<JournalWorkspacePanel.SupplementalRow, String>)table.getColumns().stream().filter(c -> title.equals(c.getText())).findFirst().orElseThrow();
        table.scrollToColumn(column); table.applyCss(); table.layout(); table.edit(0, column);
        var cell = table.lookupAll(".table-cell").stream().map(TableCell.class::cast).filter(c -> c.getIndex() == 0 && c.getTableColumn() == column).findFirst().orElseThrow();
        assertTrue(cell.isEditing()); var editor = (TextField)cell.getGraphic(); editor.setText(value); editor.fireEvent(new javafx.event.ActionEvent());
    }

    @SuppressWarnings("unchecked")
    private static void editNmrEvidence(TableView<JournalWorkspacePanel.SupplementalRow> table, String value)
    {
        var column = (TableColumn<JournalWorkspacePanel.SupplementalRow, String>)table.getColumns().stream()
                .filter(c -> "NMR evidence".equals(c.getText())).findFirst().orElseThrow();
        table.scrollToColumn(column); table.applyCss(); table.layout(); table.edit(0, column);
        var cell = table.lookupAll(".table-cell").stream().map(TableCell.class::cast)
                .filter(c -> c.getIndex() == 0 && c.getTableColumn() == column).findFirst().orElseThrow();
        assertTrue(cell.isEditing());
        var editor = (TextField)cell.getGraphic(); editor.setText(value); editor.fireEvent(new javafx.event.ActionEvent());
    }

    private static void await(BooleanSupplier condition) throws Exception
    {
        await(condition, "Journal operation did not finish");
    }

    private static void await(BooleanSupplier condition, String message) throws Exception
    {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        while (!FxTestSupport.onFx(condition::getAsBoolean))
        {
            assertTrue(System.nanoTime() < deadline, message);
            Thread.sleep(25);
        }
    }

    private void openEntryLines()
    {
        ((TabPane) panel.root().lookup("#journalWorkPanes")).getSelectionModel().select(2);
        stage.getScene().getRoot().applyCss();
        stage.getScene().getRoot().layout();
    }

    @SuppressWarnings("unchecked")
    private TableView<JournalWorkspacePanel.EditorLine> table()
    {
        return (TableView<JournalWorkspacePanel.EditorLine>) FxTestSupport.findById(panel.root(), "journalWorkspaceEntryLineTable");
    }

    @SuppressWarnings("unchecked")
    private ComboBox<TransactionLineEditorModel.Option> choices(String id)
    {
        return (ComboBox<TransactionLineEditorModel.Option>) FxTestSupport.findById(panel.root(), id);
    }

    private TextField field(String id)
    {
        return (TextField) FxTestSupport.findById(panel.root(), id);
    }

    private Button button(String id)
    {
        return (Button) FxTestSupport.findById(panel.root(), id);
    }
}
