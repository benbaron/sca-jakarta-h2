package org.nonprofitbookkeeping.ui;

import org.nonprofitbookkeeping.service.ApplicationPermission;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Alert;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import org.nonprofitbookkeeping.model.AccountType;
import org.nonprofitbookkeeping.model.NormalBalance;
import org.nonprofitbookkeeping.interchange.InterchangeValidationMessage;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportConflictChoice;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportConflictSelection;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportDisposition;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportDispositionSelection;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportEntityPreview;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportCommitService;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportMappingRequirement;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportMappingSelection;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportPreview;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportPreviewService;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportResult;
import org.nonprofitbookkeeping.interchange.sclx.SclxImportTransactionPreview;
import org.nonprofitbookkeeping.interchange.bank.BankCsvMappingProfileService;
import org.nonprofitbookkeeping.interchange.bank.BankCsvReviewPreview;
import org.nonprofitbookkeeping.interchange.bank.BankCsvReviewService;
import org.nonprofitbookkeeping.interchange.bank.BankStatementReviewPreview;
import org.nonprofitbookkeeping.interchange.bank.BankStatementReviewResult;
import org.nonprofitbookkeeping.interchange.bank.BankStatementReviewService;
import org.nonprofitbookkeeping.interchange.bank.NormalizedBankCsvReviewPreview;
import org.nonprofitbookkeeping.interchange.bank.NormalizedBankCsvReviewResult;
import org.nonprofitbookkeeping.interchange.bank.NormalizedBankCsvReviewService;
import org.nonprofitbookkeeping.model.CompanyBankAccount;
import org.nonprofitbookkeeping.service.BankConfigurationService;
import org.nonprofitbookkeeping.service.BankImportNormalizationService;
import org.nonprofitbookkeeping.service.CoaCsvMapper;
import org.nonprofitbookkeeping.service.CoaCsvImportService;
import org.nonprofitbookkeeping.service.ImportPreviewService;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * ImportPreviewPanel component.
 */
public class ImportPreviewPanel implements AppPanel
{
    private java.util.function.BiFunction<FileChooser, javafx.stage.Window, File> fileSelection =
            FileChooser::showOpenDialog;

    /** Allows workflow tests to select files without replacing native chooser configuration. */
    ImportPreviewPanel(java.util.function.BiFunction<FileChooser, javafx.stage.Window, File> fileSelection)
    {
        this();
        this.fileSelection = Objects.requireNonNull(fileSelection, "fileSelection");
    }

    ImportPreviewPanel(ImportPreviewService previewService,
            Function<Path, SclxImportPreview> preview,
            java.util.function.BiFunction<FileChooser, javafx.stage.Window, File> fileSelection)
    {
        this(previewService, preview);
        this.fileSelection = Objects.requireNonNull(fileSelection, "fileSelection");
    }

	private final BorderPane root = new BorderPane();
	private final ImportPreviewService previewService;
	private final SclxPreviewOperationFactory sclxPreviewFactory;
	private final Function<String, SclxImportCommitService> sclxCommitFactory;
	private final Supplier<String> activeCompanyCode;
	private final Supplier<BankConfigurationService> bankConfigurationService;
	private final Supplier<
		BankStatementReviewService> bankStatementReviewService;
	private final Supplier<BankCsvReviewService> bankCsvReviewService;
	private final Supplier<BankCsvMappingProfileService> bankCsvProfileService;
	private final Supplier<
		NormalizedBankCsvReviewService> normalizedBankCsvReviewService;
	private final Label status = new Label(
		"Choose a file to preview before importing.");
	private final TableView<PreviewMessageRow> warnings = new TableView<>();
	private final TextArea messageDetails = new TextArea();
	private final TableView<CoaCsvMapper.CoaCsvRow> acceptedCoaRows =
		new TableView<>();
	private final TableView<
		ImportPreviewService.RejectedCoaRow> rejectedCoaRows =
			new TableView<>();
	private final ListView<String> sclxCounts = new ListView<>();
	private final TableView<SclxImportEntityPreview> sclxEntities =
		new TableView<>();
	private final TableView<SclxImportMappingRequirement> sclxMappings =
		new TableView<>();
	private final TableView<SclxImportTransactionPreview> sclxTransactions =
		new TableView<>();
	private final TabPane previewTabs = new TabPane();
	private final Button commitAccepted =
		new Button("Save Accepted COA Rows");
	private ExchequerImportReviewPane exchequerReview;
    private DetachedMaintenanceWindow filesWindow;
    private DetachedMaintenanceWindow bankWindow;
    private DetachedMaintenanceWindow resultsWindow;
    private DetachedMaintenanceWindow messagesWindow;
    private DetachedMaintenanceWindow approvalsWindow;
    private Node standardImportControls;
    private Node standardImportWorkspace;
    private java.util.function.Consumer<RunCommandResult> exchequerResultListener = ignored -> { };
    private final Button previewExchequer = new Button("Import Exchequer CSV…");
    private final Button previewCoa = new Button("Preview COA CSV…");
    private final javafx.beans.value.ChangeListener<Boolean> nmrPolicyPermissionListener =
            (observable, oldValue, newValue) -> updateSclxCommitAvailability();
	private final ErrorAction sourceFileRepair = new ErrorAction("importCorrectedFile");
	private final ErrorAction csvProfileRepair = new ErrorAction("importReviewCsvProfile");
	private final Button previewSclx = new Button("Preview SCLX…");
	private final Button repreviewSclx = new Button("Preview again");
    private final Button resolveMapping = new Button("Resolve mapping");
    private final Button reviewSclxApprovals = new Button("Review approvals");
    private final Button reviewBankApproval = new Button("Review bank approval");
    private final Button reviewBankTarget = new Button("Review selected bank account");
    private final Button repreviewBankSource = new Button("Preview bank file again");
	private final Button commitSclx = new Button("Save Previewed SCLX Import…");
	private final Button applySclxMappings = new Button("Re-preview with SCLX Choices");
	private final Button previewBank = new Button("Preview Bank OFX/QFX…");
	private final Button previewBankCsv =
		new Button("Preview Mapped Bank CSV…");
	private final Button previewNormalizedBankCsv =
		new Button("Preview Normalized Bank CSV…");
	private final Button saveBankCsvProfile = new Button("Save CSV Profile…");
	private final Button commitBankReview =
		new Button("Save Previewed Bank Review…");
	private final Button cancelOperation = new Button("Cancel Preview");
	private final ProgressBar operationProgress = new ProgressBar(0.0);
	private final Label operationStage = new Label();
	private final InterchangeTaskController operationController =
		new InterchangeTaskController();
	private final ComboBox<CompanyBankAccount> bankAccount = new ComboBox<>();
	private final ComboBox<
		BankCsvMappingProfileService.ProfileSummary> bankCsvProfile =
			new ComboBox<>();
	private final CheckBox confirmBankIdentity =
		new CheckBox("Confirm suffix-only account identity");
	private final CheckBox confirmSclxMappings =
		new CheckBox("Approve shown SCLX account/fund mappings");
	private final CheckBox confirmLegacySclxAllocations =
		new CheckBox("Preserve incomplete historical allocations (review and repair required)");
	private final CheckBox confirmExistingCompanyImport =
		new CheckBox("Import into existing company (preserve settings)");
	private final java.util.Map<String, String> sclxMappingSelections =
		new LinkedHashMap<>();
	private final java.util.Map<String, SclxImportConflictChoice> sclxConflictSelections =
		new LinkedHashMap<>();
	private final java.util.Map<String, SclxImportDisposition> sclxDispositionSelections =
		new LinkedHashMap<>();
	private boolean sclxMappingsDirty;
	private final TableView<
		BankImportNormalizationService.NormalizedBankStatementLine> bankRows =
			new TableView<>();
	private final TableView<
		org.nonprofitbookkeeping.interchange.bank.BankCsvParser.OriginalRow> bankCsvOriginalRows =
			new TableView<>();
	private final TextField sclxActor = new TextField(DesktopActorIdentity.current());
	private CoaCsvImportService.CoaCsvBatchPreview lastCoaPreview;
	private Path lastSclxSource;
	private SclxImportPreview lastSclxPreview;
	private SclxImportCommitService lastSclxCommitService;
	private BankStatementReviewPreview lastBankReview;
	private BankCsvReviewPreview lastBankCsvReview;
	private NormalizedBankCsvReviewPreview lastNormalizedBankCsvReview;
	private BankStatementReviewService lastBankCommitService;
	private BankCsvReviewService lastBankCsvCommitService;
	private NormalizedBankCsvReviewService lastNormalizedBankCsvCommitService;
	private Long returnReconciliationSessionId;
	private Long reconciliationImportBankAccountId;
	private Runnable commandCapabilitiesChangedListener = () -> { };
	
	public ImportPreviewPanel()
	{
		this(new ImportPreviewService(),
			(Supplier<
				SclxImportPreviewService>) UiServiceRegistry::sclxImportPreview,
			UiServiceRegistry::sclxImportCommit,
			() -> MainWindow.sharedSessionState().multiCompany()
				.activeCompanyCode(),
			UiServiceRegistry::bankConfiguration,
			UiServiceRegistry::bankStatementReview,
			UiServiceRegistry::bankCsvReview,
			UiServiceRegistry::bankCsvMappingProfiles,
			UiServiceRegistry::normalizedBankCsvReview);

	}
	
	ImportPreviewPanel(
		ImportPreviewService previewService,
		Function<Path, SclxImportPreview> sclxPreview)
	{
		this(previewService,
			(SclxPreviewOperationFactory) () ->
				(source, selections, conflicts, dispositions) -> Objects.requireNonNull(
				sclxPreview, "sclxPreview").apply(source),
			companyCode ->
			{
				throw new IllegalStateException(
					"SCLX commit service was not provided.");
			},
			() -> "DEFAULT",
			UiServiceRegistry::bankConfiguration,
			UiServiceRegistry::bankStatementReview,
			UiServiceRegistry::bankCsvReview,
			UiServiceRegistry::bankCsvMappingProfiles,
			UiServiceRegistry::normalizedBankCsvReview);
			
	}
	
	ImportPreviewPanel(
		ImportPreviewService previewService,
		Supplier<SclxImportPreviewService> sclxPreviewService,
		Function<String, SclxImportCommitService> sclxCommitFactory)
	{
		this(previewService,
			sclxPreviewOperationFactory(sclxPreviewService),
			sclxCommitFactory,
			() -> MainWindow.sharedSessionState().multiCompany()
				.activeCompanyCode(),
			UiServiceRegistry::bankConfiguration,
			UiServiceRegistry::bankStatementReview,
			UiServiceRegistry::bankCsvReview,
			UiServiceRegistry::bankCsvMappingProfiles,
			UiServiceRegistry::normalizedBankCsvReview);
		
	}
	
	ImportPreviewPanel(
		ImportPreviewService previewService,
		Supplier<SclxImportPreviewService> sclxPreviewService,
		Function<String, SclxImportCommitService> sclxCommitFactory,
		Supplier<String> activeCompanyCode,
		Supplier<BankConfigurationService> bankConfigurationService,
		Supplier<BankStatementReviewService> bankStatementReviewService,
		Supplier<BankCsvReviewService> bankCsvReviewService,
		Supplier<BankCsvMappingProfileService> bankCsvProfileService,
		Supplier<NormalizedBankCsvReviewService> normalizedBankCsvReviewService)
	{
		this(previewService,
			sclxPreviewOperationFactory(sclxPreviewService),
			sclxCommitFactory, activeCompanyCode, bankConfigurationService,
			bankStatementReviewService, bankCsvReviewService,
			bankCsvProfileService,
			normalizedBankCsvReviewService);
		
	}
	
	private static SclxPreviewOperationFactory sclxPreviewOperationFactory(
		Supplier<SclxImportPreviewService> sclxPreviewService)
	{
		Supplier<SclxImportPreviewService> requiredService =
			Objects.requireNonNull(
				sclxPreviewService, "sclxPreviewService");
		return () ->
		{
			SclxImportPreviewService service = Objects.requireNonNull(
				requiredService.get(), "sclxPreviewService result");
			return service::preview;
		};
		
	}
	
	private ImportPreviewPanel(
		ImportPreviewService previewService,
		SclxPreviewOperationFactory sclxPreviewFactory,
		Function<String, SclxImportCommitService> sclxCommitFactory,
		Supplier<String> activeCompanyCode,
		Supplier<BankConfigurationService> bankConfigurationService,
		Supplier<BankStatementReviewService> bankStatementReviewService,
		Supplier<BankCsvReviewService> bankCsvReviewService,
		Supplier<BankCsvMappingProfileService> bankCsvProfileService,
		Supplier<NormalizedBankCsvReviewService> normalizedBankCsvReviewService)
	{
		this.previewService =
			Objects.requireNonNull(previewService, "previewService");
		this.sclxPreviewFactory =
			Objects.requireNonNull(sclxPreviewFactory, "sclxPreviewFactory");
		this.sclxCommitFactory =
			Objects.requireNonNull(sclxCommitFactory, "sclxCommitFactory");
		this.activeCompanyCode =
			Objects.requireNonNull(activeCompanyCode, "activeCompanyCode");
		this.bankConfigurationService = Objects.requireNonNull(
			bankConfigurationService, "bankConfigurationService");
		this.bankStatementReviewService = Objects.requireNonNull(
			bankStatementReviewService, "bankStatementReviewService");
		this.bankCsvReviewService = Objects.requireNonNull(bankCsvReviewService,
			"bankCsvReviewService");
		this.bankCsvProfileService = Objects
			.requireNonNull(bankCsvProfileService, "bankCsvProfileService");
		this.normalizedBankCsvReviewService = Objects.requireNonNull(
			normalizedBankCsvReviewService, "normalizedBankCsvReviewService");
		root.setPadding(new Insets(8));
		
		Label title = new Label("Import");
		title.getStyleClass().add("panel-title");
		
		status.textProperty().addListener((observable, previous, current) -> clearSourceFileRepair());
		previewSclx.setOnAction(e -> chooseAndPreviewSclx());
		previewSclx.setId("previewSclxButton");
		repreviewSclx.setId("repreviewSameSclxButton");
		repreviewSclx.setDisable(true);
		repreviewSclx.setOnAction(e -> repreviewSameSclx());
		commitSclx.setId("commitPreviewedSclxButton");
		commitSclx.setDisable(true);
		commitSclx.setOnAction(e -> confirmAndCommitSclx());
		applySclxMappings.setId("applySclxMappingsButton");
		applySclxMappings.setDisable(true);
		applySclxMappings.setOnAction(e -> repreviewSclxMappings());
		confirmLegacySclxAllocations.setId("confirmLegacySclxAllocations");
		confirmLegacySclxAllocations.selectedProperty().addListener(
			(observable, oldValue, newValue) -> updateSclxCommitAvailability());
		confirmLegacySclxAllocations.setTooltip(new javafx.scene.control.Tooltip(
			"Allow historical SCLX data without item allocations. Gaps remain visible and block supplemental readiness until repaired."));
		confirmSclxMappings.setId("confirmSclxMappings");
		confirmSclxMappings.setVisible(false);
		confirmLegacySclxAllocations.setVisible(false);
		confirmLegacySclxAllocations.setManaged(false);
		confirmSclxMappings.setManaged(false);
		confirmSclxMappings.selectedProperty().addListener(
			(observable, oldValue, newValue) -> updateSclxCommitAvailability());
		confirmExistingCompanyImport.setId("confirmExistingCompanySclxImport");
		confirmExistingCompanyImport.setVisible(false);
		confirmExistingCompanyImport.setManaged(false);
		confirmExistingCompanyImport.selectedProperty().addListener(
			(observable, oldValue, newValue) -> updateSclxCommitAvailability());
		sclxActor.setId("sclxImportActor");
		sclxActor.setPromptText("Authenticated audit actor");
		sclxActor.setEditable(false);
		sclxActor.textProperty().addListener(
			(observable, oldValue, newValue) -> updateSclxCommitAvailability());
		sclxActor.textProperty().addListener(
			(observable, oldValue, newValue) -> updateBankCommitAvailability());
		
		previewExchequer.setId("previewExchequerCsvButton");
        previewExchequer.setOnAction(e ->
        {
            if (exchequerReview == null)
            {
                chooseExchequerCsv();
            }
            else
            {
                showExchequerReview();
            }
        });
        previewCoa.setOnAction(e -> chooseAndPreviewCoa());
		previewCoa.setId("previewCoaCsvButton");
		
		previewBank.setOnAction(e -> chooseAndPreviewBank());
		previewBank.setId("previewBankStatementButton");
		previewBankCsv.setOnAction(e -> chooseAndPreviewBankCsv());
		previewBankCsv.setId("previewBankCsvButton");
		previewNormalizedBankCsv
			.setOnAction(e -> chooseAndPreviewNormalizedBankCsv());
		previewNormalizedBankCsv.setId("previewNormalizedBankCsvButton");
		saveBankCsvProfile.setOnAction(e -> chooseAndSaveBankCsvProfile());
		saveBankCsvProfile.setId("saveBankCsvProfileButton");
		commitBankReview.setOnAction(e -> confirmAndCommitBankReview());
		commitBankReview.setId("commitPreviewedBankReviewButton");
		commitBankReview.setDisable(true);
		confirmBankIdentity.setId("confirmBankReviewIdentity");
		confirmBankIdentity.selectedProperty().addListener(
			(observable, oldValue, newValue) -> updateBankCommitAvailability());
		configureBankSelectors();
		commitAccepted.setOnAction(e -> commitAcceptedCoaRows());
		UiPermissionGate.gate(commitAccepted, ApplicationPermission.BOOKKEEPING_WRITE, "Commit accepted Chart of Accounts rows");
		UiPermissionGate.gate(commitSclx, ApplicationPermission.BOOKKEEPING_WRITE, "Import previewed SCLX data");
        UiPermissionGate.deniedProperty(ApplicationPermission.COMPANY_ADMIN).addListener(
                new javafx.beans.value.WeakChangeListener<>(nmrPolicyPermissionListener));
        UiPermissionGate.deniedProperty(ApplicationPermission.BOOKKEEPING_WRITE).addListener(
                new javafx.beans.value.WeakChangeListener<>(nmrPolicyPermissionListener));
		UiPermissionGate.gate(saveBankCsvProfile, ApplicationPermission.BOOKKEEPING_WRITE, "Save a bank CSV mapping profile");
		UiPermissionGate.gate(commitBankReview, ApplicationPermission.BOOKKEEPING_WRITE, "Commit previewed bank review rows");
		commitAccepted.setId("commitAcceptedCoaRowsButton");
		commitAccepted.setDisable(true);
		
		configureOperationProgress();
		
		status.setId("importPreviewStatus");
		status.setWrapText(true);
        resolveMapping.setId("resolveSclxMapping");
        resolveMapping.setOnAction(event -> {
            var mapping = firstBlockedMapping();
            if (mapping == null) return;
            showResults(3);
            sclxMappings.getSelectionModel().select(mapping);
            sclxMappings.scrollTo(mapping);
            ErrorAction.focus(sclxMappings);
        });
        reviewSclxApprovals.setId("reviewSclxApprovals");
        reviewSclxApprovals.setOnAction(event -> {
            approvalsWindow.showWhenMounted();
            firstPendingApproval().ifPresent(ErrorAction::focus);
        });
        reviewBankApproval.setId("reviewBankApproval");
        reviewBankApproval.setOnAction(event -> {
            approvalsWindow.showWhenMounted();
            ErrorAction.focus(confirmBankIdentity);
        });
        reviewBankTarget.setId("reviewBankImportTarget");
        reviewBankTarget.setOnAction(event -> {
            long id = lastNormalizedBankCsvReview != null ? lastNormalizedBankCsvReview.bankAccountId()
                    : lastBankReview == null ? -1 : lastBankReview.bankAccountId();
            if (id > 0)
            {
                onPanelClosed();
                DrillThroughCoordinator.openPanelWithContext(AppPanelId.BANKING, "banking:review-account=" + id);
            }
        });
        repreviewBankSource.setId("previewSameBankSource");
        repreviewBankSource.setOnAction(event -> {
            if (lastNormalizedBankCsvReview != null) previewNormalizedBankCsv(lastNormalizedBankCsvReview.source());
            else if (lastBankReview != null && lastBankCsvCommitService != null) previewBankCsv(lastBankReview.source());
            else if (lastBankReview != null) previewBank(lastBankReview.source());
        });
        for (Button action : List.of(resolveMapping, reviewSclxApprovals, reviewBankApproval, reviewBankTarget, repreviewBankSource))
        {
            Wizard.show(action, false);
        }
        VBox controls = new VBox(6, title, status,
                new FlowPane(8, 4, resolveMapping, reviewSclxApprovals, reviewBankApproval,
                        reviewBankTarget, repreviewBankSource, sourceFileRepair, csvProfileRepair,
                        operationProgress, operationStage, cancelOperation));
        controls.setPadding(new Insets(6));
        ResizablePanelHeader.keepCompact(root);

		buildAcceptedTable();
		buildRejectedTable();
		buildSclxEntityTable();
		buildSclxMappingTable();
		buildSclxTransactionTable();
		buildBankTables();
		
		warnings.setId("importPreviewMessages");
		warnings.setPlaceholder(new Label("No validation messages."));
		buildPreviewMessageTable();
		warnings.getSelectionModel().selectedItemProperty().addListener(
			(observable, oldValue, newValue) -> messageDetails.setText(
				newValue == null ? "Select a message to see its complete text and resolution."
					: newValue.displayText()));
		messageDetails.setId("importPreviewMessageResolution");
		messageDetails.setEditable(false);
		messageDetails.setWrapText(true);
		messageDetails.setPrefRowCount(3);
		messageDetails.setText("Select a message to see its complete text and resolution.");
		sclxCounts.setId("sclxPreviewCounts");
		sclxCounts.setPlaceholder(
			new Label("Preview an SCLX file to see exact section counts."));
		
        WorkPaneTabs rowTables = new WorkPaneTabs("importPreviewCoaWorkPanes")
                .addPane("Accepted COA Rows", tableRegion("Accepted COA Rows", acceptedCoaRows))
                .addPane("Rejected COA Rows", tableRegion("Rejected COA Rows", rejectedCoaRows));

		previewTabs.setId("importPreviewResultTabs");
		previewTabs.getTabs().addAll(
			tab("COA Rows", rowTables),
			tab("SCLX Counts", sclxCounts),
			tab("SCLX Entities",
				tableRegion("Identity Dispositions", sclxEntities)),
			tab("SCLX Mappings",
				tableRegion("Account and Fund Mappings", sclxMappings)),
			tab("SCLX Transactions",
				tableRegion("Transaction Diagnostics", sclxTransactions)),
			tab("Bank Review Rows",
				tableRegion("Normalized Durable Review Preview", bankRows)),
			tab("CSV Original Rows",
				tableRegion("Original CSV Logical Rows", bankCsvOriginalRows)));
		previewTabs.getSelectionModel().selectedIndexProperty().addListener(
			(observable, oldValue, newValue) -> commandCapabilitiesChangedListener.run());
		for (Button button : java.util.List.of(commitAccepted, commitSclx, commitBankReview))
		{
			button.disabledProperty().addListener(
				(observable, oldValue, newValue) -> commandCapabilitiesChangedListener.run());
		}
        operationController.busyProperty().addListener(
                (observable, oldValue, newValue) -> commandCapabilitiesChangedListener.run());
		
        var messages = new WorkPaneTabs("importPreviewMessagePanes")
                .addPane("Validation Messages", warnings)
                .addPane("Selected Message and Resolution", messageDetails);

        var files = new FlowPane(8, 6, previewExchequer, previewCoa, previewSclx, repreviewSclx);
        files.setPadding(new Insets(8));
        var bank = new VBox(8,
                new FlowPane(8, 6, new Label("Configured bank account"), bankAccount,
                        previewBank, previewNormalizedBankCsv),
                new FlowPane(8, 6, new Label("Mapped CSV profile"), bankCsvProfile, saveBankCsvProfile, previewBankCsv));
        bank.setPadding(new Insets(8));
        var approvals = new VBox(8, new FlowPane(8, 6, new Label("Authenticated actor"), sclxActor),
                new FlowPane(8, 6, confirmLegacySclxAllocations, confirmExistingCompanyImport, confirmSclxMappings,
                        applySclxMappings, commitSclx, commitAccepted, confirmBankIdentity, commitBankReview));
        approvals.setPadding(new Insets(8));

        filesWindow = importWindow("Choose File", "importFilesWindow", PanelViewport.section(files), Map.of());
        bankWindow = importWindow("Bank Statements", "importBankWindow", PanelViewport.section(bank), Map.of());
        resultsWindow = importWindow("Results", "importResultsWindow", previewTabs, Map.of(AppCommand.SAVE_ACTIVE, this::saveFromWindow));
        messagesWindow = importWindow("Messages", "importMessagesWindow", messages, Map.of());
        approvalsWindow = importWindow("Approvals and Import", "importApprovalsWindow", PanelViewport.section(approvals),
                Map.of(AppCommand.SAVE_ACTIVE, this::saveFromWindow));
        var windows = new FlowPane(8, 6,
                filesWindow.launcherButton("Choose File", "importOpenFiles"),
                bankWindow.launcherButton("Bank Statements", "importOpenBank"),
                resultsWindow.launcherButton("Results", "importOpenResults"),
                messagesWindow.launcherButton("Messages", "importOpenMessages"),
                approvalsWindow.launcherButton("Approvals and Import", "importOpenApprovals"));
        windows.setPadding(new Insets(6));
        SplitPane center = ResizablePanelHeader.split(controls, PanelViewport.section(windows), "import-workspace-pages", 0.22);
        center.setId("importPreviewWorkspaceSplit");
        center.getItems().get(0).setId("importPreviewControlsScroll");
        standardImportWorkspace = center;
        root.setCenter(center);
    }

    private DetachedMaintenanceWindow importWindow(String title, String id, Node content, Map<AppCommand, Runnable> commands)
    {
        var view = new BorderPane(content);
        view.setId(id);
        view.setPadding(new Insets(8));
        var feedback = new Label();
        feedback.setWrapText(true);
        feedback.textProperty().bind(status.textProperty());
        status.getPseudoClassStates().addListener((javafx.collections.SetChangeListener<javafx.css.PseudoClass>) change ->
                ErrorAction.mark(feedback, status.getPseudoClassStates().contains(WorkspaceTextContrastEnforcer.ERROR_TEXT)));
        view.setBottom(feedback);
        return new DetachedMaintenanceWindow(root, view, title, AppPanelId.IMPORT_PREVIEW, commands);
    }

    private void saveFromWindow()
    {
        if (UiPermissionGate.allows(ApplicationPermission.BOOKKEEPING_WRITE)) executeCommand(AppCommand.SAVE_ACTIVE);
    }

    private List<DetachedMaintenanceWindow> importWindows()
    {
        return List.of(filesWindow, bankWindow, resultsWindow, messagesWindow, approvalsWindow);
    }

    List<Parent> workflowViews()
    {
        return importWindows().stream().map(DetachedMaintenanceWindow::view).toList();
    }

    private Window dialogOwner()
    {
        for (Parent view : workflowViews())
        {
            var scene = view.getScene();
            if (scene != null && scene.getWindow() != null && scene.getWindow().isFocused()) return scene.getWindow();
        }
        return root.getScene() == null ? null : root.getScene().getWindow();
    }

    private void ownDialog(Alert dialog)
    {
        Window owner = dialogOwner();
        if (owner != null) dialog.initOwner(owner);
    }

    @Override public void onPanelClosed()
    {
        importWindows().forEach(DetachedMaintenanceWindow::close);
    }

    private void showResults(int index)
    {
        previewTabs.getSelectionModel().select(index);
        resultsWindow.showWhenMounted();
    }


	private void configureOperationProgress()
	{
		operationProgress.setId("importPreviewOperationProgress");
		operationProgress.setPrefWidth(220.0);
		operationProgress.visibleProperty()
			.bind(operationController.busyProperty());
		operationProgress.managedProperty()
			.bind(operationProgress.visibleProperty());
		operationController.progressProperty()
			.addListener((observable, oldValue, newValue) -> operationProgress
				.setProgress(newValue.fraction()));
		
		operationStage.setId("importPreviewOperationStage");
		operationStage.visibleProperty()
			.bind(operationController.busyProperty());
		operationStage.managedProperty().bind(operationStage.visibleProperty());
		operationController.progressProperty()
			.addListener((observable, oldValue, newValue) -> operationStage
				.setText(newValue.stage() + (newValue.commitStarted() ?
					" — commit cannot be cancelled" : "")));
		
		cancelOperation.setId("cancelImportPreviewOperationButton");
		cancelOperation.disableProperty()
			.bind(operationController.cancelableProperty().not());
		cancelOperation.visibleProperty()
			.bind(operationController.busyProperty());
		cancelOperation.managedProperty()
			.bind(cancelOperation.visibleProperty());
		cancelOperation
			.setOnAction(event -> operationController.cancelPreview());
		
	}
	
	private <T> void runPreviewOperation(
		String threadName,
		String stage,
		String cancelledMessage,
		Supplier<T> operation,
		Consumer<T> onSuccess,
		Consumer<Throwable> onFailure)
	{
		
		if (operationController.busyProperty().get())
		{
			status.setText("Another interchange operation is already running.");
			return;
		}
		
		setOperationControlsDisabled(true);
		operationController.runPreview(
			threadName,
			stage,
			operation,
			result ->
			{
				setOperationControlsDisabled(false);
				onSuccess.accept(result);
			},
			failure ->
			{
				setOperationControlsDisabled(false);
				onFailure.accept(failure);
			},
			() ->
			{
				setOperationControlsDisabled(false);
				status.setText(cancelledMessage);
			});
			
	}
	
	private <T> void runCommitOperation(
		String threadName,
		String stage,
		Supplier<T> operation,
		Consumer<T> onSuccess,
		Consumer<Throwable> onFailure)
	{
		
		if (operationController.busyProperty().get())
		{
			status.setText("Another interchange operation is already running.");
			return;
		}
		
		setOperationControlsDisabled(true);
		operationController.runCommit(
			threadName,
			stage,
			operation,
			result ->
			{
				setOperationControlsDisabled(false);
				onSuccess.accept(result);
			},
			failure ->
			{
				setOperationControlsDisabled(false);
				onFailure.accept(failure);
			});
			
	}
	
	private void setOperationControlsDisabled(boolean disabled)
	{
        previewExchequer.setDisable(disabled);
		previewCoa.setDisable(disabled);
		previewSclx.setDisable(disabled);
		repreviewSclx.setDisable(disabled || lastSclxSource == null);
		previewBank.setDisable(disabled);
		previewBankCsv.setDisable(disabled);
		previewNormalizedBankCsv.setDisable(disabled);
		saveBankCsvProfile.setDisable(disabled);
		bankAccount
			.setDisable(disabled || reconciliationImportBankAccountId != null);
		bankCsvProfile.setDisable(disabled);
		confirmBankIdentity.setDisable(disabled);
		sclxActor.setDisable(disabled);
		
		if (disabled)
		{
			commitAccepted.setDisable(true);
			commitSclx.setDisable(true);
			commitBankReview.setDisable(true);
			return;
		}
		
		commitAccepted.setDisable(
			lastCoaPreview == null || lastCoaPreview.acceptedRows().isEmpty());
		updateSclxCommitAvailability();
		updateBankCommitAvailability();
		
	}
	
	private static Tab tab(String title, Node content)
	{
		Tab tab = new Tab(title, content);
		tab.setClosable(false);
		return tab;
		
	}
	
	private static VBox tableRegion(String title, TableView<?> table)
	{
		VBox region = new VBox(6, new Label(title), table);
		region.setMinHeight(0.0);
		VBox.setVgrow(table, Priority.ALWAYS);
		return region;
		
	}
	
	@Override
	public String title()
	{
		return "Import";
		
	}
	
	@Override
	public Node root()
	{
		return root;
		
	}

    private void chooseExchequerCsv()
    {
        if (exchequerReview != null && exchequerReview.hasUnsavedChanges())
        {
            Alert discard = new Alert(Alert.AlertType.CONFIRMATION,
                    "Discard the current Exchequer import review and choose another file?", ButtonType.OK, ButtonType.CANCEL);
            ownDialog(discard);
            if (discard.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK)
            {
                return;
            }
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Import Exchequer Ledger CSV");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Exchequer CSV", "*.csv"));
        File file = fileSelection.apply(chooser, dialogOwner());
        if (file == null)
        {
            return;
        }
        String company = activeCompanyCode.get();
        String database = MainWindow.sharedSessionState().databaseSelection().activeDatabasePath();
        var service = UiServiceRegistry.exchequerImport(company);
        var references = UiServiceRegistry.exchequerReferences(company);
        exchequerReview = new ExchequerImportReviewPane(service, references::loadActiveReferenceData,
                CompanyUiFormat.activeCompany(), () -> Objects.equals(company, activeCompanyCode.get())
                        && Objects.equals(database, MainWindow.sharedSessionState().databaseSelection().activeDatabasePath()));
        exchequerReview.setCapabilitiesChanged(() -> commandCapabilitiesChangedListener.run());
        exchequerReview.setResultListener(result -> exchequerResultListener.accept(result));
        exchequerReview.busyProperty().addListener((o, a, busy) -> root.setDisable(busy));
        previewExchequer.setText("Resume Exchequer Review…");
        showExchequerReview();
        exchequerReview.open(file.toPath());
    }

    private void showExchequerReview()
    {
        onPanelClosed();
        if (!(root.getCenter() instanceof ExchequerImportReviewPane))
        {
            // Preserve the actual production composition, including the shared header divider.
            standardImportControls = root.getTop();
            standardImportWorkspace = root.getCenter();
        }
        Button back = new Button("Back to Import");
        back.setId("backFromExchequerReview");
        back.setWrapText(true);
        back.setTooltip(new Tooltip("Return to Import while keeping this review draft."));
        back.setOnAction(event -> showStandardImport());
        Button choose = new Button("Choose Another Exchequer CSV…");
        choose.setWrapText(true);
        choose.setTooltip(new Tooltip("Choose a different CSV after confirming discard of this unresolved review."));
        choose.setOnAction(event -> chooseExchequerCsv());
        root.setTop(new javafx.scene.layout.FlowPane(8, 6, back, choose));
        root.setCenter(exchequerReview);
        exchequerReview.onShown();
        commandCapabilitiesChangedListener.run();
    }

    private void showStandardImport()
    {
        if (root.getCenter() instanceof ExchequerImportReviewPane)
        {
            root.setTop(standardImportControls);
            root.setCenter(standardImportWorkspace);
            commandCapabilitiesChangedListener.run();
        }
    }

    @Override
    public boolean hasUnsavedChanges()
    {
        return exchequerReview != null && exchequerReview.hasUnsavedChanges();
    }

    @Override
    public void setCommandResultListener(java.util.function.Consumer<RunCommandResult> listener)
    {
        exchequerResultListener = Objects.requireNonNull(listener);
    }

    private Button selectedSaveButton()
    {
        if (exchequerReview != null && root.getCenter() == exchequerReview)
        {
            return exchequerReview.selectedSaveButton();
        }
        return switch (previewTabs.getSelectionModel().getSelectedIndex())
        {
            case 0 -> commitAccepted;
            case 1, 2, 3, 4 -> commitSclx;
            case 5, 6 -> commitBankReview;
            default -> null;
        };
    }

    @Override
    public java.util.Set<AppCommand> commandCapabilities()
    {
        Button save = selectedSaveButton();
        return save != null && !save.isDisabled() && !operationController.busyProperty().get()
                && (save != commitAccepted || (lastCoaPreview != null && !lastCoaPreview.hasBlockingErrors()
                        && !lastCoaPreview.acceptedRows().isEmpty() && !sclxActor.getText().isBlank()))
                ? AppPanel.capabilities(AppCommand.SAVE_ACTIVE) : java.util.Set.of();
    }

    @Override
    public java.util.Optional<ApplicationPermission> requiredPermission(AppCommand command)
    {
        return command == AppCommand.SAVE_ACTIVE
                ? java.util.Optional.of(ApplicationPermission.BOOKKEEPING_WRITE) : java.util.Optional.empty();
    }

    @Override
    public String commandLabel(AppCommand command)
    {
        Button save = selectedSaveButton();
        return command == AppCommand.SAVE_ACTIVE && save != null
                ? save.getText() : AppPanel.super.commandLabel(command);
    }

    @Override
    public String saveUnavailableReason()
    {
        return "Preview and confirm valid rows for the selected import before saving. Save imports the complete reviewed batch through its existing confirmation.";
    }

    @Override
    public void onSave()
    {
        if (!supportsCommand(AppCommand.SAVE_ACTIVE))
        {
            throw new IllegalStateException(saveUnavailableReason());
        }
        selectedSaveButton().fire();
    }

    @Override
    public String commandResultMessage(AppCommand command)
    {
        return exchequerReview != null && root.getCenter() == exchequerReview
                ? exchequerReview.statusMessage() : status.getText();
    }

    @Override
    public void setCommandCapabilitiesChangedListener(Runnable listener)
    {
        commandCapabilitiesChangedListener = Objects.requireNonNull(listener, "listener");
        listener.run();
    }
	
	@Override
	public void onPanelShown()
	{
        if (exchequerReview != null)
        {
            exchequerReview.onShown();
        }
		returnReconciliationSessionId = null;
		reconciliationImportBankAccountId = null;
		bankAccount.setDisable(false);
		String context =
			DrillThroughCoordinator.consumeContext(AppPanelId.IMPORT_PREVIEW);
		var request = BankImportNavigationContext.parseImportRequest(context);
		
		if (request.isEmpty())
		{
			return;
		}
		
        showStandardImport();
		reloadBankTargets();
		BankImportNavigationContext.ImportRequest importRequest = request.get();
		CompanyBankAccount target = bankAccount.getItems().stream()
			.filter(value -> value.getId() != null &&
				value.getId() == importRequest.bankAccountId())
			.findFirst()
			.orElse(null);
		
		if (target == null)
		{
			bankAccount.setValue(null);
			clearBankPreview();
			status.setText(
				"Bank import target is unavailable: configured account " +
					importRequest.bankAccountId() +
					" is not active for the current company.");
			return;
		}
		
		bankAccount.setValue(target);
		reconciliationImportBankAccountId = importRequest.bankAccountId();
		bankAccount.setDisable(true);
		returnReconciliationSessionId = importRequest.reconciliationSessionId() > 0 ? importRequest.reconciliationSessionId() : null;
        status.setText((returnReconciliationSessionId == null ? "Banking" : "Reconciliation session " + returnReconciliationSessionId)
                + " selected configured account " + target.getName() +
			". Preview OFX/QFX, mapped CSV, or normalized CSV; QIF is not a governed production import format.");
		bankWindow.showWhenMounted();
		
	}
	
	private void buildAcceptedTable()
	{
		TableColumn<CoaCsvMapper.CoaCsvRow, String> code =
			new TableColumn<>("Code");
		code.setCellValueFactory(
			v -> new SimpleStringProperty(v.getValue().code()));
		TableColumn<CoaCsvMapper.CoaCsvRow, String> name =
			new TableColumn<>("Name");
		name.setCellValueFactory(
			v -> new SimpleStringProperty(v.getValue().name()));
		TableColumn<CoaCsvMapper.CoaCsvRow, String> type =
			new TableColumn<>("Type");
		type.setCellValueFactory(
			v -> new SimpleStringProperty(v.getValue().accountType()));
		TableColumn<CoaCsvMapper.CoaCsvRow, String> normal =
			new TableColumn<>("Normal");
		normal.setCellValueFactory(
			v -> new SimpleStringProperty(v.getValue().normalBalance()));
		TableColumn<CoaCsvMapper.CoaCsvRow, String> parent =
			new TableColumn<>("Parent");
		parent.setCellValueFactory(
			v -> new SimpleStringProperty(v.getValue().parentCode()));
		acceptedCoaRows.getColumns().addAll(code, name, type, normal, parent);
		acceptedCoaRows
			.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
		
	}
	
	private void buildRejectedTable()
	{
		TableColumn<ImportPreviewService.RejectedCoaRow, String> line =
			new TableColumn<>("Line");
		line.setCellValueFactory(v -> new SimpleStringProperty(
			String.valueOf(v.getValue().lineNumber())));
		TableColumn<ImportPreviewService.RejectedCoaRow, String> raw =
			new TableColumn<>("Raw Row");
		raw.setCellValueFactory(
			v -> new SimpleStringProperty(v.getValue().rawLine()));
		TableColumn<ImportPreviewService.RejectedCoaRow, String> reason =
			new TableColumn<>("Error Reason");
		reason.setCellValueFactory(
			v -> new SimpleStringProperty(v.getValue().errorReason()));
		rejectedCoaRows.getColumns().addAll(line, raw, reason);
		rejectedCoaRows
			.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
		
	}

	private void buildPreviewMessageTable()
	{
		TableColumn<PreviewMessageRow, String> message =
			wrappingColumn("Preview message", PreviewMessageRow::displayText);
		message.setPrefWidth(760.0);
		TableColumn<PreviewMessageRow, String> disposition =
			stringColumn("Disposition", value -> value.selectedDisposition().displayName());
		disposition.setPrefWidth(220.0);
		disposition.setCellFactory(column -> new TableCell<>()
		{
			private final ComboBox<SclxImportDisposition> selector = new ComboBox<>();
			private boolean updating;
			{
				selector.setOnAction(event ->
				{
					if (updating || getTableRow() == null || getTableRow().getItem() == null)
						return;
					PreviewMessageRow row = getTableRow().getItem();
					SclxImportDisposition selected = selector.getValue();
					if (row.message() == null || selected == null)
						return;
					String key = dispositionKey(row.message());
					if (selected == SclxImportDisposition.NO_CHANGE)
						sclxDispositionSelections.remove(key);
					else
						sclxDispositionSelections.put(key, selected);
					markSclxChoicesDirty(
						"Re-preview to apply the selected message disposition and retry validation.");
				});
			}

			@Override
			protected void updateItem(String value, boolean empty)
			{
				super.updateItem(value, empty);
				PreviewMessageRow row = getTableRow() == null ? null : getTableRow().getItem();
				if (empty || row == null)
				{
					setText(null);
					setGraphic(null);
					return;
				}
				updating = true;
				try
				{
					selector.getItems().setAll(row.availableDispositions());
					selector.setValue(row.selectedDisposition());
					selector.setDisable(row.message() == null || row.availableDispositions().size() == 1);
					selector.setTooltip(new Tooltip(row.message() == null
						? "This preview family has no SCLX source correction."
						: "Choose how the next SCLX preview should handle this message."));
				}
				finally
				{
					updating = false;
				}
				setText(null);
				setGraphic(selector);
			}
		});
		warnings.getColumns().addAll(message, disposition);
		warnings.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
	}
	
	private void buildSclxEntityTable()
	{
		sclxEntities.setId("sclxPreviewEntities");
		TableColumn<SclxImportEntityPreview, String> conflictChoice =
			stringColumn("Conflict Choice", value -> value.conflictChoice() == null
				? "" : value.conflictChoice().toString());
		conflictChoice.setCellFactory(column -> new TableCell<>()
		{
			private final ComboBox<SclxImportConflictChoice> selector = new ComboBox<>();
			private boolean updating;
			{
				selector.setOnAction(event ->
				{
					if (updating || getTableRow() == null || getTableRow().getItem() == null)
						return;
					SclxImportEntityPreview item = getTableRow().getItem();
					SclxImportConflictChoice selected = selector.getValue();
					if (selected != null)
					{
						sclxConflictSelections.put(conflictKey(item), selected);
						markSclxChoicesDirty(
							"Re-preview to apply the selected conflicting-record winner and retry validation.");
					}
				});
			}

			@Override
			protected void updateItem(String value, boolean empty)
			{
				super.updateItem(value, empty);
				if (empty || getTableRow() == null || getTableRow().getItem() == null)
				{
					setText(null);
					setGraphic(null);
					return;
				}
				SclxImportEntityPreview item = getTableRow().getItem();
				if (item.identityMatch() != org.nonprofitbookkeeping.interchange.InterchangeIdentityMatch.CONFLICT)
				{
					setText("");
					setGraphic(null);
					return;
				}
				updating = true;
				try
				{
					selector.getItems().setAll(SclxImportConflictChoice.KEEP_TARGET);
					if (item.sourceChoiceAllowed())
						selector.getItems().add(SclxImportConflictChoice.TAKE_SOURCE);
					SclxImportConflictChoice selected = sclxConflictSelections.get(conflictKey(item));
					selector.setValue(selected == null ? item.conflictChoice() : selected);
				}
				finally
				{
					updating = false;
				}
				setText(null);
				setGraphic(selector);
			}
		});
		sclxEntities.getColumns().addAll(
			stringColumn("Type", SclxImportEntityPreview::entityType),
			stringColumn("External ID", SclxImportEntityPreview::externalId),
			stringColumn("Disposition", value -> value.identityMatch().name()),
			conflictChoice,
			stringColumn("Conflict Detail", SclxImportEntityPreview::conflictDetail),
			stringColumn("Local ID", SclxImportEntityPreview::localEntityId),
			stringColumn("Source Path", SclxImportEntityPreview::path));
		sclxEntities
			.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
		
	}
	
	private void buildSclxMappingTable()
	{
		sclxMappings.setId("sclxPreviewMappings");
		TableColumn<SclxImportMappingRequirement, String> target =
			stringColumn("Target / Select", SclxImportMappingRequirement::targetCode);
		target.setCellFactory(column -> new TableCell<>()
		{
			private final ComboBox<String> selector = new ComboBox<>();
			private boolean updating;
			{
				selector.setPromptText("Select compatible target");
				selector.setOnAction(event ->
				{
					if (updating)
						return;
					SclxImportMappingRequirement mapping =
						getTableRow() == null ? null : getTableRow().getItem();
					String selected = selector.getValue();
					if (mapping != null && selected != null &&
						!selected.isBlank())
					{
						String key = mappingKey(mapping);
						if (mapping.resolution() == SclxImportMappingRequirement.Resolution.CREATE &&
							selected.equals(mapping.targetCode()))
							sclxMappingSelections.remove(key);
						else
							sclxMappingSelections.put(key, selected);
						markSclxChoicesDirty(
							"Re-preview to apply the selected SCLX target mapping and retry validation.");
					}
				});
			}

			@Override
			protected void updateItem(String value, boolean empty)
			{
				super.updateItem(value, empty);
				if (empty || getTableRow() == null || getTableRow().getItem() == null)
				{
					setText(null);
					setGraphic(null);
					return;
				}
				SclxImportMappingRequirement mapping = getTableRow().getItem();
				if (mapping.compatibleTargetCodes().isEmpty() ||
					mapping.resolution() == SclxImportMappingRequirement.Resolution.AS_IS)
				{
					setText(Objects.toString(value, ""));
					setGraphic(null);
					return;
				}
				updating = true;
				try
				{
					List<String> targets = new ArrayList<>();
					if (mapping.targetCode() != null) targets.add(mapping.targetCode());
					mapping.compatibleTargetCodes().stream()
						.filter(candidate -> !targets.contains(candidate))
						.forEach(targets::add);
					selector.getItems().setAll(targets);
					String selected = sclxMappingSelections.get(mappingKey(mapping));
					if (selected == null &&
						(mapping.resolution() == SclxImportMappingRequirement.Resolution.MAPPED ||
						 mapping.resolution() == SclxImportMappingRequirement.Resolution.CREATE))
					{
						selected = mapping.targetCode();
					}
					selector.setValue(selected);
				}
				finally
				{
					updating = false;
				}
				setText(null);
				setGraphic(selector);
			}
		});
		sclxMappings.getColumns().addAll(
			stringColumn("Kind", value -> value.kind().name()),
			stringColumn("Source", SclxImportMappingRequirement::sourceCode),
			target,
			stringColumn("Resolution", value -> value.resolution().name()),
			stringColumn("Used", value -> value.used() ? "Yes" : "No"),
			stringColumn("Blocking", value -> value.blocking() ? "Yes" : "No"),
			wrappingColumn("Detail", SclxImportMappingRequirement::detail));
		sclxMappings
			.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
		
	}
	
	private void buildSclxTransactionTable()
	{
		sclxTransactions.setId("sclxPreviewTransactions");
		sclxTransactions.getColumns().addAll(
			stringColumn("Transaction ID",
				SclxImportTransactionPreview::transactionId),
			stringColumn("Description",
				SclxImportTransactionPreview::description),
			stringColumn("Source Lines",
				value -> String.valueOf(value.sourceLineCount())),
			stringColumn("Posting Lines",
				value -> String.valueOf(value.postingLineCount())),
			stringColumn("Zero Lines",
				value -> String.valueOf(value.zeroValueLineCount())),
			stringColumn("Balanced", value -> value.balanced() ? "Yes" : "No"),
			stringColumn("Required Action",
				ImportPreviewPanel::transactionAction));
		sclxTransactions
			.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
		
	}
	
	private void buildBankTables()
	{
		bankRows.setId("bankReviewPreviewRows");
		bankRows.getColumns().addAll(
			stringColumn("Source Row",
				value -> String.valueOf(value.sourceRowNumber())),
			stringColumn("Source ID",
				BankImportNormalizationService.NormalizedBankStatementLine::sourceTransactionId),
			stringColumn("Transaction Date",
				value -> Objects.toString(value.transactionDate(), "")),
			stringColumn("Posted Date",
				value -> Objects.toString(value.postedDate(), "")),
			stringColumn("Amount",
				value -> Objects.toString(value.amount(), "")),
			stringColumn("Currency",
				BankImportNormalizationService.NormalizedBankStatementLine::currency),
			stringColumn("Type",
				BankImportNormalizationService.NormalizedBankStatementLine::transactionType),
			stringColumn("Payee",
				BankImportNormalizationService.NormalizedBankStatementLine::name),
			stringColumn("Memo",
				BankImportNormalizationService.NormalizedBankStatementLine::memo),
			stringColumn("Duplicate",
				value -> value.exactDuplicate() ? "Exact" :
					value.probableDuplicate() ? "Probable" : "No"));
		bankRows.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
		bankRows.setPlaceholder(new Label(
			"Preview an OFX/QFX, mapped CSV, or normalized bank CSV statement."));
		
		bankCsvOriginalRows.setId("bankCsvOriginalPreviewRows");
		bankCsvOriginalRows.getColumns().addAll(
			stringColumn("Source Row",
				value -> String.valueOf(value.sourceRowNumber())),
			stringColumn("Original Logical Row",
				org.nonprofitbookkeeping.interchange.bank.BankCsvParser.OriginalRow::originalText),
			stringColumn("Mapped Values",
				value -> value.mappedValues().toString()));
		bankCsvOriginalRows
			.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
		bankCsvOriginalRows.setPlaceholder(new Label(
			"Mapped CSV preview preserves original logical rows here."));
		
	}
	
	private void configureBankSelectors()
	{
		bankAccount.setId("bankReviewConfiguredAccount");
		bankAccount.setPromptText("Select configured account");
		bankAccount.setConverter(new javafx.util.StringConverter<>()
		{
			@Override
			public String toString(CompanyBankAccount value)
			{
				return value == null ? "" : value.getName();
				
			}
			
			@Override
			public CompanyBankAccount fromString(String value)
			{
				return null;
				
			}
			
		});
		bankAccount.setOnShowing(event -> reloadBankTargets());
		bankAccount.valueProperty()
			.addListener((observable, oldValue, newValue) ->
			{
				clearBankPreview();
				reloadBankCsvProfiles();
			});
			
		bankCsvProfile.setId("bankCsvMappingProfile");
		bankCsvProfile.setPromptText("Select saved profile");
		ControlHelp.tip(bankCsvProfile, "Choose the saved column and parsing rules for this configured bank account.");
		bankCsvProfile.setConverter(new javafx.util.StringConverter<>()
		{
			@Override
			public String toString(
				BankCsvMappingProfileService.ProfileSummary value)
			{
				return value == null ? "" :
					value.profileName() + " v" + value.profileVersion();
				
			}
			
			@Override
			public BankCsvMappingProfileService.ProfileSummary fromString(
				String value)
			{
				return null;
				
			}
			
		});
		bankCsvProfile.setOnShowing(event -> reloadBankCsvProfiles());
		
	}
	
	private void reloadBankTargets()
	{
		Long selectedId = bankAccount.getValue() == null ? null :
			bankAccount.getValue().getId();
		Long selectedProfileId = bankCsvProfile.getValue() == null ? null :
			bankCsvProfile.getValue().id();
		
		try
		{
			var rows = bankConfigurationService.get()
				.listBankAccounts(activeCompanyCode.get()).stream()
				.filter(CompanyBankAccount::isActive)
				.toList();
			bankAccount.getItems().setAll(rows);
			
			if (selectedId != null)
			{
				rows.stream().filter(value -> selectedId.equals(value.getId()))
					.findFirst()
					.ifPresent(bankAccount::setValue);
			}
			
			if (bankAccount.getValue() == null && rows.size() == 1)
				bankAccount.setValue(rows.get(0));
			if (bankAccount.getValue() != null &&
				Objects.equals(selectedId, bankAccount.getValue().getId()))
			{
				restoreBankCsvProfile(selectedProfileId);
			}
		}
		catch (RuntimeException ex)
		{
			status.setText("Could not load configured bank accounts: " +
				UiErrors.safeMessage(ex));
		}
		
	}
	
	private void reloadBankCsvProfiles()
	{
		CompanyBankAccount account = bankAccount.getValue();
		Long selectedId = bankCsvProfile.getValue() == null ? null : bankCsvProfile.getValue().id();
		bankCsvProfile.getItems().clear();
		bankCsvProfile.setValue(null);
		if (account == null)
			return;
			
		try
		{
			bankCsvProfile.getItems()
				.setAll(bankCsvProfileService.get()
					.list(activeCompanyCode.get()).stream()
					.filter(value -> value.active() &&
						value.bankAccountId() == account.getId())
					.toList());
			restoreBankCsvProfile(selectedId);
		}
		catch (RuntimeException ex)
		{
			status.setText("Could not load bank CSV profiles: " +
				UiErrors.safeMessage(ex));
		}
		
	}

	private void restoreBankCsvProfile(Long selectedId)
	{
		if (selectedId != null)
		{
			bankCsvProfile.getItems().stream().filter(value -> value.id() == selectedId)
				.findFirst().ifPresent(bankCsvProfile::setValue);
		}
	}
	
	private static <T> TableColumn<T, String> stringColumn(String title,
		Function<T, String> value)
	{
		TableColumn<T, String> column = new TableColumn<>(title);
		column.setCellValueFactory(cell -> new SimpleStringProperty(
			Objects.toString(value.apply(cell.getValue()), "")));
		column.setCellFactory(ignored -> new TableCell<>()
		{
			@Override
			protected void updateItem(String item, boolean empty)
			{
				super.updateItem(item, empty);
				setText(empty ? null : item);
				setTooltip(empty || item == null || item.isBlank()
					? null : new Tooltip(item));
			}
		});
		return column;
		
	}

	private static <T> TableColumn<T, String> wrappingColumn(String title,
		Function<T, String> value)
	{
		TableColumn<T, String> column = stringColumn(title, value);
		column.setCellFactory(ignored -> new TableCell<>()
		{
			private final Text text = new Text();
			{
				text.wrappingWidthProperty().bind(column.widthProperty().subtract(18.0));
			}

			@Override
			protected void updateItem(String item, boolean empty)
			{
				super.updateItem(item, empty);
				if (empty || item == null)
				{
					text.setText("");
					setGraphic(null);
					setTooltip(null);
					return;
				}
				text.setText(item);
				setGraphic(text);
				setTooltip(item.isBlank() ? null : new Tooltip(item));
			}
		});
		return column;
	}
	
	private static
		String transactionAction(SclxImportTransactionPreview transaction)
	{
		ArrayList<String> actions = new ArrayList<>();
		
		if (transaction.requiresBalancingAccount())
		{
			actions.add("Select balancing account");
		}
		
		if (transaction.closedPeriodConflict())
		{
			actions.add("Closed period");
		}
		
		if (transaction.finalizedReconciliationConflict())
		{
			actions.add("Finalized reconciliation");
		}
		
		return actions.isEmpty() ? "None" : String.join("; ", actions);
		
	}
	
	private void commitAcceptedCoaRows()
	{
		CoaCsvImportService.CoaCsvBatchPreview preview = lastCoaPreview;
		String actor = sclxActor.getText().strip();
		
		if (preview == null)
		{
			status.setText("Commit unavailable: preview a COA CSV first.");
			return;
		}
		
		if (preview.acceptedRows().isEmpty())
		{
			status.setText(
				"Commit skipped: there are no accepted COA rows to commit.");
			return;
		}
		
		if (preview.hasBlockingErrors())
		{
			status.setText(
				"Commit blocked: resolve the COA CSV preview errors and preview again.");
			commitAccepted.setDisable(true);
			return;
		}
		
		if (actor.isBlank())
		{
			status.setText(
				"Commit blocked: enter an import actor for factual audit history.");
			return;
		}
		
		Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
			"Commit " + preview.acceptedCount() + " accepted COA row(s) into " +
				preview.companyCode() + " / " + preview.targetChartLabel() +
				"?\n\nSHA-256: " + preview.sourceSha256() +
				"\nRejected rows remain excluded. The accepted batch, external identities, and audit fact " +
				"commit in one transaction; any failure rolls everything back.",
			ButtonType.OK, ButtonType.CANCEL);
		confirmation.setTitle("Confirm Atomic COA CSV Commit");
		confirmation.setHeaderText("Commit the exact previewed accepted rows");
		
		ownDialog(confirmation);
		if (confirmation.showAndWait().orElse(ButtonType.CANCEL) !=
			ButtonType.OK)
		{
			status.setText("COA CSV commit cancelled; no data was changed.");
			return;
		}
		
		CoaCsvImportService.CoaCsvBatchPreview confirmed =
			preview.confirmedCopy();
		commitAccepted.setDisable(true);
		status.setText(
			"Committing the exact accepted COA CSV batch atomically...");
		runCommitOperation("import-preview-commit-coa",
			"Committing accepted COA rows atomically",
			() -> UiServiceRegistry.coaCsvImport().commit(confirmed, actor),
			result ->
			{
				showTextMessages(result.errors());
				
				if (result.committed())
				{
					status.setText("Committed accepted COA batch: created=" +
						result.createdCount() + ", updated=" +
						result.updatedCount() + ", skipped=" +
						result.skippedCount() + ".");
				}
				else
				{
					status.setText("COA CSV commit did not change data" +
						(result.rolledBack() ? "; the batch was rolled back" :
							"") +
						". Preview again before retrying. " +
						String.join("; ", result.errors()));
				}
				
			},
			ex ->
			{
				status.setText(
					"Could not commit accepted COA rows; no successful batch was reported: " +
						UiErrors.safeMessage(ex));
			});
			
	}

	static AccountType parseAccountTypeToken(String token)
	{
		return CoaCsvImportService.parseAccountTypeToken(token);
		
	}
	
	static NormalBalance parseNormalBalanceToken(String token)
	{
		return CoaCsvImportService.parseNormalBalanceToken(token);
		
	}
	
	static String normalizeEnumToken(String token)
	{
		
		if (token == null || token.isBlank())
		{
			throw new IllegalArgumentException("Enum token is required.");
		}
		
		return token.trim()
			.toUpperCase(Locale.ROOT)
			.replace('-', '_')
			.replace(' ', '_')
			.replace('/', '_');
		
	}
	
	private void chooseAndPreviewCoa()
	{
		chooseOpenFile("Preview COA CSV",
			new FileChooser.ExtensionFilter("CSV Files", "*.csv"))
			.ifPresent(this::previewCoa);
		
	}
	
	private void chooseAndPreviewSclx()
	{
		chooseOpenFile("Preview SCLX Active Company File",
			new FileChooser.ExtensionFilter("SCLX Active Company Files",
				"*.sclx", "*.json"))
			.ifPresent(this::previewSclx);
		
	}
	
	private void chooseAndPreviewBank()
	{
		reloadBankTargets();
		
		if (bankAccount.getValue() == null)
		{
			status.setText(
				"Select an active configured bank account before previewing OFX/QFX.");
			return;
		}
		
		chooseOpenFile("Preview Bank OFX/QFX",
			new FileChooser.ExtensionFilter("Bank Statement Files", "*.ofx",
				"*.qfx"))
			.ifPresent(this::previewBank);
		
	}
	
	private void chooseAndPreviewBankCsv()
	{
		reloadBankTargets();
		CompanyBankAccount account = bankAccount.getValue();
		BankCsvMappingProfileService.ProfileSummary profile =
			bankCsvProfile.getValue();
		
		if (account == null || profile == null)
		{
			status.setText(
				"Select an active configured bank account and saved CSV profile before previewing CSV.");
			return;
		}
		
		chooseOpenFile("Preview Mapped Bank CSV",
			new FileChooser.ExtensionFilter("Bank CSV Files", "*.csv"))
			.ifPresent(this::previewBankCsv);
		
	}
	
	private void chooseAndPreviewNormalizedBankCsv()
	{
		reloadBankTargets();
		
		if (bankAccount.getValue() == null)
		{
			status.setText(
				"Select an active configured bank account before previewing normalized bank CSV.");
			return;
		}
		
		chooseOpenFile(
			"Preview Normalized Bank CSV",
			new FileChooser.ExtensionFilter("Normalized Bank CSV 1.0", "*.csv"))
			.ifPresent(this::previewNormalizedBankCsv);
		
	}
	
	private void chooseAndSaveBankCsvProfile()
	{
		reloadBankTargets();
		CompanyBankAccount account = bankAccount.getValue();
		
		if (account == null)
		{
			status.setText(
				"Select an active configured bank account before saving a CSV profile.");
			return;
		}
		
		chooseOpenFile("Save Bank CSV Mapping Profile",
			new FileChooser.ExtensionFilter("Bank CSV Mapping Profile",
				"*.sclx", "*.json"))
			.ifPresent(path -> saveBankCsvProfile(path, account));
		
	}
	
	private void saveBankCsvProfile(Path profileFile,
		CompanyBankAccount account)
	{
		String company = activeCompanyCode.get();
		status.setText(
			"Validating and saving the selected bank CSV mapping profile...");
		runCommitOperation("import-preview-save-bank-csv-profile",
			"Saving mapped CSV profile",
			() -> bankCsvProfileService.get().create(
				company, account.getId(), readProfile(profileFile)),
			result ->
			{
				reloadBankCsvProfiles();
				bankCsvProfile.getItems().stream()
					.filter(value -> value.id() == result.id())
					.findFirst().ifPresent(bankCsvProfile::setValue);
				status.setText("Saved CSV profile " + result.profileName() +
					" v" + result.profileVersion() + " for " +
					account.getName() + ".");
			},
			ex ->
			{
				status.setText("Could not save bank CSV profile: " +
					UiErrors.safeMessage(ex));
			});
			
	}
	
	void previewCoa(Path file)
	{
		clearCoaPreview();
		clearSclxPreview();
		clearBankPreview();
		status.setText(
			"Previewing COA CSV without changing the active company...");
		runPreviewOperation(
			"import-preview-coa",
			"Reading and validating COA CSV",
			"COA CSV preview cancelled before commit; no data was changed.",
			() -> UiServiceRegistry.coaCsvImport().preview(file), result ->
			{
				clearSclxPreview();
				clearBankPreview();
				lastCoaPreview = result;
				acceptedCoaRows.getItems().setAll(result.acceptedRows());
				rejectedCoaRows.getItems().setAll(result.rejectedRows());
				ArrayList<String> messages = new ArrayList<>(result.warnings());
				result.blockingErrors()
					.forEach(message -> messages.add("BLOCKING: " + message));
				showTextMessages(messages);
				commitAccepted.setDisable(result.acceptedRows().isEmpty() ||
					result.hasBlockingErrors());
				showResults(0);
				status.setText("Previewed " + result.totalRowCount() +
					" COA row(s) from " + result.sourceName() + " for " +
					result.companyCode() + " / " + result.targetChartLabel() +
					": accepted " + result.acceptedCount() + ", rejected " +
					result.rejectedCount() + ", blocking " +
					result.blockingErrors().size() + ". SHA-256 " +
					result.sourceSha256() + ". No data was changed.");
			}, ex -> {
				clearBankPreview();
				warnings.getItems().clear();
				acceptedCoaRows.getItems().clear();
				rejectedCoaRows.getItems().clear();
				commitAccepted.setDisable(true);
				status.setText(
					"Could not preview COA CSV: " + UiErrors.safeMessage(ex));
			});
			
	}
	
	private void previewSclx(Path file)
	{
		previewSclx(file, List.of(), List.of(), List.of());
	}

	private void previewSclx(
		Path file,
		List<SclxImportMappingSelection> selections,
		List<SclxImportConflictSelection> conflictSelections,
		List<SclxImportDispositionSelection> dispositionSelections)
	{
		clearSourceFileRepair();
		clearCoaPreview();
		clearSclxPreview();
		clearBankPreview();
		warnings.getItems().clear();
		SclxPreviewOperation fixedScopePreview;
		
		try
		{
			fixedScopePreview = Objects.requireNonNull(
				sclxPreviewFactory.capture(),
				"captured SCLX preview operation");
		}
		catch (RuntimeException ex)
		{
			clearCoaPreview();
			clearSclxPreview();
			warnings.getItems().clear();
			status.setText(
				"Could not prepare SCLX preview: " + UiErrors.safeMessage(ex));
			return;
		}
		
		previewSclx.setDisable(true);
		commitAccepted.setDisable(true);
		status
			.setText("Previewing SCLX without changing the active company...");
		runPreviewOperation(
			"import-preview-sclx",
			"Reading and validating SCLX",
			"SCLX preview cancelled before commit; no data was changed.",
			() -> fixedScopePreview.preview(
				file, selections, conflictSelections, dispositionSelections), result ->
			{
				previewSclx.setDisable(false);
				selections.forEach(selection -> sclxMappingSelections.put(
					mappingKey(selection.kind(), selection.sourceId()), selection.targetCode()));
				conflictSelections.forEach(selection -> sclxConflictSelections.put(
					conflictKey(selection.entityType(), selection.externalId()), selection.choice()));
				dispositionSelections.forEach(selection ->
				{
					if (selection.disposition() == SclxImportDisposition.NO_CHANGE)
						sclxDispositionSelections.remove(selection.key());
					else
						sclxDispositionSelections.put(selection.key(), selection.disposition());
				});
				applySclxPreview(file, result);
			}, ex -> {
				previewSclx.setDisable(false);
				clearCoaPreview();
				clearSclxPreview();
				warnings.getItems().clear();
				showSourceFileError("Could not preview SCLX. ", ex, this::chooseAndPreviewSclx, false);
			});
			
	}

	private void repreviewSclxMappings()
	{
		Path source = lastSclxSource;
		SclxImportPreview preview = lastSclxPreview;
		if (source == null || preview == null)
		{
			status.setText("Preview an SCLX file before applying account or fund mappings.");
			return;
		}
		List<SclxImportMappingSelection> selections = preview.mappings().stream()
			.filter(mapping -> sclxMappingSelections.containsKey(mappingKey(mapping)))
			.map(mapping -> new SclxImportMappingSelection(
				mapping.kind(), mapping.sourceId(),
				sclxMappingSelections.get(mappingKey(mapping))))
			.toList();
		List<SclxImportConflictSelection> conflictSelections = conflictSelections(preview);
		List<SclxImportDispositionSelection> dispositionSelections =
			dispositionSelections(preview);
		if (selections.isEmpty() && conflictSelections.isEmpty() &&
			dispositionSelections.isEmpty())
		{
			status.setText("Select at least one account/fund mapping or conflicting-record winner first.");
			return;
		}
		previewSclx(source, selections, conflictSelections, dispositionSelections);
	}

	private void repreviewSameSclx()
	{
		Path source = lastSclxSource;
		SclxImportPreview preview = lastSclxPreview;
		if (source == null || preview == null)
		{
			status.setText("Preview an SCLX file before re-previewing it.");
			return;
		}
		List<SclxImportMappingSelection> selections = preview.mappings().stream()
			.filter(mapping -> sclxMappingSelections.containsKey(mappingKey(mapping)))
			.map(mapping -> new SclxImportMappingSelection(
				mapping.kind(), mapping.sourceId(),
				sclxMappingSelections.get(mappingKey(mapping))))
			.toList();
		previewSclx(source, selections, conflictSelections(preview),
			dispositionSelections(preview));
	}

	private List<SclxImportDispositionSelection> dispositionSelections(
		SclxImportPreview preview)
	{
		java.util.Map<String, InterchangeValidationMessage> messages =
			new LinkedHashMap<>();
		preview.operation().messages().forEach(message ->
			messages.put(dispositionKey(message), message));
		preview.dispositions().forEach(selection -> messages.putIfAbsent(
			selection.key(), new InterchangeValidationMessage(
				org.nonprofitbookkeeping.interchange.InterchangeMessageSeverity.INFO,
				selection.code(), selection.path(), "Previously selected disposition.", false)));
		return sclxDispositionSelections.entrySet().stream()
			.filter(entry -> messages.containsKey(entry.getKey()))
			.map(entry ->
			{
				InterchangeValidationMessage message = messages.get(entry.getKey());
				return new SclxImportDispositionSelection(
					message.code(), message.path(), entry.getValue());
			})
			.toList();
	}

	private List<SclxImportConflictSelection> conflictSelections(SclxImportPreview preview)
	{
		return preview.operation().items().stream()
			.filter(item -> sclxConflictSelections.containsKey(conflictKey(item)))
			.map(item -> new SclxImportConflictSelection(
				item.entityType(), item.externalId(),
				sclxConflictSelections.get(conflictKey(item))))
			.toList();
	}

	private static String conflictKey(SclxImportEntityPreview item)
	{
		return conflictKey(item.entityType(), item.externalId());
	}

	private static String conflictKey(String entityType, String externalId)
	{
		return entityType + "\u0000" + externalId;
	}

	private static String mappingKey(SclxImportMappingRequirement mapping)
	{
		return mappingKey(mapping.kind(), mapping.sourceId());
	}

	private static String mappingKey(
		SclxImportMappingRequirement.Kind kind, String sourceId)
	{
		return kind.name() + "\u0000" + sourceId;
	}

	private void markSclxChoicesDirty(String message)
	{
		sclxMappingsDirty = true;
		confirmSclxMappings.setSelected(false);
		confirmLegacySclxAllocations.setSelected(false);
		confirmExistingCompanyImport.setSelected(false);
		applySclxMappings.setDisable(false);
		updateSclxCommitAvailability();
		status.setText(message);
	}
	
	void applySclxPreview(SclxImportPreview result)
	{
		applySclxPreview(null, result);
		
	}
	
	void applySclxPreview(Path source, SclxImportPreview result)
	{
		Objects.requireNonNull(result, "result");
		clearCoaPreview();
		clearBankPreview();
		lastSclxSource =
			source == null ? null : source.toAbsolutePath().normalize();
		repreviewSclx.setDisable(lastSclxSource == null);
		lastSclxPreview = result;
		lastSclxCommitService = null;
		sclxMappingsDirty = false;
		result.dispositions().forEach(selection ->
			sclxDispositionSelections.put(selection.key(), selection.disposition()));
		boolean mappingsRequired = result.recommendedAccountMode() ==
			org.nonprofitbookkeeping.interchange.sclx.SclxAccountMode.MAPPED;
		boolean existingCompanyApprovalRequired = result.targetPopulated() &&
			(result.operation().counts().created() > 0L ||
				result.operation().counts().updated() > 0L);
		confirmSclxMappings.setSelected(false);
		confirmLegacySclxAllocations.setSelected(false);
		boolean legacyAllocationReview = result.operation().messages().stream()
			.anyMatch(message -> message.code().equals("SCLX_UNALLOCATED_CONTROL_LINE"));
		confirmLegacySclxAllocations.setVisible(legacyAllocationReview);
		confirmLegacySclxAllocations.setManaged(legacyAllocationReview);
		confirmSclxMappings.setVisible(mappingsRequired);
		confirmSclxMappings.setManaged(mappingsRequired);
		confirmExistingCompanyImport.setSelected(false);
		confirmExistingCompanyImport.setVisible(existingCompanyApprovalRequired);
		confirmExistingCompanyImport.setManaged(existingCompanyApprovalRequired);

		if (lastSclxSource != null && sclxPreviewEligible(result))
		{
			
			try
			{
				lastSclxCommitService = Objects.requireNonNull(
					sclxCommitFactory.apply(result.targetCompanyCode()),
					"SCLX commit service");
			}
			catch (RuntimeException ex)
			{
				status.setText("Could not prepare SCLX import: " +
					UiErrors.safeMessage(ex));
			}
			
		}
		
		sclxEntities.getItems().setAll(result.operation().items());
		sclxMappings.getItems().setAll(result.mappings());
		sclxTransactions.getItems().setAll(result.transactions());
		showSclxMessages(result.operation().messages());
		int firstBlockingMessage = -1;
		for (int index = 0; index < result.operation().messages().size(); index++)
		{
			if (result.operation().messages().get(index).blocking())
			{
				firstBlockingMessage = index;
				break;
			}
		}
		if (!warnings.getItems().isEmpty())
		{
			int selectedMessage = firstBlockingMessage >= 0 ? firstBlockingMessage : 0;
			warnings.getSelectionModel().select(selectedMessage);
			messageDetails.setText(warnings.getItems().get(selectedMessage).displayText());
		}
		sclxCounts.getItems()
			.setAll(result.sectionCounts().entitiesByType().entrySet().stream()
				.sorted(java.util.Map.Entry.comparingByKey())
				.map(entry -> entry.getKey() + ": " + entry.getValue())
				.toList());
		sclxCounts.getItems().addAll(
			"Total entities: " + result.sectionCounts().totalEntities(),
			"References: " + result.sectionCounts().referenceCount(),
			"Relationships: " + result.sectionCounts().relationshipCount(),
			"Unsupported sections: " +
				result.sectionCounts().unsupportedSectionCount());
		showResults(1);
		
		updateSclxCommitAvailability();
		String outcome = result.hasBlockingErrors() ? "BLOCKED" :
			existingCompanyApprovalRequired && mappingsRequired ?
				"APPROVE EXISTING-COMPANY IMPORT AND MAPPINGS" :
			existingCompanyApprovalRequired ? "APPROVE EXISTING-COMPANY IMPORT" :
			mappingsRequired ? "APPROVE MAPPINGS TO IMPORT" : "READY TO IMPORT";
		status.setText("Previewed SCLX " + result.version().externalValue() +
			" from " + result.operation().sourceName() + " for target " +
			result.targetCompanyCode() + ": " +
			result.sectionCounts().totalEntities() + " entities, " +
			result.operation().counts().created() + " new, " +
			result.operation().counts().updated() + " mapped, " +
			result.operation().counts().identical() + " identical, " +
			result.operation().counts().errors() +
			" blocking error(s); account mode " +
			result.recommendedAccountMode() + "; " + outcome +
			". No data was changed.");
		
	}
	
	private static boolean sclxPreviewEligible(SclxImportPreview preview)
	{
		return !preview.hasBlockingErrors();
		
	}
	
    private static boolean hasNmrPolicies(SclxImportPreview preview)
    {
        return preview.operation().items().stream().anyMatch(item -> "NMR_POLICY_VERSION".equals(item.entityType()));
    }

	private boolean sclxCommitReady(SclxImportPreview preview)
	{
		return sclxPreviewEligible(preview) && !sclxMappingsDirty &&
            (!hasNmrPolicies(preview) || UiPermissionGate.allows(ApplicationPermission.COMPANY_ADMIN)) &&
			(!confirmLegacySclxAllocations.isManaged() || confirmLegacySclxAllocations.isSelected()) &&
			(!confirmExistingCompanyImport.isManaged() ||
				confirmExistingCompanyImport.isSelected()) &&
			(preview.recommendedAccountMode() !=
				org.nonprofitbookkeeping.interchange.sclx.SclxAccountMode.MAPPED ||
				confirmSclxMappings.isSelected());
		
	}
	
    private SclxImportMappingRequirement firstBlockedMapping()
    {
        return sclxMappings.getItems().stream()
                .filter(row -> row.resolution() == SclxImportMappingRequirement.Resolution.CONFLICT
                        || row.resolution() == SclxImportMappingRequirement.Resolution.UNRESOLVED)
                .findFirst().orElse(null);
    }

    private Optional<CheckBox> firstPendingApproval()
    {
        return List.of(confirmExistingCompanyImport, confirmSclxMappings, confirmLegacySclxAllocations).stream()
                .filter(check -> check.isManaged() && !check.isSelected()).findFirst();
    }

	private void updateSclxCommitAvailability()
	{
		boolean ready = lastSclxSource != null && lastSclxPreview != null &&
			lastSclxCommitService != null && sclxCommitReady(lastSclxPreview) &&
			!sclxActor.getText().isBlank();
        boolean policyDenied = lastSclxPreview != null && hasNmrPolicies(lastSclxPreview)
                && !UiPermissionGate.allows(ApplicationPermission.COMPANY_ADMIN);
        Wizard.show(resolveMapping, lastSclxPreview != null && firstBlockedMapping() != null);
        Wizard.show(reviewSclxApprovals, lastSclxPreview != null && firstPendingApproval().isPresent());
        commitSclx.setDisable(!ready);
        commitSclx.setTooltip(policyDenied ? new Tooltip(
                "Importing saved NMR policy versions requires Company Administration permission (ADMIN/MANAGER).") : null);
		
	}
	
	private void confirmAndCommitSclx()
	{
		Path source = lastSclxSource;
		SclxImportPreview preview = lastSclxPreview;
		SclxImportCommitService commitService = lastSclxCommitService;
		String actor = sclxActor.getText().strip();
		boolean mappingsApproved = confirmSclxMappings.isSelected();
		boolean legacyAllocationsApproved = confirmLegacySclxAllocations.isSelected();
		boolean existingCompanyImportApproved =
			confirmExistingCompanyImport.isSelected();
		
		if (source == null || preview == null || commitService == null ||
			actor.isBlank() || !sclxCommitReady(preview))
		{
			status.setText(
				"Import unavailable: resolve preview errors and complete all displayed mapping, company and legacy-allocation approvals first.");
			updateSclxCommitAvailability();
			return;
		}
		
		Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
			"Import " + preview.sectionCounts().totalEntities() +
				" governed entities from " + preview.operation().sourceName() +
				" into " + preview.operation().targetLabel() +
				"?\n\nSHA-256: " + preview.operation().sourceSha256() +
				"\n\nExisting company settings and approved mapped accounts/funds are preserved. " +
				"New governed entities are added in one transaction; any failure rolls everything back." +
				(legacyAllocationsApproved ? "\n\nYou acknowledge preserving incomplete historical item allocations. Gaps will block supplemental readiness until reviewed repair." : "") +
				sclxCompatibilityConfirmationText(preview),
			ButtonType.OK, ButtonType.CANCEL);
		confirmation.setTitle("Confirm Atomic SCLX Import");
		confirmation.setHeaderText("Import the exact previewed SCLX file");
		
		ownDialog(confirmation);
		if (confirmation.showAndWait().orElse(ButtonType.CANCEL) !=
			ButtonType.OK)
		{
			status.setText("SCLX import cancelled; no data was changed.");
			return;
		}
		
		previewSclx.setDisable(true);
		commitSclx.setDisable(true);
		status.setText("Importing the exact previewed SCLX file atomically...");
		runCommitOperation("import-preview-sclx-commit",
			"Committing SCLX atomically",
			() -> commitService.commit(source, preview, actor, mappingsApproved,
				existingCompanyImportApproved, legacyAllocationsApproved),
			this::applySclxImportResult,
			ex ->
			{
				previewSclx.setDisable(false);
				updateSclxCommitAvailability();
				status.setText(
					"Could not import SCLX: " + UiErrors.safeMessage(ex));
			});
			
	}
	
	static String sclxCompatibilityConfirmationText(SclxImportPreview preview)
	{
		List<String> decisions = new ArrayList<>(preview.operation().messages().stream()
			.filter(message -> message.code().startsWith("SCLX_DONOR_"))
			.map(InterchangeValidationMessage::message)
			.distinct()
			.toList());
		preview.dispositions().stream()
			.map(selection -> selection.disposition().displayName() + " — " +
				selection.code() + " [" + selection.path() + "]")
			.forEach(decisions::add);

		if (decisions.isEmpty())
		{
			return "";
		}

		return "\n\nDonor compatibility decisions applied:\n- " +
			String.join("\n- ", decisions);

	}

	private void applySclxImportResult(SclxImportResult result)
	{
		previewSclx.setDisable(false);
		showTextMessages(result.messages().stream()
			.map(ImportPreviewPanel::displayMessage).toList());
		
		if (result.committed())
		{
			lastSclxSource = null;
			repreviewSclx.setDisable(true);
			lastSclxPreview = null;
			lastSclxCommitService = null;
			commitSclx.setDisable(true);
			applySclxMappings.setDisable(true);
			sclxMappingSelections.clear();
			sclxConflictSelections.clear();
			sclxDispositionSelections.clear();
			sclxMappingsDirty = false;
			confirmSclxMappings.setSelected(false);
		confirmLegacySclxAllocations.setSelected(false);
			confirmSclxMappings.setVisible(false);
		confirmLegacySclxAllocations.setVisible(false);
		confirmLegacySclxAllocations.setManaged(false);
			confirmSclxMappings.setManaged(false);
			confirmExistingCompanyImport.setSelected(false);
			confirmExistingCompanyImport.setVisible(false);
			confirmExistingCompanyImport.setManaged(false);
			status.setText(
				"Imported SCLX atomically into " + result.targetLabel() +
					": created " + result.counts().created() + ", mapped " +
					result.counts().updated() + ", identical " +
					result.counts().identical() + ", SHA-256 " +
					result.sourceSha256() +
					". Select Journal or another open workspace to refresh imported data.");
			return;
		}
		
		lastSclxSource = null;
		repreviewSclx.setDisable(true);
		lastSclxPreview = null;
		lastSclxCommitService = null;
		commitSclx.setDisable(true);
		applySclxMappings.setDisable(true);
		sclxMappingSelections.clear();
		sclxConflictSelections.clear();
		sclxDispositionSelections.clear();
		sclxMappingsDirty = false;
		confirmSclxMappings.setSelected(false);
		confirmLegacySclxAllocations.setSelected(false);
		confirmSclxMappings.setVisible(false);
		confirmLegacySclxAllocations.setVisible(false);
		confirmLegacySclxAllocations.setManaged(false);
		confirmSclxMappings.setManaged(false);
		confirmExistingCompanyImport.setSelected(false);
		confirmExistingCompanyImport.setVisible(false);
		confirmExistingCompanyImport.setManaged(false);
		status.setText(
			"SCLX import rolled back; no partial data was kept. Review the reported errors and preview again.");
		
	}
	
	private static String displayMessage(InterchangeValidationMessage message)
	{
		String path =
			message.path().isBlank() ? "" : " [" + message.path() + "]";
		return message.severity() + " " + message.code() + path + ": " +
			message.message();
		
	}

	private void showTextMessages(List<String> messages)
	{
		warnings.getItems().setAll(messages.stream()
			.map(PreviewMessageRow::textOnly)
			.toList());
	}

	private void showSclxMessages(List<InterchangeValidationMessage> messages)
	{
		warnings.getItems().setAll(messages.stream()
			.map(message -> PreviewMessageRow.sclx(
				message,
				sclxDispositionSelections.getOrDefault(
					dispositionKey(message), SclxImportDisposition.NO_CHANGE)))
			.toList());
	}

	private static String dispositionKey(InterchangeValidationMessage message)
	{
		return SclxImportDispositionSelection.key(message.code(), message.path());
	}

	private static List<SclxImportDisposition> availableDispositions(
		InterchangeValidationMessage message)
	{
		List<SclxImportDisposition> result = new ArrayList<>();
		result.add(SclxImportDisposition.NO_CHANGE);
		if (!message.blocking())
			result.add(SclxImportDisposition.IGNORE);
		if (Set.of("SCLX_DATE_REQUIRED", "SCLX_DATE_INVALID",
			"SCLX_DONOR_ACCOUNT_TYPE_UNSUPPORTED").contains(message.code()))
			result.add(SclxImportDisposition.MAKE_SUGGESTED_CORRECTION);
		if (droppablePath(message.path()))
			result.add(SclxImportDisposition.DROP_RECORD);
		return List.copyOf(result);
	}

	private static boolean droppablePath(String path)
	{
		return path != null && path.startsWith("$.") &&
			(path.matches(".*\\[\\d+\\].*") || path.indexOf('.', 2) < 0);
	}
	
	private void clearCoaPreview()
	{
		lastCoaPreview = null;
		acceptedCoaRows.getItems().clear();
		rejectedCoaRows.getItems().clear();
		commitAccepted.setDisable(true);
		
	}
	
	private void clearSclxPreview()
	{
		lastSclxSource = null;
		repreviewSclx.setDisable(true);
		lastSclxPreview = null;
		lastSclxCommitService = null;
		commitSclx.setDisable(true);
		applySclxMappings.setDisable(true);
		sclxMappingSelections.clear();
		sclxConflictSelections.clear();
		sclxDispositionSelections.clear();
		sclxMappingsDirty = false;
		confirmSclxMappings.setSelected(false);
		confirmLegacySclxAllocations.setSelected(false);
		confirmSclxMappings.setVisible(false);
		confirmLegacySclxAllocations.setVisible(false);
		confirmLegacySclxAllocations.setManaged(false);
		confirmSclxMappings.setManaged(false);
		confirmExistingCompanyImport.setSelected(false);
		confirmExistingCompanyImport.setVisible(false);
		confirmExistingCompanyImport.setManaged(false);
		sclxCounts.getItems().clear();
		sclxEntities.getItems().clear();
		sclxMappings.getItems().clear();
		sclxTransactions.getItems().clear();
		
	}
	
	private void previewBank(Path file)
	{
		clearSourceFileRepair();
		clearCoaPreview();
		clearSclxPreview();
		clearBankPreview();
		warnings.getItems().clear();
		CompanyBankAccount account = bankAccount.getValue();
		String company = activeCompanyCode.get();
		BankStatementReviewService fixedScopeService =
			bankStatementReviewService.get();
		previewBank.setDisable(true);
		status.setText("Previewing OFX/QFX against " + account.getName() +
			" without changing H2...");
		runPreviewOperation(
			"import-preview-bank",
			"Reading and validating OFX/QFX",
			"OFX/QFX preview cancelled before commit; no data was changed.",
			() -> fixedScopeService.preview(file, company, account.getId()),
			result ->
			{
				previewBank.setDisable(false);
				lastBankCommitService = fixedScopeService;
				lastBankCsvCommitService = null;
				lastBankCsvReview = null;
				applyBankPreview(result, List.of());
			},
			ex ->
			{
				previewBank.setDisable(false);
				clearBankPreview();
				showSourceFileError("Could not preview bank statement. ", ex, this::chooseAndPreviewBank, false);
			});
			
	}
	
	private void previewBankCsv(Path file)
	{
		clearSourceFileRepair();
		clearCoaPreview();
		clearSclxPreview();
		clearBankPreview();
		warnings.getItems().clear();
		CompanyBankAccount account = bankAccount.getValue();
		BankCsvMappingProfileService.ProfileSummary profile =
			bankCsvProfile.getValue();
		String company = activeCompanyCode.get();
		BankCsvReviewService fixedScopeService = bankCsvReviewService.get();
		previewBankCsv.setDisable(true);
		status.setText("Previewing mapped CSV against " + account.getName() +
			" without changing H2...");
		runPreviewOperation(
			"import-preview-bank-csv",
			"Reading and validating mapped bank CSV",
			"Mapped bank CSV preview cancelled before commit; no data was changed.",
			() -> fixedScopeService.preview(file, company, account.getId(),
				profile.id()),
			result ->
			{
				previewBankCsv.setDisable(false);
				lastBankCsvCommitService = fixedScopeService;
				lastBankCommitService = null;
				lastBankCsvReview = result;
				applyBankPreview(result.review(), result.originalRows());
			},
			ex ->
			{
				previewBankCsv.setDisable(false);
				clearBankPreview();
				showSourceFileError("Could not preview mapped bank CSV. ", ex, this::chooseAndPreviewBankCsv, true);
			});
			
	}
	
	private void previewNormalizedBankCsv(Path file)
	{
		clearSourceFileRepair();
		clearCoaPreview();
		clearSclxPreview();
		clearBankPreview();
		warnings.getItems().clear();
		CompanyBankAccount account = bankAccount.getValue();
		String company = activeCompanyCode.get();
		NormalizedBankCsvReviewService fixedScopeService =
			normalizedBankCsvReviewService.get();
		previewNormalizedBankCsv.setDisable(true);
		status.setText("Previewing normalized bank CSV against " +
			account.getName() + " without changing H2...");
		runPreviewOperation(
			"import-preview-normalized-bank-csv",
			"Reading and validating normalized bank CSV",
			"Normalized bank CSV preview cancelled before commit; no data was changed.",
			() -> fixedScopeService.preview(file, company, account.getId()),
			result ->
			{
				previewNormalizedBankCsv.setDisable(false);
				lastNormalizedBankCsvCommitService = fixedScopeService;
				lastBankCommitService = null;
				lastBankCsvCommitService = null;
				lastBankCsvReview = null;
				applyNormalizedBankCsvPreview(result);
			},
			ex ->
			{
				previewNormalizedBankCsv.setDisable(false);
				clearBankPreview();
				showSourceFileError("Could not preview normalized bank CSV. ", ex, this::chooseAndPreviewNormalizedBankCsv, false);
			});
			
	}
	
	private void clearSourceFileRepair()
	{
		sourceFileRepair.clear();
		csvProfileRepair.clear();
		ErrorAction.mark(status, false);
	}

	private void showSourceFileError(String prefix, Throwable failure, Runnable chooseFile, boolean mapped)
	{
		status.setText(prefix + UiErrors.safeMessage(failure));
		ErrorAction.mark(status, true);
		sourceFileRepair.offer("Choose corrected file", chooseFile);
		if (mapped) csvProfileRepair.offer("Review CSV mapping profile", () -> ErrorAction.focus(bankCsvProfile));
	}


	private void applyNormalizedBankCsvPreview(
		NormalizedBankCsvReviewPreview result)
	{
		clearCoaPreview();
		clearSclxPreview();
		lastNormalizedBankCsvReview = result;
		lastBankReview = null;
		confirmBankIdentity.setSelected(false);
		bankRows.getItems().setAll(result.lines());
		bankCsvOriginalRows.getItems().clear();
		showTextMessages(result.messages().stream()
			.map(ImportPreviewPanel::displayMessage).toList());
		showResults(5);
		updateBankCommitAvailability();
		status.setText("Previewed normalized bank CSV 1.0 for " +
			result.configuredAccountName() + " in " + result.companyCode() +
			" with " + result.document().batches().size() +
			" source batch(es) and " + result.lines().size() +
			" row(s), account match " + result.accountMatchStatus() +
			". No data was changed.");
		
	}
	
	private void applyBankPreview(
		BankStatementReviewPreview result,
		List<
			org.nonprofitbookkeeping.interchange.bank.BankCsvParser.OriginalRow> originalRows)
	{
		clearCoaPreview();
		clearSclxPreview();
		lastBankReview = result;
		confirmBankIdentity.setSelected(false);
		bankRows.getItems().setAll(result.lines());
		bankCsvOriginalRows.getItems().setAll(originalRows);
		showTextMessages(result.messages().stream()
			.map(ImportPreviewPanel::displayMessage).toList());
		showResults(5);
		updateBankCommitAvailability();
		status.setText("Previewed " + result.document().variant() + " " +
			result.document().version() + " for " +
			result.configuredAccountName() + " in " + result.companyCode() +
			" with " + result.lines().size() + " row(s), account match " +
			result.accountMatchStatus() + ". No data was changed.");
		
	}
	
	private void updateBankCommitAvailability()
	{
		boolean regularReady = lastBankReview != null &&
			(lastBankCommitService != null ||
				lastBankCsvCommitService != null) &&
			Objects.equals(lastBankReview.companyCode(),
				activeCompanyCode.get()) &&
			lastBankReview.commitAllowed(confirmBankIdentity.isSelected());
		boolean normalizedReady = lastNormalizedBankCsvReview != null &&
			lastNormalizedBankCsvCommitService != null && Objects.equals(
				lastNormalizedBankCsvReview.companyCode(),
				activeCompanyCode.get()) &&
			lastNormalizedBankCsvReview
				.commitAllowed(confirmBankIdentity.isSelected());
        var match = lastNormalizedBankCsvReview != null ? lastNormalizedBankCsvReview.accountMatchStatus()
                : lastBankReview == null ? null : lastBankReview.accountMatchStatus();
        boolean hasCurrentBankReview = lastNormalizedBankCsvReview != null
                ? Objects.equals(lastNormalizedBankCsvReview.companyCode(), activeCompanyCode.get())
                : lastBankReview != null && Objects.equals(lastBankReview.companyCode(), activeCompanyCode.get());
        Wizard.show(reviewBankTarget, hasCurrentBankReview && match ==
                org.nonprofitbookkeeping.interchange.bank.BankStatementAccountMatcher.Status.BLOCKING);
        Wizard.show(reviewBankApproval, hasCurrentBankReview && match ==
                org.nonprofitbookkeeping.interchange.bank.BankStatementAccountMatcher.Status.CONFIRMATION_REQUIRED
                && !confirmBankIdentity.isSelected());
        Wizard.show(repreviewBankSource, hasCurrentBankReview);
		commitBankReview.setDisable(
			!(regularReady || normalizedReady) ||
				sclxActor.getText().isBlank());
		
	}
	
	private void confirmAndCommitBankReview()
	{
		
		if (lastNormalizedBankCsvReview != null)
		{
			confirmAndCommitNormalizedBankCsvReview();
			return;
		}
		
		BankStatementReviewPreview preview = lastBankReview;
		BankCsvReviewPreview csvPreview = lastBankCsvReview;
		BankStatementReviewService fixedStatementCommit = lastBankCommitService;
		BankCsvReviewService fixedCsvCommit = lastBankCsvCommitService;
		String actor = sclxActor.getText().strip();
		boolean identityConfirmed = confirmBankIdentity.isSelected();
		
		if (preview == null || actor.isBlank() ||
			!Objects.equals(preview.companyCode(), activeCompanyCode.get()) ||
			!preview.commitAllowed(identityConfirmed) ||
			(fixedStatementCommit == null && fixedCsvCommit == null))
		{
			status.setText(
				"Bank review import unavailable: preview a valid file, resolve account confirmation, and provide an actor.");
			updateBankCommitAvailability();
			return;
		}
		
		Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
			"Commit " + preview.lines().size() + " review row(s) from " +
				preview.source().getFileName() + " into " +
				preview.companyCode() + " / " +
				preview.configuredAccountName() + "?\n\nSHA-256: " +
				preview.sourceHash() +
				"\n\nThis creates durable review facts only. It does not create ledger transactions. " +
				"The exact file, target, and mapping profile will be revalidated; any failure rolls back the batch.",
			ButtonType.OK, ButtonType.CANCEL);
		confirmation.setTitle("Confirm Atomic Bank Review Import");
		confirmation.setHeaderText("Commit the exact previewed bank statement");
		
		ownDialog(confirmation);
		if (confirmation.showAndWait().orElse(ButtonType.CANCEL) !=
			ButtonType.OK)
		{
			status
				.setText("Bank review import cancelled; no data was changed.");
			return;
		}
		
		previewBank.setDisable(true);
		previewBankCsv.setDisable(true);
		previewNormalizedBankCsv.setDisable(true);
		commitBankReview.setDisable(true);
		status.setText(
			"Committing the exact previewed bank statement atomically...");
		runCommitOperation("import-preview-bank-commit",
			"Committing bank review atomically",
			() -> csvPreview == null ?
				fixedStatementCommit.commit(preview, identityConfirmed, actor) :
				fixedCsvCommit.commit(csvPreview, identityConfirmed, actor),
			this::applyBankReviewResult,
			ex ->
			{
				previewBank.setDisable(false);
				previewBankCsv.setDisable(false);
				previewNormalizedBankCsv.setDisable(false);
				clearBankPreview();
				status.setText(
					"Bank review import rolled back or was rejected: " +
						UiErrors.safeMessage(ex) +
						". Preview again before retrying.");
			});
			
	}
	
	private void confirmAndCommitNormalizedBankCsvReview()
	{
		NormalizedBankCsvReviewPreview preview = lastNormalizedBankCsvReview;
		NormalizedBankCsvReviewService commitService =
			lastNormalizedBankCsvCommitService;
		String actor = sclxActor.getText().strip();
		boolean identityConfirmed = confirmBankIdentity.isSelected();
		
		if (preview == null || commitService == null || actor.isBlank() ||
			!Objects.equals(preview.companyCode(), activeCompanyCode.get()) ||
			!preview.commitAllowed(identityConfirmed))
		{
			status.setText(
				"Normalized bank CSV import unavailable: preview a valid file, " +
					"resolve account confirmation, and provide an actor.");
			updateBankCommitAvailability();
			return;
		}
		
		Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
			"Restore " + preview.document().batches().size() +
				" source batch(es) and " + preview.lines().size() +
				" review row(s) from " + preview.source().getFileName() +
				" into " + preview.companyCode() + " / " +
				preview.configuredAccountName() + "?\n\nSHA-256: " +
				preview.sourceHash() +
				"\n\nThis restores durable review facts only. It does not create ledger " +
				"transactions. The exact file and target will be revalidated; any failure " +
				"rolls back every source batch and row.",
			ButtonType.OK, ButtonType.CANCEL);
		confirmation.setTitle("Confirm Atomic Normalized Bank CSV Import");
		confirmation
			.setHeaderText("Commit the exact previewed normalized bank CSV");
		
		ownDialog(confirmation);
		if (confirmation.showAndWait().orElse(ButtonType.CANCEL) !=
			ButtonType.OK)
		{
			status.setText(
				"Normalized bank CSV import cancelled; no data was changed.");
			return;
		}
		
		previewBank.setDisable(true);
		previewBankCsv.setDisable(true);
		previewNormalizedBankCsv.setDisable(true);
		commitBankReview.setDisable(true);
		status.setText(
			"Committing the exact previewed normalized bank CSV atomically...");
		runCommitOperation(
			"import-preview-normalized-bank-csv-commit",
			"Committing normalized bank CSV atomically",
			() -> commitService.commit(preview, identityConfirmed, actor),
			this::applyNormalizedBankCsvReviewResult,
			ex ->
			{
				previewBank.setDisable(false);
				previewBankCsv.setDisable(false);
				previewNormalizedBankCsv.setDisable(false);
				clearBankPreview();
				status.setText(
					"Normalized bank CSV import rolled back or was rejected: " +
						UiErrors.safeMessage(ex) +
						". Preview again before retrying.");
			});
			
	}
	
	private void applyBankReviewResult(BankStatementReviewResult result)
	{
		previewBank.setDisable(false);
		previewBankCsv.setDisable(false);
		previewNormalizedBankCsv.setDisable(false);
		clearBankPreview();
		status.setText((result.created() ? "Committed" :
			"Identical source already committed as") +
			" durable bank review batch " + result.batchId() + ": total " +
			result.totalLineCount() + ", reviewable " +
			result.reviewableLineCount() + ", duplicates " +
			result.duplicateLineCount() + ", errors " +
			result.errorLineCount() + ", issues " + result.issueCount() +
			". No ledger transaction was created.");
		returnToReconciliationAfterBankCommit();
		
	}
	
	private void applyNormalizedBankCsvReviewResult(
		NormalizedBankCsvReviewResult result)
	{
		previewBank.setDisable(false);
		previewBankCsv.setDisable(false);
		previewNormalizedBankCsv.setDisable(false);
		clearBankPreview();
		status.setText((result.created() ? "Committed" :
			"Identical source already committed as") +
			" normalized bank CSV review batch(es) " + result.batchIds() +
			": batches " + result.batchCount() + ", total " +
			result.totalLineCount() + ", reviewable " +
			result.reviewableLineCount() + ", matched " +
			result.matchedLineCount() + ", duplicates " +
			result.duplicateLineCount() + ", issues " + result.issueCount() +
			". No ledger transaction was created.");
		returnToReconciliationAfterBankCommit();
		
	}
	
	private void returnToReconciliationAfterBankCommit()
	{
		Long sessionId = returnReconciliationSessionId;
		if (sessionId != null || reconciliationImportBankAccountId != null) onPanelClosed();
		
        if (sessionId == null)
        {
            if (reconciliationImportBankAccountId != null)
            {
                DrillThroughCoordinator.openPanelWithContext(AppPanelId.BANKING,
                        BankImportNavigationContext.returnToAccount(reconciliationImportBankAccountId));
            }
            return;
        }
		
		returnReconciliationSessionId = null;
		DrillThroughCoordinator.openPanelWithContext(
			AppPanelId.RECONCILIATION_RUNS,
			BankImportNavigationContext.returnToReconciliation(sessionId));
		
	}
	
	private void clearBankPreview()
	{
		lastBankReview = null;
		lastBankCsvReview = null;
		lastNormalizedBankCsvReview = null;
		lastBankCommitService = null;
		lastBankCsvCommitService = null;
		lastNormalizedBankCsvCommitService = null;
		bankRows.getItems().clear();
		bankCsvOriginalRows.getItems().clear();
		confirmBankIdentity.setSelected(false);
		commitBankReview.setDisable(true);
		
	}
	
	private static String readProfile(Path path)
	{
		
		try
		{
			return java.nio.file.Files.readString(path);
		}
		catch (java.io.IOException ex)
		{
			throw new IllegalArgumentException(
				"Cannot read bank CSV mapping profile: " + path, ex);
		}
		
	}
	
	private java.util.Optional<Path> chooseOpenFile(String title,
		FileChooser.ExtensionFilter filter)
	{
		
		if (root.getScene() == null || root.getScene().getWindow() == null)
		{
			status.setText("Preview unavailable: window is not ready.");
			return java.util.Optional.empty();
		}
		
		FileChooser chooser = new FileChooser();
		chooser.setTitle(title);
		chooser.getExtensionFilters().add(filter);
		File selected = fileSelection.apply(chooser, dialogOwner());
		
		if (selected == null)
		{
			return java.util.Optional.empty();
		}
		
		return java.util.Optional.of(selected.toPath());
		
	}
	
	@FunctionalInterface
	private interface SclxPreviewOperationFactory
	{
		SclxPreviewOperation capture();
		
	}

	@FunctionalInterface
	private interface SclxPreviewOperation
	{
		SclxImportPreview preview(
			Path source,
			List<SclxImportMappingSelection> selections,
			List<SclxImportConflictSelection> conflictSelections,
			List<SclxImportDispositionSelection> dispositionSelections);
	}

	private record PreviewMessageRow(
		String displayText,
		InterchangeValidationMessage message,
		List<SclxImportDisposition> availableDispositions,
		SclxImportDisposition selectedDisposition)
	{
		private PreviewMessageRow
		{
			displayText = Objects.toString(displayText, "");
			availableDispositions = List.copyOf(availableDispositions);
			selectedDisposition = selectedDisposition == null
				? SclxImportDisposition.NO_CHANGE : selectedDisposition;
		}

		static PreviewMessageRow textOnly(String text)
		{
			return new PreviewMessageRow(text, null,
				List.of(SclxImportDisposition.NO_CHANGE),
				SclxImportDisposition.NO_CHANGE);
		}

		static PreviewMessageRow sclx(
			InterchangeValidationMessage message,
			SclxImportDisposition selected)
		{
			List<SclxImportDisposition> available =
				ImportPreviewPanel.availableDispositions(message);
			SclxImportDisposition effective = available.contains(selected)
				? selected : SclxImportDisposition.NO_CHANGE;
			return new PreviewMessageRow(displayMessage(message), message,
				available, effective);
		}
	}
	
}
