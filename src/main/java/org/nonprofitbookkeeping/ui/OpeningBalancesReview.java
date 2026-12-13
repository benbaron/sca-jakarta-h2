package org.nonprofitbookkeeping.ui;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.binding.Bindings;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.OpeningConversionService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** The signed-off summary in Company Setup and the corresponding checks in the source workspaces. */
final class OpeningBalancesReview implements AppPanel
{
    enum Area { ACCOUNTS, BANK, FIXED_ASSET, INVENTORY, JOURNAL, SETUP }

    private static final Map<Area, AppPanelId> OWNERS = Map.of(
            Area.ACCOUNTS, AppPanelId.CHART_OF_ACCOUNTS, Area.BANK, AppPanelId.BANKING,
            Area.JOURNAL, AppPanelId.JOURNAL_PANE, Area.FIXED_ASSET, AppPanelId.ASSETS_REGISTER,
            Area.INVENTORY, AppPanelId.INVENTORY);

    private final VBox root = new VBox(8);
    private final DatePicker date = new DatePicker();
    private final Button previewButton = new Button("Preview Opening Balances");
    private final Button save = new Button("Save Opening Balance Sign-off");
    private final CheckBox attested = new CheckBox("I reviewed the opening balances and outstanding items");
    private final TextArea note = new TextArea();
    private final Label status = Wizard.label("");
    private final TabPane tabs = new TabPane();
    private final TableView<OpeningConversionService.Check> checks = new TableView<>();
    private final CompanyUiFormat format = CompanyUiFormat.activeCompany();
    private final SimpleBooleanProperty busy = new SimpleBooleanProperty();
    private final SimpleBooleanProperty signOffReady = new SimpleBooleanProperty();
    private final Supplier<OpeningConversionService> services;
    private final Area area;
    private final TableView<OpeningConversionService.AccountOpening> accounts = new TableView<>();
    private final TableView<OpeningConversionService.BankOpening> banks = new TableView<>();
    private final TableView<OpeningConversionService.BankOutstandingItem> outstanding = new TableView<>();
    private final TableView<OpeningConversionService.OpenItemSummary> openItems = new TableView<>();
    private final TableView<OpeningConversionService.OpenItemGap> gaps = new TableView<>();
    private final TableView<OpeningConversionService.OrphanControl> orphans = new TableView<>();
    private CoaJsonReviewPane.Scope scope;
    private OpeningConversionService.Preview preview;
    private UUID requestId = UUID.randomUUID();
    private long generation;
    private CompletableFuture<?> completion = CompletableFuture.completedFuture(null);
    private Consumer<AppPanel.RunCommandResult> saveResult = ignored -> {};

    OpeningBalancesReview(Area area, BiConsumer<AppPanelId, String> openOwner)
    {
        this(area, openOwner, UiServiceRegistry::openingConversion);
    }

    OpeningBalancesReview(Area area, BiConsumer<AppPanelId, String> openOwner, Supplier<OpeningConversionService> services)
    {
        this.area = area;
        this.services = services;
        root.setId(area == Area.SETUP ? "companyOpeningBalanceReview" : "workspaceOpeningBalanceChecks");
        root.setPadding(new javafx.geometry.Insets(8));
        root.setMinSize(0, 0);
        date.setId("openingBalancesCutover");
        ControlHelp.tip(date, "Enter the date through which the prior books should agree with these balances and outstanding items.");
        format.install(date);
        previewButton.setId("openingBalancesPreview");
        previewButton.setOnAction(event -> preview());
        previewButton.disableProperty().bind(busy.or(date.valueProperty().isNull()));
        date.disableProperty().bind(busy);
        date.valueProperty().addListener((observable, previous, current) -> invalidate());
        status.setId("openingBalancesStatus");
        configureChecks();
        tabs.setId("openingBalancesDetails");
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        tabs.setPrefHeight(245);
        root.getChildren().addAll(Wizard.label(instructions()), new FlowPane(8, 6,
                new Label("Cutover date"), ControlHelp.withButton(date, "the cutover date"), previewButton), status);
        if (area == Area.SETUP)
        {
            FlowPane destinations = new FlowPane(8, 6);
            for (Area owner : Area.values())
            {
                if (!OWNERS.containsKey(owner)) continue;
                Button button = new Button("Check " + ownerName(owner));
                button.setId("openingBalancesOpen" + owner.name());
                button.disableProperty().bind(busy.or(date.valueProperty().isNull()));
                button.setOnAction(event -> openOwner.accept(OWNERS.get(owner), ""));
                destinations.getChildren().add(button);
            }
            Button resolve = new Button("Review Selected Check");
            resolve.setId("openingBalancesReviewSelected");
            resolve.disableProperty().bind(busy.or(Bindings.createBooleanBinding(() ->
                    checks.getSelectionModel().getSelectedItem() == null
                            || !checks.getSelectionModel().getSelectedItem().blocking(),
                    checks.getSelectionModel().selectedItemProperty())));
            resolve.setOnAction(event -> reviewSelected(openOwner));
            destinations.getChildren().add(resolve);
            root.getChildren().addAll(destinations, checks);
            checks.setPrefHeight(230);
            VBox.setVgrow(checks, Priority.ALWAYS);
            save.setId("openingBalancesSignOff");
            ControlHelp.tip(save, "Record your sign-off for this cutover date. Make balance corrections in the source workspaces.");
            attested.setId("openingBalancesAttested");
            attested.setWrapText(true);
            note.setId("openingBalancesNote");
            note.setPromptText("Optional sign-off note (maximum 1,000 characters)");
            note.setPrefRowCount(2);
            note.disableProperty().bind(busy);
            note.textProperty().addListener((observable, previous, current) -> updateSave());
            attested.disableProperty().bind(busy);
            save.setOnAction(event -> recordAcceptance());
            save.disableProperty().bind(busy.or(signOffReady.not()).or(attested.selectedProperty().not())
                    .or(UiPermissionGate.deniedProperty(ApplicationPermission.BOOKKEEPING_WRITE)));
            root.getChildren().addAll(attested, note, ControlHelp.withButton(save, "opening-balance sign-off"));
        }
        else
        {
            configureDetails();
            root.getChildren().add(tabs);
        }
        updateSave();
        if (area == Area.SETUP)
        {
            CompanyTableStateBinder.applyProductionPanel(root, AppPanelId.SETTINGS);
            PanelViewport.prepare(root, "company-opening-balances");
        }
    }

    static Area areaFor(AppPanelId panel)
    {
        return OWNERS.entrySet().stream().filter(entry -> entry.getValue() == panel)
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    static Area checkArea(OpeningConversionService.Check check)
    {
        return switch (check.remedy())
        {
            case ACCOUNTS, ORPHAN -> Area.ACCOUNTS;
            case BANKS -> Area.BANK;
            case ASSETS -> Area.FIXED_ASSET;
            case INVENTORY -> Area.INVENTORY;
            case JOURNAL -> Area.JOURNAL;
        };
    }

    private void reviewSelected(BiConsumer<AppPanelId, String> openOwner)
    {
        var check = checks.getSelectionModel().getSelectedItem();
        if (preview == null || check == null || !check.blocking() || !scope.currentScope()) return;
        String context = "";
        switch (check.remedy())
        {
            case BANKS -> {
                var blocked = preview.bankOpenings().stream().filter(OpeningConversionService.BankOpening::blocking).toList();
                if (blocked.size() == 1) context = "banking:review-account=" + blocked.get(0).bankAccountId();
            }
            case ORPHAN -> {
                if (preview.orphanControls().size() == 1)
                {
                    context = "chart:account=" + preview.orphanControls().get(0).accountId();
                }
            }
            default -> { }
        }
        openOwner.accept(OWNERS.get(checkArea(check)), context);
    }

    private static String ownerName(Area owner)
    {
        return switch (owner)
        {
            case ACCOUNTS -> "Chart of Accounts";
            case BANK -> "Banking";
            case JOURNAL -> "Journal";
            case FIXED_ASSET -> "Asset Register";
            case INVENTORY -> "Inventory";
            case SETUP -> "Company Setup";
        };
    }

    private String instructions()
    {
        return switch (area)
        {
            case ACCOUNTS -> "Compare the ledger account openings with the old trial balance. Return to Chart of Accounts to correct the Opening balance fields in the active chart.";
            case BANK -> "Compare configured and ledger openings. Return to Banking → Accounts to correct bank links, opening dates or balances. Review outstanding transactions separately.";
            case JOURNAL -> "Compare the carried-forward receivables, payables and other open items with the ledger. Return to Journal to repair the entry or its supplemental details.";
            case FIXED_ASSET -> "Compare the net Asset Register balance with its ledger control accounts. Return to Asset Register to review acquisitions and their accounting links.";
            case INVENTORY -> "Compare inventory carrying value with its ledger control accounts. Return to Inventory to review quantities, values and ledger links.";
            case SETUP -> "If you brought over existing books, choose the cutoff in your old records. Review the combined results and fix differences in the indicated workspaces. For empty books, you can skip the review.";
        };
    }

    @Override public String title() { return "Review Opening Balances"; }
    @Override public Node root() { return root; }
    @Override public void onPanelShown() { enter(null); }
    @Override public boolean hasUnsavedChanges() { return busy.get() || attested.isSelected() || !note.getText().isBlank(); }

    @Override public Set<AppCommand> commandCapabilities()
    {
        return area == Area.SETUP && !save.isDisabled() ? Set.of(AppCommand.SAVE_ACTIVE) : Set.of();
    }

    @Override public Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE ? Optional.of(ApplicationPermission.BOOKKEEPING_WRITE) : Optional.empty();
    }

    @Override public String commandLabel(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE ? save.getText() : AppPanel.super.commandLabel(command);
    }

    @Override public void onSave() { recordAcceptance(); }
    @Override public String commandResultMessage(AppCommand command) { return status(); }
    @Override public void setCommandCapabilitiesChangedListener(Runnable listener)
    {
        save.disabledProperty().addListener((observable, previous, current) -> listener.run());
    }
    @Override public void setCommandResultListener(Consumer<AppPanel.RunCommandResult> listener) { onSaveResult(listener); }

    LocalDate date() { return date.getValue(); }
    ReadOnlyBooleanProperty busyProperty() { return busy; }
    ReadOnlyBooleanProperty saveDisabledProperty() { return save.disableProperty(); }
    CompletableFuture<?> completion() { return completion; }
    String status() { return status.getText(); }
    void onSaveResult(Consumer<AppPanel.RunCommandResult> listener) { saveResult = listener; }

    void openSource(AppPanelId destination, String recordContext, BooleanSupplier available,
            Runnable returnToReview, boolean externalOrigin)
    {
        var origin = CoaJsonReviewPane.Scope.current();
        LocalDate cutoff = date();
        if (cutoff == null) return;
        boolean openChecks = recordContext.isEmpty();
        String context = openChecks && destination == AppPanelId.BANKING ? "banking:accounts" : recordContext;
        BooleanSupplier canReturn = () -> available.getAsBoolean() && origin.currentScope();
        Runnable goBack = () ->
        {
            returnToReview.run();
            preview();
        };
        if (externalOrigin)
            DrillThroughCoordinator.openFromExternalWizard(destination, context, canReturn, goBack, openChecks ? cutoff : null);
        else
            DrillThroughCoordinator.openFromWizard(destination, context, canReturn, goBack, openChecks ? cutoff : null);
    }

    void enter(LocalDate cutover)
    {
        var current = CoaJsonReviewPane.Scope.current();
        if (!current.equals(scope))
        {
            scope = current;
            note.clear();
            date.setValue(cutover == null ? LocalDate.now() : cutover);
            invalidate();
        }
        else if (cutover != null)
        {
            date.setValue(cutover);
        }
    }

    void invalidate()
    {
        generation++;
        busy.set(false);
        preview = null;
        requestId = UUID.randomUUID();
        attested.setSelected(false);
        checks.getItems().clear();
        accounts.getItems().clear();
        banks.getItems().clear();
        outstanding.getItems().clear();
        openItems.getItems().clear();
        gaps.getItems().clear();
        orphans.getItems().clear();
        previewButton.setText("Preview Opening Balances");
        status.setText("Choose a cutover date and preview the current balances.");
        updateSave();
    }

    void clearDraft()
    {
        note.clear();
        invalidate();
    }

    void preview()
    {
        if (busy.get() || date() == null) return;
        enter(null);
        invalidate();
        LocalDate cutover = date();
        try
        {
            var service = services.get();
            run("Reviewing opening balances…", () -> service.preview(cutover), this::display);
        }
        catch (RuntimeException failure)
        {
            status.setText(UiErrors.safeMessage(failure));
        }
    }

    private void display(OpeningConversionService.Preview result)
    {
        preview = result;
        previewButton.setText("Preview Again");
        checks.getItems().setAll(result.checks().stream().filter(entry -> area == Area.SETUP || checkArea(entry) == area).toList());
        switch (area)
        {
            case ACCOUNTS -> accounts.getItems().setAll(result.accountOpenings());
            case BANK -> {
                banks.getItems().setAll(result.bankOpenings());
                outstanding.getItems().setAll(result.outstandingBankItems());
            }
            case JOURNAL -> {
                openItems.getItems().setAll(result.openItems());
                gaps.getItems().setAll(result.openItemGaps());
            }
            default -> { }
        }
        orphans.getItems().setAll(result.orphanControls().stream()
                .filter(row -> area == Area.ACCOUNTS || row.area().equals(area.name())).toList());
        if (area == Area.SETUP && result.acceptance() != null)
        {
            showAcceptance(result.acceptance());
        }
        else
        {
            long blockers = checks.getItems().stream().filter(OpeningConversionService.Check::blocking).count();
            status.setText(blockers == 0 && orphans.getItems().isEmpty()
                    ? (area == Area.SETUP ? "Ready for opening balance sign-off." : "No blocking checks in this workspace.")
                    : "Review the blocked checks and any unmatched control accounts before signing off.");
        }
        updateSave();
    }

    private void showAcceptance(OpeningConversionService.Acceptance acceptance)
    {
        status.setText("Opening balances through " + format.formatDate(acceptance.asOfDate())
                + " signed off by " + acceptance.actor() + ". See Audit History for the record.");
    }

    void recordAcceptance()
    {
        if (busy.get() || preview == null || !preview.saveAvailable() || !attested.isSelected()
                || !scope.currentScope() || !UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE)) return;
        var approved = preview;
        UUID id = requestId;
        String remarks = note.getText();
        try
        {
            var service = services.get();
            run("Saving opening balance sign-off…",
                    () -> service.saveAcceptance(id, approved.asOfDate(), approved.fingerprint(), remarks), accepted ->
                    {
                        preview = null;
                        note.clear();
                        attested.setSelected(false);
                        showAcceptance(accepted);
                        updateSave();
                        saveResult.accept(new AppPanel.RunCommandResult(true, status()));
                    }, failure -> saveResult.accept(new AppPanel.RunCommandResult(false, status())));
        }
        catch (RuntimeException failure)
        {
            status.setText(UiErrors.safeMessage(failure));
        }
    }

    private void updateSave()
    {
        boolean available = area == Area.SETUP && preview != null && preview.saveAvailable();
        Wizard.show(attested, available);
        Wizard.show(note, available || !note.getText().isBlank());
        Wizard.show(save, available);
        signOffReady.set(available);
    }

    private <T> void run(String message, Supplier<T> work, Consumer<T> completed)
    {
        run(message, work, completed, failure -> {});
    }

    private <T> void run(String message, Supplier<T> work, Consumer<T> completed, Consumer<Throwable> failed)
    {
        var origin = scope;
        long request = ++generation;
        busy.set(true);
        updateSave();
        status.setText(message);
        var finished = new CompletableFuture<T>();
        completion = finished;
        UiAsync.run("opening-balances", work, result ->
        {
            if (request == generation && origin.currentScope())
            {
                busy.set(false);
                completed.accept(result);
            }
            finished.complete(result);
        }, failure ->
        {
            if (request == generation && origin.currentScope())
            {
                busy.set(false);
                preview = null;
                attested.setSelected(false);
                updateSave();
                status.setText(UiErrors.safeMessage(failure));
                failed.accept(failure);
            }
            finished.completeExceptionally(failure);
        });
    }

    private void configureChecks()
    {
        checks.setId("openingBalancesChecks");
        column(checks, "Check", 170, OpeningConversionService.Check::area);
        column(checks, "Status", 95, row -> row.status().name());
        column(checks, "Difference", 105, row -> money(row.difference()));
        column(checks, "Details", 430, OpeningConversionService.Check::detail);
        if (area == Area.SETUP)
        {
            column(checks, "Workspace", 140, row -> ownerName(checkArea(row)));
        }
    }

    private void configureDetails()
    {
        tabs.getTabs().add(tab("Checks", checks));
        switch (area)
        {
            case ACCOUNTS -> {
                accounts.setId("openingBalancesAccountRows");
                column(accounts, "Code", 100, OpeningConversionService.AccountOpening::accountCode);
                column(accounts, "Account", 220, OpeningConversionService.AccountOpening::accountName);
                column(accounts, "Debit", 105, row -> money(row.debit()));
                column(accounts, "Credit", 105, row -> money(row.credit()));
                tabs.getTabs().add(sourceTab("Account Openings", accounts, "Open Account", row ->
                        openRecord(AppPanelId.CHART_OF_ACCOUNTS, "chart:account=" + row.accountId())));
            }
            case BANK -> {
                banks.setId("openingBalancesBankRows");
                outstanding.setId("openingBalancesOutstandingItems");
                column(banks, "Bank account", 175, OpeningConversionService.BankOpening::bankAccountName);
                column(banks, "Ledger code", 110, OpeningConversionService.BankOpening::accountCode);
                column(banks, "Opening date", 110, row -> format.formatDate(row.openingDate()));
                column(banks, "Ledger opening", 115, row -> money(row.ledgerOpening()));
                column(banks, "Configured opening", 140, row -> money(row.configuredOpening()));
                column(banks, "Difference", 105, row -> money(row.difference()));
                column(banks, "Repair", 370, OpeningConversionService.BankOpening::repair);
                column(outstanding, "Date", 110, row -> format.formatDate(row.date()));
                column(outstanding, "Account", 110, OpeningConversionService.BankOutstandingItem::accountCode);
                column(outstanding, "Amount", 100, row -> money(row.amount()));
                column(outstanding, "Reference", 220, OpeningConversionService.BankOutstandingItem::reference);
                column(outstanding, "Transaction", 110, row -> Long.toString(row.transactionId()));
                tabs.getTabs().addAll(sourceTab("Bank Openings", banks, "Review Bank Account", row ->
                        openRecord(AppPanelId.BANKING, "banking:review-account=" + row.bankAccountId())),
                        sourceTab("Outstanding Bank Items", outstanding, "Open Journal Entry", row ->
                                openRecord(AppPanelId.JOURNAL_PANE, "Edit transaction Txn #" + row.transactionId())));
            }
            case JOURNAL -> {
                openItems.setId("openingBalancesOpenItems");
                gaps.setId("openingBalancesAllocationGaps");
                column(openItems, "Schedule", 190, row -> row.kind().displayName());
                column(openItems, "Open items", 100, row -> Long.toString(row.openCount()));
                column(openItems, "Open amount", 120, row -> money(row.openAmount()));
                column(openItems, "Difference", 110, row -> money(row.difference()));
                column(gaps, "Schedule", 175, row -> row.kind().displayName());
                column(gaps, "Date", 105, row -> format.formatDate(row.date()));
                column(gaps, "Transaction", 105, row -> Long.toString(row.transactionId()));
                column(gaps, "Account", 100, OpeningConversionService.OpenItemGap::accountCode);
                column(gaps, "Unmatched", 110, row -> money(row.unmatched()));
                column(gaps, "Repair", 380, OpeningConversionService.OpenItemGap::repair);
                tabs.getTabs().addAll(tab("Open Items", openItems), sourceTab("Allocation Gaps", gaps,
                        "Open Journal Entry", row -> openRecord(AppPanelId.JOURNAL_PANE, "Edit transaction Txn #" + row.transactionId())));
            }
            default -> { }
        }
        if (area != Area.JOURNAL)
        {
            orphans.setId("openingBalancesUnmatchedControls");
            column(orphans, "Code", 100, OpeningConversionService.OrphanControl::accountCode);
            column(orphans, "Control account", 200, OpeningConversionService.OrphanControl::accountName);
            column(orphans, "Balance", 110, row -> money(row.balance()));
            column(orphans, "Repair", 380, OpeningConversionService.OrphanControl::repair);
            tabs.getTabs().add(area == Area.ACCOUNTS
                    ? sourceTab("Unmatched Control Accounts", orphans, "Open Account", row ->
                            openRecord(AppPanelId.CHART_OF_ACCOUNTS, "chart:account=" + row.accountId()))
                    : tab("Unmatched Control Accounts", orphans));
        }
    }

    private void openRecord(AppPanelId destination, String context)
    {
        if (scope != null && scope.currentScope())
        {
            DrillThroughCoordinator.openPanelWithContext(destination, context);
        }
    }

    private <T> Tab sourceTab(String title, TableView<T> table, String label, Consumer<T> action)
    {
        RowActions.installContextMenu(table, row -> scope != null && scope.currentScope() && !busy.get()
                ? List.of(new RowActions.Action(label, () -> action.accept(row))) : List.of());
        var source = new Button("Open Source Record");
        source.setId(table.getId() + "OpenSource");
        source.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull().or(busy));
        source.setOnAction(event ->
        {
            T selected = table.getSelectionModel().getSelectedItem();
            if (selected != null) action.accept(selected);
        });
        VBox body = new VBox(6, source, table);
        VBox.setVgrow(table, Priority.ALWAYS);
        return tab(title, body);
    }

    private String money(BigDecimal amount) { return format.formatMoney(amount); }

    private static <T> void column(TableView<T> table, String title, double width, Function<T, String> value)
    {
        var column = new TableColumn<T, String>(title);
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        column.setPrefWidth(width);
        table.getColumns().add(column);
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
    }

    private static Tab tab(String title, Node table) { return new Tab(title, table); }
}
