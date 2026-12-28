package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.service.DepreciationPeriodBatchService;
import org.nonprofitbookkeeping.service.DepreciationRunView;
import org.nonprofitbookkeeping.service.FiscalPeriodRange;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Accounting-period fixed-asset depreciation preview, execution, and history workspace. */
public class DepreciationRunsPanel implements AppPanel
{
    private final BorderPane root = new BorderPane();
    private final TableView<DepreciationPeriodBatchService.Item> previewTable = new TableView<>();
    private final TableView<DepreciationPeriodBatchService.ExecutionItem> failures = new TableView<>();
    private final DetachedMaintenanceWindow completedWindow;
    private final DetachedMaintenanceWindow failedWindow;
    private final ErrorAction openFailedAsset = new ErrorAction("depreciationOpenFailedAsset");
    private final javafx.scene.control.Hyperlink reviewFailedPeriod = PeriodCloseNavigation.failureLink("depreciationFailurePeriod");
    private CoaJsonReviewPane.Scope failureScope;
    private final TableView<DepreciationRunView> runs = new TableView<>();
    private final TextField notes = new TextField();
    private final Label period = new Label();
    private final Label status = new Label();
    private final Button refresh = new Button("Preview Active Period");
    private final Button run = new Button("Save Eligible Depreciation…");
    private final Button openReport = new Button("Open Depreciation Report");
    private final BooleanProperty busy = new SimpleBooleanProperty(false);
    private final CompanyUiFormat companyFormat = CompanyUiFormat.activeCompany();
    private final DepreciationPeriodBatchService batchService =
            new DepreciationPeriodBatchService(UiServiceRegistry.fixedAssets());

    private DepreciationPeriodBatchService.Preview currentPreview;

    public DepreciationRunsPanel()
    {
        root.setPadding(new Insets(8));
        root.setMinSize(0.0, 0.0);
        Label title = new Label("Depreciation Runs");
        title.getStyleClass().add("panel-title");
        status.setWrapText(true);
        period.setId("depreciationActivePeriod");

        refresh.setId("depreciationPeriodPreviewButton");
        run.setId("runPeriodDepreciationButton");
        openReport.setId("openDepreciationReportButton");
        refresh.disableProperty().bind(busy);
        notes.disableProperty().bind(busy);
        run.setDisable(true);
        openReport.setDisable(true);
        notes.setPromptText("Optional note copied to each committed depreciation run");

        refresh.setOnAction(e -> reload(null));
        run.setOnAction(e -> runPeriodDepreciation());
        ControlHelp.tip(refresh, "Calculate proposed depreciation for the active period.");
        ControlHelp.tip(run, "Post depreciation for the eligible assets in the reviewed preview.");
        UiPermissionGate.gate(run, ApplicationPermission.BOOKKEEPING_WRITE, "Run depreciation");
        openReport.setOnAction(e -> openDepreciationReport());
        ActivePeriodContext.activeDateProperty().addListener((obs, oldValue, newValue) -> {
            if (!busy.get())
            {
                reload(null);
            }
        });

        HBox actions = new HBox(
                8,
                refresh,
                run,
                openReport,
                new Label("Notes"),
                notes);
        actions.getStyleClass().add("panel-action-row");
        HBox.setHgrow(notes, Priority.ALWAYS);

        configurePreviewTable();
        configureRunTable();
        VBox previewRegion = tableRegion("Accounting-Period Preview", previewTable);
        var runRegion = new BorderPane(runs);
        runRegion.setId("depreciationCompletedWindow");
        runRegion.setPadding(new Insets(8));
        configureFailedTable();
        VBox failedRegion = new VBox(6,
                new FlowPane(8, 4, openFailedAsset, reviewFailedPeriod), failures);
        failedRegion.setId("depreciationFailedWindow");
        failedRegion.setPadding(new Insets(8));
        VBox.setVgrow(failures, Priority.ALWAYS);
        AppPanelId panelId = AppPanelId.DEPRECIATION_RUNS;
        completedWindow = new DetachedMaintenanceWindow(root, runRegion, "Completed Depreciation Runs", panelId, Map.of());
        failedWindow = new DetachedMaintenanceWindow(root, failedRegion, "Failed Assets", panelId, Map.of());
        var windows = new FlowPane(8, 6, completedWindow.launcherButton("Open Completed Runs", "depreciationOpenCompleted"),
                failedWindow.launcherButton("Open Failed Assets", "depreciationOpenFailures"));
        SplitPane split = ResizablePanelHeader.split(new VBox(6, title, period, actions, windows, status),
                previewRegion, "depreciation-runs", 0.30);
        split.setId("depreciationRunsSplit");
        root.setCenter(split);
        reload(null);
    }

    @Override
    public void onPanelShown()
    {
        if (!busy.get())
        {
            reload(null);
        }
    }

    @Override public void onPanelClosed()
    {
        completedWindow.close();
        failedWindow.close();
    }

    private void configureFailedTable()
    {
        failures.setId("depreciationFailedAssets");
        failures.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        failures.setPlaceholder(new Label("No failed assets in this run."));
        TableColumn<DepreciationPeriodBatchService.ExecutionItem, String> asset = new TableColumn<>("Asset");
        asset.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().assetName()));
        asset.setPrefWidth(200);
        TableColumn<DepreciationPeriodBatchService.ExecutionItem, String> reason = new TableColumn<>("Failure");
        reason.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().message()));
        reason.setPrefWidth(500);
        failures.getColumns().addAll(asset, reason);
        failures.getSelectionModel().selectedItemProperty().addListener((observable, old, item) -> {
            openFailedAsset.clear();
            PeriodCloseNavigation.clearFailure(reviewFailedPeriod);
            if (item == null || failureScope == null || !failureScope.currentScope()) return;
            openFailedAsset.offer("Open asset", () ->
            {
                failedWindow.close();
                DrillThroughCoordinator.openPanelWithContext(AppPanelId.ASSETS_REGISTER, "asset:record=" + item.assetId());
            });
            if (item.closedPeriod() != null)
                PeriodCloseNavigation.showFailure(reviewFailedPeriod, item.closedPeriod(), failureScope.database());
        });
    }

    private void configurePreviewTable()
    {
        previewTable.setId("depreciationPeriodPreviewTable");
        previewTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        previewTable.setPlaceholder(new Label("No fixed assets are available for this accounting-period preview."));
        previewColumn("Asset", DepreciationPeriodBatchService.Item::assetName, 180);
        previewColumn("Status", item -> item.status().name(), 100);
        previewColumn("Acquired", item -> companyFormat.formatDate(item.acquisitionDate()), 110);
        previewColumn("Book Value", item -> companyFormat.formatMoney(item.bookValue()), 120);
        previewColumn("Proposed", item -> moneyOrBlank(item.proposedAmount()), 120);
        previewColumn("Disposition", item -> item.disposition().name(), 130);
        previewColumn("Reason", DepreciationPeriodBatchService.Item::reason, 340);
    }

    private void configureRunTable()
    {
        runs.setId("depreciationCompletedRunsTable");
        runs.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        runs.setPlaceholder(new Label("No depreciation runs have been recorded."));
        runColumn("Run Date", r -> companyFormat.formatDate(r.runDate()), 110);
        runColumn("Asset", DepreciationRunView::assetName, 180);
        runColumn("Amount", r -> companyFormat.formatMoney(r.depreciationAmount()), 110);
        runColumn("Txn", r -> String.valueOf(r.transactionId()), 90);
        runColumn("Notes", DepreciationRunView::notes, 220);
    }

    private void previewColumn(
            String title,
            java.util.function.Function<DepreciationPeriodBatchService.Item, String> value,
            double width)
    {
        TableColumn<DepreciationPeriodBatchService.Item, String> column = new TableColumn<>(title);
        column.setCellValueFactory(row -> new SimpleStringProperty(blank(value.apply(row.getValue()))));
        configureColumn(column, width);
        previewTable.getColumns().add(column);
    }

    private void runColumn(
            String title,
            java.util.function.Function<DepreciationRunView, String> value,
            double width)
    {
        TableColumn<DepreciationRunView, String> column = new TableColumn<>(title);
        column.setCellValueFactory(row -> new SimpleStringProperty(blank(value.apply(row.getValue()))));
        configureColumn(column, width);
        runs.getColumns().add(column);
    }

    private static void configureColumn(TableColumn<?, ?> column, double width)
    {
        column.setPrefWidth(width);
        column.setMinWidth(72);
        column.setSortable(true);
        column.setResizable(true);
        column.setReorderable(true);
    }

    private static VBox tableRegion(String title, TableView<?> table)
    {
        VBox region = new VBox(6, new Label(title), table);
        region.setMinHeight(0.0);
        region.setMinWidth(0.0);
        VBox.setVgrow(table, Priority.ALWAYS);
        return region;
    }

    private void reload(String operationOutcome)
    {
        FiscalPeriodRange active = UiServiceRegistry.budgetPlan().fiscalRange(ActivePeriodContext.get());
        busy.set(true);
        currentPreview = null;
        if (failureScope != null && !failureScope.currentScope())
        {
            failures.getItems().clear();
            failureScope = null;
            failedWindow.close();
        }
        run.setDisable(true);
        openReport.setDisable(true);
        previewTable.getItems().clear();
        period.setText("Active accounting period: "
                + companyFormat.formatDate(active.periodStart()) + " through "
                + companyFormat.formatDate(active.periodEnd())
                + "; depreciation posting date " + companyFormat.formatDate(active.periodEnd()) + ".");
        status.setText(operationOutcome == null
                ? "Building depreciation preview from authoritative fixed-asset history..."
                : operationOutcome + " Refreshing authoritative depreciation data...");
        UiAsync.run("depreciation-period-preview",
                () -> new DepreciationPanelData(
                        batchService.preview(activeCompanyCode(), active.periodStart(), active.periodEnd()),
                        UiServiceRegistry.fixedAssets().listDepreciationRuns(activeCompanyCode())),
                data -> {
                    currentPreview = data.preview();
                    previewTable.getItems().setAll(data.preview().items());
                    runs.getItems().setAll(data.runs());
                    busy.set(false);
                    updateRunAvailability();
                    String loaded = "Previewed " + data.preview().items().size() + " asset(s): "
                            + data.preview().eligibleCount() + " eligible, proposed total "
                            + companyFormat.formatMoney(data.preview().proposedTotal()) + ".";
                    status.setText(operationOutcome == null ? loaded : operationOutcome + " " + loaded);
                },
                ex -> {
                    busy.set(false);
                    updateRunAvailability();
                    String failure = "Could not build depreciation preview: " + UiErrors.safeMessage(ex);
                    status.setText(operationOutcome == null ? failure : operationOutcome + " " + failure);
                });
    }

    private void updateRunAvailability()
    {
        run.setDisable(busy.get() || currentPreview == null || currentPreview.eligibleCount() == 0);
        openReport.setDisable(busy.get() || currentPreview == null);
    }

    private void runPeriodDepreciation()
    {
        DepreciationPeriodBatchService.Preview preview = currentPreview;
        if (preview == null || preview.eligibleCount() == 0)
        {
            status.setText("Preview the active period first; there are no eligible depreciation runs to commit.");
            return;
        }
        if (!confirmBatch(preview))
        {
            status.setText("Accounting-period depreciation was cancelled; no runs were attempted.");
            return;
        }

        busy.set(true);
        updateRunAvailability();
        String requestedNotes = notes.getText();
        status.setText("Running independently atomic depreciation for "
                + preview.eligibleCount() + " eligible asset(s)...");
        var scope = CoaJsonReviewPane.Scope.current();
        UiAsync.run("period-depreciation-run",
                () -> batchService.execute(preview, requestedNotes),
                result -> {
                    if (scope.currentScope())
                    {
                        failureScope = scope;
                        failures.getItems().setAll(result.items().stream()
                                .filter(item -> item.outcome() == DepreciationPeriodBatchService.Outcome.FAILED).toList());
                        if (!failures.getItems().isEmpty())
                        {
                            failures.getSelectionModel().selectFirst();
                            failedWindow.showWhenMounted();
                        }
                    }
                    String outcome = "Period depreciation finished: "
                            + result.committedCount() + " committed, "
                            + result.skippedCount() + " skipped, "
                            + result.failedCount() + " failed.";
                    if (result.failedCount() > 0)
                    {
                        outcome += " Successful asset runs remain committed; retrying the period skips them and reattempts only still-eligible assets.";
                    }
                    reload(outcome);
                },
                ex -> reload("Could not orchestrate period depreciation: " + UiErrors.safeMessage(ex)
                        + " Any already-committed per-asset run remains an authoritative completed fact."));
    }

    private boolean confirmBatch(DepreciationPeriodBatchService.Preview preview)
    {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.setTitle("Confirm Accounting-Period Depreciation");
        confirmation.setHeaderText("Commit " + preview.eligibleCount()
                + " independently atomic depreciation run(s)?");
        confirmation.setContentText(
                "Period: " + companyFormat.formatDate(preview.periodStart()) + " through "
                        + companyFormat.formatDate(preview.periodEnd()) + "\n"
                        + "Posting date: " + companyFormat.formatDate(preview.postingDate()) + "\n"
                        + "Proposed total: " + companyFormat.formatMoney(preview.proposedTotal()) + "\n\n"
                        + "Each asset creates its own canonical transaction and depreciation-run record. "
                        + "If one asset fails, successful prior assets remain committed and the failure is reported for retry.");
        CompanyDialogUiCompliance.install(confirmation.getDialogPane(), AppPanelId.DEPRECIATION_RUNS);
        return confirmation.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    private void openDepreciationReport()
    {
        DepreciationPeriodBatchService.Preview preview = currentPreview;
        if (preview == null)
        {
            status.setText("Preview the active accounting period before opening its depreciation report.");
            return;
        }
        DateRangeContext.set(new DateRange(preview.periodStart(), preview.periodEnd()));
        DrillThroughCoordinator.openPanelWithContext(
                AppPanelId.REPORT_LIBRARY,
                "report=fixed-asset-depreciation-history-schedule;start="
                        + preview.periodStart() + ";end=" + preview.periodEnd());
        status.setText("Opened Report Library for "
                + companyFormat.formatDate(preview.periodStart()) + " through "
                + companyFormat.formatDate(preview.periodEnd())
                + ". Select Fixed Asset Depreciation History & Schedule if it is not already selected.");
    }

    private static String activeCompanyCode()
    {
        String company = ApplicationSessionContext.sharedSessionState()
                .multiCompany().activeCompanyCode();
        return company == null || company.isBlank() ? "DEFAULT" : company.trim();
    }

    private String moneyOrBlank(BigDecimal value)
    {
        return value == null ? "" : companyFormat.formatMoney(value);
    }

    private static String blank(String value)
    {
        return value == null ? "" : value;
    }

    private record DepreciationPanelData(
            DepreciationPeriodBatchService.Preview preview,
            List<DepreciationRunView> runs)
    {
    }

    @Override
    public String title()
    {
        return "Depreciation Runs";
    }

    @Override
    public Node root()
    {
        return root;
    }
}
