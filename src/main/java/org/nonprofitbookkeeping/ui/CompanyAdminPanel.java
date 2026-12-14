package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import javafx.animation.PauseTransition;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import javafx.util.StringConverter;
import org.nonprofitbookkeeping.report.ReportDefinition;
import org.nonprofitbookkeeping.service.CompanyCommand;
import org.nonprofitbookkeeping.service.CompanyReportingDefaults;
import org.nonprofitbookkeeping.service.CompanyView;
import org.nonprofitbookkeeping.service.FinancialReportExportFormat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** H2-authoritative company profile, informational EIN, reporting defaults, and lifecycle editor. */
public class CompanyAdminPanel implements AppPanel
{
    private static final String STATE_PREFIX = "companyAdmin.";

    private final BorderPane root = new BorderPane();
    private final TableView<CompanyView> companies = new TableView<>();
    private final Label status = new Label("Ready.");
    private final Label editMode = new Label("New company");
    private final Label activeCompany = new Label();
    private final TextField code = new TextField();
    private final TextField displayName = new TextField();
    private final TextField legalName = new TextField();
    private final TextField branchType = new TextField();
    private final TextField parentOrganization = new TextField();
    private final TextField ein = new TextField();
    private final ComboBox<Integer> fiscalMonth = new ComboBox<>();
    private final Spinner<Integer> fiscalDay = new Spinner<>();
    private final TextField defaultCurrency = new TextField();
    private final CheckBox active = new CheckBox("Active");
    private final Label lifecycle = new Label();
    private final Button discard = new Button("Discard Changes");
    private final Button selectActive = new Button("Select Active");
    private final Button delete = new Button("Delete Company…");
    private final Label deleteHint = new Label();
    private final SimpleBooleanProperty deleteSelectionUnavailable = new SimpleBooleanProperty(true);
    private final ChangeListener<Boolean> deletePermissionChanged = (observable, previous, current) -> updateDeleteHelp();
    private final ChangeListener<Boolean> editorPermissionChanged = (observable, previous, current) -> updateEditorAccess();
    private final ComboBox<ReportDefinition> defaultReport = new ComboBox<>();
    private final ComboBox<FinancialReportExportFormat> defaultReportExportFormat = new ComboBox<>();
    private final Label reportingDefaultsStatus = new Label(
            "Save the company before choosing Report Library defaults.");
    private final SplitPane split = new SplitPane();
    private final PauseTransition stateSaveDelay = new PauseTransition(Duration.millis(350));
    private final Map<String, TableColumn<CompanyView, String>> columnsByKey = new LinkedHashMap<>();
    private final CompanySessionController companyController;
    private final org.nonprofitbookkeeping.service.CompanyUiPreferencesService preferencesService;
    private final String layoutOwnerCompany;
    private final UiStateWriteContext layoutContext;

    private Long editingCompanyId;
    private boolean populating;
    private boolean dirty;
    private boolean restoringState;
    private boolean suppressSelection;

    public CompanyAdminPanel()
    {
        this(new CompanySessionController(
                MainWindow.sharedSessionState(),
                UserAppStateStore.create(),
                UiServiceRegistry::companyAdmin));
    }

    CompanyAdminPanel(CompanySessionController companyController)
    {
        this.companyController = Objects.requireNonNull(companyController, "companyController");
        this.preferencesService = UiServiceRegistry.companyUiPreferences();
        this.layoutOwnerCompany = MainWindow.sharedSessionState().multiCompany().activeCompanyCode();
        this.layoutContext = UiStateWriteContext.capture(MainWindow.sharedSessionState(), layoutOwnerCompany);
        build();
        restoreLayoutState();
        installLayoutStateListeners();
        clearForm(false);
        reload(null);
    }

    private void build()
    {
        root.setPadding(new Insets(8));
        root.setMinWidth(0.0);
        root.setMinHeight(0.0);

        Label title = new Label("Company Admin");
        title.getStyleClass().add("panel-title");

        Button add = new Button("New");
        add.setOnAction(event -> onNew());
        Button save = new Button("Save");
        save.setId("companyAdminSave");
        save.setOnAction(event -> saveCompany());
        discard.setId("companyAdminDiscard");
        discard.setDisable(true);
        discard.setOnAction(event -> discardChanges());
        UiPermissionGate.gate(add, ApplicationPermission.COMPANY_ADMIN, "Create a company");
        UiPermissionGate.gate(save, ApplicationPermission.COMPANY_ADMIN, "Save company administration changes");
        defaultReport.setTooltip(new javafx.scene.control.Tooltip("Applies when a new Report Library opens; current report filters stay as selected."));
        UiPermissionGate.gate(defaultReport, ApplicationPermission.COMPANY_ADMIN, "Change company reporting defaults");
        UiPermissionGate.gate(defaultReportExportFormat, ApplicationPermission.COMPANY_ADMIN, "Change company reporting defaults");
        Button refresh = new Button("Refresh");
        refresh.setOnAction(event -> reload(editingCompanyId));
        selectActive.setDisable(true);
        selectActive.setOnAction(event -> selectActiveCompany());
        delete.setId("companyAdminDelete");
        delete.disableProperty().bind(deleteSelectionUnavailable.or(
                UiPermissionGate.deniedProperty(ApplicationPermission.COMPANY_DELETE)));
        delete.setOnAction(event -> deleteCompany());
        deleteHint.setId("companyAdminDeleteFeedback");
        deleteHint.setWrapText(true);
        deleteHint.visibleProperty().bind(deleteHint.textProperty().isNotEmpty());
        deleteHint.managedProperty().bind(deleteHint.visibleProperty());
        UiPermissionGate.deniedProperty(ApplicationPermission.COMPANY_DELETE)
                .addListener(new WeakChangeListener<>(deletePermissionChanged));
        for (var permission : List.of(ApplicationPermission.COMPANY_ADMIN, ApplicationPermission.COMPANY_LIFECYCLE))
        {
            UiPermissionGate.deniedProperty(permission).addListener(new WeakChangeListener<>(editorPermissionChanged));
        }
        updateDeleteHelp();
        activeCompany.setText("Workspace company: " + currentCompanyCode());

        var rowActions = RowActions.install(companies,
                company -> List.of(RowActions.copy("Copy Company Code", company.code())));
        FlowPane actions = new FlowPane(8, 6, add, save, discard, selectActive, refresh, rowActions,
                ControlHelp.withButton(delete, "deleting a company"));
        status.setId("companyAdminStatus");
        status.setWrapText(true);
        root.setTop(new VBox(6, title, actions, deleteHint, activeCompany, status));

        configureCompaniesTable();
        VBox tableRegion = new VBox(6, new Label("Companies in this database"), companies);
        tableRegion.setMinHeight(0.0);
        VBox.setVgrow(companies, Priority.ALWAYS);

        ScrollPane editorScroll = new ScrollPane(buildEditor());
        editorScroll.setId("companyAdminEditorScroll");
        editorScroll.setFitToWidth(true);
        editorScroll.setMinHeight(0.0);
        editorScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        editorScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        split.setId("companyAdminWorkspaceSplit");
        split.setOrientation(Orientation.VERTICAL);
        split.getItems().setAll(tableRegion, editorScroll);
        split.setDividerPositions(0.56);
        root.setCenter(split);
        installDirtyListeners();
    }

    private Node buildEditor()
    {
        for (int month = 1; month <= 12; month++)
        {
            fiscalMonth.getItems().add(month);
        }
        fiscalDay.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 31, 1));
        fiscalDay.setEditable(true);
        defaultCurrency.setPromptText("USD");
        ein.setPromptText("Optional informational identifier");
        configureReportingDefaults();

        GridPane form = new GridPane();
        form.setHgap(10);
        form.setVgap(10);
        form.setPadding(new Insets(8));
        int row = 0;
        form.addRow(row++, new Label("Mode"), editMode);
        form.addRow(row++, new Label("Code"), code);
        form.addRow(row++, new Label("Display name"), displayName);
        form.addRow(row++, new Label("Legal name"), legalName);
        form.addRow(row++, new Label("Branch type"), branchType);
        form.addRow(row++, new Label("Parent organization / kingdom"), parentOrganization);
        form.addRow(row++, new Label("EIN"), ein);
        form.addRow(row++, new Label("Fiscal-year start month"), fiscalMonth);
        form.addRow(row++, new Label("Fiscal-year start day"), fiscalDay);
        form.addRow(row++, new Label("Default currency"), defaultCurrency);
        active.setId("companyAdminActive");
        form.add(active, 1, row);
        for (Control field : profileFields())
        {
            GridPane.setHgrow(field, Priority.ALWAYS);
        }

        lifecycle.setWrapText(true);

        GridPane reportingGrid = new GridPane();
        reportingGrid.setHgap(10);
        reportingGrid.setVgap(8);
        reportingGrid.addRow(0, new Label("Default opening report"), defaultReport);
        reportingGrid.addRow(1, new Label("Default export format"), defaultReportExportFormat);
        GridPane.setHgrow(defaultReport, Priority.ALWAYS);
        GridPane.setHgrow(defaultReportExportFormat, Priority.ALWAYS);
        reportingDefaultsStatus.setWrapText(true);
        Button saveReportingDefaults = new Button("Save Reporting Defaults");
        saveReportingDefaults.setId("companySaveReportingDefaults");
        saveReportingDefaults.disableProperty().bind(defaultReport.disabledProperty());
        saveReportingDefaults.setOnAction(event -> reportingDefaultsChanged());
        saveReportingDefaults.setTooltip(new javafx.scene.control.Tooltip(
                "Save the displayed defaults for this company. Choice changes also save immediately; File → Save saves the company profile."));
        VBox reportingEditor = new VBox(
                6,
                new Label("Reporting defaults"),
                reportingGrid,
                saveReportingDefaults,
                reportingDefaultsStatus);
        reportingEditor.setPadding(new Insets(8));

        ein.setTooltip(new javafx.scene.control.Tooltip("Informational company EIN."));
        VBox editor = new VBox(
                8,
                new Label("Company profile"),
                form,
                lifecycle,
                reportingEditor);
        editor.setPadding(new Insets(8));
        return editor;
    }

    private void configureReportingDefaults()
    {
        defaultReport.setId("companyDefaultReport");
        defaultReport.getItems().setAll(ReportDefinition.catalog());
        defaultReport.setMaxWidth(Double.MAX_VALUE);
        defaultReport.setConverter(new StringConverter<>()
        {
            @Override
            public String toString(ReportDefinition definition)
            {
                return definition == null ? "" : definition.displayName();
            }

            @Override
            public ReportDefinition fromString(String value)
            {
                return null;
            }
        });
        defaultReportExportFormat.setId("companyDefaultReportExportFormat");
        defaultReportExportFormat.getItems().setAll(FinancialReportExportFormat.values());
        defaultReportExportFormat.setMaxWidth(Double.MAX_VALUE);
        defaultReport.valueProperty().addListener((obs, oldValue, newValue) -> reportingDefaultsChanged());
        defaultReportExportFormat.valueProperty().addListener(
                (obs, oldValue, newValue) -> reportingDefaultsChanged());
    }

    private void configureCompaniesTable()
    {
        companies.setId("companyAdminTable");
        companies.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        CompanyTableStateBinder.markCompanyStateOwned(companies);
        companies.setPlaceholder(new Label("No company rows found in the active database."));
        addColumn("code", "Code", CompanyView::code, 125);
        addColumn("name", "Display Name", CompanyView::displayName, 210);
        addColumn("active", "Active", row -> row.active() ? "Yes" : "No", 90);
        addColumn("fiscal", "Fiscal Start", row -> row.fiscalYearStartMonth() + "/" + row.fiscalYearStartDay(), 115);
        addColumn("currency", "Currency", CompanyView::defaultCurrency, 100);
        addColumn("branch", "Branch Type", CompanyView::branchType, 135);
        addColumn("parent", "Parent Organization", CompanyView::parentOrganization, 180);

        companies.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, newRow) ->
        {
            if (suppressSelection || newRow == null)
            {
                if (newRow == null)
                {
                    deleteSelectionUnavailable.set(true);
                    updateDeleteHelp();
                }
                return;
            }
            if (dirty && editingCompanyId != null && !Objects.equals(editingCompanyId, newRow.id()) && !confirmDiscard())
            {
                suppressSelection = true;
                companies.getSelectionModel().select(oldRow);
                suppressSelection = false;
                return;
            }
            populate(newRow);
        });
    }

    private void addColumn(
            String key,
            String title,
            java.util.function.Function<CompanyView, String> extractor,
            double preferredWidth)
    {
        TableColumn<CompanyView, String> column = new TableColumn<>(title);
        column.setUserData(key);
        column.setCellValueFactory(data -> new SimpleStringProperty(nullToBlank(extractor.apply(data.getValue()))));
        column.setMinWidth(70);
        column.setPrefWidth(preferredWidth);
        column.setSortable(true);
        column.setResizable(true);
        column.setReorderable(true);
        columnsByKey.put(key, column);
        companies.getColumns().add(column);
    }

    private void installDirtyListeners()
    {
        code.textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        displayName.textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        legalName.textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        branchType.textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        parentOrganization.textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        ein.textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        fiscalMonth.valueProperty().addListener((obs, oldValue, newValue) -> markDirty());
        fiscalDay.valueProperty().addListener((obs, oldValue, newValue) -> markDirty());
        defaultCurrency.textProperty().addListener((obs, oldValue, newValue) -> markDirty());
        active.selectedProperty().addListener((obs, oldValue, newValue) -> markDirty());
    }

    private void markDirty()
    {
        if (!populating)
        {
            dirty = true;
            discard.setDisable(false);
            selectActive.setDisable(true);
            deleteSelectionUnavailable.set(true);
            updateDeleteHelp();
            defaultReport.setDisable(true);
            defaultReportExportFormat.setDisable(true);
            setFeedback(reportingDefaultsStatus,
                    "Save or discard company profile edits before changing reporting defaults.", false);
        }
    }

    private void updateDeleteHelp()
    {
        boolean selected = companies.getSelectionModel().getSelectedItem() != null;
        boolean denied = !UiPermissionGate.allows(ApplicationPermission.COMPANY_DELETE);
        String reason = denied
                ? "Delete Company requires the ADMIN role for the current workspace company."
                : dirty ? "Save or discard company profile edits before deleting a company."
                : !selected ? "Select a company in the list before deleting." : "";
        setFeedback(deleteHint, reason, denied || dirty);
        ControlHelp.tip(delete, reason.isEmpty() ? "Review and permanently delete an unused company." : reason);
    }

    private static void setFeedback(Label label, String message, boolean error)
    {
        label.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, error);
        label.setText(message);
    }

    private List<Control> profileFields()
    {
        return List.of(code, displayName, legalName, branchType, parentOrganization, ein, fiscalMonth, fiscalDay, defaultCurrency);
    }

    private CompanyView companyBeingEdited()
    {
        CompanyView selected = companies.getSelectionModel().getSelectedItem();
        return selected != null && Objects.equals(selected.id(), editingCompanyId) ? selected : null;
    }

    private boolean canEditProfile(CompanyView company)
    {
        return UiPermissionGate.allows(ApplicationPermission.COMPANY_ADMIN)
                && (editingCompanyId == null || company != null && company.code().equalsIgnoreCase(currentCompanyCode()));
    }

    private void updateEditorAccess()
    {
        CompanyView company = companyBeingEdited();
        boolean profileEditable = canEditProfile(company);
        profileFields().forEach(field -> field.setDisable(!profileEditable));
        boolean differentCompany = company != null && !company.code().equalsIgnoreCase(currentCompanyCode());
        boolean canChangeActive = differentCompany && UiPermissionGate.allows(ApplicationPermission.COMPANY_LIFECYCLE);
        active.setDisable(editingCompanyId == null ? !profileEditable : !canChangeActive);
        if (editingCompanyId == null || company == null)
        {
            lifecycle.setText("Inactive companies remain in this list and retain their records.");
        }
        else if (!differentCompany)
        {
            lifecycle.setText("To deactivate this company, switch to another active company first.");
        }
        else if (canChangeActive)
        {
            lifecycle.setText(company.active()
                    ? "Clear Active and choose Save to deactivate this company. Its profile and records will be retained."
                    : "Check Active and choose Save to return this company to the sign-in and workspace lists.");
        }
        else
        {
            lifecycle.setText("An Administrator can change this company’s active status. Switch to this company to edit its profile.");
        }
    }

    private void populate(CompanyView company)
    {
        populating = true;
        try
        {
            editingCompanyId = company.id();
            code.setText(company.code());
            displayName.setText(company.displayName());
            legalName.setText(nullToBlank(company.legalName()));
            branchType.setText(nullToBlank(company.branchType()));
            parentOrganization.setText(nullToBlank(company.parentOrganization()));
            ein.setText(nullToBlank(company.ein()));
            fiscalMonth.setValue(company.fiscalYearStartMonth());
            fiscalDay.getValueFactory().setValue(company.fiscalYearStartDay());
            defaultCurrency.setText(company.defaultCurrency());
            active.setSelected(company.active());
            editMode.setText("Editing company ID " + company.id());
            dirty = false;
            discard.setDisable(true);
            deleteSelectionUnavailable.set(false);
            updateDeleteHelp();
            updateEditorAccess();
            selectActive.setDisable(!company.active() || company.code().equalsIgnoreCase(currentCompanyCode()));
            setFeedback(status, company.code().equalsIgnoreCase(currentCompanyCode())
                    ? "Editing the current workspace company."
                    : "Editing company " + company.code() + ".", false);
            loadCompanyReportingDefaults(company);
        }
        finally
        {
            populating = false;
        }
    }

    private void clearForm(boolean announce)
    {
        populating = true;
        try
        {
            editingCompanyId = null;
            suppressSelection = true;
            companies.getSelectionModel().clearSelection();
            suppressSelection = false;
            code.clear();
            displayName.clear();
            legalName.clear();
            branchType.clear();
            parentOrganization.clear();
            ein.clear();
            fiscalMonth.setValue(1);
            fiscalDay.getValueFactory().setValue(1);
            defaultCurrency.setText("USD");
            active.setSelected(true);
            editMode.setText("New company");
            selectActive.setDisable(true);
            deleteSelectionUnavailable.set(true);
            CompanyReportingDefaults defaults = CompanyReportingDefaults.defaults();
            defaultReport.getSelectionModel().select(defaults.defaultReport());
            defaultReportExportFormat.getSelectionModel().select(defaults.defaultExportFormat());
            defaultReport.setDisable(true);
            defaultReportExportFormat.setDisable(true);
            setFeedback(reportingDefaultsStatus, "Save the company before choosing Report Library defaults.", false);
            dirty = false;
            discard.setDisable(true);
            updateDeleteHelp();
            updateEditorAccess();
            if (announce)
            {
                setFeedback(status, "New company: enter the persisted profile fields and choose Save.", false);
            }
        }
        finally
        {
            populating = false;
        }
    }

    private void saveCompany()
    {
        try
        {
            CompanyView selected = companyBeingEdited();
            if (selected != null && !selected.code().equalsIgnoreCase(currentCompanyCode()))
            {
                if (active.isSelected() == selected.active())
                {
                    setFeedback(status, selected.active()
                            ? "Switch to " + selected.code() + " to edit its profile."
                            : "An Administrator can check Active and save to reactivate " + selected.code() + ".", true);
                    return;
                }
                if (!UiPermissionGate.allows(ApplicationPermission.COMPANY_LIFECYCLE))
                {
                    setFeedback(status, "An Administrator must save changes to this company’s active status.", true);
                    return;
                }
                CompanyView updated = companyController.setCompanyActive(selected, active.isSelected());
                dirty = false;
                reload(updated.id());
                setFeedback(status, (updated.active() ? "Reactivated " : "Deactivated ") + updated.code() + ".", false);
                return;
            }
            CompanyView saved = companyController.save(new CompanyCommand(
                    editingCompanyId,
                    code.getText(),
                    displayName.getText(),
                    legalName.getText(),
                    branchType.getText(),
                    parentOrganization.getText(),
                    ein.getText(),
                    active.isSelected(),
                    fiscalMonth.getValue() == null ? 1 : fiscalMonth.getValue(),
                    fiscalDay.getValue(),
                    defaultCurrency.getText()));
            editingCompanyId = saved.id();
            dirty = false;
            reload(saved.id());
            setFeedback(status, "Saved company " + saved.code() + " in H2.", false);
        }
        catch (RuntimeException ex)
        {
            setFeedback(status, "Could not save company: " + UiErrors.safeMessage(ex), true);
        }
    }

    private void discardChanges()
    {
        CompanyView company = companyBeingEdited();
        if (company == null) clearForm(false);
        else populate(company);
        setFeedback(status, "Discarded unsaved company profile changes.", false);
    }

    private void selectActiveCompany()
    {
        CompanyView selected = companies.getSelectionModel().getSelectedItem();
        if (selected == null)
        {
            setFeedback(status, "Select an existing active company first.", true);
            return;
        }
        CompanySessionController.SelectionResult result = companyController.select(selected.code());
        setFeedback(status, result.message(), !result.selected());
        if (result.selected())
        {
            activeCompany.setText("Workspace company: " + result.company().code());
        }
    }

    private void deleteCompany()
    {
        CompanyView selected = companies.getSelectionModel().getSelectedItem();
        if (selected == null || dirty) return;
        try
        {
            var scope = CoaJsonReviewPane.Scope.current();
            var review = companyController.reviewDeletion(selected.id());
            if (!review.blockers().isEmpty())
            {
                setFeedback(deleteHint, "Cannot delete " + selected.code() + ". " + String.join(" ", review.blockers()), true);
                return;
            }
            var target = review.company();
            ButtonType deleteAction = new ButtonType("Delete Company", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
            Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
                    "This permanently deletes the company profile, company access assignments and workspace preferences.",
                    ButtonType.CANCEL, deleteAction);
            confirmation.setTitle("Delete Company");
            confirmation.setHeaderText("Delete " + target.code() + " — " + target.displayName() + "?");
            if (root.getScene() != null) confirmation.initOwner(root.getScene().getWindow());
            ((Button) confirmation.getDialogPane().lookupButton(deleteAction)).setDefaultButton(false);
            ((Button) confirmation.getDialogPane().lookupButton(ButtonType.CANCEL)).setDefaultButton(true);
            if (confirmation.showAndWait().filter(deleteAction::equals).isEmpty())
            {
                setFeedback(deleteHint, "Deletion cancelled for " + target.code() + ".", false);
                return;
            }
            if (!scope.currentScope())
            {
                setFeedback(deleteHint, "The database or workspace company changed. Select the company again before deleting.", true);
                return;
            }

            companyController.delete(target);
            clearForm(false);
            reload(null);
            setFeedback(deleteHint, "Deleted company " + target.code() + ".", false);
        }
        catch (RuntimeException ex)
        {
            setFeedback(deleteHint, "Could not delete " + selected.code() + ". " + UiErrors.safeMessage(ex), true);
        }
    }


    private void loadCompanyReportingDefaults(CompanyView company)
    {
        try
        {
            CompanyReportingDefaults defaults = preferencesService.loadReportingDefaults(company.code());
            defaultReport.getSelectionModel().select(defaults.defaultReport());
            defaultReportExportFormat.getSelectionModel().select(defaults.defaultExportFormat());
            defaultReport.setDisable(!canEditProfile(company));
            defaultReportExportFormat.setDisable(!canEditProfile(company));
            setFeedback(reportingDefaultsStatus,
                    "New Report Library windows for " + company.code()
                            + " open with " + defaults.defaultReport().displayName()
                            + " and " + defaults.defaultExportFormat().label() + ".", false);
        }
        catch (RuntimeException ex)
        {
            CompanyReportingDefaults defaults = CompanyReportingDefaults.defaults();
            defaultReport.getSelectionModel().select(defaults.defaultReport());
            defaultReportExportFormat.getSelectionModel().select(defaults.defaultExportFormat());
            defaultReport.setDisable(true);
            defaultReportExportFormat.setDisable(true);
            setFeedback(reportingDefaultsStatus,
                    "Could not load reporting defaults: " + UiErrors.safeMessage(ex), true);
        }
    }

    private void reportingDefaultsChanged()
    {
        if (populating || editingCompanyId == null)
        {
            return;
        }
        if (dirty)
        {
            setFeedback(reportingDefaultsStatus,
                    "Save or discard company profile edits before changing reporting defaults.", false);
            return;
        }
        CompanyView company = companies.getSelectionModel().getSelectedItem();
        if (company == null || !Objects.equals(company.id(), editingCompanyId) || !canEditProfile(company)
                || defaultReport.getValue() == null
                || defaultReportExportFormat.getValue() == null)
        {
            return;
        }
        try
        {
            CompanyReportingDefaults defaults = new CompanyReportingDefaults(
                    defaultReport.getValue(),
                    defaultReportExportFormat.getValue());
            preferencesService.saveReportingDefaults(company.code(), defaults);
            setFeedback(reportingDefaultsStatus,
                    "Saved reporting defaults for " + company.code()
                            + ". They apply the next time Report Library is opened.", false);
        }
        catch (RuntimeException ex)
        {
            setFeedback(reportingDefaultsStatus,
                    "Could not save reporting defaults: " + UiErrors.safeMessage(ex), true);
        }
    }

    private void reload(Long reselectId)
    {
        try
        {
            List<CompanyView> rows = companyController.listCompanies();
            companies.setItems(FXCollections.observableArrayList(rows));
            activeCompany.setText("Workspace company: " + currentCompanyCode());
            CompanyView selected = rows.stream()
                    .filter(row -> Objects.equals(row.id(), reselectId))
                    .findFirst()
                    .orElseGet(() -> rows.stream()
                            .filter(row -> row.code().equalsIgnoreCase(currentCompanyCode()))
                            .findFirst()
                            .orElse(null));
            if (selected != null)
            {
                companies.getSelectionModel().select(selected);
            }
            setFeedback(status, "Loaded " + rows.size() + " authoritative company row(s).", false);
        }
        catch (RuntimeException ex)
        {
            setFeedback(status, "Could not load companies: " + UiErrors.safeMessage(ex), true);
        }
    }

    private boolean confirmDiscard()
    {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.setTitle("Discard company edits");
        confirmation.setHeaderText("Discard unsaved Company changes?");
        confirmation.setContentText("Choose Cancel to remain in the current editor.");
        return confirmation.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    private void restoreLayoutState()
    {
        restoringState = true;
        try
        {
            Map<String, String> state = preferencesService.loadState(layoutOwnerCompany, STATE_PREFIX);
            split.setDividerPositions(clamp(parseDouble(state.get(STATE_PREFIX + "divider"), 0.56)));
            for (Map.Entry<String, TableColumn<CompanyView, String>> entry : columnsByKey.entrySet())
            {
                double width = parseDouble(
                        state.get(STATE_PREFIX + "table.width." + entry.getKey()),
                        entry.getValue().getPrefWidth());
                entry.getValue().setPrefWidth(Math.max(entry.getValue().getMinWidth(), width));
            }
            restoreColumnOrder(state.get(STATE_PREFIX + "table.order"));
            restoreSortOrder(state.get(STATE_PREFIX + "table.sort"));
        }
        finally
        {
            restoringState = false;
        }
    }

    private void restoreColumnOrder(String value)
    {
        if (value == null || value.isBlank())
        {
            return;
        }
        List<TableColumn<CompanyView, ?>> ordered = new ArrayList<>();
        for (String key : value.split(","))
        {
            TableColumn<CompanyView, String> column = columnsByKey.get(key);
            if (column != null && !ordered.contains(column))
            {
                ordered.add(column);
            }
        }
        columnsByKey.values().stream().filter(column -> !ordered.contains(column)).forEach(ordered::add);
        companies.getColumns().setAll(ordered);
    }

    private void restoreSortOrder(String value)
    {
        if (value == null || value.isBlank())
        {
            return;
        }
        for (String part : value.split(","))
        {
            String[] pieces = part.split(":", 2);
            TableColumn<CompanyView, String> column = columnsByKey.get(pieces[0]);
            if (column != null)
            {
                column.setSortType(pieces.length > 1 && "DESC".equals(pieces[1])
                        ? TableColumn.SortType.DESCENDING
                        : TableColumn.SortType.ASCENDING);
                companies.getSortOrder().add(column);
            }
        }
    }

    private void installLayoutStateListeners()
    {
        stateSaveDelay.setOnFinished(event -> saveLayoutState());
        split.getDividers().get(0).positionProperty().addListener((obs, oldValue, newValue) -> queueLayoutSave());
        companies.getColumns().addListener((ListChangeListener<TableColumn<CompanyView, ?>>) change -> queueLayoutSave());
        companies.getSortOrder().addListener((ListChangeListener<TableColumn<CompanyView, ?>>) change -> queueLayoutSave());
        columnsByKey.values().forEach(column ->
        {
            column.widthProperty().addListener((obs, oldValue, newValue) -> queueLayoutSave());
            column.sortTypeProperty().addListener((obs, oldValue, newValue) -> queueLayoutSave());
        });
    }

    private void queueLayoutSave()
    {
        if (!restoringState)
        {
            stateSaveDelay.playFromStart();
        }
    }

    private void saveLayoutState()
    {
        if (!layoutContext.canSave())
        {
            return;
        }
        Map<String, String> state = new LinkedHashMap<>();
        state.put(STATE_PREFIX + "divider", Double.toString(split.getDividers().get(0).getPosition()));
        state.put(STATE_PREFIX + "table.order", companies.getColumns().stream()
                .map(column -> String.valueOf(column.getUserData()))
                .reduce((left, right) -> left + "," + right)
                .orElse(""));
        columnsByKey.forEach((key, column) -> state.put(
                STATE_PREFIX + "table.width." + key,
                Double.toString(column.getWidth())));
        state.put(STATE_PREFIX + "table.sort", companies.getSortOrder().stream()
                .map(column -> String.valueOf(column.getUserData()) + ":"
                        + (column.getSortType() == TableColumn.SortType.DESCENDING ? "DESC" : "ASC"))
                .reduce((left, right) -> left + "," + right)
                .orElse(""));
        preferencesService.saveState(layoutOwnerCompany, state);
    }

    private static double parseDouble(String value, double fallback)
    {
        try
        {
            return value == null || value.isBlank() ? fallback : Double.parseDouble(value);
        }
        catch (NumberFormatException ex)
        {
            return fallback;
        }
    }

    private static double clamp(double value)
    {
        return Math.max(0.20, Math.min(0.80, value));
    }

    private static String currentCompanyCode()
    {
        return MainWindow.sharedSessionState().multiCompany().activeCompanyCode();
    }

    private static String nullToBlank(String value)
    {
        return value == null ? "" : value;
    }

    @Override
    public String title()
    {
        return "Company Admin";
    }

    @Override
    public Node root()
    {
        return root;
    }

    @Override
    public java.util.Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return switch (command)
        {
            case NEW_ACTIVE, SAVE_ACTIVE -> java.util.Optional.of(ApplicationPermission.COMPANY_ADMIN);
            default -> java.util.Optional.empty();
        };
    }

    @Override
    public java.util.Set<AppCommand> commandCapabilities()
    {
        return AppPanel.capabilities(AppCommand.NEW_ACTIVE, AppCommand.SAVE_ACTIVE);
    }

    @Override
    public void onNew()
    {
        if (!dirty || confirmDiscard())
        {
            clearForm(true);
        }
        else
        {
            setFeedback(status, "New company cancelled; unsaved changes remain.", false);
        }
    }

    @Override
    public void onSave()
    {
        saveCompany();
    }

    @Override
    public String commandResultMessage(AppCommand command)
    {
        return status.getText();
    }

    @Override
    public void onPanelShown()
    {
        if (!dirty)
        {
            reload(editingCompanyId);
        }
    }

    @Override
    public boolean hasUnsavedChanges()
    {
        return dirty;
    }
}
