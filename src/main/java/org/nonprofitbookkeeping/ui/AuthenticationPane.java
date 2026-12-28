package org.nonprofitbookkeeping.ui;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.AuthenticatedUserSession;
import org.nonprofitbookkeeping.service.AuthenticationService;
import org.nonprofitbookkeeping.service.AuthorizationPolicy;
import org.nonprofitbookkeeping.service.CompanyView;
import org.nonprofitbookkeeping.service.LoginAccountView;
import org.nonprofitbookkeeping.service.SecurityBootstrapStatus;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Explicit account-selection/login surface for the active H2 company. */
final class AuthenticationPane
{
    private final VBox root = new VBox(10);
    private final ComboBox<CompanyView> company = new ComboBox<>();
    private final ComboBox<LoginAccountView> account = new ComboBox<>();
    private final PasswordField password = new PasswordField();
    private final Label roles = new Label();
    private final Label status = new Label();
    private final Label bootstrapMessage = new Label();
    private final Label companySetupHelp = new Label();
    private final Button login = new Button("Login");
    private final Button companySetup = new Button("Company Setup");
    private final Button manageCompanies = new Button("Manage Companies");
    private final Button adopt = new Button("Adopt Existing Matching Accounts");

    private final UiSessionState session;
    private final Supplier<AuthenticationService> authenticationSupplier;
    private final Runnable onLogin;
    private final Consumer<AuthenticatedUserSession> onCompanySetup;
    private final Consumer<AuthenticatedUserSession> onManageCompanies;
    private final CompanySessionController companyController;
    private boolean refreshing;

    private enum Destination { WORKSPACE, SETUP, MANAGEMENT }

    AuthenticationPane(
            UiSessionState session,
            Supplier<AuthenticationService> authenticationSupplier,
            CompanySessionController companyController,
            Runnable onLogin,
            Consumer<AuthenticatedUserSession> onCompanySetup,
            Consumer<AuthenticatedUserSession> onManageCompanies)
    {
        this.session = Objects.requireNonNull(session, "session");
        this.authenticationSupplier = Objects.requireNonNull(authenticationSupplier, "authenticationSupplier");
        this.companyController = Objects.requireNonNull(companyController, "companyController");
        this.onLogin = Objects.requireNonNull(onLogin, "onLogin");
        this.onCompanySetup = Objects.requireNonNull(onCompanySetup, "onCompanySetup");
        this.onManageCompanies = Objects.requireNonNull(onManageCompanies, "onManageCompanies");
        build();
        refresh();
    }

    Node root()
    {
        return root;
    }

    void refresh()
    {
        companySetupHelp.setText("");
        companySetup.setDisable(true);
        manageCompanies.setDisable(true);
        refreshing = true;
        try
        {
            AuthenticationService authentication = authenticationSupplier.get();
            SecurityBootstrapStatus bootstrap = authentication.initializeSecurityIfUnambiguous();
            if (bootstrap.hasConflicts())
            {
                company.getItems().clear();
                account.getItems().clear();
                account.setValue(null);
                login.setDisable(true);
                adopt.setVisible(true);
                adopt.setManaged(true);
                bootstrapMessage.setText("Security setup needs an explicit decision: "
                        + String.join(" ", bootstrap.conflicts()));
                status.setText("No account was changed automatically.");
                return;
            }
            adopt.setVisible(false);
            adopt.setManaged(false);
            String companyCode = session.multiCompany().activeCompanyCode();
            company.getItems().setAll(companyController.listActiveCompanies());
            company.setValue(company.getItems().stream()
                    .filter(item -> item.code().equalsIgnoreCase(companyCode)).findFirst().orElse(null));
            bootstrapMessage.setText("DEFAULT".equalsIgnoreCase(companyCode)
                    ? "Sign in to Default Company (DEFAULT)."
                    : "Sign in to company " + companyCode + ".");
            Long selectedId = account.getValue() == null ? null : account.getValue().userId();
            account.getItems().setAll(authentication.loginAccounts(companyCode));
            var setupAccounts = account.getItems().stream()
                    .filter(item -> AuthorizationPolicy.allows(item.effectiveRoles(), ApplicationPermission.COMPANY_ADMIN))
                    .map(LoginAccountView::username)
                    .toList();
            companySetupHelp.setText(setupAccounts.isEmpty()
                    ? "Company Setup requires a Manager or Administrator. No account listed has that role in this company."
                    : "To create or clone a company, choose a Manager or Administrator account ("
                            + String.join(", ", setupAccounts) + ") and select Company Setup.");
            var restored = account.getItems().stream()
                    .filter(item -> selectedId != null && item.userId() == selectedId)
                    .findFirst().orElseGet(() -> account.getItems().isEmpty() ? null : account.getItems().get(0));
            account.setValue(restored);
            updateAccountState();
            status.setText(account.getItems().isEmpty()
                    ? "No account has an effective reserved role for this company."
                    : "Select an account and log in.");
        }
        catch (RuntimeException ex)
        {
            company.getItems().clear();
            account.getItems().clear();
            account.setValue(null);
            login.setDisable(true);
            companySetup.setDisable(true);
            manageCompanies.setDisable(true);
            status.setText("Could not prepare login: " + UiErrors.safeMessage(ex));
        }
        finally
        {
            refreshing = false;
        }
    }

    private void build()
    {
        root.getStyleClass().add("sign-in-card");
        root.setPadding(new Insets(24));
        root.setMaxWidth(680);
        root.setMaxHeight(VBox.USE_PREF_SIZE);
        Label title = new Label("Sign in");
        title.getStyleClass().add("panel-title");
        account.setTooltip(new javafx.scene.control.Tooltip("Choose an account for this company; leave Password blank if none is set."));
        bootstrapMessage.setWrapText(true);
        bootstrapMessage.setId("authenticationCompanyMessage");
        companySetupHelp.setId("authenticationCompanySetupHelp");
        companySetupHelp.setWrapText(true);
        companySetupHelp.managedProperty().bind(companySetupHelp.textProperty().isNotEmpty());
        roles.setWrapText(true);
        status.setWrapText(true);

        account.setId("authenticationAccountSelector");
        company.setId("authenticationCompanySelector");
        company.setMaxWidth(Double.MAX_VALUE);
        company.valueProperty().addListener((observable, previous, current) -> selectCompany(current));
        account.setMaxWidth(Double.MAX_VALUE);
        account.valueProperty().addListener((observable, previous, current) -> updateAccountState());
        password.setId("authenticationPassword");
        password.setPromptText("Password");
        password.setMaxWidth(Double.MAX_VALUE);
        login.setId("authenticationLoginButton");
        login.getStyleClass().add("primary-action");
        login.setOnAction(event -> login(Destination.WORKSPACE));
        companySetup.setId("authenticationCompanySetupButton");
        companySetup.setOnAction(event -> login(Destination.SETUP));
        manageCompanies.setId("authenticationManageCompaniesButton");
        manageCompanies.setTooltip(new javafx.scene.control.Tooltip(
                "Sign in as an Administrator to deactivate, reactivate, or review deletion of companies."));
        manageCompanies.setOnAction(event -> login(Destination.MANAGEMENT));
        adopt.setId("authenticationAdoptExistingButton");
        adopt.setOnAction(event -> adoptExisting());

        GridPane form = new GridPane();
        form.setHgap(10);
        form.setVgap(10);
        form.addRow(0, new Label("Company"), company);
        form.addRow(1, new Label("Account"), account);
        form.addRow(2, new Label("Password"), password);
        form.addRow(3, new Label("Effective roles"), roles);
        GridPane.setHgrow(company, Priority.ALWAYS);
        GridPane.setHgrow(account, Priority.ALWAYS);
        GridPane.setHgrow(password, Priority.ALWAYS);

        root.getChildren().setAll(
                title,
                bootstrapMessage,
                companySetupHelp,
                form,
                new FlowPane(8, 6, login, companySetup, manageCompanies, adopt),
                status);
    }

    private void updateAccountState()
    {
        LoginAccountView selected = account.getValue();
        boolean configured = selected != null && selected.passwordConfigured();
        password.clear();
        password.setDisable(!configured);
        password.setPromptText(configured ? "Password required" : "No password configured");
        roles.setText(selected == null ? "" : selected.effectiveRoles().toString());
        login.setDisable(selected == null);
        companySetup.setDisable(selected == null || !AuthorizationPolicy.allows(
                selected.effectiveRoles(), ApplicationPermission.COMPANY_ADMIN));
        manageCompanies.setDisable(selected == null || !AuthorizationPolicy.allows(
                selected.effectiveRoles(), ApplicationPermission.COMPANY_LIFECYCLE));
    }

    private void selectCompany(CompanyView selection)
    {
        if (refreshing || selection == null || session.isAuthenticated()) return;
        var result = companyController.select(selection.code());
        refresh();
        if (!result.selected()) status.setText(result.message());
    }

    private void login(Destination destination)
    {
        LoginAccountView selected = account.getValue();
        if (selected == null)
        {
            status.setText("Choose an account first.");
            return;
        }
        char[] attemptedPassword = password.getText().toCharArray();
        try
        {
            AuthenticatedUserSession authenticated = authenticationSupplier.get().authenticate(
                    session.multiCompany().activeCompanyCode(),
                    selected.userId(),
                    attemptedPassword);
            password.clear();
            status.setText("Logged in as " + selected.username() + ".");
            if (destination == Destination.SETUP)
            {
                if (!AuthorizationPolicy.allows(authenticated.effectiveRoles(), ApplicationPermission.COMPANY_ADMIN))
                {
                    status.setText("Choose a Manager or Administrator to open Company Setup.");
                    return;
                }
                onCompanySetup.accept(authenticated);
            }
            else if (destination == Destination.MANAGEMENT)
            {
                if (!AuthorizationPolicy.allows(authenticated.effectiveRoles(), ApplicationPermission.COMPANY_LIFECYCLE))
                {
                    status.setText("Choose an Administrator to open Manage Companies.");
                    return;
                }
                onManageCompanies.accept(authenticated);
            }
            else
            {
                session.setAuthenticatedUser(authenticated);
                onLogin.run();
            }
        }
        catch (RuntimeException ex)
        {
            password.clear();
            status.setText(UiErrors.safeMessage(ex));
        }
        finally
        {
            Arrays.fill(attemptedPassword, '\0');
        }
    }

    private void adoptExisting()
    {
        SecurityBootstrapStatus current = authenticationSupplier.get().bootstrapStatus();
        if (!current.hasConflicts())
        {
            refresh();
            return;
        }
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.setTitle("Adopt existing accounts");
        confirmation.setHeaderText("Use the existing matching account records as the reserved security accounts?");
        confirmation.setContentText(
                String.join("\n", current.conflicts())
                        + "\n\nStable user IDs and assignment history will be preserved. No password will be created.");
        if (root.getScene() != null && root.getScene().getWindow() != null)
        {
            confirmation.initOwner(root.getScene().getWindow());
        }
        if (confirmation.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK)
        {
            status.setText("Existing accounts were not changed.");
            return;
        }
        try
        {
            authenticationSupplier.get().adoptExistingReservedAccounts();
            refresh();
            status.setText("Existing matching accounts adopted; all reserved accounts remain passwordless by default.");
        }
        catch (RuntimeException ex)
        {
            status.setText("Could not adopt existing accounts: " + UiErrors.safeMessage(ex));
        }
    }
}
