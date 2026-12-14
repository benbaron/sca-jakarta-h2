package org.nonprofitbookkeeping.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.FileChooser;
import org.nonprofitbookkeeping.service.AuthenticatedUserSession;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.AuthorizationPolicy;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;

/**
 * Production authentication gate around the existing workspace shell.
 * Database selection/recovery remains available before login; protected
 * workspace content is mounted only while an authenticated session exists.
 */
public final class AuthenticatedWorkspaceRoot extends BorderPane
{
    private final UiSessionState sessionState = MainWindow.sharedSessionState();
    private final ProductionWorkspaceWindow workspaceWindow;
    private final AuthenticationPane authenticationPane;
    private final Label sessionLabel = new Label();
    private final Label loginStatus = new Label();
    private CompanySetupWizard companySetup;
    private CompanyManagementPanel companyManagement;
    private boolean showingCompanySetup;

    public AuthenticatedWorkspaceRoot()
    {
        this(UserAppStateStore.create(), UiServiceRegistry::prepareDatabaseConnection);
    }

    AuthenticatedWorkspaceRoot(
            AppStateStore stateStore,
            DatabaseSessionController.Connector connector)
    {
        workspaceWindow = new ProductionWorkspaceWindow(
                Objects.requireNonNull(stateStore, "stateStore"),
                Objects.requireNonNull(connector, "connector"));
        authenticationPane = new AuthenticationPane(
                sessionState,
                UiServiceRegistry::authentication,
                workspaceWindow.companySessionController(),
                this::showAuthenticatedWorkspace,
                this::startCompanySetup,
                this::startCompanyManagement);
        WorkspaceTextContrastEnforcer.install(this);
        getStyleClass().add("production-workspace");
        applyTheme(sessionState.preferences());
        sessionState.onPreferencesChanged(this::applyTheme);
        sessionState.onAuthenticationChanged(ignored -> refreshPresentation());
        sessionState.onDatabaseSelectionChanged(ignored ->
        {
            if (!sessionState.isAuthenticated())
            {
                authenticationPane.refresh();
            }
        });
        refreshPresentation();
    }

    private void applyTheme(org.nonprofitbookkeeping.model.AppPreferencesState preferences)
    {
        var preference = preferences.themePreference();
        getStyleClass().removeAll("theme-light", "theme-dark", "theme-system", "theme-atlantafx");
        boolean dark = AtlantaFxThemeManager.isDark(preference);
        getStyleClass().add(dark ? "theme-dark" : "theme-light");
        getStyleClass().add(preference == org.nonprofitbookkeeping.model.UiThemePreference.SYSTEM_DEFAULT
                ? "theme-system" : "theme-atlantafx");
        WorkspaceTextContrastEnforcer.apply(this, dark);
    }

    ProductionWorkspaceWindow workspaceWindow()
    {
        return workspaceWindow;
    }

    public AppPanel.RunCommandResult executeCommand(AppCommand command)
    {
        if (!sessionState.isAuthenticated())
        {
            return new AppPanel.RunCommandResult(false, "Log in before using workspace commands.");
        }
        recordUserActivity();
        if (companyManagement != null)
            return new AppPanel.RunCommandResult(false, "Use the commands in Manage Companies.");
        if (showingCompanySetup) return companySetup.executeCommand(command);
        return workspaceWindow.executeCommand(command);
    }

    public void recordUserActivity()
    {
        if (sessionState.isAuthenticated())
        {
            sessionState.touchAuthenticatedActivity(Instant.now());
        }
    }

    public void enforceInactivityTimeout()
    {
        sessionState.authenticatedUser().ifPresent(current ->
        {
            try
            {
                if (UiServiceRegistry.authentication().hasTimedOut(current, Instant.now()))
                {
                    UiServiceRegistry.authentication().recordTimeout(current);
                    sessionState.clearAuthenticatedUser();
                    loginStatus.setText("Session ended because the configured inactivity timeout elapsed.");
                }
            }
            catch (RuntimeException ex)
            {
                loginStatus.setText("Could not evaluate inactivity timeout: " + UiErrors.safeMessage(ex));
            }
        });
    }

    public void logout()
    {
        logout("Explicit logout.");
    }

    public void shutdown()
    {
        logout("Application exit.");
    }

    private void logout(String reason)
    {
        sessionState.authenticatedUser().ifPresent(current ->
        {
            try
            {
                UiServiceRegistry.authentication().logout(current, reason);
            }
            catch (RuntimeException ex)
            {
                System.err.println("[NPBK] Could not record logout event: " + ex.getMessage());
            }
        });
        sessionState.clearAuthenticatedUser();
    }

    private void refreshPresentation()
    {
        if (sessionState.isAuthenticated())
        {
            showAuthenticatedWorkspace();
        }
        else
        {
            clearCompanySetup();
            if (companyManagement != null) companyManagement.close();
            companyManagement = null;
            showLogin();
        }
    }

    private void startCompanySetup(AuthenticatedUserSession session)
    {
        companySetup = new CompanySetupWizard(workspaceWindow.companySessionController(),
                this::showSetupEditorWorkspace, this::returnToCompanySetup, this::finishCompanySetup, this::logout);
        showingCompanySetup = true;
        sessionState.setAuthenticatedUser(session);
        companySetup.onPanelShown();
    }

    private void startCompanyManagement(AuthenticatedUserSession session)
    {
        if (!AuthorizationPolicy.allows(session.effectiveRoles(), ApplicationPermission.COMPANY_LIFECYCLE))
        {
            throw new IllegalStateException("Manage Companies requires an Administrator.");
        }
        companyManagement = new CompanyManagementPanel(workspaceWindow.companySessionController(), session.companyCode());
        try
        {
            sessionState.setAuthenticatedUser(session);
            companyManagement.onShown();
        }
        catch (RuntimeException ex)
        {
            logout("Could not open Manage Companies.");
            throw ex;
        }
    }

    private void showSetupEditorWorkspace()
    {
        showingCompanySetup = false;
        showAuthenticatedWorkspace();
    }

    private void returnToCompanySetup()
    {
        if (companySetup == null || !sessionState.isAuthenticated()) return;
        showingCompanySetup = true;
        showAuthenticatedWorkspace();
    }

    private void finishCompanySetup()
    {
        clearCompanySetup();
        workspaceWindow.openPanel(AppPanelId.DASHBOARD);
        showAuthenticatedWorkspace();
    }

    private void clearCompanySetup()
    {
        if (companySetup != null)
        {
            companySetup.close();
            workspaceWindow.clearCompanySetupReturns();
        }
        companySetup = null;
        showingCompanySetup = false;
    }

    private void showAuthenticatedWorkspace()
    {
        AuthenticatedUserSession session = sessionState.authenticatedUser().orElse(null);
        if (session == null)
        {
            showLogin();
            return;
        }
        if (companyManagement != null
                && !AuthorizationPolicy.allows(session.effectiveRoles(), ApplicationPermission.COMPANY_LIFECYCLE))
        {
            logout("Administrator access for Manage Companies ended.");
            return;
        }
        sessionLabel.setText("Signed in: " + session.username() + " — "
                + session.companyCode() + " — " + session.effectiveRoles());
        Button logout = new Button(companyManagement == null ? "Logout" : "Return to Sign In");
        logout.setId("authenticationLogoutButton");
        logout.setOnAction(event -> logout());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox sessionBar = new HBox(8, sessionLabel, spacer, logout);
        sessionBar.setPadding(new Insets(4, 10, 4, 10));
        sessionBar.getStyleClass().add("status-bar");
        setTop(sessionBar);
        if (companyManagement != null) setCenter(companyManagement.root());
        else setCenter(showingCompanySetup ? companySetup.root() : workspaceWindow);
    }

    private void showLogin()
    {
        authenticationPane.refresh();
        setTop(buildDatabaseBar());
        BorderPane loginRegion = new BorderPane(authenticationPane.root());
        loginRegion.setBottom(loginStatus);
        BorderPane.setMargin(loginStatus, new Insets(6, 12, 12, 12));
        setCenter(loginRegion);
    }

    private HBox buildDatabaseBar()
    {
        Label database = new Label("Database: " + sessionState.databaseSelection().activeDatabasePath());
        Button select = new Button("Select Database…");
        select.setId("authenticationSelectDatabase");
        select.setOnAction(event -> selectDatabase());
        Button create = new Button("Create Database…");
        create.setId("authenticationCreateDatabase");
        create.setOnAction(event -> createDatabase());
        Button retry = new Button("Retry Current Database");
        retry.setId("authenticationRetryDatabase");
        retry.setOnAction(event -> connectDatabase(workspaceWindow.activeDatabasePathForTests()));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox bar = new HBox(8, database, spacer, select, create, retry);
        bar.setPadding(new Insets(8));
        bar.getStyleClass().add("top-chrome");
        return bar;
    }

    private void selectDatabase()
    {
        if (getScene() == null || getScene().getWindow() == null)
        {
            loginStatus.setText("Database selection is unavailable until the application window is ready.");
            return;
        }
        FileChooser chooser = databaseFileChooser("Select Database File");
        File selected = chooser.showOpenDialog(getScene().getWindow());
        if (selected != null)
        {
            connectDatabase(selected.toPath());
        }
    }

    private void createDatabase()
    {
        if (getScene() == null || getScene().getWindow() == null)
        {
            loginStatus.setText("Database creation is unavailable until the application window is ready.");
            return;
        }
        FileChooser chooser = databaseFileChooser("Create New Database");
        chooser.setInitialFileName("sca-ledger.mv.db");
        File selected = chooser.showSaveDialog(getScene().getWindow());
        if (selected == null)
        {
            return;
        }
        Path target = ProductionWorkspaceWindow.normalizeNewDatabasePath(selected.toPath());
        if (Files.exists(target))
        {
            loginStatus.setText("Database was not created because a file already exists at "
                    + target.toAbsolutePath() + ".");
            return;
        }
        connectDatabase(target);
    }

    private void connectDatabase(Path databaseFile)
    {
        try
        {
            workspaceWindow.connectDatabaseForTests(databaseFile);
            authenticationPane.refresh();
            loginStatus.setText("Database ready: "
                    + sessionState.databaseSelection().activeDatabasePath() + ". Choose an account to log in.");
        }
        catch (RuntimeException ex)
        {
            loginStatus.setText("Database connection failed: " + UiErrors.safeMessage(ex));
        }
    }

    private static FileChooser databaseFileChooser(String title)
    {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("H2 Database Files", "*.mv.db", "*.db"));
        return chooser;
    }
}
