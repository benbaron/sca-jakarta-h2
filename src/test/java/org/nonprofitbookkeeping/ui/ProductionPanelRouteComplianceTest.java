package org.nonprofitbookkeeping.ui;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.nonprofitbookkeeping.model.DatabaseSelectionState;
import org.nonprofitbookkeeping.model.MultiCompanyState;
import org.nonprofitbookkeeping.model.UiThemePreference;

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock("ui-service-registry")
class ProductionPanelRouteComplianceTest
{
    @ParameterizedTest
    @EnumSource(value = UiThemePreference.class, names = {"FLUENT_LIGHT", "FLUENT_DARK"})
    void everyCanonicalProductionRouteOpensAndOwnsCompliantTables(UiThemePreference routeTheme, @TempDir Path tempDir)
    {
        Path database = tempDir.resolve("production-panel-routes");
        UiSessionState session = MainWindow.sharedSessionState();
        DatabaseSelectionState originalDatabase = session.databaseSelection();
        MultiCompanyState originalCompany = session.multiCompany();
        var originalPreferences = session.preferences();
        var originalUser = session.authenticatedUser();

        session.setDatabaseSelection(new DatabaseSelectionState(database.toString(), List.of(database.toString())));
        session.setMultiCompany(new MultiCompanyState("DEFAULT", List.of("DEFAULT")));
        UiServiceRegistry.reconnectToDatabase(database);
        FileAppStateStore stateStore = new FileAppStateStore(tempDir.resolve("production-ui-state.properties"));
        stateStore.saveDatabaseSelection(session.databaseSelection());
        stateStore.saveMultiCompany(session.multiCompany());
        var stageRef = new java.util.concurrent.atomic.AtomicReference<javafx.stage.Stage>();

        try
        {
            FxTestSupport.onFx(() ->
            {
                javafx.application.Platform.setImplicitExit(false);
                ProductionWorkspaceWindow window = new ProductionWorkspaceWindow(
                        stateStore,
                        UiServiceRegistry::prepareDatabaseConnection);
                var workspace = (javafx.scene.control.SplitPane) window.getCenter();
                assertEquals(2, workspace.getItems().size(), "Only navigation and work area remain");
                var menus = (javafx.scene.control.MenuBar) ((javafx.scene.layout.VBox) window.getTop()).getChildren().get(0);
                assertEquals(List.of("File", "Workspace", "Destinations", "View"),
                        menus.getMenus().stream().map(javafx.scene.control.Menu::getText).toList());
                var databaseMenu = (javafx.scene.control.Menu) menus.getMenus().get(0).getItems().get(0);
                assertEquals("Database", databaseMenu.getText());
                assertEquals(List.of("Select Database File…", "Create New Database…", "Retry / Repair Current Database",
                                "Create / Refresh Sample Company Data"),
                        databaseMenu.getItems().stream().map(javafx.scene.control.MenuItem::getText).toList());
                databaseMenu.getItems().forEach(item -> assertNotNull(item.getOnAction()));
                assertEquals(List.of("Toggle Navigation"),
                        menus.getMenus().get(3).getItems().stream().map(javafx.scene.control.MenuItem::getText).toList());
                javafx.scene.Scene scene = new javafx.scene.Scene(window, 1280, 800);
                scene.getStylesheets().add(getClass().getResource("/ui/styles.css").toExternalForm());
                scene.getStylesheets().add(getClass().getResource("/ui/competing-accent.css").toExternalForm());
                for (var theme : routeTheme == UiThemePreference.FLUENT_LIGHT
                        ? UiThemePreference.values() : new UiThemePreference[]{routeTheme})
                {
                    session.setPreferences(new org.nonprofitbookkeeping.model.AppPreferencesState(
                            theme, true, true, originalPreferences.defaultPrivilege()));
                    window.applyCss();
                    window.layout();
                    ThemeTextContrastFxTest.settle(window);
                    var labels = window.lookupAll(".label");
                    assertFalse(labels.isEmpty(), "Production shell must expose actual labels");
                    labels.stream().filter(javafx.scene.control.Label.class::isInstance)
                            .map(javafx.scene.control.Label.class::cast).forEach(label ->
                                    SurfaceContrastAssertions.assertReadable(label));
                }
                session.setPreferences(new org.nonprofitbookkeeping.model.AppPreferencesState(
                        routeTheme, true, true, originalPreferences.defaultPrivilege()));
                ThemeTextContrastFxTest.settle(window);
                assertTrue(window.getStyleClass().contains("theme-fluent"));
                assertEquals(1280.0, scene.getWidth(),
                        "Production smoke must exercise the canonical laptop-width contract.");
                verifyPeriodClosePreference(window, (NavigationPane) workspace.getItems().get(0), session, stateStore);
                PanelFactory routeInventory = new PanelFactory();
                Set<AppPanelId> canonicalRoutes = new LinkedHashSet<>();
                routeInventory.supportedPanelIds().stream()
                        .map(AppPanelId::canonical)
                        .forEach(canonicalRoutes::add);

                EnumSet<AppPanelId> expectedRoutes = EnumSet.allOf(AppPanelId.class);
                expectedRoutes.remove(AppPanelId.LEDGER_REGISTER);
                expectedRoutes.remove(AppPanelId.TXN_EDITOR);
                expectedRoutes.remove(AppPanelId.RECONCILIATION_RUNS);
                expectedRoutes.remove(AppPanelId.BANK_TRANSACTIONS);
                expectedRoutes.remove(AppPanelId.EVENT_ACCOUNTING);
                expectedRoutes.remove(AppPanelId.OPENING_CONVERSION);
                assertEquals(expectedRoutes, canonicalRoutes,
                        "Production smoke must enumerate every canonical destination exactly once.");
                var stage = new javafx.stage.Stage();
                stageRef.set(stage);
                stage.setScene(scene);
                stage.show();
                Set<AppPanelId> ownedRoutes = EnumSet.of(AppPanelId.JOURNAL_PANE, AppPanelId.CHECKBOOK_LEDGER,
                        AppPanelId.CHART_OF_ACCOUNTS, AppPanelId.COUNTERPARTIES,
                        AppPanelId.MERCHANTS, AppPanelId.BANKING, AppPanelId.BUDGET_CATEGORIES, AppPanelId.ASSETS_REGISTER,
                        AppPanelId.INVENTORY, AppPanelId.APPROVAL_AUDIT, AppPanelId.FUNDS, AppPanelId.FUND_TRANSFERS);
                for (AppPanelId panelId : canonicalRoutes)
                {
                    window.openPanel(panelId);
                    window.applyCss();
                    window.layout();
                    javafx.scene.Node root = window.panelHost().activeRoot();
                    assertNotNull(root, panelId + " must create a production root.");
                    javafx.stage.Stage owned = null;
                    if (ownedRoutes.contains(panelId))
                    {
                        assertNotNull(root.getScene(), panelId + " must open directly from navigation");
                        owned = (javafx.stage.Stage) root.getScene().getWindow();
                        assertSame(stage, owned.getOwner());
                        assertTrue(owned.isShowing() && owned.isResizable());
                        window.openPanel(panelId);
                        assertSame(owned, root.getScene().getWindow(), panelId + " must reuse its window");
                        verifyWindowControls(panelId, root);
                    }
                    var tables = CompanyTableStateBinder.findTables(root);
                    for (var table : tables)
                    {
                        assertTrue(table.getSkin() instanceof HorizontalOverflowTableSkin<?>,
                                panelId + " must preserve horizontal column access in active and inactive tabs");
                    }
                    System.out.println("TABLE_OVERFLOW_AUDIT " + panelId + " " + tables.size());
                    var headerPaths = new java.util.ArrayList<String>();
                    collectHeaderPaths(root, headerPaths);
                    System.out.println("HEADER_RESIZE_AUDIT " + panelId + " " + headerPaths);
                    if (java.util.Set.of(AppPanelId.ACTIVITIES, AppPanelId.OPENING_CONVERSION,
                            AppPanelId.IMPORT_PREVIEW, AppPanelId.ASSETS_REGISTER, AppPanelId.PERIOD_CLOSE_RUNS,
                            AppPanelId.MERCHANT_SETTLEMENT_ASSISTANT).contains(panelId))
                    {
                        assertFalse(headerPaths.isEmpty(), panelId + " must expose a resizable control header");
                    }
                    assertTrue(maximumVisibleSections(root) <= 2,
                            panelId + " must have at most two major visible sections, including nested splits");
                    int rows = maximumStackedTables(root);
                    assertTrue(rows <= 2, panelId + " stacks " + rows + " table or list regions");
                    verifySplitContext(panelId, root);
                    String[] windowLaunchers = switch (panelId)
                    {
                        case CHART_OF_ACCOUNTS -> new String[]{"openChartAccountsWindow"};
                        case MERCHANT_SETTLEMENT_ASSISTANT -> new String[]{"merchantSettlementOpenDraft", "merchantSettlementOpenNmr"};
                        case RECOGNITION_ASSISTANT -> new String[]{"recognitionOpenDraft", "recognitionOpenProposals"};
                        case ASSETS_REGISTER -> new String[]{"assetOpenEditor", "assetOpenLifecycle"};
                        case DEPRECIATION_RUNS -> new String[]{"depreciationOpenCompleted", "depreciationOpenFailures"};
                        case PROPERTY_CUSTODY -> new String[]{"propertyCustodyOpenDraft", "propertyCustodyOpenHistory"};
                        case IMPORT_PREVIEW -> new String[]{"importOpenFiles", "importOpenBank", "importOpenResults", "importOpenMessages", "importOpenApprovals"};
                        default -> new String[0];
                    };
                    for (String id : windowLaunchers) assertNotNull(root.lookup("#" + id), panelId + " launcher " + id);
                    assertTrue(window.panelHost().getSelectionModel().getSelectedItem().getContent() instanceof PanelViewport,
                            panelId + " must have a two-axis overflow viewport");
                    if (panelId == AppPanelId.REPORT_LIBRARY)
                    {
                        @SuppressWarnings("unchecked")
                        var reports = (javafx.scene.control.ListView<org.nonprofitbookkeeping.report.ReportDefinition>)
                                root.lookup("#reportLibraryReportList");
                        reports.getSelectionModel().select(org.nonprofitbookkeeping.report.ReportDefinition.TRIAL_BALANCE);
                        var packetStart = (javafx.scene.control.DatePicker) root.lookup("#reportLibraryPacketStart");
                        var packetEnd = (javafx.scene.control.DatePicker) root.lookup("#reportLibraryPacketEnd");
                        assertTrue(packetStart.isVisible() && packetStart.isManaged());
                        assertTrue(packetEnd.isVisible() && packetEnd.isManaged());
                        assertNotNull(packetStart.getValue());
                        assertNotNull(packetEnd.getValue());
                        packetStart.setValue(java.time.LocalDate.of(2026, 1, 1));
                        reports.getSelectionModel().select(org.nonprofitbookkeeping.report.ReportDefinition.INCOME_STATEMENT);
                        assertEquals(java.time.LocalDate.of(2026, 1, 1), packetStart.getValue(),
                                "Packet dates stay editable and independent of the selected report's date mode.");
                        assertNotNull(root.lookup("#reportLibraryCorePacketExport"));
                    }
                    Set<AppCommand> capabilities = window.panelHost().activeCommandCapabilities();
                    assertNotNull(capabilities, panelId + " must declare factual command capabilities.");
                    for (AppCommand command : EnumSet.of(
                            AppCommand.NEW_ACTIVE,
                            AppCommand.SAVE_ACTIVE,
                            AppCommand.POST_VALIDATE))
                    {
                        if (!capabilities.contains(command))
                        {
                            AppPanel.RunCommandResult unavailable =
                                    window.panelHost().executeActive(command);
                            assertFalse(unavailable.handled(),
                                    panelId + " must not claim an unsupported command.");
                            assertTrue(unavailable.message().contains("not available"),
                                    panelId + " must explain why " + command + " is unavailable.");
                        }
                    }
                    for (javafx.scene.control.TableView<?> table
                            : CompanyTableStateBinder.findTables(root))
                    {
                        assertTrue(CompanyTableStateBinder.isCompanyStateOwned(table),
                                panelId + " / " + table.getId() + " must use company-owned H2 state.");
                        assertSame(javafx.scene.control.TableView.UNCONSTRAINED_RESIZE_POLICY,
                                table.getColumnResizePolicy(),
                                panelId + " / " + table.getId() + " must be unconstrained.");
                        table.getColumns().forEach(column ->
                        {
                            assertTrue(column.isSortable(), panelId + " / " + column.getText() + " must sort.");
                            assertTrue(column.isResizable(), panelId + " / " + column.getText() + " must resize.");
                            assertTrue(column.isReorderable(), panelId + " / " + column.getText() + " must reorder.");
                        });
                    }
                    if (owned != null)
                    {
                        owned.close();
                        var proxy = window.panelHost().getSelectionModel().getSelectedItem().getContent();
                        assertTrue(FxTestSupport.findById(proxy, "reopenWorkspaceWindow").isVisible());
                    }
                }
                assertTrue(canonicalRoutes.containsAll(EnumSet.of(
                        AppPanelId.DASHBOARD,
                        AppPanelId.JOURNAL_PANE,
                        AppPanelId.SETTINGS,
                        AppPanelId.HELP)));

                session.setAuthenticatedUser(UiPermissionTestSessions.manager());
                var journalNavigation = workspace.getItems().get(0).lookupAll(".navigation-item").stream()
                        .map(javafx.scene.control.Button.class::cast)
                        .filter(button -> "Journal".equals(button.getText())).findFirst().orElseThrow();
                journalNavigation.fire();
                javafx.scene.Node journalRoot = window.panelHost().activeRoot();
                var journalWindow = (javafx.stage.Stage) journalRoot.getScene().getWindow();
                assertSame(stage, journalWindow.getOwner());
                var tabs = (javafx.scene.control.TabPane) journalRoot.lookup("#journalWorkPanes");
                javafx.scene.Scene journalScene = journalWindow.getScene();
                journalScene.getAccelerators().get(GlobalCommandRegistry.definition(AppCommand.NEW_ACTIVE).accelerator()).run();
                assertEquals("Entry", tabs.getSelectionModel().getSelectedItem().getText());
                var memo = (javafx.scene.control.TextArea) FxTestSupport.findById(journalRoot, "journalEntryMemo");
                memo.setText("Draft retained across Journal windows");
                var openLines = (javafx.scene.control.Button) FxTestSupport.findById(journalRoot, "journalOpenEntryLines");
                openLines.fire();
                assertEquals("Entry Lines", tabs.getSelectionModel().getSelectedItem().getText());
                journalWindow.close();
                journalNavigation.fire();
                assertSame(journalRoot, window.panelHost().activeRoot());
                assertEquals("Draft retained across Journal windows", memo.getText());
                assertEquals("Entry Lines", tabs.getSelectionModel().getSelectedItem().getText());
                int openCount = window.panelHost().openPanelCount();
                window.openPanel(AppPanelId.LEDGER_REGISTER);
                assertSame(journalRoot, window.panelHost().activeRoot());
                assertEquals(openCount, window.panelHost().openPanelCount());
                window.openPanel(AppPanelId.TXN_EDITOR);
                assertSame(journalRoot, window.panelHost().activeRoot());
                assertEquals(openCount, window.panelHost().openPanelCount());
                return null;
            });
        }
        finally
        {
            try
            {
                FxTestSupport.onFx(() ->
                {
                    if (stageRef.get() != null) stageRef.get().close();
                    session.setPreferences(originalPreferences);
                    originalUser.ifPresentOrElse(session::setAuthenticatedUser, session::clearAuthenticatedUser);
                    return null;
                });
            }
            finally
            {
                session.setDatabaseSelection(originalDatabase);
                session.setMultiCompany(originalCompany);
                UiServiceRegistry.reconnectToDatabase(Path.of(originalDatabase.activeDatabasePath()));
            }
        }
    }

    private static void verifyWindowControls(AppPanelId id, javafx.scene.Node root)
    {
        if (EnumSet.of(AppPanelId.COUNTERPARTIES, AppPanelId.MERCHANTS, AppPanelId.BANKING,
                AppPanelId.BUDGET_CATEGORIES, AppPanelId.FUNDS).contains(id))
        {
            assertNotNull(root.lookup("#setupImportJson"));
            assertNotNull(root.lookup("#setupExportJson"));
        }
        switch (id)
        {
            case JOURNAL_PANE ->
            {
                var views = (javafx.scene.control.TabPane) root.lookup("#journalWorkPanes");
                assertEquals(List.of("Journal", "Entry", "Entry Lines", "Additional Details", "Supplemental Details"),
                        views.getTabs().stream().map(javafx.scene.control.Tab::getText).toList());
                assertTrue(CompanyTableStateBinder.findTables(views.getTabs().get(1).getContent()).isEmpty());
                assertNotNull(FxTestSupport.findById(views.getTabs().get(2).getContent(), "journalWorkspaceEntryLineTable"));
                assertNotNull(root.lookup("#journalWorkspaceSaveButton"));
            }
            case BANKING, ASSETS_REGISTER -> assertNotNull(root.lookup("#openingBalanceChecksToggle"));
            case CHART_OF_ACCOUNTS ->
            {
                assertNotNull(root.lookup("#coaImportJsonButton"));
                assertNotNull(root.lookup("#coaExportJsonButton"));
            }
            case APPROVAL_AUDIT -> assertNotNull(root.lookup("#auditHistoryTable"));
            case FUND_TRANSFERS -> assertNotNull(FxTestSupport.findById(root, "fundTransfersTable"));
            case INVENTORY ->
            {
                var views = (javafx.scene.control.TabPane) root.lookup("#inventoryWorkspaceViews");
                assertEquals(List.of("Items", "Movements", "Movement History"), views.getTabs().stream()
                        .map(javafx.scene.control.Tab::getText).toList());
                assertNotNull(FxTestSupport.findById(root, "inventoryReceive"));
            }
            default -> { }
        }
    }

    private static void verifyPeriodClosePreference(ProductionWorkspaceWindow window, NavigationPane navigation,
                                                     UiSessionState session, AppStateStore stateStore)
    {
        var priorUser = session.authenticatedUser();
        var priorPeriod = ActivePeriodContext.get();
        try
        {
            session.setAuthenticatedUser(UiPermissionTestSessions.manager());
            AppPanelId close = AppPanelId.PERIOD_CLOSE_RUNS;
            assertFalse(navigation.visiblePanels().contains(close));
            window.openPanel(close);
            assertFalse(window.panelHost().isOpen(close));
            window.openPanel(AppPanelId.SETTINGS);
            window.applyCss();
            window.layout();
            var settings = window.panelHost().activeRoot();
            var enabled = (javafx.scene.control.CheckBox) settings.lookup("#settingsPeriodCloseEnabled");
            var setPeriod = (javafx.scene.control.Button) settings.lookup("#settingsSetActivePeriod");
            assertFalse(enabled.isSelected());
            assertTrue(setPeriod.getParent().isVisible());
            @SuppressWarnings("unchecked")
            var period = (javafx.scene.control.ComboBox<java.time.YearMonth>) settings.lookup("#settingsActivePeriod");
            var nextMonth = java.time.YearMonth.from(priorPeriod).plusMonths(1);
            period.setValue(nextMonth);
            setPeriod.fire();
            assertEquals(nextMonth, java.time.YearMonth.from(ActivePeriodContext.get()));

            enabled.setSelected(true);
            assertTrue(window.saveActivePanel().handled());
            assertTrue(stateStore.loadPreferences().orElseThrow().periodCloseEnabled());
            assertTrue(navigation.visiblePanels().contains(close));
            assertFalse(setPeriod.getParent().isVisible());
            window.openPanel(close);
            assertTrue(window.panelHost().isOpen(close));
            var originalRoot = window.panelHost().activeRoot();

            window.openPanel(AppPanelId.SETTINGS);
            enabled.setSelected(false);
            assertTrue(window.saveActivePanel().handled());
            assertFalse(stateStore.loadPreferences().orElseThrow().periodCloseEnabled());
            assertFalse(navigation.visiblePanels().contains(close));
            assertFalse(window.panelHost().isOpen(close));
            enabled.setSelected(true);
            assertTrue(window.saveActivePanel().handled());
            window.openPanel(close);
            assertSame(originalRoot, window.panelHost().activeRoot());
        }
        finally
        {
            ActivePeriodContext.set(priorPeriod);
            priorUser.ifPresentOrElse(session::setAuthenticatedUser, session::clearAuthenticatedUser);
        }
    }

    private static void verifySplitContext(AppPanelId id, javafx.scene.Node root)
    {
        String[] controls = switch (id)
        {
            case BUDGET_EDITOR -> new String[] {"budgetEditorWorkPanes", "budgetEditorSplitPane"};
            case FUNDS -> new String[] {"fundsWorkPanes", "fundsWorkspaceSplit"};
            default -> null;
        };
        if (controls == null) return;

        var tabs = (javafx.scene.control.TabPane) root.lookup("#" + controls[0]);
        var split = (javafx.scene.control.SplitPane) root.lookup("#" + controls[1]);
        assertNotNull(tabs, id + " must expose a context tab strip");
        assertNotNull(split, id + " must expose the split workspace");
        assertEquals(2, split.getItems().size());
        var header = tabs.lookup(".tab-header-area");
        assertNotNull(header);
        double headerBottom = header.localToScene(header.getLayoutBounds()).getMaxY();
        double splitTop = split.localToScene(split.getLayoutBounds()).getMinY();
        assertTrue(headerBottom <= splitTop + 1,
                id + " context tabs must end above both work areas (" + headerBottom + " > " + splitTop + ")");
    }

    private static void collectHeaderPaths(javafx.scene.Node node, java.util.List<String> result)
    {
        if (node instanceof javafx.scene.control.SplitPane split)
        {
            if (ResizablePanelHeader.isHeaderSplit(split)) result.add(String.valueOf(split.getProperties().get("sca.headerPath")));
            split.getItems().forEach(child -> collectHeaderPaths(child, result));
        }
        else if (node instanceof javafx.scene.control.TabPane tabs)
        {
            tabs.getTabs().forEach(tab -> { if (tab.getContent() != null) collectHeaderPaths(tab.getContent(), result); });
        }
        else if (node instanceof javafx.scene.control.ScrollPane scroll)
        {
            if (scroll.getContent() != null) collectHeaderPaths(scroll.getContent(), result);
        }
        else if (node instanceof javafx.scene.Parent parent && !(node instanceof javafx.scene.control.Control))
        {
            parent.getChildrenUnmodifiable().forEach(child -> collectHeaderPaths(child, result));
        }
    }

    private static int maximumVisibleSections(javafx.scene.Node node)
    {
        if (node instanceof javafx.scene.control.SplitPane split)
        {
            if (ResizablePanelHeader.isHeaderSplit(split))
            {
                assertEquals(2, split.getItems().size());
                assertEquals(javafx.geometry.Orientation.VERTICAL, split.getOrientation());
                assertTrue(split.getItems().get(0).lookupAll(".table-view").isEmpty(),
                        "A control-header exception must not hide another business table");
                return maximumVisibleSections(split.getItems().get(1));
            }
            return split.getItems().stream().mapToInt(ProductionPanelRouteComplianceTest::maximumVisibleSections).sum();
        }
        if (node instanceof javafx.scene.control.TabPane tabs)
        {
            return tabs.getTabs().stream().filter(tab -> tab.getContent() != null)
                    .mapToInt(tab -> maximumVisibleSections(tab.getContent())).max().orElse(1);
        }
        if (node instanceof javafx.scene.control.ScrollPane scroll)
        {
            assertEquals(javafx.scene.control.ScrollPane.ScrollBarPolicy.AS_NEEDED, scroll.getHbarPolicy());
            assertEquals(javafx.scene.control.ScrollPane.ScrollBarPolicy.AS_NEEDED, scroll.getVbarPolicy());
            return scroll.getContent() == null ? 1 : maximumVisibleSections(scroll.getContent());
        }
        if (node instanceof javafx.scene.Parent parent && !(node instanceof javafx.scene.control.Control))
        {
            return parent.getChildrenUnmodifiable().stream()
                    .mapToInt(ProductionPanelRouteComplianceTest::maximumVisibleSections).max().orElse(1);
        }
        return 1;
    }

    /** Counts vertical data regions even when a layout uses boxes instead of dividers. */
    private static int maximumStackedTables(javafx.scene.Node node)
    {
        if (!node.isManaged() || !node.isVisible()) return 0;
        if (node instanceof javafx.scene.control.TableView<?> || node instanceof javafx.scene.control.ListView<?>)
        {
            return 1;
        }
        if (node instanceof javafx.scene.control.TabPane tabs)
        {
            return tabs.getTabs().stream().map(javafx.scene.control.Tab::getContent)
                    .filter(java.util.Objects::nonNull)
                    .mapToInt(ProductionPanelRouteComplianceTest::maximumStackedTables).max().orElse(0);
        }
        if (node instanceof javafx.scene.control.ScrollPane scroll)
        {
            return scroll.getContent() == null ? 0 : maximumStackedTables(scroll.getContent());
        }
        if (node instanceof javafx.scene.control.SplitPane split)
        {
            var rows = split.getItems().stream().mapToInt(ProductionPanelRouteComplianceTest::maximumStackedTables);
            return split.getOrientation() == javafx.geometry.Orientation.VERTICAL ? rows.sum() : rows.max().orElse(0);
        }
        if (node instanceof javafx.scene.layout.BorderPane border)
        {
            int center = java.util.stream.Stream.of(border.getLeft(), border.getCenter(), border.getRight())
                    .filter(java.util.Objects::nonNull)
                    .mapToInt(ProductionPanelRouteComplianceTest::maximumStackedTables).max().orElse(0);
            return center + java.util.stream.Stream.of(border.getTop(), border.getBottom())
                    .filter(java.util.Objects::nonNull).mapToInt(ProductionPanelRouteComplianceTest::maximumStackedTables).sum();
        }
        if (node instanceof javafx.scene.Parent parent && !(node instanceof javafx.scene.control.Control))
        {
            var rows = parent.getChildrenUnmodifiable().stream()
                    .mapToInt(ProductionPanelRouteComplianceTest::maximumStackedTables);
            return node instanceof javafx.scene.layout.VBox ? rows.sum() : rows.max().orElse(0);
        }
        return 0;
    }
}
