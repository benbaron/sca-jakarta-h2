package org.nonprofitbookkeeping.ui;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.nonprofitbookkeeping.report.ReportDefinition;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.CompanyCommand;
import org.nonprofitbookkeeping.service.CompanyReportingDefaults;
import org.nonprofitbookkeeping.service.CompanyUiPreferencesService;
import org.nonprofitbookkeeping.service.CompanyView;
import org.nonprofitbookkeeping.service.FinancialReportExportFormat;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The signed-in company’s profile and reporting preferences. */
public class CompanyAdminPanel implements AppPanel
{
    private final BorderPane root = new BorderPane();
    private final Label status = new Label();
    private final Label activeCompany = new Label();
    private final TextField code = new TextField();
    private final TextField displayName = new TextField();
    private final TextField legalName = new TextField();
    private final TextField branchType = new TextField();
    private final TextField parentOrganization = new TextField();
    private final TextField ein = new TextField();
    private final ComboBox<Integer> fiscalMonth = new ComboBox<>();
    private final Spinner<Integer> fiscalDay = new Spinner<>(1, 31, 1);
    private final TextField defaultCurrency = new TextField();
    private final Button save = new Button("Save");
    private final Button discard = new Button("Discard Changes");
    private final ComboBox<ReportDefinition> defaultReport = new ComboBox<>();
    private final ComboBox<FinancialReportExportFormat> defaultReportExportFormat = new ComboBox<>();
    private final Label reportingDefaultsStatus = new Label();
    private final CompanySessionController companyController;
    private final CompanyUiPreferencesService preferencesService;

    private CompanyView company;
    private boolean populating;
    private boolean dirty;

    public CompanyAdminPanel()
    {
        this(new CompanySessionController(
                MainWindow.sharedSessionState(), UserAppStateStore.create(), UiServiceRegistry::companyAdmin));
    }

    CompanyAdminPanel(CompanySessionController companyController)
    {
        this.companyController = companyController;
        preferencesService = UiServiceRegistry.companyUiPreferences();
        build();
        reload();
    }

    private void build()
    {
        root.setPadding(new Insets(8));
        var title = new Label("Company Admin");
        title.getStyleClass().add("panel-title");
        status.setId("companyAdminStatus");
        status.setWrapText(true);
        activeCompany.setWrapText(true);
        save.setId("companyAdminSave");
        save.setOnAction(event -> onSave());
        discard.setId("companyAdminDiscard");
        discard.setOnAction(event -> discard());
        UiPermissionGate.gate(save, ApplicationPermission.COMPANY_ADMIN, "Save company profile");
        var signInHelp = new Label("To create, clone, deactivate, reactivate, or delete a company, return to sign-in.");
        signInHelp.setWrapText(true);
        root.setTop(new VBox(6, title, new FlowPane(8, 6, save, discard), activeCompany, signInHelp, status));

        for (int month = 1; month <= 12; month++) fiscalMonth.getItems().add(month);
        fiscalDay.setEditable(true);
        code.setId("companyAdminCode");
        displayName.setId("companyAdminDisplayName");
        ein.setId("companyAdminEin");
        ein.setTooltip(new javafx.scene.control.Tooltip("Informational company EIN."));
        var fields = new GridPane();
        fields.setHgap(10);
        fields.setVgap(8);
        fields.addRow(0, new Label("Code"), code);
        fields.addRow(1, new Label("Display name"), displayName);
        fields.addRow(2, new Label("Legal name"), legalName);
        fields.addRow(3, new Label("Branch type"), branchType);
        fields.addRow(4, new Label("Parent organization / kingdom"), parentOrganization);
        fields.addRow(5, new Label("EIN"), ein);
        fields.addRow(6, new Label("Fiscal-year start month"), fiscalMonth);
        fields.addRow(7, new Label("Fiscal-year start day"), fiscalDay);
        fields.addRow(8, new Label("Default currency"), defaultCurrency);
        for (var field : profileFields())
        {
            GridPane.setHgrow(field, Priority.ALWAYS);
            UiPermissionGate.gate(field, ApplicationPermission.COMPANY_ADMIN, "Edit company profile");
        }
        for (var input : List.of(code, displayName, legalName, branchType, parentOrganization, ein, defaultCurrency))
            input.textProperty().addListener((observable, previous, current) -> markDirty());
        fiscalMonth.valueProperty().addListener((observable, previous, current) -> markDirty());
        fiscalDay.valueProperty().addListener((observable, previous, current) -> markDirty());
        fiscalDay.getEditor().textProperty().addListener((observable, previous, current) -> markDirty());

        var editor = new VBox(12, fields, buildReportingDefaults());
        editor.setPadding(new Insets(8));
        var scroll = new ScrollPane(editor);
        scroll.setId("companyAdminEditorScroll");
        scroll.setFitToWidth(true);
        scroll.setMinSize(0, 0);
        root.setCenter(scroll);
    }

    private Node buildReportingDefaults()
    {
        defaultReport.setId("companyDefaultReport");
        defaultReport.getItems().setAll(ReportDefinition.catalog());
        defaultReport.setMaxWidth(Double.MAX_VALUE);
        defaultReport.setConverter(new StringConverter<>()
        {
            @Override public String toString(ReportDefinition value) { return value == null ? "" : value.displayName(); }
            @Override public ReportDefinition fromString(String value) { return null; }
        });
        defaultReportExportFormat.setId("companyDefaultReportExportFormat");
        defaultReportExportFormat.getItems().setAll(FinancialReportExportFormat.values());
        defaultReportExportFormat.setMaxWidth(Double.MAX_VALUE);
        UiPermissionGate.gate(defaultReport, ApplicationPermission.COMPANY_ADMIN, "Change company reporting defaults");
        UiPermissionGate.gate(defaultReportExportFormat, ApplicationPermission.COMPANY_ADMIN, "Change company reporting defaults");
        defaultReport.valueProperty().addListener((observable, previous, current) -> saveReportingDefaults());
        defaultReportExportFormat.valueProperty().addListener((observable, previous, current) -> saveReportingDefaults());

        var fields = new GridPane();
        fields.setHgap(10);
        fields.setVgap(8);
        fields.addRow(0, new Label("Default opening report"), defaultReport);
        fields.addRow(1, new Label("Default export format"), defaultReportExportFormat);
        GridPane.setHgrow(defaultReport, Priority.ALWAYS);
        GridPane.setHgrow(defaultReportExportFormat, Priority.ALWAYS);
        var saveDefaults = new Button("Save Reporting Defaults");
        saveDefaults.setId("companySaveReportingDefaults");
        saveDefaults.disableProperty().bind(defaultReport.disabledProperty());
        saveDefaults.setOnAction(event -> saveReportingDefaults());
        reportingDefaultsStatus.setWrapText(true);
        return new VBox(6, new Label("Reporting defaults"), fields, saveDefaults, reportingDefaultsStatus);
    }

    private List<Control> profileFields()
    {
        return List.of(code, displayName, legalName, branchType, parentOrganization, ein, fiscalMonth, fiscalDay, defaultCurrency);
    }

    private void markDirty()
    {
        if (populating || company == null) return;
        dirty = true;
        discard.setDisable(false);
        defaultReport.setDisable(true);
        defaultReportExportFormat.setDisable(true);
        setFeedback(reportingDefaultsStatus, "Save or discard company profile edits before changing reporting defaults.", false);
    }

    private void reload()
    {
        populating = true;
        try
        {
            company = companyController.currentCompany();
            activeCompany.setText(company.code() + " — " + company.displayName());
            code.setText(company.code());
            displayName.setText(company.displayName());
            legalName.setText(company.legalName());
            branchType.setText(company.branchType());
            parentOrganization.setText(company.parentOrganization());
            ein.setText(company.ein());
            fiscalMonth.setValue(company.fiscalYearStartMonth());
            fiscalDay.getValueFactory().setValue(company.fiscalYearStartDay());
            defaultCurrency.setText(company.defaultCurrency());
            profileFields().forEach(field -> field.setDisable(false));
            save.setDisable(false);
            dirty = false;
            discard.setDisable(true);
            loadReportingDefaults();
            setFeedback(status, "", false);
        }
        catch (RuntimeException ex)
        {
            company = null;
            dirty = false;
            discard.setDisable(true);
            save.setDisable(true);
            profileFields().forEach(field -> field.setDisable(true));
            activeCompany.setText("");
            defaultReport.setDisable(true);
            defaultReportExportFormat.setDisable(true);
            setFeedback(status, "Could not load the company profile. " + UiErrors.safeMessage(ex), true);
        }
        finally
        {
            populating = false;
        }
    }

    private void loadReportingDefaults()
    {
        try
        {
            var defaults = preferencesService.loadReportingDefaults(company.code());
            defaultReport.setValue(defaults.defaultReport());
            defaultReportExportFormat.setValue(defaults.defaultExportFormat());
            defaultReport.setDisable(false);
            defaultReportExportFormat.setDisable(false);
            setFeedback(reportingDefaultsStatus, "These defaults apply the next time Report Library is opened.", false);
        }
        catch (RuntimeException ex)
        {
            var defaults = CompanyReportingDefaults.defaults();
            defaultReport.setValue(defaults.defaultReport());
            defaultReportExportFormat.setValue(defaults.defaultExportFormat());
            defaultReport.setDisable(true);
            defaultReportExportFormat.setDisable(true);
            setFeedback(reportingDefaultsStatus, "Could not load reporting defaults. " + UiErrors.safeMessage(ex), true);
        }
    }

    private void saveReportingDefaults()
    {
        if (populating || dirty || company == null || defaultReport.getValue() == null
                || defaultReportExportFormat.getValue() == null) return;
        try
        {
            var defaults = new CompanyReportingDefaults(defaultReport.getValue(), defaultReportExportFormat.getValue());
            preferencesService.saveReportingDefaults(company.code(), defaults);
            setFeedback(reportingDefaultsStatus, "Saved reporting defaults. They apply the next time Report Library is opened.", false);
        }
        catch (RuntimeException ex)
        {
            setFeedback(reportingDefaultsStatus, "Could not save reporting defaults. " + UiErrors.safeMessage(ex), true);
        }
    }

    private void discard()
    {
        reload();
        if (company != null) setFeedback(status, "Discarded unsaved company profile changes.", false);
    }

    @Override public Node root() { return root; }
    @Override public String title() { return "Company Admin"; }
    @Override public Set<AppCommand> commandCapabilities() { return AppPanel.capabilities(AppCommand.SAVE_ACTIVE); }
    @Override public Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE ? Optional.of(ApplicationPermission.COMPANY_ADMIN) : Optional.empty();
    }

    @Override
    public void onSave()
    {
        if (company == null) return;
        try
        {
            fiscalDay.commitValue();
            CompanyView saved = companyController.save(new CompanyCommand(
                    company.id(), code.getText(), displayName.getText(), legalName.getText(), branchType.getText(),
                    parentOrganization.getText(), ein.getText(), company.active(),
                    fiscalMonth.getValue() == null ? 1 : fiscalMonth.getValue(), fiscalDay.getValue(), defaultCurrency.getText()));
            reload();
            if (company != null) setFeedback(status, "Saved company profile for " + saved.code() + ".", false);
        }
        catch (RuntimeException ex)
        {
            setFeedback(status, "Could not save the company profile. " + UiErrors.safeMessage(ex), true);
        }
    }

    @Override public String commandResultMessage(AppCommand command) { return status.getText(); }
    @Override public void onPanelShown() { if (!dirty) reload(); }
    @Override public boolean hasUnsavedChanges() { return dirty; }

    private static void setFeedback(Label label, String message, boolean error)
    {
        label.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, error);
        label.setText(message);
    }
}
