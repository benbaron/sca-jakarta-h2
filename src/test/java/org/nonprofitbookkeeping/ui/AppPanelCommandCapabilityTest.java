package org.nonprofitbookkeeping.ui;

import javafx.scene.Node;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppPanelCommandCapabilityTest
{
    @Test
    void unsupportedDefaultCannotReportHandledOrInvokeHook()
    {
        AtomicBoolean invoked = new AtomicBoolean();
        AppPanel panel = new StubPanel(Set.of(), invoked, false);

        AppPanel.RunCommandResult result = panel.executeCommand(AppCommand.NEW_ACTIVE);

        assertFalse(result.handled());
        assertFalse(invoked.get());
        assertTrue(result.message().contains("not available"));
    }

    @Test
    void declaredCapabilityReportsHandledOnlyAfterHookReturns()
    {
        AtomicBoolean invoked = new AtomicBoolean();
        AppPanel panel = new StubPanel(Set.of(AppCommand.NEW_ACTIVE), invoked, false);

        AppPanel.RunCommandResult result = panel.executeCommand(AppCommand.NEW_ACTIVE);

        assertTrue(result.handled());
        assertTrue(invoked.get());
    }

    @Test
    void commandFailureIsReportedAsNotHandled()
    {
        AppPanel panel = new StubPanel(
                Set.of(AppCommand.SAVE_ACTIVE),
                new AtomicBoolean(),
                true);

        AppPanel.RunCommandResult result = panel.executeCommand(AppCommand.SAVE_ACTIVE);

        assertFalse(result.handled());
        assertTrue(result.message().contains("Save failed"));
        assertTrue(result.message().contains("test failure"));
    }

    @Test
    void everyProductionDestinationHasAnExplicitCapabilityContract() throws Exception
    {
        Map<AppPanelId, Set<AppCommand>> expected = new EnumMap<>(AppPanelId.class);
        expected.put(AppPanelId.DASHBOARD, Set.of(AppCommand.NEW_ACTIVE));
        expected.put(AppPanelId.LEDGER_REGISTER, journalCommands());
        expected.put(AppPanelId.TXN_EDITOR, journalCommands());
        expected.put(AppPanelId.JOURNAL_PANE, journalCommands());
        expected.put(AppPanelId.CHECKBOOK_LEDGER, Set.of());
        expected.put(AppPanelId.EVENT_ACCOUNTING, Set.of());
        expected.put(AppPanelId.BUDGET_EDITOR, Set.of());
        expected.put(AppPanelId.BUDGET_VS_ACTUAL, Set.of());
        expected.put(AppPanelId.BUDGET_CATEGORIES, editorCommands());
        expected.put(AppPanelId.RECOGNITION_ASSISTANT, Set.of());
        expected.put(AppPanelId.COUNTERPARTIES, editorCommands());
        expected.put(AppPanelId.MERCHANTS, editorCommands());
        expected.put(AppPanelId.MERCHANT_SETTLEMENT_ASSISTANT, Set.of());
        expected.put(AppPanelId.ASSETS_REGISTER, editorCommands());
        expected.put(AppPanelId.DEPRECIATION_RUNS, Set.of());
        expected.put(AppPanelId.INVENTORY, Set.of(AppCommand.NEW_ACTIVE));
        expected.put(AppPanelId.PERIOD_CLOSE_RUNS, Set.of());
        expected.put(AppPanelId.IMPORT_PREVIEW, Set.of());
        expected.put(AppPanelId.OPENING_CONVERSION, Set.of());
        expected.put(AppPanelId.APPROVAL_AUDIT, Set.of());
        expected.put(AppPanelId.REPORT_LIBRARY, Set.of());
        expected.put(AppPanelId.CHART_OF_ACCOUNTS, editorCommands());
        expected.put(AppPanelId.FUNDS, editorCommands());
        expected.put(AppPanelId.FUND_TRANSFERS, editorCommands());
        expected.put(AppPanelId.ACTIVITIES, editorCommands());
        expected.put(AppPanelId.SETTINGS, Set.of(AppCommand.SAVE_ACTIVE));
        expected.put(AppPanelId.DIAGNOSTICS, Set.of());
        expected.put(AppPanelId.HELP, Set.of());

        // Banking capabilities vary with async account/session selection and are exercised
        // through actual Save/match/complete actions in BankingWorkspacePanelTest.
        PanelHost host = FxTestSupport.onFx(() ->
        {
            PanelHost created = new PanelHost();
            new javafx.scene.Scene(created, 900, 700);
            return created;
        });
        for (var entry : expected.entrySet())
        {
            FxTestSupport.onFx(() ->
            {
                host.show(entry.getKey());
                host.applyCss();
                host.layout();
                if (entry.getKey() == AppPanelId.SETTINGS)
                {
                    var adminTabs = (javafx.scene.control.TabPane) host.activeRoot().lookup("#administrationTabs");
                    adminTabs.getSelectionModel().selectFirst();
                }
                return null;
            });
            if (entry.getKey() == AppPanelId.ASSETS_REGISTER)
            {
                // This editor disables shared commands while its initial asynchronous load is in flight.
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
                while (System.nanoTime() < deadline && FxTestSupport.onFx(() -> host.activeCommandCapabilities().isEmpty()))
                {
                    Thread.sleep(30);
                }
            }
            if (entry.getKey() == AppPanelId.CHART_OF_ACCOUNTS)
            {
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
                while (System.nanoTime() < deadline && FxTestSupport.onFx(() ->
                        FxTestSupport.findById(host.activeRoot(), "chartOfAccountsSelection").isDisabled()))
                {
                    Thread.sleep(30);
                }
                FxTestSupport.onFx(() ->
                {
                    var selector = (javafx.scene.control.ComboBox<?>) FxTestSupport.findById(
                            host.activeRoot(), "chartOfAccountsSelection");
                    assertFalse(selector.isDisabled(), "Chart loading must complete");
                    var chart = (org.nonprofitbookkeeping.service.CompanyChartView) selector.getValue();
                    assertEquals(chart != null && chart.activeForCompany() ? editorCommands() : Set.of(),
                            host.activeCommandCapabilities(), "Only the active chart is editable");
                    return null;
                });
            }
            else
            {
                FxTestSupport.onFx(() -> { assertEquals(entry.getValue(), host.activeCommandCapabilities(), entry.getKey().name()); return null; });
            }
        }
    }

    @Test
    void administrationCapabilitiesFollowSelectedTab()
    {
        FxTestSupport.onFx(() ->
        {
            AdministrationPanel panel = new AdministrationPanel();
            AtomicInteger notifications = new AtomicInteger();
            panel.setCommandCapabilitiesChangedListener(notifications::incrementAndGet);

            selectAdministrationTab(panel, "Preferences");
            assertEquals(Set.of(AppCommand.SAVE_ACTIVE), panel.commandCapabilities());

            selectAdministrationTab(panel, "Database Transfer");
            assertEquals(Set.of(), panel.commandCapabilities());

            selectAdministrationTab(panel, "Company Admin");
            assertEquals(Set.of(AppCommand.SAVE_ACTIVE), panel.commandCapabilities());

            selectAdministrationTab(panel, "Bank Accounts");
            assertEquals(Set.of(AppCommand.POST_VALIDATE), panel.commandCapabilities());
            selectAdministrationTab(panel, "User Admin");
            assertEquals(editorCommands(), panel.commandCapabilities());
            panel.usersForTests().tabsForTests().getSelectionModel().select(3);
            assertEquals(Set.of(AppCommand.SAVE_ACTIVE), panel.commandCapabilities());
            assertEquals("Save Timeout", panel.commandLabel(AppCommand.SAVE_ACTIVE));
            panel.usersForTests().tabsForTests().getSelectionModel().select(1);
            assertEquals(editorCommands(), panel.commandCapabilities());
            assertTrue(notifications.get() >= 4);
            return null;
        });
    }

    private static void selectAdministrationTab(AdministrationPanel panel, String name)
    {
        var tabs = panel.tabsForTests();
        tabs.getSelectionModel().select(tabs.getTabs().stream()
                .filter(tab -> name.equals(tab.getText())).findFirst().orElseThrow());
    }

    @Test
    void userAdminCapabilitiesFollowMaintenanceAndAuthenticationTabs()
    {
        FxTestSupport.onFx(() ->
        {
            UserAdminPanel panel = new UserAdminPanel();
            AtomicInteger notifications = new AtomicInteger();
            panel.setCommandCapabilitiesChangedListener(notifications::incrementAndGet);

            panel.tabsForTests().getSelectionModel().select(0);
            assertEquals(editorCommands(), panel.commandCapabilities());
            panel.tabsForTests().getSelectionModel().select(1);
            assertEquals(editorCommands(), panel.commandCapabilities());
            panel.tabsForTests().getSelectionModel().select(2);
            assertEquals(editorCommands(), panel.commandCapabilities());
            panel.tabsForTests().getSelectionModel().select(3);
            assertEquals(Set.of(AppCommand.SAVE_ACTIVE), panel.commandCapabilities());
            assertEquals("Save Timeout", panel.commandLabel(AppCommand.SAVE_ACTIVE));
            assertTrue(notifications.get() >= 4);
            return null;
        });
    }

    private static Set<AppCommand> editorCommands()
    {
        return Set.of(AppCommand.NEW_ACTIVE, AppCommand.SAVE_ACTIVE);
    }

    private static Set<AppCommand> journalCommands()
    {
        return Set.of(
                AppCommand.NEW_ACTIVE,
                AppCommand.SAVE_ACTIVE,
                AppCommand.POST_VALIDATE);
    }

    private static final class StubPanel implements AppPanel
    {
        private final Set<AppCommand> commands;
        private final AtomicBoolean invoked;
        private final boolean fail;

        private StubPanel(Set<AppCommand> commands, AtomicBoolean invoked, boolean fail)
        {
            this.commands = commands;
            this.invoked = invoked;
            this.fail = fail;
        }

        @Override
        public String title()
        {
            return "Stub";
        }

        @Override
        public Node root()
        {
            return null;
        }

        @Override
        public Set<AppCommand> commandCapabilities()
        {
            return commands;
        }

        @Override
        public void onNew()
        {
            invoked.set(true);
        }

        @Override
        public void onSave()
        {
            if (fail)
            {
                throw new IllegalStateException("test failure");
            }
            invoked.set(true);
        }
    }
}
