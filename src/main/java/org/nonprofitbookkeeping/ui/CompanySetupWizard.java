package org.nonprofitbookkeeping.ui;

import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.interchange.sclx.CompanyCloneService;
import org.nonprofitbookkeeping.interchange.sclx.CompanyCloneService.Part;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.CompanyAdminService;
import org.nonprofitbookkeeping.service.CompanyCommand;
import org.nonprofitbookkeeping.service.CompanyView;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;

/** Inline company setup within Administration. Leaving its steps retains the draft. */
final class CompanySetupWizard implements AppPanel
{
    private static final String PERMISSION_MESSAGE =
            "A Manager or Administrator must review a clone or create a company.";

    private final CompanySessionController companies;
    private final VBox content = new VBox(10);
    private final ScrollPane root = new ScrollPane(content);
    private final VBox page = new VBox(8);
    private final Label stepTitle = new Label();
    private final Label status = new Label();
    private final SimpleBooleanProperty reviewBlocked = new SimpleBooleanProperty();
    private final ComboBox<String> mode = new ComboBox<>();
    private final ComboBox<CompanyView> source = new ComboBox<>();
    private final TextField code = new TextField();
    private final TextField name = new TextField();
    private final TextField legalName = new TextField();
    private final TextField fiscalMonth = new TextField("1");
    private final TextField fiscalDay = new TextField("1");
    private final TextField currency = new TextField("USD");
    private final EnumMap<Part, CheckBox> choices = new EnumMap<>(Part.class);
    private final Button back = new Button("Back");
    private final Button next = new Button("Next");
    private final Button finish = new Button("Create company");
    private final Button restart = new Button("Start over");
    private int step;
    private boolean busy;
    private boolean dirty;
    private boolean refreshingSources;
    private CompanyCommand profile;
    private String completedCode;
    private CompanyCloneService.Review review;
    private CoaJsonReviewPane.Scope scope;

    CompanySetupWizard(CompanySessionController companies)
    {
        this.companies = companies;
        root.setId("companySetupWizard");
        root.setFitToWidth(true);
        root.setMinSize(0, 0);
        content.setPadding(new Insets(12));
        stepTitle.getStyleClass().add("panel-title");
        status.setWrapText(true);
        status.setId("companySetupStatus");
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
        back.setId("companySetupBack");
        back.setOnAction(event -> { step = step == 3 && !cloning() ? 1 : step - 1; review = null; render(); });
        next.setId("companySetupNext");
        next.setOnAction(event -> advance());
        finish.setId("companySetupFinish");
        finish.setOnAction(event -> finish());
        restart.setOnAction(event -> restart());
        var denied = UiPermissionGate.deniedProperty(ApplicationPermission.COMPANY_ADMIN);
        finish.disableProperty().bind(denied.or(reviewBlocked));
        Label permissionMessage = label(PERMISSION_MESSAGE);
        permissionMessage.setId("companySetupPermissionMessage");
        permissionMessage.visibleProperty().bind(denied);
        permissionMessage.managedProperty().bind(permissionMessage.visibleProperty());
        content.getChildren().addAll(stepTitle, page, new FlowPane(8, 6, back, next, finish, restart),
                permissionMessage, status);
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
        page.getChildren().clear();
        switch (step)
        {
            case 0 ->
            {
                stepTitle.setText("1. Choose how to start");
                page.getChildren().add(mode);
                if (cloning()) page.getChildren().addAll(label("Source company"), source);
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
                page.getChildren().add(fields);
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
                else page.getChildren().add(label("Create an empty company and open the setup checklist."));
            }
            default ->
            {
                stepTitle.setText("Company created");
                Button use = new Button("Select " + completedCode);
                use.setOnAction(event ->
                {
                    var result = companies.select(completedCode);
                    status.setText(result.message());
                    if (result.selected())
                    {
                        DrillThroughCoordinator.openPanelWithContext(AppPanelId.SETTINGS,
                                "company-setup:" + completedCode);
                    }
                });
                page.getChildren().addAll(label("Select the new company before adding or reviewing its setup records."), use,
                        setupLink("Chart of Accounts", AppPanelId.CHART_OF_ACCOUNTS),
                        setupLink("Funds", AppPanelId.FUNDS), setupLink("Payees / Counterparties", AppPanelId.COUNTERPARTIES),
                        setupLink("Merchants", AppPanelId.MERCHANTS), setupLink("Banking", AppPanelId.BANKING),
                        setupLink("Events / Activities", AppPanelId.ACTIVITIES),
                        setupLink("Budget Categories", AppPanelId.BUDGET_CATEGORIES));
            }
        }
        show(back, !done && step > 0);
        show(next, step < 3);
        show(finish, step == 3);
        show(restart, step > 0 || dirty);
        finish.setText(cloning() ? "Clone company" : "Create company");
        reviewBlocked.set(review != null && review.preview().hasBlockingErrors());
        root.setVvalue(0);
    }

    private Button setupLink(String title, AppPanelId destination)
    {
        Button link = new Button(title);
        link.setOnAction(event ->
        {
            if (!completedCode.equalsIgnoreCase(CoaJsonReviewPane.Scope.current().company()))
            {
                status.setText("Select " + completedCode + " before opening setup.");
                return;
            }
            DrillThroughCoordinator.openPanelWithContext(destination, "");
        });
        return link;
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

    private void finish()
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
        step = 4;
        dirty = false;
        review = null;
        status.setText("Saved " + company + ".");
        render();
    }

    private void restart()
    {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Start a new setup wizard? Unsaved setup choices will be cleared.");
        if (dirty && confirm.showAndWait().filter(ButtonType.OK::equals).isEmpty()) return;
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
        dirty = false;
        scope = null;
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

    private static Label label(String text)
    {
        Label label = new Label(text);
        label.setWrapText(true);
        return label;
    }

    private static void show(Button button, boolean visible)
    {
        button.setVisible(visible);
        button.setManaged(visible);
    }

    @Override public Node root() { return root; }
    @Override public String title() { return "Company Setup"; }
    @Override public boolean hasUnsavedChanges() { return dirty || busy; }
}
