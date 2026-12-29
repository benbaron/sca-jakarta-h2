package org.nonprofitbookkeeping.ui;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import org.nonprofitbookkeeping.model.CounterpartyKind;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.CounterpartyCommand;
import org.nonprofitbookkeeping.service.CounterpartyView;

import javafx.collections.transformation.SortedList;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Company-owned, stable-ID Counterparty maintenance. */
public final class CounterpartiesPanel implements AppPanel
{
    @Override public DetachedMaintenanceWindow detachedWorkspace() { return maintenanceWindow; }

    @Override
    public void openRepairRecord(long id)
    {
        search.clear();
        reload(id);
        maintenanceWindow.showWhenMounted();
    }

    private final VBox root = new VBox(8);
    private final VBox maintenanceView = new VBox(8);
    private final DetachedMaintenanceWindow maintenanceWindow;
    private final TableView<CounterpartyView> table = new TableView<>();
    private final ObservableList<CounterpartyView> parties = FXCollections.observableArrayList();
    private final FilteredList<CounterpartyView> filtered = new FilteredList<>(parties);
    private final TextField search = new TextField();
    private final TextField name = new TextField();
    private final ComboBox<CounterpartyKind> kind = new ComboBox<>(FXCollections.observableArrayList(CounterpartyKind.values()));
    private final TextField email = new TextField();
    private final TextField phone = new TextField();
    private final TextArea notes = new TextArea();
    private final CheckBox active = new CheckBox("Active");
    private final Label mode = new Label("New Counterparty");
    private final PanelStatus status = new PanelStatus("Ready.");
    private final ImportAddPrefill importPrefill = new ImportAddPrefill("counterparties");
    private final Label lifecycle = new Label();
    private final Button newCounterparty = new Button("New Payee");
    private final Button save = new Button("Save");
    private final Button refresh = new Button("Refresh");
    private final MaintenanceReturn returnAction = new MaintenanceReturn(AppPanelId.COUNTERPARTIES, "counterpartiesJournal");
    private final MaintenanceListFeedback listFeedback = new MaintenanceListFeedback("counterparties", "Payees / Counterparties", "the selected company", "New Payee");
    private boolean listLoadFailed;
    private final BooleanSupplier discardConfirmation;
    private final SplitPane workspace = new SplitPane();
    private final PauseTransition layoutDelay = new PauseTransition(Duration.millis(250));
    private Long editingId;
    private boolean populating;
    private boolean dirty;
    private boolean suppressSelection;

    public CounterpartiesPanel()
    {
        this(null);
    }

    CounterpartiesPanel(BooleanSupplier discardConfirmation)
    {
        this.discardConfirmation = discardConfirmation == null ? this::showDiscardConfirmation : discardConfirmation;
        root.setPadding(new Insets(8));
        root.setMinSize(0, 0);
        build();
        maintenanceWindow = new DetachedMaintenanceWindow(root, maintenanceView, "Payees and Counterparties",
                AppPanelId.COUNTERPARTIES, newCounterparty, save);
        maintenanceView.setId("counterpartiesWindow");
        var heading = new Label("Payees and Counterparties");
        heading.getStyleClass().add("panel-title");
        root.getChildren().setAll(heading,
                maintenanceWindow.launcherButton("Open Payees and Counterparties", "counterpartiesOpenWindow"));
        returnAction.button().addEventFilter(javafx.event.ActionEvent.ACTION, event -> maintenanceWindow.close());
        reload(null);
        clearForm(false);
    }

    private void build()
    {
        Label title = new Label("Payees / Counterparties");
        title.getStyleClass().add("panel-title");

        newCounterparty.setId("counterpartiesNew");
        newCounterparty.setOnAction(event -> onNew());
        save.setId("counterpartiesSave");
        save.setOnAction(event -> saveForm());
        refresh.setId("counterpartiesRefresh");
        refresh.setOnAction(event -> refreshForm());
        Button showAll = new Button("Show All");
        showAll.setId("counterpartiesShowAll");
        showAll.setTooltip(new javafx.scene.control.Tooltip("Clear search and reload all payees for the selected company, including inactive payees. Unsaved editor changes are retained."));
        showAll.setOnAction(event -> showAllRecords());
        UiPermissionGate.gate(newCounterparty, ApplicationPermission.BOOKKEEPING_WRITE, "Create a Counterparty");
        UiPermissionGate.gate(save, ApplicationPermission.BOOKKEEPING_WRITE, "Save a Counterparty");
        UiPermissionGate.gate(name, ApplicationPermission.BOOKKEEPING_WRITE, "Edit a Counterparty name");
        UiPermissionGate.gate(active, ApplicationPermission.BOOKKEEPING_WRITE, "Change Counterparty lifecycle state");
        UiPermissionGate.gate(kind, ApplicationPermission.BOOKKEEPING_WRITE, "Edit Counterparty kind");
        UiPermissionGate.gate(email, ApplicationPermission.BOOKKEEPING_WRITE, "Edit Counterparty email");
        UiPermissionGate.gate(phone, ApplicationPermission.BOOKKEEPING_WRITE, "Edit Counterparty phone");
        UiPermissionGate.gate(notes, ApplicationPermission.BOOKKEEPING_WRITE, "Edit Counterparty notes");
        search.setId("counterpartiesSearch");
        search.setPromptText("Search name, email or phone");
        search.textProperty().addListener((observable, oldValue, newValue) -> applyFilter());
        Button edit = new Button("Edit Selected");
        edit.setId("counterpartiesEdit");
        edit.setOnAction(event ->
        {
            CounterpartyView row = table.getSelectionModel().getSelectedItem();
            if (row != null && (!dirty || confirmDiscard()))
            {
                loadForm(row);
            }
        });
        VBox header = new VBox(6, title, new javafx.scene.layout.FlowPane(8, 6, newCounterparty, edit, save, refresh, showAll, returnAction.button()), search, listFeedback.summary(), status, importPrefill.notice(), lifecycle);
        ScrollPane headerScroll = new ScrollPane(header);
        headerScroll.setId("counterpartiesHeaderScroll");
        headerScroll.setFitToWidth(true);
        headerScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        headerScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        headerScroll.setPrefHeight(175);
        headerScroll.setMinSize(0, 0);

        configureTable();
        Node editor = buildEditor();
        VBox tableRegion = new VBox(6, new Label("Counterparties — including inactive"), table);
        tableRegion.setMinSize(0, 0);
        VBox.setVgrow(table, Priority.ALWAYS);
        ScrollPane editorScroll = new ScrollPane(editor);
        editorScroll.setId("counterpartiesEditorScroll");
        editorScroll.setFitToWidth(true);
        editorScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        editorScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        editorScroll.setMinSize(0, 0);
        workspace.getItems().setAll(tableRegion, editorScroll);
        workspace.setId("counterpartiesWorkspaceSplit");
        workspace.setOrientation(Orientation.VERTICAL);
        workspace.setDividerPositions(0.58);
        workspace.setMinSize(0, 0);
        maintenanceView.setPadding(new Insets(8));
        maintenanceView.setMinSize(0, 0);
        VBox.setVgrow(workspace, Priority.ALWAYS);
        maintenanceView.getChildren().setAll(headerScroll, workspace);
        String company = MainWindow.sharedSessionState().multiCompany().activeCompanyCode();
        if (company == null || company.isBlank())
        {
            company = "DEFAULT";
        }
        final String layoutCompany = company;
        var preferences = UiServiceRegistry.companyUiPreferences();
        Map<String, String> state = preferences.loadState(layoutCompany, "ui.counterparties.divider.");
        restoreDivider(workspace, state.get("ui.counterparties.divider.workspace"), 0.58);
        layoutDelay.setOnFinished(event ->
        {
            try
            {
                preferences.saveState(layoutCompany, Map.of(
                        "ui.counterparties.divider.workspace", Double.toString(workspace.getDividerPositions()[0])));
            }
            catch (RuntimeException ex)
            {
                status.error("Could not save layout: " + UiErrors.safeMessage(ex));
            }
        });
        workspace.getDividers().get(0).positionProperty().addListener((obs, oldValue, value) -> layoutDelay.playFromStart());
        installDirtyListeners();
    }

    private void configureTable()
    {
        table.setId("counterpartiesTable");
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        SortedList<CounterpartyView> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        table.setMinSize(0, 0);
        table.setPlaceholder(listFeedback.placeholder());
        addColumn("name", "Name", row -> row.name(), 280);
        addColumn("active", "Active", row -> row.active() ? "Yes" : "No", 90);
        addColumn("kind", "Kind", row -> row.kind().name(), 100);
        addColumn("email", "Email", row -> row.email(), 230);
        addColumn("phone", "Phone", row -> row.phone(), 150);
        table.getSelectionModel().selectedItemProperty().addListener((observable, oldRow, row) ->
        {
            if (suppressSelection || row == null)
            {
                return;
            }
            if (dirty && !confirmDiscard())
            {
                suppressSelection = true;
                table.getSelectionModel().select(oldRow);
                suppressSelection = false;
                status.warning("Selection cancelled; unsaved party changes remain.");
                return;
            }
            loadForm(row);
        });
    }

    private void addColumn(String id, String title, java.util.function.Function<CounterpartyView, String> value, double width)
    {
        TableColumn<CounterpartyView, String> column = new TableColumn<>(title);
        column.setId("counterparty" + id);
        column.setUserData(id);
        column.setCellValueFactory(row -> new SimpleStringProperty(value.apply(row.getValue())));
        column.setPrefWidth(width);
        column.setMinWidth(72);
        column.setSortable(true);
        column.setResizable(true);
        column.setReorderable(true);
        table.getColumns().add(column);
    }

    private Node buildEditor()
    {
        name.setId("counterpartiesName");
        kind.setId("counterpartiesKind");
        email.setId("counterpartiesEmail");
        phone.setId("counterpartiesPhone");
        notes.setId("counterpartiesNotes");
        active.setId("counterpartiesActive");
        notes.setPrefRowCount(4);
        GridPane fields = new GridPane();
        fields.setHgap(10);
        fields.setVgap(8);
        fields.add(new Label("Mode"), 0, 0);
        fields.add(mode, 1, 0);
        fields.add(new Label("Name"), 0, 1);
        fields.add(name, 1, 1);
        fields.add(new Label("Kind"), 0, 2);
        fields.add(kind, 1, 2);
        fields.add(new Label("Email"), 0, 3);
        fields.add(email, 1, 3);
        fields.add(new Label("Phone"), 0, 4);
        fields.add(phone, 1, 4);
        fields.add(new Label("Notes"), 0, 5);
        fields.add(notes, 1, 5);
        fields.add(active, 1, 6);
        GridPane.setHgrow(name, Priority.ALWAYS);
        GridPane.setHgrow(email, Priority.ALWAYS);
        GridPane.setHgrow(phone, Priority.ALWAYS);
        GridPane.setHgrow(notes, Priority.ALWAYS);
        Label lifecycleHelp = new Label("Payees cannot be deleted; clear Active and Save to retire them.");
        lifecycleHelp.setWrapText(true);
        VBox editor = new VBox(8, new Label("Counterparty editor"), fields, lifecycleHelp);
        editor.setPadding(new Insets(8));
        editor.setMinSize(javafx.scene.layout.Region.USE_COMPUTED_SIZE, javafx.scene.layout.Region.USE_COMPUTED_SIZE);
        return editor;
    }

    private void installDirtyListeners()
    {
        name.textProperty().addListener((observable, oldValue, newValue) -> markDirty());
        kind.valueProperty().addListener((observable, oldValue, newValue) -> markDirty());
        email.textProperty().addListener((observable, oldValue, newValue) -> markDirty());
        phone.textProperty().addListener((observable, oldValue, newValue) -> markDirty());
        notes.textProperty().addListener((observable, oldValue, newValue) -> markDirty());
        active.selectedProperty().addListener((observable, oldValue, newValue) -> markDirty());
    }

    private void markDirty()
    {
        if (!populating)
        {
            dirty = true;
        }
    }

    private void loadForm(CounterpartyView row)
    {
        populating = true;
        try
        {
            editingId = row.id();
            name.setText(row.name());
            active.setSelected(row.active());
            kind.setValue(row.kind());
            email.setText(row.email());
            phone.setText(row.phone());
            notes.setText(row.notes() == null ? "" : row.notes());
            mode.setText("Editing " + row.name());
            dirty = false;
            lifecycle.setText(row.active() ? "Active: available for new Journal choices." : "Inactive: retained history, omitted from new choices.");
            status.setText("Loaded " + row.name() + ".");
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
            editingId = null;
            table.getSelectionModel().clearSelection();
            name.clear();
            kind.setValue(CounterpartyKind.OTHER);
            email.clear();
            phone.clear();
            notes.clear();
            active.setSelected(true);
            mode.setText("New Counterparty");
            dirty = false;
            lifecycle.setText("New parties have no history until used by a canonical transaction.");
            if (announce)
            {
                status.setText("Enter a distinct name, then choose Save.");
            }
        }
        finally
        {
            populating = false;
        }
    }

    private void saveForm()
    {
        try
        {
            CounterpartyView saved = UiServiceRegistry.counterpartyAdmin().save(new CounterpartyCommand(
                    editingId, name.getText(), kind.getValue(), email.getText(), phone.getText(), notes.getText(),
                    active.isSelected()));
            loadForm(saved);
            clearSearch();
            reload(saved.id());
            String savedMessage = "Saved Counterparty " + saved.name() + ".";
            if (listLoadFailed) status.warning(savedMessage + " " + status.getText());
            else status.setText(savedMessage);
        }
        catch (RuntimeException ex)
        {
            status.error("Could not save Counterparty: " + UiErrors.safeMessage(ex));
        }
    }

    private void reload(Long selectId)
    {
        boolean keepDraft = dirty;
        try
        {
            List<CounterpartyView> values = UiServiceRegistry.counterpartyAdmin().listForMaintenance();
            suppressSelection = true;
            try
            {
                parties.setAll(values);
                listLoadFailed = false;
                applyFilter();
                table.getSelectionModel().clearSelection();
                if (selectId != null)
                {
                    filtered.stream().filter(row -> selectId.equals(row.id())).findFirst().ifPresent(row ->
                    {
                        table.getSelectionModel().select(row);
                        if (!keepDraft)
                        {
                            loadForm(row);
                        }
                    });
                }
            }
            finally
            {
                suppressSelection = false;
            }
        }
        catch (RuntimeException ex)
        {
            listLoadFailed = true;
            status.error("Could not load Payees / Counterparties: " + UiErrors.safeMessage(ex));
            listFeedback.failed();
        }
    }

    private void clearSearch()
    {
        search.clear();
    }

    private void showAllRecords()
    {
        clearSearch();
        refreshForm();
    }

    private void refreshForm()
    {
        reload(editingId);
        if (!listLoadFailed)
        {
            status.setText(dirty ? "List refreshed; unsaved editor changes are retained." : "List refreshed.");
        }
    }

    private boolean confirmDiscard()
    {
        return discardConfirmation.getAsBoolean();
    }

    private boolean showDiscardConfirmation()
    {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.setTitle("Discard Counterparty edits");
        confirmation.setHeaderText("Discard unsaved Counterparty changes?");
        confirmation.setContentText("Choose Cancel to remain in the current editor.");
        var scene = maintenanceView.getScene() == null ? root.getScene() : maintenanceView.getScene();
        if (scene != null) confirmation.initOwner(scene.getWindow());
        return confirmation.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    private void applyFilter()
    {
        String needle = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
        boolean priorSuppression = suppressSelection;
        suppressSelection = true;
        try
        {
            filtered.setPredicate(row -> needle.isBlank() || matches(row.name(), needle)
                    || matches(row.email(), needle) || matches(row.phone(), needle));
        }
        finally
        {
            suppressSelection = priorSuppression;
        }
        if (!listLoadFailed)
        {
            listFeedback.loaded(parties.size(), filtered.size());
        }
    }

    private static boolean matches(String value, String needle)
    {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static void restoreDivider(SplitPane split, String saved, double fallback)
    {
        double value = fallback;
        if (saved != null)
        {
            try
            {
                value = Double.parseDouble(saved);
            }
            catch (NumberFormatException invalidState)
            {
                value = fallback;
            }
        }
        split.setDividerPositions(Double.isFinite(value) ? Math.max(0.1, Math.min(0.9, value)) : fallback);
    }

    @Override
    public String title()
    {
        return "Payees / Counterparties";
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
            case NEW_ACTIVE, SAVE_ACTIVE -> java.util.Optional.of(ApplicationPermission.BOOKKEEPING_WRITE);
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
        maintenanceWindow.showWhenMounted();
        if (!dirty || confirmDiscard())
        {
            clearForm(true);
            importPrefill.applyIfReady(true, this::startImportDraft);
        }
        else
        {
            status.warning("New Counterparty cancelled; unsaved changes remain.");
        }
    }
    @Override
    public void onSave()
    {
        saveForm();
    }
    @Override
    public void onPanelShown()
    {
        showAllRecords();
    }

    @Override
    public void onPanelShownFrom(AppPanelId origin, String originTitle)
    {
        returnAction.shownFrom(origin, originTitle);
        onPanelShown();
    }
    @Override
    public String commandResultMessage(AppCommand command)
    {
        return status.getText();
    }
    @Override
    public void onImportAddSuggestion(ImportAddSuggestion suggestion)
    {
        maintenanceWindow.showWhenMounted();
        importPrefill.offer(suggestion, dirty, true, this::startImportDraft);
    }

    private void startImportDraft(String literalName)
    {
        clearForm(false);
        name.setText(literalName);
        status.setText("New record: Name copied literally from Import. Enter remaining required details and choose Save.");
    }

    javafx.scene.Parent maintenanceView()
    {
        return maintenanceWindow.view();
    }

    @Override
    public void onPanelClosed()
    {
        maintenanceWindow.close();
    }

    @Override
    public boolean hasUnsavedChanges()
    {
        return dirty;
    }
}
