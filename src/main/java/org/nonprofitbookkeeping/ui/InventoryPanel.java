package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Alert;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.nonprofitbookkeeping.model.Account;
import org.nonprofitbookkeeping.model.AccountSubtype;
import org.nonprofitbookkeeping.model.Fund;
import org.nonprofitbookkeeping.model.InventoryItem;
import org.nonprofitbookkeeping.model.InventoryMovement;
import org.nonprofitbookkeeping.service.InventoryItemCommand;
import org.nonprofitbookkeeping.service.InventoryItemView;
import org.nonprofitbookkeeping.service.InventoryMovementCommand;
import org.nonprofitbookkeeping.service.InventoryMovementView;
import org.nonprofitbookkeeping.service.InventoryService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** H2-backed Inventory panel. */
public class InventoryPanel implements AppPanel
{
    private static final String INVALID_FIELD_STYLE = "field-invalid";

    private final BorderPane root = new BorderPane();
    private final VBox listPanel = new VBox(8);
    private final VBox itemEditorPanel = new VBox(8);
    private final BorderPane itemsView = new BorderPane();
    private DetachedMaintenanceWindow itemsWindow;
    private DetachedMaintenanceWindow movementsWindow;
    private final TableView<InventoryItemView> itemTable = new TableView<>();
    private final TableView<InventoryMovementView> movementTable = new TableView<>();
    private final ErrorAction chooseConfiguration = new ErrorAction("inventoryChooseConfiguration");
    private final ErrorAction openConfiguration = new ErrorAction("inventoryOpenConfiguration");
    private final FlowPane movementRemedies = new FlowPane(8, 4);
    private final FlowPane itemsRemedies = new FlowPane(8, 4);
    private ScrollPane movementControls;
    private final Label status = new Label();
    private final Label itemsStatus = new Label();
    private final Label historyStatus = new Label();
    private final Button newItem = new Button("New Item");
    private final Button saveItem = new Button("Save Item");
    private final Label editorTitle = new Label("Inventory Item");
    private final CompanyUiFormat companyFormat = CompanyUiFormat.activeCompany();

    private final ComboBox<Account> inventoryAccount = new ComboBox<>();
    private final ComboBox<Fund> fund = new ComboBox<>();
    private final TextField name = new TextField();
    private final TextField itemType = new TextField();
    private final TextField quantity = new TextField("0.00");
    private final TextField unit = new TextField("each");
    private final TextField unitValue = new TextField("0.00");
    private final ComboBox<InventoryItem.FinancialTreatment> financialTreatment = new ComboBox<>();
    private final DatePicker acquisitionDate = new DatePicker(LocalDate.now());
    private final TextField custodian = new TextField();
    private final TextField storageLocation = new TextField();
    private final ComboBox<InventoryItem.Condition> condition = new ComboBox<>();
    private final Label itemStatus = new Label(InventoryItem.Status.ACTIVE.name());
    private final TextArea notes = new TextArea();
    private final TextField movementQuantity = new TextField("1.0000");
    private final TextField movementUnitCost = new TextField();
    private final DatePicker movementDate = new DatePicker(ActivePeriodContext.get());
    private final TextField movementNotes = new TextField();
    private final ComboBox<Account> movementOffsetAccount = new ComboBox<>();
    private final ComboBox<TransactionLineEditorModel.Option> movementEvent = new ComboBox<>();
    private final ComboBox<TransactionLineEditorModel.Option> movementBudget = new ComboBox<>();
    private final CheckBox confirmNonEvent = new CheckBox("Non-event movement");
    private final TextField movementActor = new TextField(DesktopActorIdentity.current());
    private final TextField lifecycleActor = new TextField(DesktopActorIdentity.current());
    private final TextField lifecycleReason = new TextField();
    private final Button deactivateItem = new Button("Deactivate Item");
    private final Button reactivateItem = new Button("Reactivate Item");
    private final Button disposeItem = new Button("Dispose Item");
    private final CheckBox confirmNonfinancial = new CheckBox(
            "Zero-value nonfinancial movement (no ledger transaction)");

    private boolean suppressDirty;
    private boolean dirty;
    private boolean editorOpen;
    private Runnable commandCapabilitiesChangedListener = () -> { };
    private Long editingItemId;
    private InventoryItem.Status editingStatus = InventoryItem.Status.ACTIVE;

    public InventoryPanel()
    {
        root.setPadding(new Insets(8));
        movementActor.setEditable(false);
        lifecycleActor.setEditable(false);
        Label title = new Label("Inventory");
        title.getStyleClass().add("panel-title");
        status.textProperty().addListener((observable, previous, current) -> {
            chooseConfiguration.clear();
            openConfiguration.clear();
            markStatus(false);
        });
        status.setWrapText(true);
        for (Label secondaryStatus : List.of(itemsStatus, historyStatus))
        {
            secondaryStatus.setWrapText(true);
            secondaryStatus.textProperty().bind(status.textProperty());
        }
        root.setTop(new VBox(6, title, status, movementRemedies));

        configureSelectors();
        configureItemTable();
        configureMovementTable();
        configureListPanel();
        configureItemEditorPanel();
        companyFormat.install(acquisitionDate);
        companyFormat.install(movementDate);
        installFormatCorrection();
        installDirtyTracking();
        reload();
        resetEditorFields();
        showListPanel("Loaded inventory workspace.");
    }

    private void offerConfigurationRepair(Throwable failure)
    {
        markStatus(true);
        ErrorAction.configuration(chooseConfiguration, openConfiguration, failure, field -> switch (field)
        {
            case "Inventory account" -> inventoryAccount;
            case "Offset account" -> movementOffsetAccount;
            case "Fund" -> fund;
            default -> null;
        });
    }

    private void markStatus(boolean error)
    {
        ErrorAction.mark(status, error);
        ErrorAction.mark(itemsStatus, error);
        ErrorAction.mark(historyStatus, error);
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
        return editorOpen ? AppPanel.capabilities(AppCommand.NEW_ACTIVE, AppCommand.SAVE_ACTIVE)
                : AppPanel.capabilities(AppCommand.NEW_ACTIVE);
    }

    @Override
    public void onNew()
    {
        openNewItemEditor();
    }

    @Override
    public void onSave()
    {
        if (editorOpen)
        {
            saveItem();
        }
        else
        {
            throw new IllegalStateException(saveUnavailableReason());
        }
    }

    @Override
    public String saveUnavailableReason()
    {
        return "Open New Item or Edit Selected to save item details. Movement actions show a separate Save Movement confirmation.";
    }

    @Override
    public void setCommandCapabilitiesChangedListener(Runnable listener)
    {
        commandCapabilitiesChangedListener = java.util.Objects.requireNonNull(listener, "listener");
        listener.run();
    }

    @Override
    public String commandResultMessage(AppCommand command)
    {
        return status.getText();
    }

    @Override
    public boolean hasUnsavedChanges()
    {
        return dirty;
    }

    private void configureListPanel()
    {
        Button refresh = new Button("Refresh");
        refresh.setOnAction(e -> reload());
        newItem.setOnAction(e -> openNewItemEditor());
        Button editItem = new Button("Edit Selected");
        editItem.setOnAction(e -> openEditItemEditor());
        deactivateItem.setOnAction(e -> changeSelectedStatus(InventoryItem.Status.INACTIVE));
        reactivateItem.setOnAction(e -> changeSelectedStatus(InventoryItem.Status.ACTIVE));
        disposeItem.setOnAction(e -> changeSelectedStatus(InventoryItem.Status.DISPOSED));
        updateLifecycleActions(null);
        Button receive = new Button("Receive Quantity");
        receive.setId("inventoryReceive");
        receive.setOnAction(e -> recordMovement(InventoryMovement.MovementType.RECEIPT));
        Button issue = new Button("Issue Quantity");
        issue.setId("inventoryIssue");
        issue.setOnAction(e -> recordMovement(InventoryMovement.MovementType.ISSUE));
        Button adjust = new Button("Adjust Count To Quantity");
        ControlHelp.tip(adjust, "Enter the total physical count. The movement is the difference from the recorded quantity.");
        adjust.setOnAction(e -> recordMovement(InventoryMovement.MovementType.ADJUSTMENT));
        Button reverse = new Button("Reverse Selected Movement");
        reverse.setOnAction(e -> reverseSelectedMovement());
        UiPermissionGate.gate(newItem, ApplicationPermission.BOOKKEEPING_WRITE, "Create an inventory item");
        UiPermissionGate.gate(editItem, ApplicationPermission.BOOKKEEPING_WRITE, "Edit an inventory item");
        UiPermissionGate.gate(receive, ApplicationPermission.BOOKKEEPING_WRITE, "Receive inventory quantity");
        UiPermissionGate.gate(issue, ApplicationPermission.BOOKKEEPING_WRITE, "Issue inventory quantity");
        UiPermissionGate.gate(adjust, ApplicationPermission.BOOKKEEPING_WRITE, "Adjust inventory quantity");
        UiPermissionGate.gate(reverse, ApplicationPermission.BOOKKEEPING_WRITE, "Reverse an inventory movement");
        UiPermissionGate.gate(deactivateItem, ApplicationPermission.BOOKKEEPING_WRITE, "Deactivate an inventory item");
        UiPermissionGate.gate(reactivateItem, ApplicationPermission.BOOKKEEPING_WRITE, "Reactivate an inventory item");
        UiPermissionGate.gate(disposeItem, ApplicationPermission.BOOKKEEPING_WRITE, "Dispose an inventory item");
        Button drill = new Button("Drill Selected Txn to Ledger");
        drill.setOnAction(e -> drillSelectedMovement());

        var itemActions = new FlowPane(8, 6, refresh, newItem, editItem);
        Label lifecycleHelp = new Label("Items cannot be deleted. Reduce quantity to zero before retiring them.");
        lifecycleHelp.setWrapText(true);
        lifecycleActor.setPrefWidth(120);
        lifecycleReason.setPrefWidth(300);
        var lifecycleInputs = new FlowPane(8, 6,
                new Label("Lifecycle actor"), lifecycleActor,
                new Label("Reason"), lifecycleReason);
        var lifecycleActions = new FlowPane(8, 6, deactivateItem, reactivateItem, disposeItem);
        HBox movementInputs = new HBox(8,
                new Label("Movement qty"), movementQuantity,
                new Label("Receipt/upward unit cost"), movementUnitCost,
                new Label("Movement date"), movementDate,
                new Label("Movement notes"), movementNotes,
                new Label("Offset account"), movementOffsetAccount,
                new Label("Actor"), movementActor);
        javafx.scene.layout.FlowPane movementActions = new javafx.scene.layout.FlowPane(8, 6,
                confirmNonfinancial, receive, issue, adjust, reverse, drill);
        movementDate.setId("inventoryMovementDate");
        acquisitionDate.setId("inventoryAcquisitionDate");
        movementQuantity.setId("inventoryMovementQuantity");
        movementUnitCost.setId("inventoryMovementUnitCost");
        movementNotes.setId("inventoryMovementNotes");
        movementQuantity.setPrefWidth(90);
        movementUnitCost.setPrefWidth(100);
        movementDate.setPrefWidth(130);
        movementNotes.setPrefWidth(240);
        movementOffsetAccount.setPrefWidth(260);
        movementActor.setPrefWidth(110);

        movementEvent.setId("inventoryMovementEvent");
        movementBudget.setId("inventoryMovementBudget");
        confirmNonEvent.setId("inventoryNonEvent");
        movementEvent.setPrefWidth(240);
        movementBudget.setPrefWidth(240);
        StringConverter<TransactionLineEditorModel.Option> tags = new StringConverter<>()
        {
            @Override public String toString(TransactionLineEditorModel.Option value)
            {
                return value == null ? "" : value.label();
            }
            @Override public TransactionLineEditorModel.Option fromString(String text)
            {
                return null;
            }
        };
        movementEvent.setConverter(tags);
        movementBudget.setConverter(tags);
        movementEvent.setPromptText("Choose Event / Activity");
        movementBudget.setPromptText("Optional budget category");
        confirmNonEvent.selectedProperty().addListener((obs, oldValue, selected) ->
        {
            if (selected)
            {
                movementEvent.setValue(null);
            }
        });
        movementEvent.valueProperty().addListener((obs, oldValue, selected) ->
        {
            if (selected != null)
            {
                confirmNonEvent.setSelected(false);
            }
        });
        Button refreshTags = new Button("Refresh Event/Budget Choices");
        refreshTags.setId("inventoryRefreshTags");
        refreshTags.setOnAction(event -> refreshMovementChoices());
        Button clearBudget = new Button("Clear Budget");
        clearBudget.setOnAction(event -> movementBudget.setValue(null));
        Button maintainBudget = new Button("Budget Categories");
        maintainBudget.setId("inventoryBudgetCategories");
        maintainBudget.setOnAction(event -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.BUDGET_CATEGORIES, ""));
        javafx.scene.layout.FlowPane tagging = new javafx.scene.layout.FlowPane(8, 6,
                new Label("Event / Activity"), movementEvent, confirmNonEvent,
                new Label("Budget category"), movementBudget, clearBudget, refreshTags, maintainBudget);
        movementEvent.setTooltip(new javafx.scene.control.Tooltip("Event and Budget classify the offset line; both lines keep the item Fund."));

        var movementRowActions = RowActions.install(movementTable, row -> RowActions.journal(row.transactionId()));
        VBox movements = new VBox(6, new FlowPane(8, 6, movementRowActions), historyStatus, movementTable);
        movements.setId("inventoryMovementsWindow");
        movements.setPadding(new Insets(8));
        VBox.setVgrow(itemTable, Priority.ALWAYS);
        VBox.setVgrow(movementTable, Priority.ALWAYS);
        movementInputs.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        listPanel.setMinSize(0, 0);
        listPanel.getChildren().setAll(itemActions, lifecycleHelp, lifecycleInputs, lifecycleActions, itemTable);
        itemsView.setId("inventoryItemsWindow");
        itemsView.setPadding(new Insets(8));
        itemsView.setCenter(listPanel);
        itemsView.setBottom(new VBox(4, itemsStatus, itemsRemedies));
        AppPanelId panelId = AppPanelId.INVENTORY;
        itemsWindow = new DetachedMaintenanceWindow(root, itemsView, "Inventory Items", panelId, newItem, saveItem);
        movementsWindow = new DetachedMaintenanceWindow(root, movements, "Movement History", panelId, Map.of());
        var selectedItem = itemTable.getSelectionModel().selectedItemProperty();
        var itemLabel = new Label();
        itemLabel.setWrapText(true);
        itemLabel.textProperty().bind(javafx.beans.binding.Bindings.createStringBinding(
                () -> selectedItem.get() == null ? "Select an item in Inventory Items." : "Selected item: " + selectedItem.get().name(), selectedItem));
        VBox controls = new VBox(6, itemLabel, movementInputs, tagging, movementActions);
        ScrollPane controlsScroll = new ScrollPane(controls);
        controlsScroll.setId("inventoryMovementControlsScroll");
        controlsScroll.setFitToWidth(true);
        controlsScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        controlsScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        controlsScroll.setMinSize(0, 0);
        movementControls = controlsScroll;
        var header = (VBox) root.getTop();
        root.setTop(null);
        header.getChildren().add(new FlowPane(8, 6,
                itemsWindow.launcherButton("Open Inventory Items", "inventoryOpenItems"),
                movementsWindow.launcherButton("Open Movement History", "inventoryOpenHistory")));
        SplitPane workspace = ResizablePanelHeader.split(header, controlsScroll, "inventory-movement-workspace", 0.28);
        workspace.setId("inventoryMovementWorkspaceSplit");
        root.setCenter(workspace);
    }

    private void configureItemEditorPanel()
    {
        editorTitle.getStyleClass().add("panel-title");
        saveItem.setOnAction(e -> saveItem());
        UiPermissionGate.gate(saveItem, ApplicationPermission.BOOKKEEPING_WRITE, "Save an inventory item");
        Button cancel = new Button("Cancel");
        cancel.setId("inventoryItemCancelButton");
        cancel.setOnAction(e -> cancelItemEditor());
        HBox actions = new HBox(8, saveItem, cancel);
        ScrollPane editorScroll = new ScrollPane(form());
        editorScroll.setFitToWidth(true);
        VBox.setVgrow(editorScroll, Priority.ALWAYS);
        itemEditorPanel.getChildren().setAll(editorTitle, actions, editorScroll);
    }

    private void configureItemTable()
    {
        itemTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        addItemColumn("Name", InventoryItemView::name, 180);
        addItemColumn("Type", InventoryItemView::itemType, 120);
        addItemColumn("Qty", v -> formatQuantity(v.quantity()), 90);
        addItemColumn("Unit", InventoryItemView::unit, 80);
        addItemColumn("Value", v -> formatMoney(v.unitValue()), 110);
        addItemColumn("Total", v -> formatMoney(v.totalValue()), 120);
        addItemColumn("Custodian", InventoryItemView::custodian, 140);
        addItemColumn("Location", InventoryItemView::storageLocation, 160);
        addItemColumn("Acquired", v -> formatDate(v.acquisitionDate()), 120);
        addItemColumn("Status", v -> v.status().name(), 100);
        itemTable.setPlaceholder(new Label("No inventory items found."));
        itemTable.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && itemTable.getSelectionModel().getSelectedItem() != null)
            {
                openEditItemEditor();
            }
        });
        itemTable.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) ->
                updateLifecycleActions(newItem));
    }

    private void configureMovementTable()
    {
        movementTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        addMovementColumn("Date", v -> formatDate(v.movementDate()), 120);
        addMovementColumn("Item", InventoryMovementView::inventoryItemName, 180);
        addMovementColumn("Type", v -> v.movementType().name(), 120);
        addMovementColumn("Change", v -> formatQuantity(v.quantityChange()), 100);
        addMovementColumn("Result", v -> formatQuantity(v.resultingQuantity()), 100);
        addMovementColumn("Unit Value", v -> formatMoney(v.unitValue()), 120);
        addMovementColumn("Txn", v -> v.transactionId() == null ? "" : String.valueOf(v.transactionId()), 80);
        addMovementColumn("Event / Activity", InventoryMovementView::events, 220);
        addMovementColumn("Budget category", InventoryMovementView::budgetCategories, 220);
        addMovementColumn("Notes", InventoryMovementView::notes, 220);
        movementTable.setPlaceholder(new Label("No inventory movements recorded."));
    }

    private VBox form()
    {
        notes.setPrefRowCount(4);
        GridPane grid = new GridPane();
        grid.setHgap(6);
        grid.setVgap(6);
        grid.setPadding(new Insets(4));
        int row = 0;
        row = addRow(grid, row, "Inventory account", inventoryAccount);
        row = addRow(grid, row, "Fund", fund);
        row = addRow(grid, row, "Item name", name);
        row = addRow(grid, row, "Item type", itemType);
        row = addRow(grid, row, "Quantity", quantity);
        row = addRow(grid, row, "Unit", unit);
        row = addRow(grid, row, "Value", unitValue);
        row = addRow(grid, row, "Financial treatment", financialTreatment);
        row = addRow(grid, row, "Acquired", acquisitionDate);
        row = addRow(grid, row, "Custodian", custodian);
        row = addRow(grid, row, "Storage", storageLocation);
        row = addRow(grid, row, "Condition", condition);
        row = addRow(grid, row, "Status", itemStatus);
        row = addRow(grid, row, "Notes", notes);
        VBox box = new VBox(8, new Label("Inventory Item Details"), grid);
        box.setPadding(new Insets(8));
        return box;
    }

    private int addRow(GridPane grid, int row, String label, Node editor)
    {
        grid.add(new Label(label), 0, row);
        grid.add(editor, 1, row);
        GridPane.setHgrow(editor, Priority.ALWAYS);
        if (editor instanceof TextField textField)
        {
            textField.setMaxWidth(Double.MAX_VALUE);
        }
        else if (editor instanceof TextArea textArea)
        {
            textArea.setMaxWidth(Double.MAX_VALUE);
        }
        else if (editor instanceof ComboBox<?> comboBox)
        {
            comboBox.setMaxWidth(Double.MAX_VALUE);
        }
        else if (editor instanceof DatePicker datePicker)
        {
            datePicker.setMaxWidth(Double.MAX_VALUE);
        }
        return row + 1;
    }

    private void configureSelectors()
    {
        inventoryAccount.setConverter(new StringConverter<>()
        {
            @Override public String toString(Account account) { return account == null ? "" : account.getCode() + " — " + account.getName(); }
            @Override public Account fromString(String string) { return null; }
        });
        fund.setConverter(new StringConverter<>()
        {
            @Override public String toString(Fund f) { return f == null ? "" : f.getCode() + " — " + f.getName(); }
            @Override public Fund fromString(String string) { return null; }
        });
        movementOffsetAccount.setConverter(inventoryAccount.getConverter());
        condition.getItems().setAll(InventoryItem.Condition.values());
        financialTreatment.getItems().setAll(InventoryItem.FinancialTreatment.values());
    }

    private void reload()
    {
        status.setText("Loading inventory...");
        try
        {
            refreshMovementChoices();
            List<Account> inventoryAccounts = UiServiceRegistry.accountLookup().listActivePostingAccounts().stream()
                    .filter(a -> a.getSubtype() == AccountSubtype.INVENTORY)
                    .toList();
            inventoryAccount.getItems().setAll(inventoryAccounts);
            List<Account> postingAccounts = UiServiceRegistry.accountLookup().listActivePostingAccounts();
            Long selectedOffsetId = movementOffsetAccount.getValue() == null
                    ? null : movementOffsetAccount.getValue().getId();
            movementOffsetAccount.getItems().setAll(postingAccounts);
            if (selectedOffsetId != null)
            {
                selectAccountById(movementOffsetAccount, selectedOffsetId);
            }
            fund.getItems().setAll(UiServiceRegistry.fundLookup().listActiveFunds());
            Long selectedId = selectedItemId();
            itemTable.getItems().setAll(UiServiceRegistry.inventory().listItems(activeCompanyCode()));
            movementTable.getItems().setAll(UiServiceRegistry.inventory().listMovements(activeCompanyCode()));
            if (selectedId != null)
            {
                selectItem(selectedId);
            }
            status.setText("Loaded " + itemTable.getItems().size() + " inventory item(s) and " + movementTable.getItems().size() + " movement record(s).");
        }
        catch (RuntimeException ex)
        {
            status.setText("Could not load inventory: " + UiErrors.safeMessage(ex));
        }
    }

    @Override
    public void onPanelShown()
    {
        refreshMovementChoices();
    }

    private void refreshMovementChoices()
    {
        try
        {
            var references = UiServiceRegistry.transactionReferenceData().loadActiveReferenceData();
            refreshChoice(movementEvent, references.activities());
            refreshChoice(movementBudget, references.budgetCategories());
        }
        catch (RuntimeException ex)
        {
            status.setText("Could not refresh Event/Budget choices: " + UiErrors.safeMessage(ex));
        }
    }

    private static void refreshChoice(ComboBox<TransactionLineEditorModel.Option> choices,
            List<TransactionLineEditorModel.Option> values)
    {
        var selected = choices.getValue();
        choices.getItems().setAll(values);
        choices.setValue(selected == null ? null : values.stream()
                .filter(value -> value.id().equals(selected.id())).findFirst().orElse(null));
    }

    private void openNewItemEditor()
    {
        itemTable.getSelectionModel().clearSelection();
        editingItemId = null;
        resetEditorFields();
        editorTitle.setText("New Inventory Item");
        dirty = false;
        showEditorPanel("Enter inventory item details, then Save Item.");
    }

    private void openEditItemEditor()
    {
        InventoryItemView selected = itemTable.getSelectionModel().getSelectedItem();
        if (selected == null)
        {
            status.setText("Select an inventory item before choosing Edit Selected.");
            return;
        }
        loadEditor(selected);
        editorTitle.setText("Edit Inventory Item — " + selected.name());
        dirty = false;
        showEditorPanel("Editing inventory item " + selected.name() + ".");
    }

    private void cancelItemEditor()
    {
        resetEditorFields();
        showListPanel("Inventory item edit cancelled.");
    }

    private void showListPanel(String message)
    {
        editorOpen = false;
        dirty = false;
        itemsView.setCenter(listPanel);
        movementControls.setDisable(false);
        itemsRemedies.getChildren().clear();
        movementRemedies.getChildren().setAll(chooseConfiguration, openConfiguration);
        status.setText(message);
        commandCapabilitiesChangedListener.run();
    }

    private void showEditorPanel(String message)
    {
        editorOpen = true;
        itemsView.setCenter(itemEditorPanel);
        movementControls.setDisable(true);
        movementRemedies.getChildren().clear();
        itemsRemedies.getChildren().setAll(chooseConfiguration, openConfiguration);
        itemsWindow.showWhenMounted();
        status.setText(message);
        commandCapabilitiesChangedListener.run();
    }

    private void saveItem()
    {
        if (!editorOpen)
        {
            status.setText("Open New Item or Edit Selected before saving an inventory item.");
            return;
        }
        try
        {
            InventoryItemCommand command = commandFromForm();
            InventoryItemView saved = editingItemId == null
                    ? UiServiceRegistry.inventory().create(command)
                    : UiServiceRegistry.inventory().update(editingItemId, command);
            editingItemId = saved.id();
            reload();
            selectItem(saved.id());
            dirty = false;
            showListPanel("Saved inventory item " + saved.name() + ".");
        }
        catch (RuntimeException ex)
        {
            status.setText("Could not save inventory item: " + UiErrors.safeMessage(ex));
            offerConfigurationRepair(ex);
        }
    }

    private void updateLifecycleActions(InventoryItemView selected)
    {
        boolean zeroQuantity = selected != null && selected.quantity().compareTo(BigDecimal.ZERO) == 0;
        deactivateItem.setDisable(selected == null
                || selected.status() != InventoryItem.Status.ACTIVE
                || !zeroQuantity);
        reactivateItem.setDisable(selected == null
                || selected.status() != InventoryItem.Status.INACTIVE);
        disposeItem.setDisable(selected == null
                || selected.status() == InventoryItem.Status.DISPOSED
                || !zeroQuantity);
    }

    private void changeSelectedStatus(InventoryItem.Status targetStatus)
    {
        InventoryItemView selected = itemTable.getSelectionModel().getSelectedItem();
        if (selected == null)
        {
            status.setText("Select an inventory item before changing its lifecycle status.");
            return;
        }
        try
        {
            String actor = requiredText(lifecycleActor, "Lifecycle actor");
            String reason = requiredText(lifecycleReason, "Lifecycle reason");
            if (targetStatus != InventoryItem.Status.ACTIVE)
            {
                Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
                confirmation.setTitle(targetStatus == InventoryItem.Status.DISPOSED
                        ? "Dispose inventory item" : "Deactivate inventory item");
                confirmation.setHeaderText("Change " + selected.name() + " from "
                        + selected.status() + " to " + targetStatus + "?");
                confirmation.setContentText(targetStatus == InventoryItem.Status.DISPOSED
                        ? "The item must already have zero quantity. Disposal is terminal retained history; no item or movement is deleted."
                        : "The item must already have zero quantity. The item and all movement/ledger history remain retained and it can later be reactivated.");
                CompanyDialogUiCompliance.install(confirmation.getDialogPane(), AppPanelId.INVENTORY);
                if (confirmation.showAndWait().filter(ButtonType.OK::equals).isEmpty())
                {
                    status.setText("Inventory lifecycle change cancelled.");
                    return;
                }
            }
            InventoryItemView changed = UiServiceRegistry.inventory().changeStatus(
                    selected.id(), targetStatus, actor, reason);
            lifecycleReason.clear();
            reload();
            selectItem(changed.id());
            status.setText("Changed inventory item " + changed.name() + " to " + changed.status() + ".");
        }
        catch (RuntimeException ex)
        {
            status.setText("Could not change inventory item status: " + UiErrors.safeMessage(ex));
        }
    }

    private void recordMovement(InventoryMovement.MovementType type)
    {
        InventoryItemView selected = itemTable.getSelectionModel().getSelectedItem();
        if (selected == null)
        {
            status.setText("Select an inventory item first.");
            return;
        }
        try
        {
            clearValidation();
            InventoryService inventoryService = UiServiceRegistry.inventory();
            Account offset = movementOffsetAccount.getValue();
            boolean increase = type == InventoryMovement.MovementType.RECEIPT
                    || (type == InventoryMovement.MovementType.ADJUSTMENT
                    && parseQuantityField(movementQuantity, "Movement quantity")
                    .compareTo(selected.quantity()) > 0);
            BigDecimal movementCost = selected.financialTreatment()
                    == InventoryItem.FinancialTreatment.CAPITALIZED_INVENTORY && increase
                    ? parseMoneyField(movementUnitCost, "Receipt/upward unit cost") : null;
            InventoryService.MovementPreview preview = inventoryService.previewMovement(
                    selected.id(), new InventoryMovementCommand(
                    type,
                    parseQuantityField(movementQuantity, "Movement quantity"),
                    requiredDate(movementDate, "Movement date"),
                    offset == null ? null : offset.getId(),
                    confirmNonfinancial.isSelected(),
                    movementNotes.getText(),
                    movementEvent.getValue() == null ? null : movementEvent.getValue().id(),
                    movementBudget.getValue() == null ? null : movementBudget.getValue().id(),
                    confirmNonEvent.isSelected(),
                    movementCost));
            if (!confirmMovement(preview))
            {
                status.setText("Inventory movement cancelled; no quantity or ledger change was made.");
                return;
            }
            inventoryService.recordMovement(preview, requiredText(movementActor, "Actor"));
            reload();
            selectItem(selected.id());
            status.setText("Recorded inventory " + type + " for " + selected.name() + ".");
        }
        catch (RuntimeException ex)
        {
            status.setText("Could not record inventory movement: " + UiErrors.safeMessage(ex));
            offerConfigurationRepair(ex);
        }
    }

    private boolean confirmMovement(InventoryService.MovementPreview preview)
    {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.setTitle("Confirm Inventory Movement");
        confirmation.setHeaderText(preview.financial()
                ? "Create this inventory movement and balanced canonical transaction?"
                : "Record this explicitly nonfinancial zero-value movement?");
        boolean increase = preview.quantityChange().signum() > 0;
        String accounting = preview.financial()
                ? (increase ? "Debit " : "Credit ") + preview.inventoryAccountCode() + " — "
                        + preview.inventoryAccountName() + ": " + formatMoney(preview.extendedValue())
                        + "\n" + (increase ? "Credit " : "Debit ") + preview.offsetAccountCode() + " — "
                        + preview.offsetAccountName() + ": " + formatMoney(preview.extendedValue())
                : "No canonical transaction will be created.";
        confirmation.setContentText(
                "Item: " + preview.inventoryItemName()
                        + "\nQuantity: " + formatQuantity(preview.quantityBefore())
                        + " → " + formatQuantity(preview.quantityAfter())
                        + " (change " + formatQuantity(preview.quantityChange()) + ")"
                        + "\nApplied unit cost: " + formatMoney(preview.unitValue())
                        + "\nValue change: " + formatMoney(preview.valueChange())
                        + "\nCarrying value: " + formatMoney(preview.carryingValueBefore())
                        + " → " + formatMoney(preview.carryingValueAfter())
                        + "\nNew moving average: " + formatMoney(preview.averageUnitValueAfter())
                        + "\nFund: " + preview.fundCode() + " — " + preview.fundName()
                        + "\nOffset Event: " + preview.eventLabel()
                        + "\nOffset Budget: " + preview.budgetLabel()
                        + "\n" + accounting);
        ButtonType save = new ButtonType("Save Movement", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        confirmation.getButtonTypes().setAll(save, ButtonType.CANCEL);
        return confirmation.showAndWait().filter(save::equals).isPresent();
    }

    private void reverseSelectedMovement()
    {
        InventoryMovementView selected = movementTable.getSelectionModel().getSelectedItem();
        if (selected == null)
        {
            status.setText("Select one financial movement to reverse.");
            return;
        }
        try
        {
            InventoryService inventoryService = UiServiceRegistry.inventory();
            InventoryService.MovementReversalPreview preview = inventoryService.previewMovementReversal(
                    selected.id(),
                    requiredDate(movementDate, "Reversal date"),
                    requiredText(movementNotes, "Reversal reason"));
            Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
            confirmation.setTitle("Reverse Inventory Movement");
            confirmation.setHeaderText("Reverse the canonical transaction and record the inverse quantity movement?");
            confirmation.setContentText(
                    "Original movement: " + preview.originalMovementId()
                            + " / transaction " + preview.originalTransactionId()
                            + "\nItem: " + preview.inventoryItemName()
                            + "\nQuantity: " + formatQuantity(preview.quantityBefore())
                            + " → " + formatQuantity(preview.quantityAfter())
                            + "\nReversal value: " + formatMoney(preview.extendedValue())
                            + "\nEvent: " + selected.events()
                            + "\nBudget: " + selected.budgetCategories()
                            + "\nReason: " + preview.reason());
            if (confirmation.showAndWait().filter(ButtonType.OK::equals).isEmpty())
            {
                status.setText("Inventory reversal cancelled; no quantity or ledger change was made.");
                return;
            }
            inventoryService.reverseMovement(preview, requiredText(movementActor, "Actor"));
            reload();
            status.setText("Reversed inventory movement " + selected.id() + ".");
        }
        catch (RuntimeException ex)
        {
            status.setText("Could not reverse inventory movement: " + UiErrors.safeMessage(ex));
            offerConfigurationRepair(ex);
        }
    }

    private void drillSelectedMovement()
    {
        InventoryMovementView selected = movementTable.getSelectionModel().getSelectedItem();
        if (selected == null || selected.transactionId() == null)
        {
            status.setText("Select a movement linked to a real canonical transaction.");
            return;
        }
        DrillThroughCoordinator.openLedgerWithContext(
                "Inventory movement " + selected.id() + " → transaction " + selected.transactionId());
    }

    private InventoryItemCommand commandFromForm()
    {
        clearValidation();
        return new InventoryItemCommand(
                activeCompanyCode(),
                requireSelected(inventoryAccount, "inventory account").getId(),
                requireSelected(fund, "fund").getId(),
                requiredText(name, "Item name"),
                requiredText(itemType, "Item type"),
                parseQuantityField(quantity, "Quantity"),
                requiredText(unit, "Unit"),
                parseMoneyField(unitValue, "Value"),
                financialTreatment.getValue(),
                requiredDate(acquisitionDate, "Acquisition date"),
                custodian.getText(),
                storageLocation.getText(),
                condition.getValue(),
                editingStatus,
                notes.getText());
    }

    private void resetEditorFields()
    {
        suppressDirty = true;
        try
        {
            editingItemId = null;
            inventoryAccount.getSelectionModel().clearSelection();
            fund.getSelectionModel().clearSelection();
            name.clear();
            itemType.clear();
            quantity.setText("0.0000");
            unit.setText("each");
            unitValue.setText("$0.00");
            financialTreatment.setValue(InventoryItem.FinancialTreatment.CAPITALIZED_INVENTORY);
            acquisitionDate.setValue(LocalDate.now());
            custodian.clear();
            storageLocation.clear();
            condition.setValue(InventoryItem.Condition.UNKNOWN);
            editingStatus = InventoryItem.Status.ACTIVE;
            itemStatus.setText(editingStatus.name());
            notes.clear();
            clearValidation();
            dirty = false;
        }
        finally
        {
            suppressDirty = false;
        }
    }

    private void loadEditor(InventoryItemView item)
    {
        suppressDirty = true;
        try
        {
            editingItemId = item.id();
            selectAccountById(inventoryAccount, item.inventoryAccountId());
            selectFundById(fund, item.fundId());
            name.setText(item.name());
            itemType.setText(item.itemType());
            quantity.setText(formatQuantity(item.quantity()));
            unit.setText(item.unit());
            unitValue.setText(formatMoney(item.unitValue()));
            financialTreatment.setValue(item.financialTreatment());
            acquisitionDate.setValue(item.acquisitionDate());
            custodian.setText(item.custodian());
            storageLocation.setText(item.storageLocation());
            condition.setValue(item.condition());
            editingStatus = item.status();
            itemStatus.setText(editingStatus.name());
            notes.setText(item.notes());
            clearValidation();
            dirty = false;
        }
        finally
        {
            suppressDirty = false;
        }
    }

    private void installDirtyTracking()
    {
        for (TextField field : List.of(name, itemType, quantity, unit, unitValue, custodian, storageLocation))
        {
            field.textProperty().addListener((observable, oldValue, newValue) -> markDirty());
        }
        notes.textProperty().addListener((observable, oldValue, newValue) -> markDirty());
        for (ComboBox<?> comboBox : List.of(inventoryAccount, fund, condition, financialTreatment))
        {
            comboBox.valueProperty().addListener((observable, oldValue, newValue) -> markDirty());
        }
        acquisitionDate.valueProperty().addListener((observable, oldValue, newValue) -> markDirty());
    }

    private void markDirty()
    {
        if (!suppressDirty && editorOpen)
        {
            dirty = true;
        }
    }

    private void installFormatCorrection()
    {
        installDecimalCorrection(quantity, false);
        installDecimalCorrection(movementQuantity, false);
        installDecimalCorrection(movementUnitCost, true);
        installDecimalCorrection(unitValue, true);
        installDateCorrection(acquisitionDate);
        installDateCorrection(movementDate);
    }

    private void installDecimalCorrection(TextField field, boolean money)
    {
        field.focusedProperty().addListener((observable, wasFocused, isFocused) -> {
            if (!isFocused && !field.getText().isBlank())
            {
                try
                {
                    field.setText(money ? formatMoney(parseMoney(field.getText())) : formatQuantity(parseQuantity(field.getText())));
                    clearInvalid(field);
                }
                catch (RuntimeException ex)
                {
                    markInvalid(field);
                    status.setText((money ? "Money" : "Quantity") + " fields need a valid number.");
                }
            }
        });
    }

    private void installDateCorrection(DatePicker picker)
    {
        picker.getEditor().focusedProperty().addListener((observable, wasFocused, isFocused) -> {
            if (!isFocused && !picker.getEditor().getText().isBlank())
            {
                try
                {
                    LocalDate parsed = parseDate(picker.getEditor().getText());
                    picker.setValue(parsed);
                    picker.getEditor().setText(formatDate(parsed));
                    clearInvalid(picker);
                }
                catch (RuntimeException ex)
                {
                    markInvalid(picker);
                    status.setText("Date fields need a valid date using " + picker.getPromptText() + " ordering.");
                }
            }
        });
    }

    private Long selectedItemId()
    {
        InventoryItemView selected = itemTable.getSelectionModel().getSelectedItem();
        return selected == null ? null : selected.id();
    }

    private void selectItem(Long id)
    {
        itemTable.getItems().stream()
                .filter(row -> row.id().equals(id))
                .findFirst()
                .ifPresent(row -> itemTable.getSelectionModel().select(row));
    }

    private static void selectAccountById(ComboBox<Account> box, Long id)
    {
        box.getItems().stream().filter(item -> item.getId().equals(id)).findFirst().ifPresent(box::setValue);
    }

    private static void selectFundById(ComboBox<Fund> box, Long id)
    {
        box.getItems().stream().filter(item -> item.getId().equals(id)).findFirst().ifPresent(box::setValue);
    }

    private <T> T requireSelected(ComboBox<T> box, String label)
    {
        T selected = box.getValue();
        if (selected == null)
        {
            markInvalid(box);
            throw new IllegalArgumentException("Select " + label + ".");
        }
        clearInvalid(box);
        return selected;
    }

    private String requiredText(TextField field, String label)
    {
        String value = field.getText() == null ? "" : field.getText().trim();
        if (value.isBlank())
        {
            markInvalid(field);
            throw new IllegalArgumentException(label + " is required.");
        }
        clearInvalid(field);
        return value;
    }

    private BigDecimal parseMoneyField(TextField field, String label)
    {
        try
        {
            BigDecimal parsed = parseMoney(field.getText());
            field.setText(formatMoney(parsed));
            clearInvalid(field);
            return parsed;
        }
        catch (RuntimeException ex)
        {
            markInvalid(field);
            throw new IllegalArgumentException(label + " needs a valid money amount.");
        }
    }

    private BigDecimal parseQuantityField(TextField field, String label)
    {
        try
        {
            BigDecimal parsed = parseQuantity(field.getText());
            field.setText(formatQuantity(parsed));
            clearInvalid(field);
            return parsed;
        }
        catch (RuntimeException ex)
        {
            markInvalid(field);
            throw new IllegalArgumentException(label + " needs a valid quantity.");
        }
    }

    private LocalDate requiredDate(DatePicker picker, String label)
    {
        try
        {
            LocalDate value = picker.getValue() == null && !picker.getEditor().getText().isBlank()
                    ? parseDate(picker.getEditor().getText())
                    : picker.getValue();
            if (value == null)
            {
                markInvalid(picker);
                throw new IllegalArgumentException(label + " is required.");
            }
            picker.setValue(value);
            picker.getEditor().setText(formatDate(value));
            clearInvalid(picker);
            return value;
        }
        catch (RuntimeException ex)
        {
            markInvalid(picker);
            throw new IllegalArgumentException(label + " needs a valid date.");
        }
    }

    private void clearValidation()
    {
        for (Node node : List.of(inventoryAccount, fund, name, itemType, quantity, unit, unitValue, acquisitionDate, condition, itemStatus, movementQuantity, movementDate))
        {
            clearInvalid(node);
        }
    }

    private static void markInvalid(Node node)
    {
        if (!node.getStyleClass().contains(INVALID_FIELD_STYLE))
        {
            node.getStyleClass().add(INVALID_FIELD_STYLE);
        }
    }

    private static void clearInvalid(Node node)
    {
        node.getStyleClass().remove(INVALID_FIELD_STYLE);
    }

    private String formatMoney(BigDecimal value)
    {
        return value == null ? "" : companyFormat.formatMoney(value);
    }

    private BigDecimal parseMoney(String raw)
    {
        BigDecimal parsed = companyFormat.parseMoney(raw);
        if (parsed == null)
        {
            throw new IllegalArgumentException("Money amount is invalid.");
        }
        return parsed.setScale(4, RoundingMode.HALF_UP);
    }

    private static String formatQuantity(BigDecimal value)
    {
        return value == null ? "" : value.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static BigDecimal parseQuantity(String raw)
    {
        String normalized = raw == null ? "" : raw.trim().replace(",", "");
        return normalized.isBlank() ? BigDecimal.ZERO : new BigDecimal(normalized).setScale(4, RoundingMode.HALF_UP);
    }

    private String formatDate(LocalDate value)
    {
        return companyFormat.formatDate(value);
    }

    private LocalDate parseDate(String value)
    {
        LocalDate parsed = companyFormat.parseDate(value);
        if (parsed == null && value != null && !value.isBlank())
        {
            throw new IllegalArgumentException("Date must be valid.");
        }
        return parsed;
    }

    private static String activeCompanyCode()
    {
        return MainWindow.sharedSessionState().multiCompany().activeCompanyCode();
    }

    private void addItemColumn(String title, Function<InventoryItemView, String> extractor, double width)
    {
        TableColumn<InventoryItemView, String> column = new TableColumn<>(title);
        column.setId(title.replaceAll("\\W+", "_"));
        column.setUserData(column.getId());
        column.setCellValueFactory(row -> new SimpleStringProperty(extractor.apply(row.getValue())));
        column.setPrefWidth(width);
        column.setMinWidth(72);
        column.setSortable(true);
        column.setResizable(true);
        column.setReorderable(true);
        itemTable.getColumns().add(column);
    }

    private void addMovementColumn(String title, Function<InventoryMovementView, String> extractor, double width)
    {
        TableColumn<InventoryMovementView, String> column = new TableColumn<>(title);
        column.setId(title.replaceAll("\\W+", "_"));
        column.setUserData(column.getId());
        column.setCellValueFactory(row -> new SimpleStringProperty(extractor.apply(row.getValue())));
        column.setPrefWidth(width);
        column.setMinWidth(72);
        column.setSortable(true);
        column.setResizable(true);
        column.setReorderable(true);
        movementTable.getColumns().add(column);
    }

    @Override public String title() { return "Inventory"; }
    @Override public Node root() { return root; }
    BorderPane itemsView() { return itemsView; }
    javafx.scene.Parent movementsView() { return movementsWindow.view(); }

    @Override public void onPanelClosed()
    {
        itemsWindow.close();
        movementsWindow.close();
    }
}
