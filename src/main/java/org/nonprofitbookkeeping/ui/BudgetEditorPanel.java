package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.nonprofitbookkeeping.model.BudgetCategory;
import org.nonprofitbookkeeping.model.BudgetPlan;
import org.nonprofitbookkeeping.model.Fund;
import org.nonprofitbookkeeping.service.ActivityView;
import org.nonprofitbookkeeping.service.BudgetLineCommand;
import org.nonprofitbookkeeping.service.BudgetPlanService;
import org.nonprofitbookkeeping.service.BudgetPlanView;
import org.nonprofitbookkeeping.service.FiscalPeriodRange;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Budget editor backed by normalized H2 budget plans and lines. */
public class BudgetEditorPanel implements AppPanel
{
    private final BorderPane root = new BorderPane();
    private final BorderPane body = new BorderPane();
    private final TableView<CategoryBudgetRow> table = new TableView<>();
    private final ComboBox<BudgetPlanView> planSelector = new ComboBox<>();
    private final ComboBox<ScopeOption> fundScope = new ComboBox<>();
    private final ComboBox<ScopeOption> eventScope = new ComboBox<>();
    private final Label status = new Label();
    private final ErrorAction overlapRepair = new ErrorAction("budgetReviewOverlappingScopes");
    private final TextField amountField = new TextField();
    private final Button saveTargetButton = new Button("Save Draft Amount");
    private final Button createRevisionButton = new Button("Create Revision");
    private final Button activateButton = new Button("Activate Version");
    private final Button archiveButton = new Button("Archive Draft");
    private final CompanyUiFormat companyFormat = CompanyUiFormat.activeCompany();
    private final FormDirtyTracker dirtyState;
    private boolean suppressCategorySelection;
    private boolean suppressPlanSelection;
    private boolean suppressScopeSelection;
    private BudgetPlanView currentPlan;
    private FiscalPeriodRange currentRange;
    private List<BudgetCategory> currentCategories = List.of();
    private Runnable commandCapabilitiesChangedListener = () -> { };

    public BudgetEditorPanel()
    {
        root.setPadding(new Insets(8));
        Label title = new Label("Budget Editor");
        title.getStyleClass().add("panel-title");

        status.setId("budgetEditorStatus");
        table.setId("budgetEditorCategoryTable");
        planSelector.setId("budgetEditorPlanSelector");
        fundScope.setId("budgetEditorFundScope");
        eventScope.setId("budgetEditorEventScope");
        amountField.setId("budgetEditorAmountField");
        amountField.setPromptText("Budget amount");

        Button refresh = new Button("Refresh Budget");
        refresh.setId("budgetEditorRefreshButton");
        refresh.setOnAction(e -> reloadWithDiscardProtection());
        Button newDraft = new Button("New Draft");
        newDraft.setId("budgetEditorNewDraftButton");
        newDraft.setOnAction(e -> createDraft());
        UiPermissionGate.gate(newDraft, ApplicationPermission.BOOKKEEPING_WRITE, "Create a budget draft");
        ControlHelp.tip(createRevisionButton, "Copy the active budget version to an editable draft.");
        ControlHelp.tip(activateButton, "Use the selected draft for budget comparisons.");
        ControlHelp.tip(archiveButton, "Keep this draft as read-only budget history.");
        UiPermissionGate.gate(saveTargetButton, ApplicationPermission.BOOKKEEPING_WRITE, "Save a budget draft amount");
        UiPermissionGate.gate(createRevisionButton, ApplicationPermission.BOOKKEEPING_WRITE, "Create a budget revision");
        UiPermissionGate.gate(activateButton, ApplicationPermission.BOOKKEEPING_WRITE, "Activate a budget version");
        UiPermissionGate.gate(archiveButton, ApplicationPermission.BOOKKEEPING_WRITE, "Archive a budget draft");
        createRevisionButton.setId("budgetEditorCreateRevisionButton");
        createRevisionButton.setOnAction(e -> createRevision());
        saveTargetButton.setId("budgetEditorSaveDraftAmountButton");
        saveTargetButton.setOnAction(e -> saveTarget());
        activateButton.setId("budgetEditorActivateVersionButton");
        activateButton.setOnAction(e -> activatePlan());
        archiveButton.setId("budgetEditorArchiveDraftButton");
        archiveButton.setOnAction(e -> archiveDraft());

        planSelector.setPrefWidth(390.0);
        planSelector.setConverter(new StringConverter<>()
        {
            @Override
            public String toString(BudgetPlanView plan)
            {
                if (plan == null)
                {
                    return "";
                }
                return plan.versionCode() + " — " + plan.status() + " — " + plan.name();
            }

            @Override
            public BudgetPlanView fromString(String value)
            {
                return null;
            }
        });
        planSelector.valueProperty().addListener((obs, oldPlan, newPlan) -> selectPlan(oldPlan, newPlan));

        status.setId("budgetEditorStatusLabel");
        HBox versionRow = new HBox(8, new Label("Version"), planSelector);
        configureScopeSelector(fundScope, "All funds");
        configureScopeSelector(eventScope, "General / no event");
        HBox scopeRow = new HBox(8, new Label("Fund scope"), fundScope,
                new Label("Event scope"), eventScope);
        HBox actions = new HBox(8, refresh, newDraft, createRevisionButton, activateButton, archiveButton);
        Label lifecycle = new Label("Versions cannot be deleted. Archive a draft to retire it.");
        lifecycle.setId("budgetEditorLifecycleHint");
        lifecycle.setWrapText(true);
        status.textProperty().addListener((observable, previous, current) -> {
            overlapRepair.clear();
            ErrorAction.mark(status, false);
        });
        root.setTop(new VBox(6, title, versionRow, scopeRow, actions, lifecycle, status, overlapRepair, new Separator()));
        dirtyState = new FormDirtyTracker(this::formSnapshot);
        fundScope.valueProperty().addListener((obs, oldValue, newValue) -> changeScope(oldValue, newValue, fundScope));
        eventScope.valueProperty().addListener((obs, oldValue, newValue) -> changeScope(oldValue, newValue, eventScope));

        TableColumn<CategoryBudgetRow, String> code = new TableColumn<>("Category");
        code.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().categoryCode()));
        TableColumn<CategoryBudgetRow, String> name = new TableColumn<>("Name");
        name.setCellValueFactory(v -> new SimpleStringProperty(v.getValue().categoryName()));
        TableColumn<CategoryBudgetRow, String> budgetTarget = new TableColumn<>("Budget Amount");
        budgetTarget.setCellValueFactory(v -> new SimpleStringProperty(companyFormat.formatMoney(v.getValue().budgetAmount())));

        table.getColumns().addAll(code, name, budgetTarget);
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(new Label("No budget category rows are available for this version."));
        table.getSelectionModel().selectedItemProperty().addListener((obs, oldV, newV) -> {
            if (suppressCategorySelection || newV == null)
            {
                return;
            }
            if (dirtyState.isDirty() && !confirmDiscard())
            {
                suppressCategorySelection = true;
                table.getSelectionModel().select(oldV);
                suppressCategorySelection = false;
                return;
            }
            amountField.setText(newV.budgetAmount().toPlainString());
            dirtyState.markClean();
        });

        amountField.setTooltip(new javafx.scene.control.Tooltip("Choose a draft version and category, enter an amount, then Save."));
        GridPane editor = new GridPane();
        editor.setHgap(8);
        editor.setVgap(8);
        editor.setPadding(new Insets(8));
        editor.addRow(0, new Label("Budget amount"), amountField, saveTargetButton);
        ScrollPane editorScroll = new ScrollPane(editor);
        editorScroll.setId("budgetEditorScroll");
        editorScroll.setFitToWidth(true);
        editorScroll.setMinHeight(0.0);
        editorScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        editorScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        SplitPane splitPane = new SplitPane(table, editorScroll);
        splitPane.setId("budgetEditorSplitPane");
        splitPane.setOrientation(Orientation.VERTICAL);
        splitPane.setDividerPositions(0.72);
        table.setMinHeight(0.0);
        CompanySplitPaneStateBinder.bind(splitPane, "budget-editor-workspace", 0.72);
        body.setCenter(splitPane);
        root.setCenter(body);

        ActivePeriodContext.activeDateProperty().addListener((obs, oldDate, newDate) -> {
            if (dirtyState.isDirty())
            {
                status.setText("The active accounting period changed. Save or discard the current edit, then Refresh Budget to load the new fiscal period.");
            }
            else
            {
                reloadPreferred(currentPlan == null ? null : currentPlan.id());
            }
        });
        reloadPreferred(null);
    }

    private void reloadPreferred(Long preferredPlanId)
    {
        LocalDate selectedPeriodStart = ActivePeriodContext.get();
        status.setText("Loading normalized budget plans for the selected accounting period...");
        UiAsync.run("budget-editor-load", () -> loadSnapshot(selectedPeriodStart), snapshot -> {
            currentRange = snapshot.range();
            currentCategories = snapshot.categories();
            setScopeOptions(fundScope, "All funds", snapshot.funds().stream()
                    .map(fund -> new ScopeOption(fund.getId(), fund.getCode() + " — " + fund.getName())).toList());
            setScopeOptions(eventScope, "General / no event", snapshot.activities().stream()
                    .map(activity -> new ScopeOption(activity.id(), activity.code() + " — " + activity.name())).toList());
            planSelector.getItems().setAll(snapshot.plans());
            BudgetPlanView selected = findPlan(snapshot.plans(), preferredPlanId);
            if (selected == null)
            {
                selected = snapshot.plans().stream()
                        .filter(plan -> plan.status() == BudgetPlan.Status.DRAFT)
                        .findFirst()
                        .orElseGet(() -> snapshot.plans().stream()
                                .filter(plan -> plan.status() == BudgetPlan.Status.ACTIVE)
                                .findFirst()
                                .orElseGet(() -> snapshot.plans().stream().findFirst().orElse(null)));
            }
            suppressPlanSelection = true;
            planSelector.setValue(selected);
            suppressPlanSelection = false;
            currentPlan = selected;
            renderRows();
            updateCommandState();
            status.setText(snapshot.plans().isEmpty()
                    ? "No budget version exists for " + currentRange.displayLabel() + ". Choose New Draft to create one explicitly."
                    : "Loaded " + snapshot.plans().size() + " retained version(s) for " + currentRange.displayLabel() + ".");
        }, ex -> status.setText("Could not load budget rows: " + UiErrors.safeMessage(ex)));
    }

    private BudgetEditorSnapshot loadSnapshot(LocalDate selectedPeriodStart)
    {
        BudgetPlanService service = UiServiceRegistry.budgetPlan();
        FiscalPeriodRange range = service.fiscalRange(selectedPeriodStart);
        return new BudgetEditorSnapshot(
                range,
                service.versionsForFiscalYear(range.fiscalYear()),
                UiServiceRegistry.budgetCategoryLookup().listActiveBudgetCategories(),
                UiServiceRegistry.fundLookup().listAllFunds(),
                UiServiceRegistry.activityLookup().listAllActivities());
    }

    private void selectPlan(BudgetPlanView oldPlan, BudgetPlanView newPlan)
    {
        if (suppressPlanSelection || newPlan == null)
        {
            return;
        }
        if (dirtyState.isDirty() && !confirmDiscard())
        {
            suppressPlanSelection = true;
            planSelector.setValue(oldPlan);
            suppressPlanSelection = false;
            return;
        }
        currentPlan = newPlan;
        amountField.clear();
        table.getSelectionModel().clearSelection();
        dirtyState.markClean();
        renderRows();
        updateCommandState();
        status.setText("Selected " + newPlan.versionCode() + " (" + newPlan.status() + ") for " + currentRange.displayLabel()
                + (newPlan.status() == BudgetPlan.Status.ARCHIVED ? ". Archived versions are read-only history." : "."));
    }

    private void renderRows()
    {
        Map<Long, CategoryBudgetRow> rows = new LinkedHashMap<>();
        boolean archived = currentPlan != null && currentPlan.status() == BudgetPlan.Status.ARCHIVED;
        Long selectedFundId = selectedScopeId(fundScope);
        Long selectedActivityId = selectedScopeId(eventScope);

        if (!archived)
        {
            for (BudgetCategory category : currentCategories)
            {
                rows.put(category.getId(), new CategoryBudgetRow(
                        category.getId(),
                        category.getCode(),
                        category.getName(),
                        BigDecimal.ZERO));
            }
        }

        if (currentPlan != null)
        {
            currentPlan.lines().stream()
                    .filter(line -> java.util.Objects.equals(line.fundId(), selectedFundId)
                            && java.util.Objects.equals(line.activityId(), selectedActivityId)
                            && line.periodMonth() == null)
                    .forEach(line -> rows.put(line.budgetCategoryId(), new CategoryBudgetRow(
                            line.budgetCategoryId(),
                            line.budgetCategoryCode(),
                            line.budgetCategoryName(),
                            line.amount())));
        }

        table.getItems().setAll(rows.values());
    }

    private void updateCommandState()
    {
        boolean draft = currentPlan != null && currentPlan.status() == BudgetPlan.Status.DRAFT;
        boolean active = currentPlan != null && currentPlan.status() == BudgetPlan.Status.ACTIVE;
        saveTargetButton.setDisable(!draft);
        activateButton.setDisable(!draft);
        archiveButton.setDisable(!draft);
        createRevisionButton.setDisable(!active);
        amountField.setDisable(!draft);
        commandCapabilitiesChangedListener.run();
    }

    private void createDraft()
    {
        if (dirtyState.isDirty())
        {
            status.setText("Save or discard the current edit before creating another draft.");
            return;
        }
        if (currentRange == null)
        {
            status.setText("Refresh the fiscal period before creating a draft.");
            return;
        }
        FiscalPeriodRange range = currentRange;
        UiAsync.run("budget-editor-new-draft", () -> UiServiceRegistry.budgetPlan().createDraft(range),
                plan -> reloadPreferred(plan.id()),
                ex -> status.setText("Could not create budget draft: " + UiErrors.safeMessage(ex)));
    }

    private void createRevision()
    {
        if (dirtyState.isDirty())
        {
            status.setText("Save or discard the current edit before creating a revision.");
            return;
        }
        if (currentPlan == null || currentPlan.status() != BudgetPlan.Status.ACTIVE)
        {
            status.setText("Select the active budget version to create a revision.");
            return;
        }
        long sourcePlanId = currentPlan.id();
        UiAsync.run("budget-editor-create-revision", () -> UiServiceRegistry.budgetPlan().createRevision(sourcePlanId),
                plan -> reloadPreferred(plan.id()),
                ex -> status.setText("Could not create budget revision: " + UiErrors.safeMessage(ex)));
    }

    private void archiveDraft()
    {
        if (dirtyState.isDirty())
        {
            status.setText("Save or discard the current edit before archiving the draft.");
            return;
        }
        if (currentPlan == null || currentPlan.status() != BudgetPlan.Status.DRAFT)
        {
            status.setText("Select a draft budget version to archive. Active versions are archived only when superseded.");
            return;
        }

        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.setTitle("Archive budget draft");
        confirmation.setHeaderText("Archive " + currentPlan.versionCode() + "?");
        confirmation.setContentText(
                "The draft and its budget lines will be retained as read-only history. Nothing is physically deleted.");
        CompanyDialogUiCompliance.install(confirmation.getDialogPane(), AppPanelId.BUDGET_EDITOR);
        if (confirmation.showAndWait().filter(ButtonType.OK::equals).isEmpty())
        {
            status.setText("Budget draft archive cancelled.");
            return;
        }

        long planId = currentPlan.id();
        UiAsync.run("budget-editor-archive", () -> UiServiceRegistry.budgetPlan().archive(planId),
                plan -> reloadPreferred(plan.id()),
                ex -> status.setText("Could not archive budget draft: " + UiErrors.safeMessage(ex)));
    }

    private void saveTarget()
    {
        CategoryBudgetRow selected = table.getSelectionModel().getSelectedItem();
        if (selected == null)
        {
            status.setText("Select a budget category before saving an amount.");
            return;
        }
        if (currentPlan == null || currentPlan.status() != BudgetPlan.Status.DRAFT)
        {
            status.setText("Select an explicit draft version before editing or saving budget amounts.");
            return;
        }
        BigDecimal target;
        try
        {
            target = parseTargetAmount(amountField.getText());
        }
        catch (IllegalArgumentException ex)
        {
            status.setText(ex.getMessage());
            return;
        }
        long planId = currentPlan.id();
        Long selectedFundId = selectedScopeId(fundScope);
        Long selectedActivityId = selectedScopeId(eventScope);
        List<BudgetLineCommand> commands = mergeScopeCommands(
                currentPlan, table.getItems(), selected.categoryId(), target, selectedFundId, selectedActivityId);
        UiAsync.run("budget-editor-save",
                () -> UiServiceRegistry.budgetPlan().replaceDraftLines(planId, commands),
                plan -> {
                    dirtyState.markClean();
                    reloadPreferred(plan.id());
                },
                ex -> showBudgetSaveFailure(planId, ex));
    }

    private void showBudgetSaveFailure(long planId, Throwable failure)
    {
        status.setText("Could not save budget amount. " + UiErrors.safeMessage(failure));
        ErrorAction.mark(status, true);
        if (failure instanceof org.nonprofitbookkeeping.service.BudgetPlanService.OverlappingFundScopes conflict
                && currentPlan != null && currentPlan.id() == planId)
            overlapRepair.offer("Show conflicting line", () -> {
                if (currentPlan == null || currentPlan.id() != planId) return;
                var line = conflict.line();
                var existing = currentPlan.lines().stream()
                        .filter(value -> value.budgetCategoryId().equals(line.budgetCategoryId())
                                && java.util.Objects.equals(value.activityId(), line.activityId())
                                && java.util.Objects.equals(value.periodMonth(), line.periodMonth())).toList();
                var review = new VBox(8);
                Button back = new Button("Back to budget editor");
                Node editor = body.getCenter();
                back.setOnAction(event -> body.setCenter(editor));
                review.getChildren().addAll(back, Wizard.label(currentPlan.name()),
                        Wizard.label("Saved budget lines that overlap the edited amount"));
                existing.forEach(value -> {
                    String fund = value.fundId() == null ? "All funds" : value.fundCode() + " — " + value.fundName();
                    String event = value.activityId() == null ? "General / no event" : value.activityName();
                    String period = value.periodMonth() == null ? "Entire plan period" : value.periodMonth().toString();
                    review.getChildren().add(Wizard.label(value.budgetCategoryCode() + " — " + value.budgetCategoryName()
                            + "\n" + fund + " · " + event + " · " + period + " · " + companyFormat.formatMoney(value.amount())));
                });
                body.setCenter(PanelViewport.section(review));
                overlapRepair.clear();
            });
    }

    private void activatePlan()
    {
        if (dirtyState.isDirty())
        {
            status.setText("Save or discard the edited budget amount before activating the version.");
            return;
        }
        if (currentPlan == null || currentPlan.status() != BudgetPlan.Status.DRAFT)
        {
            status.setText("Select the draft budget version to activate.");
            return;
        }
        long planId = currentPlan.id();
        UiAsync.run("budget-editor-activate", () -> UiServiceRegistry.budgetPlan().activate(planId),
                plan -> reloadPreferred(plan.id()),
                ex -> status.setText("Could not activate budget version: " + UiErrors.safeMessage(ex)));
    }

    static BigDecimal parseTargetAmount(String input)
    {
        if (input == null || input.isBlank())
        {
            throw new IllegalArgumentException("Enter an amount before saving.");
        }
        try
        {
            BigDecimal amount = new BigDecimal(input.trim());
            if (amount.signum() < 0 || amount.scale() > 4)
            {
                throw new IllegalArgumentException("Budget amount must be non-negative with up to 4 decimal places.");
            }
            return amount;
        }
        catch (NumberFormatException ex)
        {
            throw new IllegalArgumentException("Enter a valid numeric budget amount.");
        }
    }

    static List<BudgetLineCommand> mergeScopeCommands(
            BudgetPlanView plan,
            List<CategoryBudgetRow> visibleRows,
            Long selectedCategoryId,
            BigDecimal target,
            Long selectedFundId,
            Long selectedActivityId)
    {
        List<BudgetLineCommand> commands = new ArrayList<>();
        plan.lines().stream()
                .filter(line -> !(java.util.Objects.equals(line.fundId(), selectedFundId)
                        && java.util.Objects.equals(line.activityId(), selectedActivityId)
                        && line.periodMonth() == null))
                .map(line -> new BudgetLineCommand(line.budgetCategoryId(), line.fundId(), line.activityId(),
                        line.periodMonth(), line.amount(), line.notes()))
                .forEach(commands::add);
        for (CategoryBudgetRow row : visibleRows)
        {
            BigDecimal amount = row.categoryId().equals(selectedCategoryId) ? target : row.budgetAmount();
            if (amount.signum() != 0)
            {
                commands.add(new BudgetLineCommand(row.categoryId(), selectedFundId, selectedActivityId,
                        null, amount, "Budget Editor"));
            }
        }
        return List.copyOf(commands);
    }

    private static BudgetPlanView findPlan(List<BudgetPlanView> plans, Long planId)
    {
        if (planId == null)
        {
            return null;
        }
        return plans.stream().filter(plan -> plan.id().equals(planId)).findFirst().orElse(null);
    }

    record CategoryBudgetRow(Long categoryId, String categoryCode, String categoryName, BigDecimal budgetAmount)
    {
    }

    private record BudgetEditorSnapshot(
            FiscalPeriodRange range,
            List<BudgetPlanView> plans,
            List<BudgetCategory> categories,
            List<Fund> funds,
            List<ActivityView> activities)
    {
        private BudgetEditorSnapshot
        {
            plans = List.copyOf(plans);
            categories = List.copyOf(categories);
            funds = List.copyOf(funds);
            activities = List.copyOf(activities);
        }
    }

    @Override public String title() { return "Budget Editor"; }
    @Override public Node root() { return root; }
    @Override
    public java.util.Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE
                ? java.util.Optional.of(ApplicationPermission.BOOKKEEPING_WRITE)
                : java.util.Optional.empty();
    }

    @Override
    public java.util.Set<AppCommand> commandCapabilities()
    {
        return currentPlan != null && currentPlan.status() == BudgetPlan.Status.DRAFT
                ? AppPanel.capabilities(AppCommand.SAVE_ACTIVE) : java.util.Set.of();
    }
    @Override
    public void onSave()
    {
        if (!supportsCommand(AppCommand.SAVE_ACTIVE))
        {
            throw new IllegalStateException(saveUnavailableReason());
        }
        saveTarget();
    }

    @Override
    public String saveUnavailableReason()
    {
        return "Select a draft budget version to save its amount; active and archived versions are read-only.";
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
    @Override public boolean hasUnsavedChanges() { return dirtyState.isDirty(); }

    private BudgetFormSnapshot formSnapshot()
    {
        CategoryBudgetRow selected = table.getSelectionModel().getSelectedItem();
        return new BudgetFormSnapshot(
                currentPlan == null ? null : currentPlan.id(),
                selected == null ? null : selected.categoryId(),
                amountField.getText());
    }

    private void reloadWithDiscardProtection()
    {
        if (!dirtyState.isDirty() || confirmDiscard())
        {
            table.getSelectionModel().clearSelection();
            amountField.clear();
            dirtyState.markClean();
            reloadPreferred(currentPlan == null ? null : currentPlan.id());
        }
    }

    private boolean confirmDiscard()
    {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.setTitle("Discard budget edit");
        confirmation.setHeaderText("Discard the unsaved budget amount?");
        confirmation.setContentText("Choose Cancel to remain on the selected budget category and budget version.");
        CompanyDialogUiCompliance.install(confirmation.getDialogPane(), AppPanelId.BUDGET_EDITOR);
        return confirmation.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    private record BudgetFormSnapshot(Long planId, Long categoryId, String amount)
    {
    }

    void setAmountForTests(String value)
    {
        amountField.setText(value);
    }

    private void changeScope(ScopeOption oldValue, ScopeOption newValue, ComboBox<ScopeOption> selector)
    {
        if (suppressScopeSelection || newValue == null || java.util.Objects.equals(oldValue, newValue))
        {
            return;
        }
        if (dirtyState.isDirty() && !confirmDiscard())
        {
            suppressScopeSelection = true;
            selector.setValue(oldValue);
            suppressScopeSelection = false;
            return;
        }
        table.getSelectionModel().clearSelection();
        amountField.clear();
        renderRows();
        dirtyState.markClean();
    }

    private static void configureScopeSelector(ComboBox<ScopeOption> selector, String prompt)
    {
        selector.setPrefWidth(240.0);
        selector.setPromptText(prompt);
        selector.setConverter(new StringConverter<>()
        {
            @Override public String toString(ScopeOption value) { return value == null ? "" : value.label(); }
            @Override public ScopeOption fromString(String value) { return null; }
        });
    }

    private void setScopeOptions(ComboBox<ScopeOption> selector, String generalLabel, List<ScopeOption> options)
    {
        Long selected = selectedScopeId(selector);
        List<ScopeOption> values = new ArrayList<>();
        values.add(new ScopeOption(null, generalLabel));
        values.addAll(options);
        suppressScopeSelection = true;
        selector.getItems().setAll(values);
        selector.setValue(values.stream().filter(value -> java.util.Objects.equals(value.id(), selected))
                .findFirst().orElse(values.get(0)));
        suppressScopeSelection = false;
    }

    private static Long selectedScopeId(ComboBox<ScopeOption> selector)
    {
        return selector.getValue() == null ? null : selector.getValue().id();
    }

    private record ScopeOption(Long id, String label)
    {
        @Override public String toString() { return label; }
    }
}
