package org.nonprofitbookkeeping.ui;

import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.ui.OpeningBalancesReview.Area;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Hosts one reusable workspace tab per panel type. */
public class PanelHost extends TabPane
{
    private final PanelFactory panelFactory;
    private record WizardVisit(Tab origin, DrillThroughCoordinator.WizardReturn action) {}

    private final Map<AppPanelId, Button> wizardReturns = new EnumMap<>(AppPanelId.class);
    private final Map<AppPanelId, OpeningChecks> openingChecks = new EnumMap<>(AppPanelId.class);
    private final Map<AppPanelId, SetupDataActions> setupImports = new EnumMap<>(AppPanelId.class);
    private final Map<AppPanelId, AppPanel> panels = new EnumMap<>(AppPanelId.class);
    private final Map<AppPanelId, Tab> tabs = new EnumMap<>(AppPanelId.class);
    private AppPanelId activeId;
    private Runnable commandCapabilitiesChangedListener = () -> { };
    private java.util.function.Consumer<AppPanel.RunCommandResult> commandResultListener = ignored -> { };

    public PanelHost()
    {
        this(new PanelFactory());
    }

    PanelHost(PanelFactory panelFactory)
    {
        this.panelFactory = Objects.requireNonNull(panelFactory, "panelFactory");
        setId("productionPanelHost");
        setTabClosingPolicy(TabClosingPolicy.SELECTED_TAB);
        getTabs().addListener((javafx.collections.ListChangeListener<Tab>) change ->
        {
            while (change.next())
            {
                for (Tab removed : change.getRemoved())
                {
                    if (removed.getProperties().get(AppPanel.class) instanceof AppPanel panel)
                    {
                        panel.onPanelClosed();
                    }
                }
            }
        });
        sceneProperty().addListener((observable, previous, current) ->
        {
            if (previous != null && current == null) panels.values().forEach(AppPanel::onPanelClosed);
        });
        getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) ->
        {
            activeId = newTab == null ? null : panelIdFor(newTab);
            var returnButton = activeId == null ? null : wizardReturns.get(activeId);
            if (returnButton != null) updateWizardReturn(returnButton);
            AppPanel panel = activeId == null ? null : panels.get(activeId);
            if (panel != null)
            {
                AppPanelId origin = oldTab == null ? null : panelIdFor(oldTab);
                AppPanel previous = origin == null ? null : panels.get(origin);
                String originTitle = previous != null ? previous.title() : oldTab == null ? "" : oldTab.getText();
                panel.onPanelShownFrom(origin, originTitle);
            }
            commandCapabilitiesChangedListener.run();
        });
    }

    public static EnumSet<AppPanelId> supportedPanelIds()
    {
        return EnumSet.allOf(AppPanelId.class);
    }

    /**
     * Maps retired P03 destinations to the one canonical Journal workspace.
     */
    static AppPanelId canonicalPanelId(AppPanelId id)
    {
        return AppPanelId.canonical(id);
    }

    public void show(AppPanelId requestedId)
    {
        AppPanelId id = canonicalPanelId(Objects.requireNonNull(requestedId, "requestedId"));
        Tab previouslySelected = getSelectionModel().getSelectedItem();
        Tab tab = tabs.computeIfAbsent(id, this::createTab);
        if (!getTabs().contains(tab))
        {
            getTabs().add(tab);
        }
        getSelectionModel().select(tab);
        activeId = id;
        AppPanel panel = panels.get(id);
        var request = DrillThroughCoordinator.consumeWizardReturn(id);
        var returnButton = wizardReturns.get(id);
        if (returnButton != null)
        {
            if (request != null) returnButton.setUserData(new WizardVisit(previouslySelected, request));
            updateWizardReturn(returnButton);
        }
        if (panel instanceof EventsWorkspacePanel events) events.showDestination(requestedId);
        if (panel instanceof BankingWorkspacePanel banking) banking.showLegacyDestination(requestedId);
        if (requestedId == AppPanelId.OPENING_CONVERSION && panel instanceof AdministrationPanel administration)
        {
            administration.openOpeningBalances();
        }
        OpeningChecks checks = openingChecks.get(id);
        if (checks != null)
        {
            LocalDate cutover = request == null ? null : request.cutover();
            if (cutover == null) checks.edit();
            else checks.review(cutover);
        }
        if (panel != null && previouslySelected == tab)
        {
            panel.onPanelShown();
        }
        ImportAddSuggestion suggestion = DrillThroughCoordinator.consumeImportAdd(id);
        if (panel != null && suggestion != null)
        {
            panel.onImportAddSuggestion(suggestion);
        }
        commandCapabilitiesChangedListener.run();
    }

    public void showReplacement(AppPanelId requestedId, AppPanel replacement)
    {
        AppPanelId id = canonicalPanelId(Objects.requireNonNull(requestedId, "requestedId"));
        Objects.requireNonNull(replacement, "replacement");
        Tab previous = tabs.remove(id);
        if (previous != null)
        {
            getTabs().remove(previous);
        }
        wizardReturns.remove(id);
        openingChecks.remove(id);
        setupImports.remove(id);
        panels.remove(id);
        panels.put(id, replacement);
        Tab tab = createTab(id, replacement);
        tabs.put(id, tab);
        getTabs().add(tab);
        getSelectionModel().select(tab);
        activeId = id;
        commandCapabilitiesChangedListener.run();
    }

    public void reset()
    {
        getTabs().clear();
        tabs.clear();
        panels.clear();
        wizardReturns.clear();
        openingChecks.clear();
        setupImports.clear();
        activeId = null;
        commandCapabilitiesChangedListener.run();
    }

    void hide(AppPanelId id)
    {
        Tab tab = tabs.get(canonicalPanelId(id));
        if (tab != null) getTabs().remove(tab);
    }

    /**
     * Recreates every open panel from the current panel factory while preserving
     * the open destinations and active tab. Database-bound panels use this after
     * an atomic database swap so they cannot keep stale service references.
     */
    public void refreshOpenPanels()
    {
        List<AppPanelId> openIds = tabs.keySet().stream().filter(this::isOpen).toList();
        AppPanelId previouslyActive = activeId;

        getTabs().clear();
        tabs.clear();
        panels.clear();
        wizardReturns.clear();
        openingChecks.clear();
        setupImports.clear();
        activeId = null;

        for (AppPanelId id : openIds)
        {
            show(id);
        }

        if (previouslyActive != null && tabs.containsKey(previouslyActive))
        {
            getSelectionModel().select(tabs.get(previouslyActive));
            activeId = previouslyActive;
        }
    }

    /**
     * Returns dirty closable panel titles.
     */
    public List<String> dirtyClosablePanelTitles()
    {
        return tabs.entrySet().stream()
                .filter(entry -> entry.getValue().isClosable())
                .map(Map.Entry::getKey)
                .map(panels::get)
                .filter(Objects::nonNull)
                .filter(AppPanel::hasUnsavedChanges)
                .map(AppPanel::title)
                .toList();
    }

    /** Returns every open panel that currently owns unsaved edits. */
    public List<String> dirtyPanelTitles()
    {
        return panels.values().stream()
                .filter(AppPanel::hasUnsavedChanges)
                .map(AppPanel::title)
                .distinct()
                .toList();
    }

    public int closeAllClosableTabs()
    {
        List<AppPanelId> closableIds = tabs.entrySet().stream()
                .filter(entry -> entry.getValue().isClosable())
                .map(Map.Entry::getKey)
                .toList();

        for (AppPanelId id : closableIds)
        {
            Tab tab = tabs.remove(id);
            panels.remove(id);
            wizardReturns.remove(id);
            openingChecks.remove(id);
            setupImports.remove(id);
            if (tab != null)
            {
                getTabs().remove(tab);
            }
        }

        Tab dashboardTab = tabs.get(AppPanelId.DASHBOARD);
        if (dashboardTab == null || !getTabs().contains(dashboardTab))
        {
            show(AppPanelId.DASHBOARD);
        }
        else
        {
            getSelectionModel().select(dashboardTab);
            activeId = AppPanelId.DASHBOARD;
        }
        return closableIds.size();
    }

    public boolean isOpen(AppPanelId id)
    {
        Tab tab = tabs.get(canonicalPanelId(id));
        return tab != null && getTabs().contains(tab);
    }

    public int openPanelCount()
    {
        return getTabs().size();
    }

    public Node activeRoot()
    {
        AppPanel panel = getActive();
        Node alternate = activeAlternateView();
        if (alternate != null) return alternate;
        return panel == null ? null : panel.root();
    }

    public boolean isClosable(AppPanelId id)
    {
        Tab tab = tabs.get(canonicalPanelId(id));
        return tab != null && tab.isClosable();
    }

    public String getActiveTitle()
    {
        AppPanel panel = getActive();
        return panel == null ? "(none)" : panel.title();
    }

    public AppPanel.RunCommandResult saveActive()
    {
        return executeActive(AppCommand.SAVE_ACTIVE);
    }

    public AppPanel.RunCommandResult newItemActive()
    {
        return executeActive(AppCommand.NEW_ACTIVE);
    }

    public Set<AppCommand> activeCommandCapabilities()
    {
        AppPanel panel = getActive();
        return panel == null || activeAlternateView() != null ? Set.of() : Set.copyOf(panel.commandCapabilities());
    }

    public void setCommandCapabilitiesChangedListener(Runnable listener)
    {
        commandCapabilitiesChangedListener = Objects.requireNonNull(listener, "listener");
        commandCapabilitiesChangedListener.run();
    }

    public void setCommandResultListener(java.util.function.Consumer<AppPanel.RunCommandResult> listener)
    {
        commandResultListener = Objects.requireNonNull(listener, "listener");
    }

    public AppPanel.RunCommandResult executeActive(AppCommand command)
    {
        if (activeAlternateView() != null)
        {
            return new AppPanel.RunCommandResult(false, activeSaveUnavailableReason());
        }
        AppPanel panel = getActive();
        return panel == null
                ? new AppPanel.RunCommandResult(false, "No active panel selected.")
                : panel.executeCommand(command);
    }

    public AppPanel.RunCommandResult runCommandActive(AppCommand command)
    {
        return executeActive(command);
    }

    public java.util.Optional<org.nonprofitbookkeeping.service.ApplicationPermission> activeRequiredPermission(AppCommand command)
    {
        AppPanel panel = getActive();
        return panel == null ? java.util.Optional.empty() : panel.requiredPermission(command);
    }

    public String activeCommandLabel(AppCommand command)
    {
        AppPanel panel = getActive();
        return panel == null ? GlobalCommandRegistry.label(command) : panel.commandLabel(command);
    }

    public String activeSaveUnavailableReason()
    {
        if (activeImportReview() != null) return "Use Import reviewed records or Cancel review in SCLX Import Review.";
        if (currentOpeningChecks() != null) return "Return to the editor to save changes.";
        AppPanel panel = getActive();
        return panel == null ? "No active pane is selected." : panel.saveUnavailableReason();
    }

    public java.util.Optional<AppPanel.JournalSelection> activeJournalSelection()
    {
        AppPanel panel = getActive();
        return panel == null ? java.util.Optional.empty() : panel.activeJournalSelection();
    }

    AppPanelId activePanelId()
    {
        return activeId;
    }

    private AppPanel getActive()
    {
        return activeId == null ? null : panels.get(activeId);
    }

    private Tab createTab(AppPanelId id)
    {
        AppPanel panel = panels.computeIfAbsent(id, this::create);
        return createTab(id, panel);
    }

    private Tab createTab(AppPanelId id, AppPanel panel)
    {
        var section = SetupDataActions.section(id);
        var area = OpeningBalancesReview.areaFor(id);
        boolean setupDestination = section != null || area != null || id == AppPanelId.SETTINGS;
        javafx.scene.Node body = panel.root();
        if (setupDestination)
        {
            var back = new Button("Return to Wizard");
            back.setId("returnToWizard");
            back.managedProperty().bind(back.visibleProperty());
            back.setVisible(false);
            back.setOnAction(event ->
            {
                if (canReturn(back))
                {
                    ((WizardVisit) back.getUserData()).action().goBack().run();
                }
                else back.setVisible(false);
            });
            wizardReturns.put(id, back);
            var actions = new FlowPane(8, 6, back);
            actions.setPadding(new javafx.geometry.Insets(5, 8, 5, 8));
            var frame = new BorderPane(body);
            OpeningChecks checks = area == null ? null : new OpeningChecks(frame, panel, area, id);
            if (checks != null)
            {
                openingChecks.put(id, checks);
                actions.getChildren().add(checks.toggle);
            }
            Node header = actions;
            if (section != null)
            {
                var imports = new SetupDataActions(actions, section, panel, frame);
                setupImports.put(id, imports);
                header = imports.root();
                frame.centerProperty().addListener((observable, previous, current) -> commandCapabilitiesChangedListener.run());
                if (checks != null)
                {
                    checks.toggle.visibleProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                            () -> imports.visibleReview() == null, frame.centerProperty()));
                    checks.toggle.managedProperty().bind(checks.toggle.visibleProperty());
                }
            }
            String headerKey = "workspace-setup-" + id.name();
            PanelViewport.prepare(header, headerKey);
            if (section != null && id != AppPanelId.BANKING && id != AppPanelId.FUNDS)
                body = ResizablePanelHeader.split(header, frame, headerKey, .14);
            else
            {
                var viewport = PanelViewport.section(header);
                if (section == null && area == null)
                {
                    viewport.visibleProperty().bind(back.visibleProperty());
                    viewport.managedProperty().bind(viewport.visibleProperty());
                }
                frame.setTop(viewport);
                body = frame;
            }
        }
        Tab tab = new Tab(panel.title(), PanelViewport.wrap(body));
        tab.setUserData(id);
        tab.getProperties().put(AppPanel.class, panel);
        tab.setClosable(!WorkspaceLayoutPolicy.isPermanentTab(id));
        panel.setCommandCapabilitiesChangedListener(this::notifyCommandCapabilitiesChanged);
        panel.setCommandResultListener(result ->
        {
            if (activeId == id && panels.get(id) == panel)
            {
                commandResultListener.accept(result);
            }
        });
        tab.setOnClosed(event ->
        {
            tabs.remove(id);
            panels.remove(id);
            wizardReturns.remove(id);
            openingChecks.remove(id);
            setupImports.remove(id);
            commandCapabilitiesChangedListener.run();
        });
        return tab;
    }

    private OpeningChecks currentOpeningChecks()
    {
        OpeningChecks checks = activeId == null ? null : openingChecks.get(activeId);
        return checks != null && checks.isShowing() ? checks : null;
    }

    private Node activeImportReview()
    {
        SetupDataActions imports = activeId == null ? null : setupImports.get(activeId);
        return imports == null ? null : imports.visibleReview();
    }

    private Node activeAlternateView()
    {
        Node review = activeImportReview();
        if (review != null) return review;
        OpeningChecks checks = currentOpeningChecks();
        return checks == null ? null : checks.review.root();
    }

    private final class OpeningChecks
    {
        private final BorderPane frame;
        private final AppPanel panel;
        private final Area area;
        private final AppPanelId id;
        private final Button toggle = new Button("Opening Balance Checks");
        private OpeningBalancesReview review;

        private OpeningChecks(BorderPane frame, AppPanel panel, Area area, AppPanelId id)
        {
            this.frame = frame;
            this.panel = panel;
            this.area = area;
            this.id = id;
            toggle.setId("openingBalanceChecksToggle");
            toggle.setOnAction(event ->
            {
                if (isShowing()) edit();
                else review(null);
            });
        }

        private boolean isShowing() { return review != null && frame.getCenter() == review.root(); }

        private void review(LocalDate cutover)
        {
            if (review == null)
            {
                review = new OpeningBalancesReview(area, (destination, context) -> {});
                CompanyTableStateBinder.applyProductionPanel(review.root(), id);
                PanelViewport.prepare(review.root(), "opening-balances-" + area.name());
            }
            frame.setCenter(review.root());
            toggle.setText("Back to " + panel.title());
            review.enter(cutover);
            review.preview();
            commandCapabilitiesChangedListener.run();
        }

        private void edit()
        {
            if (!isShowing()) return;
            frame.setCenter(panel.root());
            toggle.setText("Opening Balance Checks");
            commandCapabilitiesChangedListener.run();
        }
    }

    private void updateWizardReturn(Button button)
    {
        button.setVisible(canReturn(button));
    }

    void clearExternalWizardReturns()
    {
        for (Button button : wizardReturns.values())
        {
            if (button.getUserData() instanceof WizardVisit visit && visit.action().externalOrigin())
            {
                button.setUserData(null);
                button.setVisible(false);
            }
        }
    }

    private boolean canReturn(Button button)
    {
        return button.getUserData() instanceof WizardVisit visit
                && (visit.action().externalOrigin() || getTabs().contains(visit.origin()))
                && visit.action().available().getAsBoolean();
    }

    private AppPanelId panelIdFor(Tab tab)
    {
        Object value = tab.getUserData();
        return value instanceof AppPanelId id ? id : null;
    }

    private AppPanel create(AppPanelId id)
    {
        return panelFactory.create(id);
    }

    private void notifyCommandCapabilitiesChanged()
    {
        if (getActive() != null)
        {
            commandCapabilitiesChangedListener.run();
        }
    }
}
