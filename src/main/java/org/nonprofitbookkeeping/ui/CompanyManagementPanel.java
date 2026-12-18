package org.nonprofitbookkeeping.ui;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.ChartDeletionPreview;
import org.nonprofitbookkeeping.service.CompanyView;

import java.util.function.Function;

/** Administrator workspace for company status and deletion, entered through sign-in. */
final class CompanyManagementPanel
{
    private final BorderPane root = new BorderPane();
    private final BorderPane body = new BorderPane();
    private final TableView<CompanyView> companies = new TableView<>();
    private final Button changeActive = new Button();
    private final Button delete = new Button("Delete Company…");
    private final Label status = new Label();
    private final ErrorAction deletionRemedy = new ErrorAction("companyManagementReviewDeletion");
    private final CompanySessionController controller;
    private final String signInCompany;

    CompanyManagementPanel(CompanySessionController controller, String signInCompany)
    {
        this.controller = controller;
        this.signInCompany = signInCompany;
        root.setId("companyManagement");
        root.setPadding(new Insets(8));
        var title = new Label("Manage Companies");
        title.getStyleClass().add("panel-title");
        status.setId("companyManagementStatus");
        status.setWrapText(true);

        companies.setId("companyManagementTable");
        companies.setPlaceholder(new Label("No companies in this database."));
        addColumn("code", "Code", CompanyView::code, 150);
        addColumn("name", "Display Name", CompanyView::displayName, 260);
        addColumn("active", "Active", company -> company.active() ? "Yes" : "No", 95);
        addColumn("fiscal", "Fiscal Start", company -> company.fiscalYearStartMonth() + "/" + company.fiscalYearStartDay(), 110);
        addColumn("currency", "Currency", CompanyView::defaultCurrency, 100);
        addColumn("branch", "Branch Type", CompanyView::branchType, 140);
        addColumn("parent", "Parent Organization", CompanyView::parentOrganization, 170);
        companies.getSelectionModel().selectedItemProperty().addListener((observable, previous, selected) ->
        {
            updateActions();
            setFeedback(selectionHelp(selected), false);
        });

        changeActive.setId("companyManagementChangeActive");
        changeActive.setOnAction(event -> changeActive());
        delete.setId("companyManagementDelete");
        delete.setOnAction(event -> deleteCompany());
        var reload = new Button("Refresh");
        reload.setOnAction(event -> refresh());
        var rowActions = RowActions.install(companies,
                company -> java.util.List.of(RowActions.copy("Copy Company Code", company.code())));
        var commands = new FlowPane(8, 6, changeActive, delete, reload, rowActions);
        root.setTop(new VBox(6, title, commands, status, deletionRemedy));
        body.setCenter(companies);
        root.setCenter(body);
    }

    void onShown()
    {
        PanelViewport.prepare(root);
        CompanyTableStateBinder.bindCompanyManagement(companies, signInCompany);
        refresh();
    }

    Parent root()
    {
        return root;
    }

    void close()
    {
        CompanyTableStateBinder.cancelPendingSave(companies);
    }

    void refresh()
    {
        if (body.getCenter() != companies) body.setCenter(companies);
        CompanyView selected = companies.getSelectionModel().getSelectedItem();
        try
        {
            load(selected == null ? null : selected.id());
            setFeedback(selectionHelp(companies.getSelectionModel().getSelectedItem()), false);
        }
        catch (RuntimeException ex)
        {
            setFeedback("Could not load companies. " + UiErrors.safeMessage(ex), true);
        }
    }

    private void load(Long selectedId)
    {
        companies.getItems().setAll(controller.listCompanies());
        if (selectedId != null)
        {
            companies.getItems().stream().filter(company -> company.id().equals(selectedId)).findFirst()
                    .ifPresent(companies.getSelectionModel()::select);
        }
        updateActions();
    }

    private void addColumn(String key, String header, Function<CompanyView, String> value, double width)
    {
        var column = new TableColumn<CompanyView, String>(header);
        column.setUserData(key);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setPrefWidth(width);
        companies.getColumns().add(column);
    }

    private boolean isSignInCompany(CompanyView company)
    {
        return company != null && company.code().equalsIgnoreCase(signInCompany);
    }

    private String selectionHelp(CompanyView company)
    {
        if (company == null) return "Select a company to change its status or review deletion.";
        if (isSignInCompany(company))
        {
            return "Return to sign-in and choose another active company to manage " + company.code() + ".";
        }
        return "Inactive companies stay in this list and retain their records.";
    }

    private void updateActions()
    {
        CompanyView selected = companies.getSelectionModel().getSelectedItem();
        boolean unavailable = body.getCenter() != companies || selected == null || isSignInCompany(selected);
        changeActive.setText(selected != null && !selected.active() ? "Reactivate Company" : "Deactivate Company");
        changeActive.setDisable(unavailable || !UiPermissionGate.allows(ApplicationPermission.COMPANY_LIFECYCLE));
        delete.setDisable(unavailable || !UiPermissionGate.allows(ApplicationPermission.COMPANY_DELETE));
    }

    private void changeActive()
    {
        CompanyView selected = companies.getSelectionModel().getSelectedItem();
        if (selected == null || changeActive.isDisabled()) return;
        try
        {
            CompanyView updated = controller.setCompanyActive(selected, !selected.active());
            load(updated.id());
            setFeedback((updated.active() ? "Reactivated " : "Deactivated ") + updated.code() + ".", false);
        }
        catch (RuntimeException ex)
        {
            setFeedback("Could not change Active for " + selected.code() + ". " + UiErrors.safeMessage(ex), true);
        }
    }

    private void deleteCompany()
    {
        CompanyView selected = companies.getSelectionModel().getSelectedItem();
        if (selected == null || delete.isDisabled()) return;
        try
        {
            var scope = CoaJsonReviewPane.Scope.current();
            var review = controller.reviewDeletion(selected.id());
            if (!review.blockers().isEmpty())
            {
                setFeedback("Cannot delete " + selected.code() + ". " + String.join(" ", review.blockers()), true);
                if (review.deactivationRequired())
                    deletionRemedy.offer("Deactivate Company", this::changeActive);
                else
                    deletionRemedy.offer("Review protected records", () -> showProtectedRecords(review));
                return;
            }

            var target = review.company();
            String effects = "This permanently deletes the company profile, company access assignments and workspace preferences.";
            if (!review.charts().isEmpty() || review.setupMappings() > 0)
            {
                long accounts = review.charts().stream().mapToLong(ChartDeletionPreview::accounts).sum();
                effects += "\n\nCompany setup to remove\nCharts of accounts: %d\nAccount definitions: %d\nImport mappings: %d"
                        .formatted(review.charts().size(), accounts, review.setupMappings());
            }
            effects += "\n\nThe audit trail for this company is retained.";
            var confirm = new ButtonType("Delete Company", ButtonData.OK_DONE);
            var dialog = new Alert(Alert.AlertType.CONFIRMATION, effects, ButtonType.CANCEL, confirm);
            dialog.setTitle("Delete Company");
            dialog.setHeaderText("Delete " + target.code() + " — " + target.displayName() + "?");
            if (root.getScene() != null) dialog.initOwner(root.getScene().getWindow());
            ((Button) dialog.getDialogPane().lookupButton(confirm)).setDefaultButton(false);
            ((Button) dialog.getDialogPane().lookupButton(ButtonType.CANCEL)).setDefaultButton(true);
            if (dialog.showAndWait().filter(confirm::equals).isEmpty())
            {
                setFeedback("Deletion cancelled for " + target.code() + ".", false);
                return;
            }
            if (!scope.currentScope() || !UiPermissionGate.allows(ApplicationPermission.COMPANY_DELETE))
            {
                setFeedback("The database or company access changed. Sign in and review deletion again.", true);
                return;
            }
            controller.delete(review);
            companies.getSelectionModel().clearSelection();
            load(null);
            setFeedback("Deleted company " + target.code() + ".", false);
        }
        catch (RuntimeException ex)
        {
            setFeedback("Could not delete " + selected.code() + ". " + UiErrors.safeMessage(ex), true);
        }
    }

    private void showProtectedRecords(org.nonprofitbookkeeping.service.CompanyAdminService.DeletionReview review)
    {
        Button back = new Button("Back to companies");
        back.setOnAction(event -> {
            body.setCenter(companies);
            updateActions();
        });
        VBox details = new VBox(8, back, Wizard.label(review.company().displayName() + " — " + review.company().code()),
                Wizard.label("These records protect the company from deletion."));
        review.blockers().forEach(blocker -> details.getChildren().add(Wizard.label(blocker)));
        review.charts().forEach(chart -> details.getChildren().add(Wizard.label(
                chart.name() + " / " + chart.version() + " — " + chart.accounts() + " accounts")));
        details.getChildren().add(Wizard.label("To review business records in their editors, sign in to this company with the appropriate access."));
        body.setCenter(PanelViewport.section(details));
        deletionRemedy.clear();
        updateActions();
    }

    private void setFeedback(String message, boolean error)
    {
        deletionRemedy.clear();
        status.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, error);
        status.setText(message);
    }
}
