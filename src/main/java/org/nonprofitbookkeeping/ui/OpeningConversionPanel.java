package org.nonprofitbookkeeping.ui;

import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.OpeningConversionService;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Reviews imported/opening facts and retains one immutable acceptance without creating ledger entries. */
public final class OpeningConversionPanel implements AppPanel
{
    private final VBox root = new VBox(8);
    private enum Step { PREPARE, DATE, REVIEW, ACCEPT, COMPLETE }

    private Step step = Step.PREPARE;
    private final VBox page = new VBox(8);
    private final Label title = new Label();
    private final ScrollPane header = new ScrollPane();
    private SplitPane workspace;
    private final DatePicker asOf = new DatePicker(LocalDate.now());
    private final Button resolveOpening = new Button("Review selected check");
    private final Button previewButton = new Button("Preview Conversion");
    private final Button saveButton = new Button("Save Conversion Acceptance");
    private final TextArea note = new TextArea();
    private final Label status = new Label("Preview the existing opening and carryover facts before acceptance.");
    private final TableView<OpeningConversionService.Check> checks = new TableView<>();
    private final TableView<OpeningConversionService.AccountOpening> accounts = new TableView<>();
    private final TableView<OpeningConversionService.BankOpening> banks = new TableView<>();
    private final TableView<OpeningConversionService.BankOutstandingItem> outstanding = new TableView<>();
    private final TableView<OpeningConversionService.OpenItemSummary> openItems = new TableView<>();
    private final TableView<OpeningConversionService.OpenItemGap> gaps = new TableView<>();
    private final Supplier<OpeningConversionService> services;
    private final BooleanSupplier confirmAcceptance;
    private OpeningConversionService.Preview preview;
    private UUID requestId = UUID.randomUUID();
    private Runnable capabilitiesChanged = () -> { };

    public OpeningConversionPanel()
    {
        this(UiServiceRegistry::openingConversion, () -> new javafx.scene.control.Alert(
                javafx.scene.control.Alert.AlertType.CONFIRMATION,
                "Save this reviewed opening conversion as the company's one immutable acceptance? No accounting entry will be created.",
                javafx.scene.control.ButtonType.OK,
                javafx.scene.control.ButtonType.CANCEL).showAndWait()
                .orElse(javafx.scene.control.ButtonType.CANCEL) == javafx.scene.control.ButtonType.OK);
    }

    OpeningConversionPanel(
            Supplier<OpeningConversionService> services,
            BooleanSupplier confirmAcceptance)
    {
        this.services = Objects.requireNonNull(services, "services");
        this.confirmAcceptance = Objects.requireNonNull(confirmAcceptance, "confirmAcceptance");
        build();
    }

    private void build()
    {
        root.setPadding(new Insets(8));
        root.setMinSize(0, 0);
        title.getStyleClass().add("panel-title");
        title.setTooltip(new javafx.scene.control.Tooltip("Review opening balances. Acceptance records the review without creating entries."));

        asOf.setId("openingConversionAsOf");
        previewButton.setId("openingConversionPreview");
        saveButton.setId("openingConversionSave");
        note.setId("openingConversionNote");
        note.setPromptText("Optional acceptance note (maximum 1,000 characters)");
        note.setPrefRowCount(2);
        status.setId("openingConversionStatus");
        status.setWrapText(true);
        previewButton.setOnAction(event ->
        {
            loadPreview();
            if (preview != null)
            {
                showStep(preview.acceptance() == null ? Step.REVIEW : Step.COMPLETE);
            }
            else if (step == Step.REVIEW)
            {
                String failure = status.getText();
                showStep(Step.DATE);
                status.setText(failure);
            }
        });
        saveButton.setOnAction(event -> onSave());
        asOf.valueProperty().addListener((observable, oldValue, newValue) -> invalidatePreview());
        note.textProperty().addListener((observable, oldValue, newValue) -> capabilitiesChanged.run());
        UiPermissionGate.gate(saveButton, ApplicationPermission.BOOKKEEPING_WRITE,
                "Saving conversion acceptance");

        resolveOpening.setId("openingConversionResolveCheck");
        resolveOpening.setDisable(true);
        resolveOpening.setOnAction(event -> resolveOpeningCheck());
        checks.getSelectionModel().selectedItemProperty().addListener((o, a, b) ->
                resolveOpening.setDisable(b == null || !b.blocking()));
        configureChecks();
        configureAccounts();
        configureBanks();
        configureOutstanding();
        configureOpenItems();
        configureGaps();

        TabPane details = new TabPane(
                tab("Account Openings", accounts),
                tab("Bank Openings", banks),
                tab("Outstanding Bank Items", outstanding),
                tab("Supplemental Schedules", openItems),
                tab("Open-item Gaps", gaps));
        details.setId("openingConversionDetailsTabs");
        workspace = new SplitPane(checks, details);
        workspace.setId("openingConversionWorkspaceSplit");
        workspace.setOrientation(Orientation.VERTICAL);
        workspace.setDividerPositions(0.42);
        VBox.setVgrow(workspace, Priority.ALWAYS);

        VBox headerContent = new VBox(8, title, page, status);
        header.setContent(headerContent);
        header.setMinSize(0, 70);
        header.setFitToWidth(true);
        header.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        header.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        header.setId("openingConversionHeaderScroll");
        root.getChildren().addAll(header, workspace);
        showStep(Step.PREPARE);
    }

    private void showStep(Step destination)
    {
        step = destination;
        title.setText(switch (step)
        {
            case PREPARE -> "1. Prepare opening balances";
            case DATE -> "2. Set the cutover date";
            case REVIEW -> "3. Review and resolve differences";
            case ACCEPT -> "4. Record your acceptance";
            case COMPLETE -> "Opening conversion accepted";
        });
        page.getChildren().clear();
        switch (step)
        {
            case PREPARE ->
            {
                status.setText("");
                page.getChildren().addAll(
                        instructions("Use this wizard when you bring opening balances or outstanding items from another bookkeeping system. An empty company can skip conversion."),
                        instructions("In Chart of Accounts, use each account’s Opening balance field to enter the amount from your old trial balance."),
                        instructions("In Banking → Accounts → Bank / account settings, enter each linked account’s Opening date and Opening balance. Match each amount to its ledger account. Bring over any supporting open items, fixed assets and inventory that apply."),
                        new FlowPane(8, 6, destination("Chart of Accounts", AppPanelId.CHART_OF_ACCOUNTS),
                                destination("Banking", AppPanelId.BANKING),
                                destination("Journal", AppPanelId.JOURNAL_PANE),
                                destination("Asset Register", AppPanelId.ASSETS_REGISTER),
                                destination("Inventory", AppPanelId.INVENTORY)),
                        navigation("Next", "openingConversionNext", Step.DATE));
            }
            case DATE ->
            {
                previewButton.setText("Preview Conversion");
                status.setText("");
                page.getChildren().addAll(
                        instructions("Choose the date through which you are carrying over balances and outstanding items. Use the date on your old closing records."),
                        new FlowPane(8, 6, new Label("As of"), asOf),
                        new FlowPane(8, 6, navigation("Back", "openingConversionBack", Step.PREPARE), previewButton));
            }
            case REVIEW ->
            {
                previewButton.setText("Preview again");
                Button next = navigation("Continue to acceptance", "openingConversionContinue", Step.ACCEPT);
                next.setDisable(!preview.saveAvailable());
                page.getChildren().addAll(
                        instructions("Review through " + preview.asOfDate()
                                + ". Use Detail / repair to correct blocked rows at their source, then preview again."),
                        new FlowPane(8, 6, navigation("Back", "openingConversionBack", Step.DATE),
                                previewButton, resolveOpening, next));
            }
            case ACCEPT ->
            {
                status.setText("");
                page.getChildren().addAll(
                        instructions("Save your sign-off for the reviewed balances through " + preview.asOfDate()
                                + ". The company retains one acceptance as an audit record. Saving does not post entries or close a period."),
                        note, new FlowPane(8, 6, navigation("Back to checks", "openingConversionBack", Step.REVIEW), saveButton));
            }
            case COMPLETE -> page.getChildren().addAll(
                    instructions("This company has a recorded opening conversion acceptance. You can review the balances and checks again."),
                    navigation("Review checks", "openingConversionBack", Step.REVIEW));
        }
        workspace.setVisible(step == Step.REVIEW);
        workspace.setManaged(step == Step.REVIEW);
        VBox.setVgrow(header, step == Step.REVIEW ? Priority.NEVER : Priority.ALWAYS);
        header.setPrefViewportHeight(step == Step.REVIEW ? 150 : 260);
        header.setVvalue(0);
        updateAvailability();
    }

    private Button navigation(String label, String id, Step destination)
    {
        Button button = new Button(label);
        button.setId(id);
        button.setOnAction(event -> showStep(destination));
        return button;
    }

    private static Button destination(String label, AppPanelId panel)
    {
        Button button = new Button(label);
        button.setOnAction(event -> DrillThroughCoordinator.openPanelWithContext(panel, ""));
        return button;
    }

    private static Label instructions(String text)
    {
        Label label = new Label(text);
        label.setWrapText(true);
        return label;
    }

    private void resolveOpeningCheck()
    {
        var check = checks.getSelectionModel().getSelectedItem();
        if (preview == null || check == null || !check.blocking()) return;
        switch (check.remedy())
        {
            case ACCOUNTS -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.CHART_OF_ACCOUNTS, "");
            case ORPHAN -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.CHART_OF_ACCOUNTS,
                    preview.orphanControls().size() == 1 ? "chart:account=" + preview.orphanControls().get(0).accountId() : "");
            case BANKS -> {
                var blocked = preview.bankOpenings().stream().filter(OpeningConversionService.BankOpening::blocking).toList();
                DrillThroughCoordinator.openPanelWithContext(AppPanelId.BANKING,
                        blocked.size() == 1 ? "banking:review-account=" + blocked.get(0).bankAccountId() : "banking:accounts");
            }
            case ASSETS -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.ASSETS_REGISTER, "");
            case INVENTORY -> DrillThroughCoordinator.openPanelWithContext(AppPanelId.INVENTORY, "");
            case JOURNAL -> {
                var selected = gaps.getSelectionModel().getSelectedItem();
                if (selected != null) DrillThroughCoordinator.openTransactionEditorWithContext(
                        "Edit transaction Txn #" + selected.transactionId());
                else DrillThroughCoordinator.openPanelWithContext(AppPanelId.JOURNAL_PANE, "");
            }
        }
    }

    private void configureChecks()
    {
        checks.setId("openingConversionChecks");
        add(checks, "Area", OpeningConversionService.Check::area, 180);
        add(checks, "Status", row -> row.status().name(), 90);
        add(checks, "Difference", row -> row.difference().toPlainString(), 120);
        add(checks, "Detail / repair", OpeningConversionService.Check::detail, 520);
    }

    private void configureAccounts()
    {
        accounts.setId("openingConversionAccountOpenings");
        accounts.setRowFactory(table -> remedyRow("Open account", row ->
                DrillThroughCoordinator.openPanelWithContext(AppPanelId.CHART_OF_ACCOUNTS, "chart:account=" + row.accountId())));
        add(accounts, "Code", OpeningConversionService.AccountOpening::accountCode, 100);
        add(accounts, "Account", OpeningConversionService.AccountOpening::accountName, 220);
        add(accounts, "Debit", row -> row.debit().toPlainString(), 120);
        add(accounts, "Credit", row -> row.credit().toPlainString(), 120);
    }

    private void configureBanks()
    {
        banks.setId("openingConversionBankOpenings");
        banks.setRowFactory(table -> remedyRow("Review bank account", row ->
                DrillThroughCoordinator.openPanelWithContext(AppPanelId.BANKING, "banking:review-account=" + row.bankAccountId())));
        add(banks, "Bank", OpeningConversionService.BankOpening::bankAccountName, 180);
        add(banks, "Ledger account", OpeningConversionService.BankOpening::accountCode, 120);
        add(banks, "Opening date", row -> String.valueOf(row.openingDate()), 110);
        add(banks, "Ledger", row -> row.ledgerOpening().toPlainString(), 110);
        add(banks, "Configured", row -> row.configuredOpening().toPlainString(), 110);
        add(banks, "Repair", OpeningConversionService.BankOpening::repair, 360);
    }

    private void configureOutstanding()
    {
        outstanding.setId("openingConversionOutstandingBankItems");
        add(outstanding, "Date", row -> row.date().toString(), 110);
        add(outstanding, "Account", OpeningConversionService.BankOutstandingItem::accountCode, 110);
        add(outstanding, "Amount", row -> row.amount().toPlainString(), 120);
        add(outstanding, "Reference", OpeningConversionService.BankOutstandingItem::reference, 300);
        add(outstanding, "Transaction", row -> Long.toString(row.transactionId()), 110);
    }

    private void configureOpenItems()
    {
        openItems.setId("openingConversionOpenItems");
        add(openItems, "Schedule", row -> row.kind().displayName(), 190);
        add(openItems, "Rows", row -> Integer.toString(row.rowCount()), 80);
        add(openItems, "Open", row -> Long.toString(row.openCount()), 80);
        add(openItems, "Open amount", row -> row.openAmount().toPlainString(), 120);
        add(openItems, "Gaps", row -> Integer.toString(row.gapCount()), 80);
        add(openItems, "Difference", row -> row.difference().toPlainString(), 120);
    }

    private void configureGaps()
    {
        gaps.setId("openingConversionOpenItemGaps");
        gaps.setRowFactory(table -> remedyRow("Open journal entry", row ->
                DrillThroughCoordinator.openTransactionEditorWithContext("Edit transaction Txn #" + row.transactionId())));
        add(gaps, "Schedule", row -> row.kind().displayName(), 180);
        add(gaps, "Date", row -> row.date().toString(), 110);
        add(gaps, "Account", OpeningConversionService.OpenItemGap::accountCode, 110);
        add(gaps, "Unmatched", row -> row.unmatched().toPlainString(), 120);
        add(gaps, "Repair", OpeningConversionService.OpenItemGap::repair, 360);
    }

    private static <T> javafx.scene.control.TableRow<T> remedyRow(String title, java.util.function.Consumer<T> open)
    {
        var row = new javafx.scene.control.TableRow<T>();
        var item = new javafx.scene.control.MenuItem(title);
        item.setOnAction(event -> { if (!row.isEmpty()) open.accept(row.getItem()); });
        var menu = new javafx.scene.control.ContextMenu(item);
        row.contextMenuProperty().bind(javafx.beans.binding.Bindings.when(row.emptyProperty()).then(
                (javafx.scene.control.ContextMenu) null).otherwise(menu));
        return row;
    }

    private static <T> void add(TableView<T> table, String title,
            java.util.function.Function<T, String> value, double width)
    {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new SimpleObjectProperty<>(value.apply(cell.getValue())));
        column.setPrefWidth(width);
        table.getColumns().add(column);
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
    }

    private static Tab tab(String title, Node content)
    {
        Tab tab = new Tab(title, content);
        tab.setClosable(false);
        return tab;
    }

    private void loadPreview()
    {
        try
        {
            if (asOf.getValue() == null)
            {
                throw new IllegalArgumentException("An as-of date is required.");
            }
            preview = services.get().preview(asOf.getValue());
            checks.getItems().setAll(preview.checks());
            accounts.getItems().setAll(preview.accountOpenings());
            banks.getItems().setAll(preview.bankOpenings());
            outstanding.getItems().setAll(preview.outstandingBankItems());
            openItems.getItems().setAll(preview.openItems());
            gaps.getItems().setAll(preview.openItemGaps());
            if (preview.acceptance() != null)
            {
                status.setText("Accepted through " + preview.acceptance().asOfDate()
                        + " by " + preview.acceptance().actor() + ". The immutable audit fact is retained.");
            }
            else if (preview.ready())
            {
                status.setText("Ready for acceptance. Review every tab, then save the immutable audit fact.");
            }
            else
            {
                long blocked = preview.checks().stream().filter(OpeningConversionService.Check::blocking).count();
                status.setText(blocked + " blocking check(s) require repair before acceptance.");
            }
        }
        catch (RuntimeException ex)
        {
            preview = null;
            clearRows();
            status.setText("Could not preview conversion: " + UiErrors.safeMessage(ex));
        }
        updateAvailability();
    }

    private void invalidatePreview()
    {
        preview = null;
        requestId = UUID.randomUUID();
        clearRows();
        status.setText("As-of date changed. Preview again before acceptance.");
        updateAvailability();
    }

    private void clearRows()
    {
        checks.getItems().clear();
        accounts.getItems().clear();
        banks.getItems().clear();
        outstanding.getItems().clear();
        openItems.getItems().clear();
        gaps.getItems().clear();
    }

    private void updateAvailability()
    {
        saveButton.setDisable(step != Step.ACCEPT || preview == null || !preview.saveAvailable());
        capabilitiesChanged.run();
    }

    @Override public String title() { return "Opening Conversion"; }
    @Override public Node root() { return root; }

    @Override
    public Set<AppCommand> commandCapabilities()
    {
        return step == Step.ACCEPT && preview != null && preview.saveAvailable()
                && UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE)
                ? Set.of(AppCommand.SAVE_ACTIVE) : Set.of();
    }

    @Override
    public Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE
                ? Optional.of(ApplicationPermission.BOOKKEEPING_WRITE) : Optional.empty();
    }

    @Override public String commandLabel(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE ? "Save Conversion Acceptance" : AppPanel.super.commandLabel(command);
    }

    @Override
    public String saveUnavailableReason()
    {
        if (!UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE))
        {
            return UiPermissionGate.deniedExplanation(
                    ApplicationPermission.BOOKKEEPING_WRITE, "Saving conversion acceptance");
        }
        if (preview == null)
        {
            return "Preview the current conversion facts before saving acceptance.";
        }
        if (preview.acceptance() != null)
        {
            return "This company already has an immutable opening conversion acceptance.";
        }
        return preview.ready()
                ? "Review the checks and continue to the acceptance step."
                : "Resolve every blocking conversion check, then preview again.";
    }

    @Override public boolean hasUnsavedChanges()
    {
        return (step == Step.ACCEPT || !note.getText().isBlank())
                && (preview == null || preview.acceptance() == null);
    }

    @Override public void setCommandCapabilitiesChangedListener(Runnable listener)
    {
        capabilitiesChanged = listener == null ? () -> { } : listener;
        capabilitiesChanged.run();
    }

    @Override
    public void onSave()
    {
        if (!supportsCommand(AppCommand.SAVE_ACTIVE))
        {
            throw new IllegalStateException(saveUnavailableReason());
        }
        if (!confirmAcceptance.getAsBoolean())
        {
            status.setText("Conversion acceptance was cancelled.");
            return;
        }
        try
        {
            OpeningConversionService.Acceptance accepted = services.get().saveAcceptance(
                    requestId, preview.asOfDate(), preview.fingerprint(), note.getText());
            loadPreview();
            note.clear();
            showStep(Step.COMPLETE);
            status.setText("Conversion acceptance saved by " + accepted.actor()
                    + ". No accounting entry was created.");
        }
        catch (RuntimeException ex)
        {
            status.setText("Could not save conversion acceptance: " + UiErrors.safeMessage(ex));
            throw ex;
        }
    }

    @Override public String commandResultMessage(AppCommand command) { return status.getText(); }
}
