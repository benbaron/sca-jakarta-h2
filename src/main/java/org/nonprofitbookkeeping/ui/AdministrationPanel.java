package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import javafx.scene.Node;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import org.nonprofitbookkeeping.persistence.DatabaseLocationService;

import java.util.Objects;
import java.util.Set;

/**
 * Production Administration workspace that makes preferences, database transfer,
 * company, and user administration reachable through one stable shell destination.
 */
public final class AdministrationPanel implements AppPanel
{
    private final BorderPane root = new BorderPane();
    private final TabPane tabs = new TabPane();
    private final SettingsPanel settings;
    private final DatabaseTransferPanel transfers;
    private final CompanyAdminPanel companies;
    private final CompanySetupWizard companySetup;
    private final Tab companySetupTab;
    private final CompanyBankAccountsSummaryPanel bankAccounts;
    private final CompanyOwnershipDiagnosticsPanel ownershipDiagnostics;
    private final UserAdminPanel users;
    private Runnable commandCapabilitiesChangedListener = () -> { };

    public AdministrationPanel()
    {
        this(
                new CompanySessionController(
                        MainWindow.sharedSessionState(),
                        UserAppStateStore.create(),
                        UiServiceRegistry::companyAdmin),
                DatabaseTransferActions.unavailable(() -> DatabaseLocationService.resolveDatabasePath(
                        MainWindow.sharedSessionState().databaseSelection().activeDatabasePath())),
                UserAppStateStore.create());
    }

    AdministrationPanel(CompanySessionController companyController)
    {
        this(
                companyController,
                DatabaseTransferActions.unavailable(() -> DatabaseLocationService.resolveDatabasePath(
                        MainWindow.sharedSessionState().databaseSelection().activeDatabasePath())),
                UserAppStateStore.create());
    }

    AdministrationPanel(
            CompanySessionController companyController,
            DatabaseTransferActions databaseTransferActions)
    {
        this(companyController, databaseTransferActions, UserAppStateStore.create());
    }

    AdministrationPanel(
            CompanySessionController companyController,
            DatabaseTransferActions databaseTransferActions,
            AppStateStore stateStore)
    {
        settings = new SettingsPanel(MainWindow.sharedSessionState(), companyController, stateStore);
        transfers = new DatabaseTransferPanel(databaseTransferActions);
        companies = new CompanyAdminPanel(companyController);
        companySetup = new CompanySetupWizard(companyController);
        companySetupTab = tab("Company Setup", companySetup);
        bankAccounts = new CompanyBankAccountsSummaryPanel();
        ownershipDiagnostics = new CompanyOwnershipDiagnosticsPanel();
        users = new UserAdminPanel();
        tabs.setId("administrationTabs");
        tabs.getTabs().setAll(
                tab("Preferences", settings),
                tab("Database Transfer", transfers),
                tab("Company Admin", companies),
                companySetupTab,
                tab("Bank Accounts", bankAccounts),
                tab("User Admin", users),
                tab("Company Ownership Diagnostics", ownershipDiagnostics),
                tab("NMR Policies", new NmrPoliciesPanel()));
        tabs.getTabs().stream()
                .map(Tab::getUserData)
                .filter(AppPanel.class::isInstance)
                .map(AppPanel.class::cast)
                .forEach(panel -> panel.setCommandCapabilitiesChangedListener(
                        this::notifyCommandCapabilitiesChanged));
        tabs.getSelectionModel().selectedItemProperty().addListener(
                (observable, oldTab, newTab) ->
                {
                    if (newTab != null && newTab.getUserData() instanceof CompanySetupWizard wizard) wizard.onPanelShown();
                    notifyCommandCapabilitiesChanged();
                });
        root.setCenter(tabs);
    }

    private static Tab tab(String title, AppPanel panel)
    {
        Tab tab = new Tab(title, panel.root());
        tab.setClosable(false);
        tab.setUserData(panel);
        return tab;
    }

    @Override
    public String title()
    {
        return "Administration";
    }

    @Override
    public Node root()
    {
        return root;
    }

    @Override
    public Set<AppCommand> commandCapabilities()
    {
        AppPanel selected = selectedPanel();
        return selected == null ? Set.of() : Set.copyOf(selected.commandCapabilities());
    }

    @Override
    public java.util.Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        AppPanel selected = selectedPanel();
        return selected == null ? java.util.Optional.empty() : selected.requiredPermission(command);
    }

    @Override
    public String commandLabel(AppCommand command)
    {
        AppPanel selected = selectedPanel();
        return selected == null ? AppPanel.super.commandLabel(command) : selected.commandLabel(command);
    }

    @Override
    public String saveUnavailableReason()
    {
        AppPanel selected = selectedPanel();
        return selected == null ? AppPanel.super.saveUnavailableReason() : selected.saveUnavailableReason();
    }

    @Override
    public RunCommandResult executeCommand(AppCommand command)
    {
        AppPanel selected = selectedPanel();
        return selected == null
                ? new RunCommandResult(false, "Administration has no selected tab.")
                : selected.executeCommand(command);
    }

    @Override
    public void setCommandCapabilitiesChangedListener(Runnable listener)
    {
        commandCapabilitiesChangedListener = Objects.requireNonNull(listener, "listener");
        commandCapabilitiesChangedListener.run();
    }

    @Override
    public void onSave()
    {
        AppPanel selected = selectedPanel();
        if (selected != null)
        {
            selected.onSave();
        }
    }

    @Override
    public void setCommandResultListener(java.util.function.Consumer<RunCommandResult> listener)
    {
        companySetup.setCommandResultListener(result ->
        {
            if (selectedPanel() == companySetup) listener.accept(result);
        });
    }

    @Override
    public void onNew()
    {
        AppPanel selected = selectedPanel();
        if (selected != null)
        {
            selected.onNew();
        }
    }

    @Override
    public boolean hasUnsavedChanges()
    {
        return tabs.getTabs().stream()
                .map(Tab::getUserData)
                .filter(AppPanel.class::isInstance)
                .map(AppPanel.class::cast)
                .anyMatch(AppPanel::hasUnsavedChanges);
    }

    @Override
    public void onPanelShown()
    {
        String context = DrillThroughCoordinator.consumeContext(AppPanelId.SETTINGS);
        String prefix = "company-setup:";
        if ("company-setup:return".equals(context)) tabs.getSelectionModel().select(companySetupTab);
        else if ("ownership-diagnostics".equals(context))
        {
            tabs.getTabs().stream().filter(tab -> tab.getUserData() == ownershipDiagnostics)
                    .findFirst().ifPresent(tabs.getSelectionModel()::select);
        }
        else if ("company-setup:cancel".equals(context))
        {
            tabs.getTabs().stream().filter(tab -> tab.getUserData() == companies)
                    .findFirst().ifPresent(tabs.getSelectionModel()::select);
        }
        else if (context.startsWith(prefix))
        {
            String code = context.substring(prefix.length());
            if (code.equalsIgnoreCase(CoaJsonReviewPane.Scope.current().company()))
            {
                companySetup.complete(code);
                tabs.getSelectionModel().select(companySetupTab);
            }
        }
        AppPanel selected = selectedPanel();
        if (selected != null)
        {
            selected.onPanelShown();
        }
    }

    private AppPanel selectedPanel()
    {
        Tab selected = tabs.getSelectionModel().getSelectedItem();
        return selected != null && selected.getUserData() instanceof AppPanel panel ? panel : null;
    }

    void openOpeningBalances()
    {
        tabs.getSelectionModel().select(companySetupTab);
        companySetup.openOpeningBalances();
    }

    private void notifyCommandCapabilitiesChanged()
    {
        commandCapabilitiesChangedListener.run();
    }

    SettingsPanel settingsForTests()
    {
        return settings;
    }

    DatabaseTransferPanel transfersForTests()
    {
        return transfers;
    }

    TabPane tabsForTests()
    {
        return tabs;
    }

    UserAdminPanel usersForTests()
    {
        return users;
    }

    CompanyBankAccountsSummaryPanel bankAccountsForTests()
    {
        return bankAccounts;
    }

    CompanyOwnershipDiagnosticsPanel ownershipDiagnosticsForTests()
    {
        return ownershipDiagnostics;
    }
}
