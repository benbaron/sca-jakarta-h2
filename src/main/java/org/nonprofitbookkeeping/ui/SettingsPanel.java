package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.model.AppPreferencesState;
import org.nonprofitbookkeeping.model.ClosedPeriodPolicy;
import org.nonprofitbookkeeping.model.CompanyUiPreferences;
import org.nonprofitbookkeeping.model.DateDisplayFormat;
import org.nonprofitbookkeeping.model.CorrectionMethod;
import org.nonprofitbookkeeping.model.MultiCompanyState;
import org.nonprofitbookkeeping.model.MoneyPrintFormat;
import org.nonprofitbookkeeping.model.UiThemePreference;

import java.util.ArrayList;
import java.util.List;
import java.time.YearMonth;

/**
 * Represents the SettingsPanel component in the nonprofit bookkeeping application.
 */
public class SettingsPanel implements AppPanel
{
    private final BorderPane root = new BorderPane();
    private final Label status = new Label("Preferences and administration settings can be saved for next startup.");

    private final ComboBox<UiThemePreference> theme = new ComboBox<>();
    private final CheckBox nativeWindow = new CheckBox("Use unified native window decorations (restart required)");
    private final CheckBox rememberState = new CheckBox("Restore window size, position, and maximized state on startup");
    private final ComboBox<CorrectionMethod> correctionMethod = new ComboBox<>();
    private final CheckBox periodCloseEnabled = new CheckBox("Enable Period Close");
    private final ComboBox<YearMonth> activePeriod = new ComboBox<>();
    private final ComboBox<ClosedPeriodPolicy> closedPeriodPolicy = new ComboBox<>();
    private final CheckBox requireReopenReason = new CheckBox("Require a reason when reopening a closed period");
    private final Spinner<Integer> periodStartDay = new Spinner<>();
    private final CheckBox confirmDeletion = new CheckBox("Confirm before deleting an entered transaction");
    private final TextField currencySymbol = new TextField();
    private final ComboBox<MoneyPrintFormat> moneyPrintFormat = new ComboBox<>();
    private final ComboBox<DateDisplayFormat> dateDisplayFormat = new ComboBox<>();
    private final ComboBox<String> activeCompany = new ComboBox<>();
    private final TextField activeDatabase = new TextField();

    private final UiSessionState session;
    private final CompanySessionController companyController;
    private final AppStateStore stateStore;
    private final FormDirtyTracker dirtyState;

    public SettingsPanel()
    {
        this(
                MainWindow.sharedSessionState(),
                new CompanySessionController(
                        MainWindow.sharedSessionState(),
                        UserAppStateStore.create(),
                        UiServiceRegistry::companyAdmin),
                UserAppStateStore.create());
    }

    SettingsPanel(UiSessionState session)
    {
        this(
                session,
                new CompanySessionController(
                        session,
                        UserAppStateStore.create(),
                        UiServiceRegistry::companyAdmin),
                UserAppStateStore.create());
    }

    SettingsPanel(UiSessionState session, CompanySessionController companyController)
    {
        this(session, companyController, UserAppStateStore.create());
    }

    SettingsPanel(
            UiSessionState session,
            CompanySessionController companyController,
            AppStateStore stateStore)
    {
        this.session = session;
        this.companyController = companyController;
        this.stateStore = stateStore;

        root.setPadding(new Insets(8));

        Label title = new Label("Preferences");
        title.getStyleClass().add("panel-title");

        root.setTop(new VBox(6, title, status, new Separator()));

        ScrollPane scroll = new ScrollPane(buildPreferencesPane());
        scroll.setId("settingsPreferencesScroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        root.setCenter(scroll);

        dirtyState = new FormDirtyTracker(this::formSnapshot);
        syncFromSession();
    }

    private Node buildPreferencesPane()
    {
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(4));

        theme.getItems().addAll(UiThemePreference.values());
        correctionMethod.getItems().addAll(CorrectionMethod.values());
        closedPeriodPolicy.getItems().addAll(ClosedPeriodPolicy.values());
        periodStartDay.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 28, 1));
        periodStartDay.setEditable(true);
        currencySymbol.setPromptText("$");
        currencySymbol.setPrefColumnCount(5);
        moneyPrintFormat.getItems().setAll(MoneyPrintFormat.values());
        dateDisplayFormat.getItems().setAll(DateDisplayFormat.values());

        activeCompany.setEditable(false);
        activeCompany.setOnAction(event -> loadCompanyUiPreferences(activeCompany.getValue()));

        activeDatabase.setEditable(false);
        activeDatabase.setFocusTraversable(true);

        int row = 0;
        grid.add(new Label("Theme (applies immediately)"), 0, row);
        grid.add(theme, 1, row++);

        grid.add(nativeWindow, 0, row++, 2, 1);
        grid.add(rememberState, 0, row++, 2, 1);

        grid.add(new Label("Correction method"), 0, row);
        grid.add(correctionMethod, 1, row++);

        periodCloseEnabled.setId("settingsPeriodCloseEnabled");
        ControlHelp.tip(periodCloseEnabled, "Show Period Close in the workspace. Enable it here, then open Period Close to manage close ranges.");
        grid.add(periodCloseEnabled, 0, row++, 2, 1);

        grid.add(new Label("Closed-period policy"), 0, row);
        grid.add(closedPeriodPolicy, 1, row++);

        grid.add(requireReopenReason, 0, row++, 2, 1);

        grid.add(new Label("Period start day"), 0, row);
        grid.add(periodStartDay, 1, row++);

        activePeriod.setId("settingsActivePeriod");
        Button setPeriod = new Button("Set Active Period");
        setPeriod.setId("settingsSetActivePeriod");
        ControlHelp.tip(setPeriod, "Use this month as the shared default for accounting screens. Close dates separately in Period Close.");
        setPeriod.disableProperty().bind(activePeriod.valueProperty().isNull());
        setPeriod.setOnAction(event ->
        {
            ActivePeriodContext.select(activePeriod.getValue(), session.preferences().periodStartDayOfMonth());
            refreshActivePeriod();
        });
        HBox periodControls = new HBox(8, new Label("Accounting period"), activePeriod, setPeriod);
        periodControls.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        periodControls.visibleProperty().bind(session.periodCloseEnabledProperty().not());
        periodControls.managedProperty().bind(periodControls.visibleProperty());
        grid.add(periodControls, 0, row++, 2, 1);

        grid.add(new Label("Money symbol"), 0, row);
        grid.add(currencySymbol, 1, row++);

        grid.add(new Label("Money print format"), 0, row);
        grid.add(moneyPrintFormat, 1, row++);

        grid.add(new Label("Date display format"), 0, row);
        grid.add(dateDisplayFormat, 1, row++);

        grid.add(confirmDeletion, 0, row++, 2, 1);

        grid.add(new Label("Active company"), 0, row);
        grid.add(activeCompany, 1, row++);

        grid.add(new Label("Connected database file"), 0, row);
        grid.add(activeDatabase, 1, row++);

        activeDatabase.setTooltip(new javafx.scene.control.Tooltip("Change databases using File → Database → Select Database File or Create New Database."));

        Button apply = new Button("Apply");
        apply.setOnAction(e -> applyToSession(false));

        Button save = new Button("Save");
        save.setOnAction(e -> onSave());
        UiPermissionGate.gate(apply, ApplicationPermission.UI_PREFERENCE_WRITE, "Apply presentation preferences");
        UiPermissionGate.gate(save, ApplicationPermission.UI_PREFERENCE_WRITE, "Save presentation preferences");

        return new VBox(8, grid, new HBox(8, apply, save));
    }

    private void syncFromSession()
    {
        AppPreferencesState p = session.preferences();
        MultiCompanyState c = session.multiCompany();
        var d = session.databaseSelection();

        theme.getSelectionModel().select(p.themePreference());
        nativeWindow.setSelected(p.useNativeWindowDecorations());
        rememberState.setSelected(p.rememberWindowState());
        correctionMethod.getSelectionModel().select(p.correctionMethod());
        periodCloseEnabled.setSelected(p.periodCloseEnabled());
        refreshActivePeriod();
        closedPeriodPolicy.getSelectionModel().select(p.closedPeriodPolicy());
        requireReopenReason.setSelected(p.requireReopenReason());
        periodStartDay.getValueFactory().setValue(p.periodStartDayOfMonth());
        confirmDeletion.setSelected(p.confirmEnteredTransactionDeletion());

        try
        {
            activeCompany.getItems().setAll(companyController.listActiveCompanies().stream()
                    .map(org.nonprofitbookkeeping.service.CompanyView::code)
                    .toList());
        }
        catch (RuntimeException ex)
        {
            activeCompany.getItems().clear();
            status.setText("Could not load active companies: " + UiErrors.safeMessage(ex));
        }
        activeCompany.getSelectionModel().select(c.activeCompanyCode());
        loadCompanyUiPreferences(c.activeCompanyCode());

        activeDatabase.setText(d.activeDatabasePath());
        dirtyState.markClean();
    }

    private void applyToSession(boolean persistShellPreferences)
    {
        String selectedCompany = activeCompany.getValue();
        if (selectedCompany == null || selectedCompany.isBlank())
        {
            status.setText("Choose an active H2 company before applying preferences.");
            return;
        }
        AppPreferencesState preferences = readPreferences();
        session.setPreferences(preferences);
        if (persistShellPreferences)
        {
            stateStore.savePreferences(preferences);
            if (!preferences.rememberWindowState())
            {
                stateStore.clearWindowState();
                stateStore.clearWorkspaceDividers();
            }
        }
        saveCompanyUiPreferences(selectedCompany);
        CompanySessionController.SelectionResult selection = companyController.select(selectedCompany);
        status.setText(selection.selected()
                ? (persistShellPreferences ? "Saved" : "Applied")
                        + " settings and company display preferences. Theme applies immediately; window decoration and geometry apply after restart. "
                        + selection.message()
                : (persistShellPreferences ? "Preferences saved" : "Preferences applied")
                        + ", but active-company selection failed: " + selection.message());
        dirtyState.markClean();
    }

    CompanyUiPreferences readCompanyUiPreferences()
    {
        return new CompanyUiPreferences(
                currencySymbol.getText(),
                moneyPrintFormat.getValue() == null ? MoneyPrintFormat.SYMBOL_PREFIX : moneyPrintFormat.getValue(),
                dateDisplayFormat.getValue() == null ? DateDisplayFormat.MONTH_DAY_YEAR : dateDisplayFormat.getValue());
    }

    private void loadCompanyUiPreferences(String companyCode)
    {
        try
        {
            CompanyUiPreferences preferences = UiServiceRegistry.companyUiPreferences().load(companyCode);
            currencySymbol.setText(preferences.currencySymbol());
            moneyPrintFormat.setValue(preferences.moneyPrintFormat());
            dateDisplayFormat.setValue(preferences.dateDisplayFormat());
        }
        catch (RuntimeException ex)
        {
            CompanyUiPreferences defaults = CompanyUiPreferences.defaults();
            currencySymbol.setText(defaults.currencySymbol());
            moneyPrintFormat.setValue(defaults.moneyPrintFormat());
            dateDisplayFormat.setValue(defaults.dateDisplayFormat());
            status.setText("Could not load company display preferences: " + UiErrors.safeMessage(ex));
        }
    }

    private void saveCompanyUiPreferences(String companyCode)
    {
        UiServiceRegistry.companyUiPreferences().save(companyCode, readCompanyUiPreferences());
    }

    private void refreshActivePeriod()
    {
        var selectedStart = ActivePeriodContext.get();
        activePeriod.getItems().setAll(ActivePeriodContext.periodChoicesFor(selectedStart));
        activePeriod.setValue(YearMonth.from(selectedStart));
    }

    @Override
    public void onPanelShown()
    {
        refreshActivePeriod();
    }

    AppPreferencesState readPreferences()
    {
        AppPreferencesState current = session.preferences();
        return new AppPreferencesState(
                theme.getValue() == null ? UiThemePreference.SYSTEM_DEFAULT : theme.getValue(),
                nativeWindow.isSelected(),
                rememberState.isSelected(),
                current.defaultPrivilege(),
                correctionMethod.getValue() == null ? CorrectionMethod.DIRECT_EDIT : correctionMethod.getValue(),
                closedPeriodPolicy.getValue() == null ? ClosedPeriodPolicy.WARN_AND_REOPEN : closedPeriodPolicy.getValue(),
                requireReopenReason.isSelected(),
                current.defaultReopenScope(),
                confirmDeletion.isSelected(),
                periodStartDay.getValue() == null ? 1 : periodStartDay.getValue(),
                periodCloseEnabled.isSelected());
    }

    MultiCompanyState readMultiCompany()
    {
        String selected = activeCompany.getValue();
        if (selected == null || selected.isBlank())
        {
            selected = "DEFAULT";
        }
        List<String> recents = new ArrayList<>(activeCompany.getItems());
        if (!recents.contains(selected))
        {
            recents.add(0, selected);
        }
        return new MultiCompanyState(selected, recents);
    }

    String activeDatabaseTextForTests()
    {
        return activeDatabase.getText();
    }

    boolean activeDatabaseEditableForTests()
    {
        return activeDatabase.isEditable();
    }

    void setPeriodStartDayForTests(int value)
    {
        periodStartDay.getValueFactory().setValue(value);
    }

    @Override
    public java.util.Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE
                ? java.util.Optional.of(ApplicationPermission.UI_PREFERENCE_WRITE)
                : java.util.Optional.empty();
    }

    @Override
    public java.util.Set<AppCommand> commandCapabilities()
    {
        return AppPanel.capabilities(AppCommand.SAVE_ACTIVE);
    }

    @Override
    public void onSave()
    {
        applyToSession(true);
    }

    @Override
    public String commandResultMessage(AppCommand command)
    {
        return status.getText();
    }

    @Override
    public String title()
    {
        return "Settings";
    }

    @Override
    public Node root()
    {
        return root;
    }

    @Override
    public boolean hasUnsavedChanges()
    {
        return dirtyState.isDirty();
    }

    private SettingsSnapshot formSnapshot()
    {
        return new SettingsSnapshot(
                readPreferences(),
                readCompanyUiPreferences(),
                activeCompany.getValue(),
                activeDatabase.getText());
    }

    private record SettingsSnapshot(
            AppPreferencesState preferences,
            CompanyUiPreferences companyPreferences,
            String activeCompany,
            String activeDatabase)
    {
    }
}
