package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.nonprofitbookkeeping.model.DatabaseSelectionState;
import org.nonprofitbookkeeping.model.MultiCompanyState;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.BankReconciliationMutationIntegrityTest;
import org.nonprofitbookkeeping.service.BankingWorkspaceQuery.AccountView;
import org.nonprofitbookkeeping.service.BankingWorkspaceQuery.CheckbookRow;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock("ui-service-registry")
class CheckbookLedgerPanelTest
{
    @Test
    void accountSearchAndRowActionsUseTheRealWindowsAndProtectTheJournalDraft(@TempDir Path directory) throws Exception
    {
        FxTestSupport.initToolkitOrSkip();
        var session = MainWindow.sharedSessionState();
        var previousDatabase = session.databaseSelection();
        var previousCompany = session.multiCompany();
        var previousUser = session.authenticatedUser();
        var previousPeriod = ActivePeriodContext.get();
        var database = directory.resolve("checkbook-ui");
        try (var jpa = new Jpa(database); var em = jpa.em())
        {
            BankReconciliationMutationIntegrityTest.seed(jpa);
            em.getTransaction().begin();
            em.createNativeQuery("""
                    insert into app_user(id, username, display_name, is_active, created_at, updated_at)
                    values(9001, 'operator', 'Operator', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """).executeUpdate();
            em.getTransaction().commit();
        }
        var owner = new java.util.concurrent.atomic.AtomicReference<Stage>();
        try
        {
            UiServiceRegistry.reconnectToDatabase(database);
            PanelHost host = FxTestSupport.onFx(() -> {
                Platform.setImplicitExit(false);
                session.setDatabaseSelection(new DatabaseSelectionState(database.toString(), List.of(database.toString())));
                session.setMultiCompany(new MultiCompanyState("SCA", List.of("SCA")));
                session.setAuthenticatedUser(UiPermissionTestSessions.manager().withCompany("SCA",
                        java.util.Set.of(org.nonprofitbookkeeping.service.ReservedSecurityRole.MANAGER), java.time.Instant.now()));
                ActivePeriodContext.set(LocalDate.of(2026, 3, 1));
                var workspace = new PanelHost();
                var stage = new Stage();
                owner.set(stage);
                stage.setScene(new Scene(workspace, 1100, 740));
                stage.show();
                DrillThroughCoordinator.configureOpener(workspace::show);
                workspace.show(AppPanelId.JOURNAL_PANE);
                var memo = (TextArea) FxTestSupport.findById(workspace.activeRoot(), "journalEntryMemo");
                memo.setText("Unsaved draft");
                workspace.show(AppPanelId.CHECKBOOK_LEDGER);
                return workspace;
            });
            await(() -> ledger(host).getItems().size() == 1);
            FxTestSupport.onFx(() -> {
                var root = host.activeRoot();
                var stage = assertInstanceOf(Stage.class, root.getScene().getWindow());
                assertSame(owner.get(), stage.getOwner());
                assertTrue(stage.isResizable());
                var table = ledger(host);
                assertEquals(List.of("Running balance", "Net amount", "Date", "Statement date", "Check / transfer #",
                                "Payee", "Details / notes", "Budget category", "Fund", "Cleared"),
                        table.getVisibleLeafColumns().stream().map(TableColumn::getText).toList());
                assertNull(table.getVisibleLeafColumns().get(9).getCellData(0));
                var ending = (Label) FxTestSupport.findById(root, "checkbookEndingBalance");
                var balance = ending.getText();
                var search = (TextField) FxTestSupport.findById(root, "checkbookSearch");
                search.setText("receipt that does not exist");
                assertTrue(table.getItems().isEmpty());
                assertEquals(balance, ending.getText());
                search.clear();
                account(host).getSelectionModel().select(1);
                return null;
            });
            await(() -> ledger(host).getItems().stream().anyMatch(row -> row.transactionId() == 4003));
            FxTestSupport.onFx(() -> {
                account(host).getSelectionModel().select(0);
                return null;
            });
            await(() -> ledger(host).getItems().stream().anyMatch(row -> row.transactionId() == 4001));
            FxTestSupport.onFx(() -> {
                var row = renderedRow(host);
                Event.fireEvent(row, new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, MouseButton.PRIMARY, 2,
                        false, false, false, false, false, false, false, false, false, true, new PickResult(row, 1, 1)));
                assertEquals(AppPanelId.JOURNAL_PANE, host.activePanelId());
                assertTrue(host.activeCommandCapabilities().isEmpty());
                assertTrue(host.dirtyPanelTitles().contains("Journal"));
                return null;
            });
            await(() -> FxTestSupport.findById(host.activeRoot(), "journalInspectionLines") != null);
            FxTestSupport.onFx(() -> {
                var lines = (TableView<?>) FxTestSupport.findById(host.activeRoot(), "journalInspectionLines");
                assertFalse(lines.isEditable());
                assertEquals(2, lines.getItems().size());
                ((Button) FxTestSupport.findById(host.activeRoot(), "journalInspectionBack")).fire();
                assertEquals("Unsaved draft", ((TextArea) FxTestSupport.findById(host.activeRoot(), "journalEntryMemo")).getText());
                host.show(AppPanelId.CHECKBOOK_LEDGER);
                return null;
            });
            await(() -> ledger(host).getItems().size() == 1);
            FxTestSupport.onFx(() -> {
                var row = renderedRow(host);
                var bounds = row.localToScreen(row.getBoundsInLocal());
                Event.fireEvent(row, new ContextMenuEvent(ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                        1, 1, bounds.getMinX() + 1, bounds.getMinY() + 1, false, new PickResult(row, 1, 1)));
                var menu = Window.getWindows().stream().filter(ContextMenu.class::isInstance).map(ContextMenu.class::cast)
                        .filter(Window::isShowing).findFirst().orElseThrow();
                assertEquals(List.of("View Journal Entry", "Edit Journal Entry"), menu.getItems().stream().map(MenuItem::getText).toList());
                var edit = menu.getItems().get(1);
                menu.hide();
                Platform.runLater(() -> Window.getWindows().stream().filter(Window::isShowing)
                        .map(window -> window.getScene().getRoot()).filter(DialogPane.class::isInstance)
                        .map(DialogPane.class::cast).findFirst().ifPresent(pane -> ((Button) pane.lookupButton(ButtonType.OK)).fire()));
                edit.fire();
                return null;
            });
            await(() -> host.activePanelId() == AppPanelId.JOURNAL_PANE
                    && "Office supplies".equals(((TextArea) FxTestSupport.findById(host.activeRoot(), "journalEntryMemo")).getText()));
            FxTestSupport.onFx(() -> {
                assertTrue(host.activeCommandCapabilities().contains(AppCommand.SAVE_ACTIVE));
                assertFalse(host.dirtyPanelTitles().contains("Journal"));
                return null;
            });
        }
        finally
        {
            FxTestSupport.onFx(() -> {
                if (owner.get() != null) owner.get().close();
                DrillThroughCoordinator.configureOpener(null);
                session.setDatabaseSelection(previousDatabase);
                session.setMultiCompany(previousCompany);
                previousUser.ifPresentOrElse(session::setAuthenticatedUser, session::clearAuthenticatedUser);
                ActivePeriodContext.set(previousPeriod);
                return null;
            });
            UiServiceRegistry.reconnectToDatabase(Path.of(previousDatabase.activeDatabasePath()));
        }
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<AccountView> account(PanelHost host)
    {
        return (ComboBox<AccountView>) FxTestSupport.findById(host.activeRoot(), "checkbookBankAccount");
    }

    @SuppressWarnings("unchecked")
    private static TableView<CheckbookRow> ledger(PanelHost host)
    {
        return (TableView<CheckbookRow>) FxTestSupport.findById(host.activeRoot(), "checkbookLedgerTable");
    }

    private static TableRow<?> renderedRow(PanelHost host)
    {
        var root = (Parent) host.activeRoot();
        root.applyCss();
        root.layout();
        return ledger(host).lookupAll(".table-row-cell").stream().filter(TableRow.class::isInstance)
                .map(TableRow.class::cast).filter(row -> !row.isEmpty()).findFirst().orElseThrow();
    }

    private static void await(BooleanSupplier condition) throws InterruptedException
    {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!FxTestSupport.onFx(condition::getAsBoolean))
        {
            assertTrue(System.nanoTime() < deadline, "The checkbook or Journal view did not finish loading.");
            Thread.sleep(25);
        }
    }
}
