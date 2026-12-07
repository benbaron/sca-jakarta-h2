package org.nonprofitbookkeeping.ui;

import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import org.nonprofitbookkeeping.interchange.sclx.CompanyCloneService;
import org.nonprofitbookkeeping.interchange.sclx.CompanyCloneService.Part;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.CompanyAdminService;
import org.nonprofitbookkeeping.service.CompanyCommand;
import org.nonprofitbookkeeping.service.CompanyView;

import java.util.List;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;

/** Inline company setup within Administration. Leaving its steps retains the draft. */
final class CompanySetupWizard extends Wizard
{
    private static final String PERMISSION_MESSAGE =
            "A Manager or Administrator must review a clone or create a company.";

    private final CompanySessionController companies;
    private final SimpleBooleanProperty creating = new SimpleBooleanProperty();
    private final SimpleBooleanProperty reviewBlocked = new SimpleBooleanProperty();
    private final SimpleBooleanProperty openingReviewVisible = new SimpleBooleanProperty();
    private final ComboBox<String> mode = new ComboBox<>();
    private final ComboBox<CompanyView> source = new ComboBox<>();
    private final TextField code = new TextField();
    private final TextField name = new TextField();
    private final TextField legalName = new TextField();
    private final TextField fiscalMonth = new TextField("1");
    private final TextField fiscalDay = new TextField("1");
    private final TextField currency = new TextField("USD");
    private final EnumMap<Part, CheckBox> choices = new EnumMap<>(Part.class);
    private final OpeningBalancesReview openingReview =
            new OpeningBalancesReview(OpeningBalancesReview.Area.SETUP, this::openOpeningOwner);
    private record SetupPage(String name, AppPanelId panel, String instructions) {}
    private static final List<SetupPage> SETUP = List.of(
            new SetupPage("Chart of Accounts", AppPanelId.CHART_OF_ACCOUNTS, "Create or select the chart you will use to post entries."),
            new SetupPage("Funds", AppPanelId.FUNDS, "Create the funds used to track restrictions and allocations."),
            new SetupPage("Payees / Counterparties", AppPanelId.COUNTERPARTIES, "Add the people and organizations you pay or receive money from."),
            new SetupPage("Merchants", AppPanelId.MERCHANTS, "Add the merchants that appear on your transactions."),
            new SetupPage("Banking", AppPanelId.BANKING, "Set up banks and link each bank account to its ledger account."),
            new SetupPage("Events / Activities", AppPanelId.ACTIVITIES, "Add the events and activities you want to track."),
            new SetupPage("Budget Categories", AppPanelId.BUDGET_CATEGORIES, "Add categories for planning and reporting."));

    private int setupPage;
    private boolean finished;
    private int step;
    private boolean busy;
    private boolean dirty;
    private boolean refreshingSources;
    private boolean existingCompanyReview;
    private CompanyCommand profile;
    private String completedCode;
    private CoaJsonReviewPane.Scope completedScope;
    private CompanyCloneService.Review review;
    private CoaJsonReviewPane.Scope scope;
    private Runnable capabilitiesChanged = () -> {};

    CompanySetupWizard(CompanySessionController companies)
    {
        super("companySetup");
        this.companies = companies;
        mode.setId("companySetupMode");
        mode.getItems().setAll("Create from scratch", "Clone an existing company");
        mode.getSelectionModel().selectFirst();
        mode.valueProperty().addListener((o, a, b) -> { markDraft(); render(); });
        source.setId("companySetupSource");
        source.valueProperty().addListener((o, a, b) ->
        {
            if (refreshingSources) return;
            markDraft();
            if (b != null)
            {
                fiscalMonth.setText(Integer.toString(b.fiscalYearStartMonth()));
                fiscalDay.setText(Integer.toString(b.fiscalYearStartDay()));
                currency.setText(b.defaultCurrency());
            }
        });
        code.setId("companySetupCode");
        name.setId("companySetupName");
        for (Part part : Part.values())
        {
            CheckBox choice = new CheckBox(part.toString());
            choice.setId("companySetupCopy" + part.name());
            choice.setSelected(part.ordinal() <= Part.BANKS.ordinal());
            choice.selectedProperty().addListener((o, a, b) -> markDraft());
            choices.put(part, choice);
        }
        for (TextField field : new TextField[]{code, name, legalName, fiscalMonth, fiscalDay, currency})
        {
            field.textProperty().addListener((o, a, b) -> markDraft());
        }
        var denied = UiPermissionGate.deniedProperty(ApplicationPermission.COMPANY_ADMIN);
        next.disableProperty().bind(reviewBlocked.or(creating.and(denied)));
        Label permissionMessage = label(PERMISSION_MESSAGE);
        permissionMessage.setId("companySetupPermissionMessage");
        permissionMessage.visibleProperty().bind(denied.and(openingReviewVisible.not()));
        permissionMessage.managedProperty().bind(permissionMessage.visibleProperty());
        addFooter(permissionMessage);
        back.disableProperty().bind(openingReview.busyProperty());
        finish.disableProperty().bind(openingReview.busyProperty());
        cancel.disableProperty().bind(openingReview.busyProperty());
        openingReview.saveDisabledProperty().addListener((observable, previous, current) -> capabilitiesChanged.run());
        openingReviewVisible.addListener((observable, previous, current) -> capabilitiesChanged.run());
        CompanyTableStateBinder.applyProductionPanel(openingReview.root(), AppPanelId.SETTINGS);
        PanelViewport.prepare(openingReview.root(), "company-opening-balances");
        render();
    }

    private void markDraft()
    {
        if (!dirty) scope = CoaJsonReviewPane.Scope.current();
        dirty = true;
        review = null;
    }

    private boolean cloning() { return mode.getSelectionModel().getSelectedIndex() == 1; }

    private void render()
    {
        boolean done = step == 4;
        boolean opening = existingCompanyReview || (done && !finished && selectedCompany() && setupPage == SETUP.size());
        openingReviewVisible.set(opening);
        page.getChildren().clear();
        if (opening)
        {
            stepTitle.setText(existingCompanyReview ? "Review Opening Balances"
                    : (SETUP.size() + 1) + " of " + (SETUP.size() + 1) + " · Review Opening Balances");
            openingReview.enter(null);
            page.getChildren().add(openingReview.root());
            navigation(false, true);
            show(cancel, true);
            creating.set(false);
            reviewBlocked.set(false);
            return;
        }
        switch (step)
        {
            case 0 ->
            {
                stepTitle.setText("1. Choose how to start");
                page.getChildren().addAll(label("Start with an empty company or copy selected records from a company in this database."), mode);
                if (cloning()) page.getChildren().addAll(label("Source company"), source);
                page.getChildren().add(reviewExistingOpenings());
            }
            case 1 ->
            {
                stepTitle.setText("2. Enter the new company profile");
                GridPane fields = new GridPane();
                fields.setHgap(10);
                fields.setVgap(8);
                fields.addRow(0, label("Code"), code);
                fields.addRow(1, label("Display name"), name);
                fields.addRow(2, label("Legal name (optional)"), legalName);
                fields.addRow(3, label("Fiscal-year start month and day"), new FlowPane(8, 6, fiscalMonth, fiscalDay));
                fields.addRow(4, label("Default currency"), currency);
                page.getChildren().addAll(label("Enter a unique company code. Set the fiscal year and currency for the new books."), fields);
            }
            case 2 ->
            {
                stepTitle.setText("3. Choose what to copy");
                page.getChildren().add(label("Choose setup records and history separately. Review shows any required dependencies."));
                page.getChildren().addAll(choices.values());
            }
            case 3 ->
            {
                stepTitle.setText("Review and create");
                page.getChildren().add(label(profile.displayName() + " (" + profile.code() + "), fiscal year starts "
                        + profile.fiscalYearStartMonth() + "/" + profile.fiscalYearStartDay() + ", " + profile.defaultCurrency()));
                if (review != null)
                {
                    page.getChildren().add(label("Copy from " + review.sourceCompanyName()));
                    EnumSet<Part> required = EnumSet.copyOf(review.included());
                    required.removeIf(part -> choices.get(part).isSelected());
                    page.getChildren().add(label("Included records: " + EnumSet.copyOf(review.included())));
                    if (!required.isEmpty()) page.getChildren().add(label("Required by your choices: " + required));
                    page.getChildren().add(label("Proposed records: " + review.preview().operation().counts().created()));
                    review.preview().operation().messages().stream().filter(message -> message.blocking())
                            .limit(20).forEach(message -> page.getChildren().add(label(message.message())));
                }
                else page.getChildren().add(label("The company will start with empty books."));
                page.getChildren().add(label("Choose Next to save the company and continue to the setup pages."));
            }
            default -> renderSetupPage();
        }
        navigation(step == 0 || (done && setupPage == 0), false);
        show(back, back.isVisible() && !finished && (!done || selectedCompany()));
        show(next, next.isVisible() && !finished && (!done || selectedCompany()));
        show(finish, false);
        show(cancel, !finished);
        creating.set(step == 3);
        reviewBlocked.set(step == 3 && review != null && review.preview().hasBlockingErrors());
    }

    private boolean selectedCompany()
    {
        return completedScope != null && completedScope.currentScope();
    }

    private void renderSetupPage()
    {
        if (finished)
        {
            stepTitle.setText("Company setup complete");
            Button again = new Button("Start another company");
            again.setOnAction(event -> resetWizard());
            page.getChildren().addAll(again, reviewExistingOpenings());
            return;
        }
        if (!selectedCompany())
        {
            stepTitle.setText("Company created");
            Button use = new Button("Select " + completedCode);
            use.setOnAction(event ->
            {
                var result = companies.select(completedCode);
                status.setText(result.message());
                if (result.selected())
                {
                    DrillThroughCoordinator.openPanelWithContext(AppPanelId.SETTINGS, "company-setup:" + completedCode);
                }
            });
            page.getChildren().addAll(label("Select the new company to continue setup."), use);
            return;
        }
        SetupPage destination = SETUP.get(setupPage);
        stepTitle.setText((setupPage + 1) + " of " + (SETUP.size() + 1) + " · " + destination.name());
        Button open = new Button("Open " + destination.name());
        open.setId("companySetupOpenDestination");
        open.setOnAction(event ->
        {
            int origin = setupPage;
            var scope = CoaJsonReviewPane.Scope.current();
            String context = destination.panel() == AppPanelId.BANKING ? "banking:accounts" : "";
            openEditor(destination.panel(), context, () -> !finished && step == 4 && scope.currentScope(),
                    () ->
                    {
                        setupPage = origin;
                        render();
                        DrillThroughCoordinator.openPanelWithContext(AppPanelId.SETTINGS, "company-setup:return");
                    });
        });
        page.getChildren().addAll(label(destination.instructions()), open);
    }

    @Override protected void previousPage()
    {
        if (existingCompanyReview)
        {
            existingCompanyReview = false;
            render();
            return;
        }
        if (step == 4) setupPage--;
        else
        {
            step = step == 3 && !cloning() ? 1 : step - 1;
            review = null;
        }
        render();
    }

    @Override protected void nextPage()
    {
        if (step == 3) createCompany();
        else if (step == 4)
        {
            setupPage++;
            render();
        }
        else advance();
    }

    @Override protected void finishWizard()
    {
        if (openingReview.hasUnsavedChanges())
        {
            status.setText("Save the sign-off or clear the note and acknowledgement before finishing.");
            return;
        }
        if (existingCompanyReview) existingCompanyReview = false;
        else finished = true;
        status.setText("");
        render();
    }

    void openOpeningBalances()
    {
        if (busy || openingReview.busyProperty().get()) return;
        if (!(step == 4 && !finished && selectedCompany() && setupPage == SETUP.size())) existingCompanyReview = true;
        status.setText("");
        render();
    }

    private Button reviewExistingOpenings()
    {
        Button review = new Button("Review Opening Balances for the Selected Company");
        review.setId("companySetupReviewExistingOpenings");
        review.setOnAction(event -> openOpeningBalances());
        return review;
    }

    private void openOpeningOwner(AppPanelId destination, String recordContext)
    {
        var origin = CoaJsonReviewPane.Scope.current();
        var cutover = openingReview.date();
        if (cutover == null || !openingReviewVisible.get()) return;
        boolean openChecks = recordContext.isEmpty();
        String context = openChecks && destination == AppPanelId.BANKING ? "banking:accounts" : recordContext;
        DrillThroughCoordinator.openFromWizard(destination, context,
                () -> openingReviewVisible.get() && origin.currentScope(), () ->
                {
                    DrillThroughCoordinator.openPanelWithContext(AppPanelId.SETTINGS, "company-setup:return");
                    openingReview.preview();
                }, openChecks ? cutover : null);
    }

    private void advance()
    {
        if (busy) return;
        try
        {
            requireScope();
            status.setText("");
            if (step == 0)
            {
                if (cloning() && source.getValue() == null) throw new IllegalArgumentException("Select a source company.");
                markDraft();
                step = 1;
            }
            else if (step == 1)
            {
                profile = CompanyAdminService.validate(new CompanyCommand(null, code.getText(), name.getText(),
                        legalName.getText(), null, null, true, Integer.parseInt(fiscalMonth.getText().strip()),
                        Integer.parseInt(fiscalDay.getText().strip()), currency.getText()));
                step = cloning() ? 2 : 3;
            }
            else
            {
                requireCompanyAdmin();
                Set<Part> selected = EnumSet.noneOf(Part.class);
                choices.forEach((part, choice) -> { if (choice.isSelected()) selected.add(part); });
                String sourceCode = source.getValue().code();
                String activeCompany = scope.company();
                var service = UiServiceRegistry.companyClone();
                run("Reviewing selected source records…", () -> service.review(sourceCode, profile, selected, activeCompany),
                        result -> { review = result; step = 3; status.setText(""); render(); });
                return;
            }
            render();
        }
        catch (RuntimeException ex)
        {
            status.setText(UiErrors.safeMessage(ex));
        }
    }

    private void createCompany()
    {
        if (busy || step != 3) return;
        try
        {
            requireScope();
            requireCompanyAdmin();
            if (review == null)
            {
                if (cloning()) throw new IllegalStateException("Review the clone again before creating it.");
                complete(companies.save(profile).code());
            }
            else
            {
                var service = UiServiceRegistry.companyClone();
                var approved = review;
                run("Creating the company and copying reviewed records…", () -> service.finish(approved), result ->
                {
                    if (result.committed()) complete(profile.code());
                    else status.setText(result.messages().stream().filter(message -> message.blocking())
                            .map(message -> message.message()).findFirst().orElse("Company clone failed."));
                });
            }
        }
        catch (RuntimeException ex)
        {
            status.setText(UiErrors.safeMessage(ex));
        }
    }

    private void requireScope()
    {
        if (scope != null && !scope.currentScope())
        {
            throw new IllegalStateException("Return to the original company and database, or start over.");
        }
    }

    private void requireCompanyAdmin()
    {
        if (!UiPermissionGate.allows(ApplicationPermission.COMPANY_ADMIN))
        {
            throw new IllegalStateException(PERMISSION_MESSAGE);
        }
    }

    private <T> void run(String message, Supplier<T> work, java.util.function.Consumer<T> completed)
    {
        busy = true;
        root.setDisable(true);
        status.setText(message);
        UiAsync.run("company-setup", work, result ->
        {
            busy = false;
            root.setDisable(false);
            completed.accept(result);
        }, failure ->
        {
            busy = false;
            root.setDisable(false);
            status.setText(UiErrors.safeMessage(failure));
        });
    }

    void complete(String company)
    {
        completedCode = company;
        completedScope = new CoaJsonReviewPane.Scope(CoaJsonReviewPane.Scope.current().database(), company);
        setupPage = 0;
        finished = false;
        step = 4;
        dirty = false;
        review = null;
        status.setText("Saved " + company + ".");
        render();
    }

    @Override protected void cancelWizard()
    {
        if (existingCompanyReview)
        {
            if (openingReview.hasUnsavedChanges())
            {
                Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Discard the opening balance sign-off draft?");
                if (confirm.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;
                openingReview.clearDraft();
            }
            existingCompanyReview = false;
            render();
            return;
        }
        if (dirty || completedCode != null)
        {
            String message = completedCode == null ? "Cancel company setup and discard the draft?"
                    : "Stop guided setup? The company and records you saved are already in the database.";
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, message);
            if (confirm.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;
        }
        resetWizard();
        DrillThroughCoordinator.openPanelWithContext(AppPanelId.SETTINGS, "company-setup:cancel");
    }

    private void resetWizard()
    {
        mode.getSelectionModel().selectFirst();
        code.clear();
        name.clear();
        legalName.clear();
        source.setValue(null);
        fiscalMonth.setText("1");
        fiscalDay.setText("1");
        currency.setText("USD");
        choices.forEach((part, choice) -> choice.setSelected(part.ordinal() <= Part.BANKS.ordinal()));
        step = 0;
        completedCode = null;
        completedScope = null;
        finished = false;
        dirty = false;
        scope = null;
        openingReview.clearDraft();
        review = null;
        status.setText("");
        render();
    }

    @Override public void onPanelShown()
    {
        if (step != 0 || (scope != null && !scope.currentScope())) return;
        CompanyView selected = source.getValue();
        refreshingSources = true;
        try
        {
            source.getItems().setAll(companies.listCompanies());
            if (selected != null) source.getItems().stream().filter(item -> item.id().equals(selected.id()))
                    .findFirst().ifPresent(source::setValue);
        }
        finally
        {
            refreshingSources = false;
        }
    }

    @Override public String title() { return "Company Setup"; }
    @Override public boolean hasUnsavedChanges() { return dirty || busy || openingReview.hasUnsavedChanges(); }

    @Override public Set<AppCommand> commandCapabilities()
    {
        return openingReviewVisible.get() && !openingReview.saveDisabledProperty().get()
                ? Set.of(AppCommand.SAVE_ACTIVE) : Set.of();
    }

    @Override public java.util.Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE
                ? java.util.Optional.of(ApplicationPermission.BOOKKEEPING_WRITE) : java.util.Optional.empty();
    }

    @Override public String commandLabel(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE ? "Save Opening Balance Sign-off" : super.commandLabel(command);
    }

    @Override public void onSave() { openingReview.recordAcceptance(); }
    @Override public String commandResultMessage(AppCommand command) { return openingReview.status(); }
    @Override public void setCommandCapabilitiesChangedListener(Runnable listener) { capabilitiesChanged = listener; }
    @Override public void setCommandResultListener(java.util.function.Consumer<RunCommandResult> listener)
    {
        openingReview.onSaveResult(listener);
    }
}
