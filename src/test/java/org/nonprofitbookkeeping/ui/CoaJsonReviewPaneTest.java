package org.nonprofitbookkeeping.ui;

import javafx.application.Platform;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.nonprofitbookkeeping.interchange.coa.CoaImportMode;
import org.nonprofitbookkeeping.model.AccountSubtype;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.model.DatabaseSelectionState;
import org.nonprofitbookkeeping.model.MultiCompanyState;
import org.nonprofitbookkeeping.model.NormalBalance;
import org.nonprofitbookkeeping.persistence.Jpa;
import org.nonprofitbookkeeping.service.AuthenticatedUserSession;
import org.nonprofitbookkeeping.service.FundTransferTestFixture;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock("ui-service-registry")
class CoaJsonReviewPaneTest
{
    @TempDir Path directory;
    private DatabaseSelectionState previousDatabase;
    private MultiCompanyState previousCompany;
    private Optional<AuthenticatedUserSession> previousUser;
    private Stage workspaceStage;
    private Stage chartStage;
    private ChartOfAccountsInterchangePanel panel;
    private ChartOfAccountsPanel maintenance;
    private Path file;
    private Path database;

    @BeforeEach
    void setup() throws Exception
    {
        FxTestSupport.initToolkitOrSkip();
        var session = MainWindow.sharedSessionState();
        previousDatabase = session.databaseSelection();
        previousCompany = session.multiCompany();
        previousUser = session.authenticatedUser();
        database = directory.resolve("chart-review-ui");
        try (Jpa jpa = new Jpa(database))
        {
            FundTransferTestFixture.seed(jpa);
        }
        file = Files.writeString(directory.resolve("chart.json"), """
                {"format":"SCA-COA","version":"1.0","chart":{"name":"UI review fixture","chartVersion":"1","status":"DRAFT","currency":"USD"},
                 "accounts":[
                  {"code":"9000","name":"Parent assets","type":"ASSET","normalBalance":"DEBIT","posting":false},
                  {"code":"9010","name":"Checking proposal","type":"BANK","subtype":"CASH","normalBalance":"DEBIT","parentCode":"9000"},
                  {"code":"9300","name":"Net assets proposal","type":"EQUITY","subtype":"INVENTORY","normalBalance":"CREDIT"}]}
                """);
        session.setDatabaseSelection(new DatabaseSelectionState(database.toString(), List.of(database.toString())));
        session.setMultiCompany(new MultiCompanyState("DEFAULT", List.of("DEFAULT")));
        UiServiceRegistry.reconnectToDatabase(database);
        FxTestSupport.onFx(() ->
        {
            Platform.setImplicitExit(false);
            session.setAuthenticatedUser(UiPermissionTestSessions.manager());
            maintenance = new ChartOfAccountsPanel();
            panel = new ChartOfAccountsInterchangePanel(maintenance, (chooser, owner) -> file.toFile());
            PanelFactory.prepareProductionPanel(panel,AppPanelId.CHART_OF_ACCOUNTS);
            PanelHost host = new PanelHost();
            workspaceStage = new Stage();
            workspaceStage.setScene(new Scene(host, 1050, 780));
            workspaceStage.getScene().getStylesheets().add(getClass().getResource("/ui/styles.css").toExternalForm());
            workspaceStage.show();
            host.showReplacement(AppPanelId.CHART_OF_ACCOUNTS, panel);
            chartStage = assertInstanceOf(Stage.class, panel.root().getScene().getWindow());
            assertSame(workspaceStage, chartStage.getOwner());
            assertTrue(chartStage.isShowing());
            chartStage.getScene().getRoot().setStyle("-fx-font-family: 'DejaVu Sans'; -fx-font-size: 12px;");
            layoutChart();
            return null;
        });
        await(() -> !maintenance.loadingCharts());
        FxTestSupport.onFx(() ->
        {
            openJson();
            layoutChart();
            assertReviewStaysInChartWindow();
            assertFalse(button("coaReviewPrevious").isVisible());
            assertTrue(button("coaReviewChooseFile").isVisible());
            button("coaReviewNext").fire();
            assertNotNull(combo("coaJsonImportMode"));
            button("coaReviewNext").fire();
            return null;
        });
        await(() -> proposals() != null && proposals().getItems().size() == 3 && !button("coaReviewRefresh").isDisabled());
    }

    @AfterEach
    void cleanup()
    {
        if (previousDatabase == null)
        {
            return;
        }
        FxTestSupport.onFx(() ->
        {
            if (workspaceStage != null)
            {
                workspaceStage.close();
            }
            var session = MainWindow.sharedSessionState();
            session.setDatabaseSelection(previousDatabase);
            session.setMultiCompany(previousCompany);
            previousUser.ifPresentOrElse(session::setAuthenticatedUser, session::clearAuthenticatedUser);
            return null;
        });
        UiServiceRegistry.reconnectToDatabase(Path.of(previousDatabase.activeDatabasePath()));
    }

    @Test
    void copyIsEditableAndBackRetainsItUntilDone() throws Exception
    {
        long before = accountCount();
        FxTestSupport.onFx(() ->
        {
            proposals().getSelectionModel().select(1);
            button("coaReviewCopy").fire();
            layoutChart();
            assertEquals("", field("coaReviewCode").getText());
            assertEquals("Checking proposal", field("coaReviewName").getText());
            field("coaReviewCode").setText("9050");
            field("coaReviewName").setText("Copied checking");
            button("coaReviewApply").fire();
            return null;
        });
        await(() -> proposals() != null && proposals().getItems().size() == 4
                && status().startsWith("Account changes applied"));
        assertEquals(before, accountCount());
        FxTestSupport.onFx(() ->
        {
            button("coaReviewPrevious").fire();
            button("coaReviewNext").fire();
            layoutChart();
            assertEquals(4, proposals().getItems().size());
            edit(2);
            button("coaReviewClearSubtype").fire();
            button("coaReviewApply").fire();
            return null;
        });
        await(() -> status().startsWith("Account changes applied"));
        FxTestSupport.onFx(() ->
        {
            check("coaReviewAcknowledged").setSelected(true);
            button("coaReviewNext").fire();
            assertTrue(button("coaReviewCommit").isVisible());
            assertFalse(button("coaReviewCommit").isDisabled());
            return null;
        });
        assertEquals(before, accountCount());
        FxTestSupport.onFx(() -> { button("coaReviewCommit").fire(); return null; });
        await(() -> status().startsWith("Imported reviewed accounts"));
        assertEquals(before + 4, accountCount());
    }

    @Test
    void conflictingTargetOffersBothRemediesAndMergeRetainsAppliedEdits() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            button("coaReviewPrevious").fire();
            var existing = (org.nonprofitbookkeeping.service.CompanyChartView) combo("coaJsonTargetChart").getValue();
            combo("coaJsonImportMode").setValue(org.nonprofitbookkeeping.interchange.coa.CoaImportMode.CREATE_NEW_CHART);
            field("coaJsonTargetChartName").setText(existing.name());
            field("coaJsonTargetChartVersion").setText(existing.version());
            button("coaReviewNext").fire();
            return null;
        });
        await(() -> panel.root().lookup("#coaReviewChangeChart") != null);
        FxTestSupport.onFx(() ->
        {
            assertTrue(((Label) panel.root().lookup("#coaReviewBlockingMessage")).getText().contains("already exists"));
            assertFalse(proposalRow(0).getStyleClass().contains("import-entry-invalid"));
            button("coaReviewChangeChart").fire();
            assertNotNull(combo("coaJsonImportMode"));
            assertEquals("Next", button("coaReviewNext").getText());
            button("coaReviewNext").fire();
            layoutChart();
            edit(2);
            button("coaReviewClearSubtype").fire();
            field("coaReviewName").setText("Retained proposal edit");
            button("coaReviewApply").fire();
            return null;
        });
        await(() -> status().startsWith("Account changes applied"));
        long persisted = accountCount();
        FxTestSupport.onFx(() ->
        {
            check("coaReviewAcknowledged").setSelected(true);
            button("coaReviewMergeConflict").fire();
            button("coaReviewNext").fire();
            return null;
        });
        await(() -> status().startsWith("Review the proposed accounts")
                && pages() != null && pages().getSelectionModel().getSelectedIndex() == 0);
        FxTestSupport.onFx(() ->
        {
            assertFalse(check("coaReviewAcknowledged").isSelected());
            assertTrue(button("coaReviewCommit").isDisabled());
            assertTrue(panel.root().lookup("#coaReviewMergeConflict") == null);
            edit(2);
            assertEquals("Retained proposal edit", field("coaReviewName").getText());
            assertNull(combo("coaReviewSubtype").getValue());
            return null;
        });
        assertEquals(persisted, accountCount());
    }

    @Test
    void postingParentErrorOpensTheParentPostingControl() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            button("coaReviewFixAccount").fire();
            assertEquals("9300", field("coaReviewCode").getText());
            button("coaReviewClearSubtype").fire();
            button("coaReviewApply").fire();
            return null;
        });
        // The relationship error is introduced by a proposal edit, with no database write.
        await(() -> status().startsWith("Account changes applied"));
        FxTestSupport.onFx(() ->
        {
            edit(0);
            CheckBox posting = (CheckBox) panel.root().lookup("#coaReviewPosting");
            posting.setSelected(true);
            button("coaReviewApply").fire();
            return null;
        });
        await(() -> panel.root().lookup("#coaReviewFixParent") != null && !button("coaReviewRefresh").isDisabled());
        FxTestSupport.onFx(() ->
        {
            button("coaReviewFixParent").fire();
            assertEquals("9000", field("coaReviewCode").getText());
            assertEquals("Edit Account", pages().getSelectionModel().getSelectedItem().getText());
            return null;
        });
    }

    @Test
    void reportedConflictCanBeCorrectedAppliedAcknowledgedAndImportedInTheProductionWorkspace() throws Exception
    {
        String original = Files.readString(file);
        long before = accountCount();
        FxTestSupport.onFx(() ->
        {
            assertReviewStaysInChartWindow();
            assertTrue(button("coaReviewCommit").isDisabled());
            assertTrue(proposalRow(2).getStyleClass().contains("import-entry-invalid"));
            ThemeTextContrastFxTest.settle(chartStage.getScene().getRoot());
            Labeled invalidCell = proposalRow(2).lookupAll(".table-cell").stream().filter(Labeled.class::isInstance)
                    .map(Labeled.class::cast).filter(cell -> "9300".equals(cell.getText())).findFirst().orElseThrow();
            assertNotEquals(javafx.scene.paint.Color.BLACK, invalidCell.getTextFill());
            assertNotEquals(javafx.scene.paint.Color.WHITE, invalidCell.getTextFill());
            assertEquals(invalidCell.getTextFill(), ((javafx.scene.text.Text) invalidCell.lookup(".text")).getFill());
            SurfaceContrastAssertions.assertReadable(invalidCell);
            edit(2);
            assertTrue(((Label) panel.root().lookup("#coaReviewEditorValidation")).getText().contains("INVENTORY"));
            ThemeTextContrastFxTest.settle(chartStage.getScene().getRoot());
            assertTrue(combo("coaReviewSubtype").getButtonCell().getStyleClass().contains("import-source-suggestion"));
            assertNotEquals(javafx.scene.paint.Color.BLACK, combo("coaReviewSubtype").getButtonCell().getTextFill());
            button("coaReviewClearSubtype").fire();
            assertEquals("Apply Account Changes", panel.commandLabel(AppCommand.SAVE_ACTIVE));
            assertTrue(panel.commandCapabilities().contains(AppCommand.SAVE_ACTIVE));
            panel.executeCommand(AppCommand.SAVE_ACTIVE);
            return null;
        });
        await(() -> status().startsWith("Account changes applied"));
        assertEquals(before, accountCount(), "Apply only changes the review");
        FxTestSupport.onFx(() ->
        {
            assertTrue(proposalRow(2).getStyleClass().contains("import-entry-updated"));
            assertTrue(proposalRow(2).lookupAll(".table-cell").stream().filter(Labeled.class::isInstance)
                    .map(Labeled.class::cast).anyMatch(cell -> cell.getFont().getStyle().toLowerCase().contains("bold")));
            assertTrue(button("coaReviewCommit").isDisabled());
            check("coaReviewAcknowledged").setSelected(true);
            assertFalse(button("coaReviewCommit").isDisabled());
            button("coaReviewNext").fire();
            assertEquals("Done", button("coaReviewCommit").getText());
            assertTrue(button("coaReviewCommit").isVisible());
            assertFalse(button("coaReviewNext").isVisible());
            panel.executeCommand(AppCommand.SAVE_ACTIVE);
            assertFalse(panel.commandCapabilities().contains(AppCommand.SAVE_ACTIVE), "Save cannot run twice while busy");
            return null;
        });
        await(() -> status().startsWith("Imported reviewed accounts"));
        assertEquals(before + 3, accountCount());
        assertEquals(original, Files.readString(file));
        FxTestSupport.onFx(() ->
        {
            assertNull(button("coaReviewCommit"));
            assertNotNull(panel.root().lookup("#chartOfAccountsSelection"));
            assertFalse(panel.hasUnsavedChanges());
            return null;
        });
    }

    @Test
    void refreshAndNavigationRetainUnappliedRawFieldsAndCancelRestoresTheAppliedProposal() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            edit(2);
            field("coaReviewName").setText("Unapplied literal name");
            field("coaReviewOpeningBalance").setText("12.345");
            button("coaReviewApply").fire();
            assertEquals("12.345", field("coaReviewOpeningBalance").getText());
            assertTrue(button("coaReviewCommit").isDisabled());
            button("coaReviewRefresh").fire();
            return null;
        });
        await(() -> status().startsWith("Review refreshed"));
        FxTestSupport.onFx(() ->
        {
            assertEquals("Unapplied literal name", field("coaReviewName").getText());
            assertEquals("12.345", field("coaReviewOpeningBalance").getText());
            button("coaReviewBack").fire();
            assertNotNull(panel.root().lookup("#chartOfAccountsSelection"));
            openJson();
            assertEquals("Unapplied literal name", field("coaReviewName").getText());
            button("coaReviewCancelEdit").fire();
            edit(2);
            assertEquals("Net assets proposal", field("coaReviewName").getText());
            assertEquals(AccountSubtype.INVENTORY, combo("coaReviewSubtype").getValue());
            return null;
        });
    }
    @Test
    void reopeningTheSameTargetPreservesAcknowledgementButChangedTargetMetadataRequiresANewReview() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            edit(2);
            button("coaReviewClearSubtype").fire();
            button("coaReviewApply").fire();
            return null;
        });
        await(() -> status().startsWith("Account changes applied"));
        FxTestSupport.onFx(() ->
        {
            check("coaReviewAcknowledged").setSelected(true);
            assertFalse(button("coaReviewCommit").isDisabled());
            button("coaReviewBack").fire();
            return null;
        });
        await(() -> !maintenance.loadingCharts());
        FxTestSupport.onFx(() ->
        {
            openJson();
            assertTrue(check("coaReviewAcknowledged").isSelected());
            assertFalse(button("coaReviewCommit").isDisabled());
            button("coaReviewBack").fire();
            return null;
        });
        await(() -> !maintenance.loadingCharts());
        try (Jpa jpa = new Jpa(database); var em = jpa.em())
        {
            em.getTransaction().begin();
            em.createQuery("from Company where code='DEFAULT'",Company.class).getSingleResult().getActiveChartOfAccounts().setVersion("changed target");
            em.getTransaction().commit();
        }
        FxTestSupport.onFx(() ->
        {
            maintenance.onPanelShown();
            return null;
        });
        await(() -> !maintenance.loadingCharts());
        FxTestSupport.onFx(() ->
        {
            openJson();
            assertFalse(check("coaReviewAcknowledged").isSelected());
            assertTrue(button("coaReviewCommit").isDisabled());
            assertTrue(status().contains("Choose Next"));
            return null;
        });
    }

    @Test
    void foreignScopeChoicesCannotClearTheRetainedReviewTarget() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            button("coaReviewPrevious").fire();
            ComboBox<?> targets = (ComboBox<?>) panel.root().lookup("#coaJsonTargetChart");
            Object original = targets.getValue();
            assertNotNull(original);
            var review = panel.reviewForTests();
            MainWindow.sharedSessionState().setMultiCompany(new MultiCompanyState("OTHER", List.of("DEFAULT", "OTHER")));
            // A resumed review can receive the account loader's choices for the other company.
            review.configureTargets(List.of(), null);
            assertEquals(original, targets.getValue(), "A foreign company's choices must not clear the original target");
            MainWindow.sharedSessionState().setMultiCompany(new MultiCompanyState("DEFAULT", List.of("DEFAULT")));
            assertEquals(original, targets.getValue());
            assertTrue(button("coaReviewCommit").isDisabled(), "Restoring scope still requires review refresh");
            return null;
        });
    }

    @Test
    void multiDeleteOnlyRemovesProposalsAndRefreshClearsTheAcceptedUpdateMarker() throws Exception
    {
        long before = accountCount();
        FxTestSupport.onFx(() ->
        {
            proposals().getSelectionModel().selectIndices(0, 2);
            button("coaReviewDelete").fire();
            return null;
        });
        await(() -> status().startsWith("Removed 2"));
        FxTestSupport.onFx(() ->
        {
            assertEquals(1, proposals().getItems().size());
            assertTrue(button("coaReviewCommit").isDisabled(), "Removing the parent leaves a missing-parent error");
            edit(0);
            field("coaReviewParent").clear();
            button("coaReviewApply").fire();
            return null;
        });
        await(() -> status().startsWith("Account changes applied"));
        FxTestSupport.onFx(() ->
        {
            assertTrue(proposalRow(0).getStyleClass().contains("import-entry-updated"));
            button("coaReviewRefresh").fire();
            return null;
        });
        await(() -> status().startsWith("Review refreshed"));
        FxTestSupport.onFx(() ->
        {
            assertFalse(proposalRow(0).getStyleClass().contains("import-entry-updated"));
            assertFalse(proposalRow(0).getStyleClass().contains("import-entry-invalid"));
            return null;
        });
        assertEquals(before, accountCount());
    }

    @Test
    void changedSourceFailsInlineAndPermissionsAndChangedOptionsPreventCommit() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            edit(2);
            combo("coaReviewSubtype").setValue(null);
            button("coaReviewApply").fire();
            return null;
        });
        await(() -> status().startsWith("Account changes applied"));
        FxTestSupport.onFx(() ->
        {
            check("coaReviewAcknowledged").setSelected(true);
            assertFalse(button("coaReviewCommit").isDisabled());
            MainWindow.sharedSessionState().setMultiCompany(new MultiCompanyState("OTHER", List.of("DEFAULT", "OTHER")));
            assertTrue(button("coaReviewCommit").isDisabled());
            assertFalse(panel.commandCapabilities().contains(AppCommand.SAVE_ACTIVE));
            MainWindow.sharedSessionState().setMultiCompany(new MultiCompanyState("DEFAULT", List.of("DEFAULT")));
            assertTrue(button("coaReviewCommit").isDisabled(), "Returning to the original company still requires refresh");
            button("coaReviewPrevious").fire();
            assertFalse(panel.commandCapabilities().contains(AppCommand.SAVE_ACTIVE));
            MainWindow.sharedSessionState().setAuthenticatedUser(UiPermissionTestSessions.viewer());
            assertTrue(button("coaReviewNext").isDisabled());
            MainWindow.sharedSessionState().setAuthenticatedUser(UiPermissionTestSessions.manager());
            button("coaReviewNext").fire();
            assertTrue(button("coaReviewCommit").isDisabled());
            return null;
        });
        long before = accountCount();
        Files.writeString(file, Files.readString(file).replace("Checking proposal", "Changed at source"));
        FxTestSupport.onFx(() -> { button("coaReviewRefresh").fire(); return null; });
        await(() -> status().contains("changed after preview"));
        FxTestSupport.onFx(() ->
        {
            assertEquals(3, proposals().getItems().size());
            check("coaReviewAcknowledged").setSelected(true);
            assertTrue(button("coaReviewCommit").isDisabled());
            assertReviewStaysInChartWindow();
            return null;
        });
        assertEquals(before, accountCount());
    }

    @Test
    void tablesEditorAndEvidenceRemainScrollableAtNarrowWidthsAndDividerMoves() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            assertHorizontalBar(proposals());
            pages().getSelectionModel().select(2);
            return null;
        });
        await(() -> panel.root().lookup("#coaJsonValidationMessages") != null);
        FxTestSupport.onFx(() ->
        {
            SplitPane split = (SplitPane) panel.root().lookup("#coaReviewSplit");
            double old = split.getDividerPositions()[0];
            split.setDividerPositions(.38);
            chartStage.getScene().getRoot().layout();
            assertTrue(split.getDividerPositions()[0] > old + .05);
            assertHorizontalBar((TableView<?>) panel.root().lookup("#coaJsonValidationMessages"));
            ((TabPane) panel.root().lookup("#coaReviewEvidencePages")).getSelectionModel().select(1);
            layoutChart();
            assertTrue(((TextArea) panel.root().lookup("#coaReviewOriginalSource")).getText().contains("INVENTORY"));
            pages().getSelectionModel().select(0);
            edit(2);
            chartStage.setWidth(550);
            chartStage.setHeight(590);
            chartStage.getScene().getRoot().setStyle("-fx-font-size: 18px;");
            return null;
        });
        await(() -> chartStage.getScene().getWidth() <= 550 && chartStage.getScene().getHeight() <= 590
                && button("coaReviewApply") != null && button("coaReviewApply").getWidth() > 0);
        FxTestSupport.onFx(() ->
        {
            for (String id : List.of("coaReviewPrevious", "coaReviewNext", "coaReviewCancel"))
            {
                Button navigation = button(id);
                assertTrue(navigation.isVisible());
                var bounds = navigation.localToScene(navigation.getBoundsInLocal());
                assertTrue(bounds.getMaxY() <= chartStage.getScene().getHeight(), id + " must stay onscreen");
            }
            javafx.scene.Node cursor = button("coaReviewApply");
            while (!(cursor instanceof ScrollPane)) cursor = cursor.getParent();
            ScrollPane form = (ScrollPane) cursor;
            var bars = form.lookupAll(".scroll-bar").stream().filter(ScrollBar.class::isInstance).map(ScrollBar.class::cast).filter(ScrollBar::isVisible).toList();
            assertTrue(bars.stream().anyMatch(b -> b.getOrientation() == Orientation.HORIZONTAL && b.getMax() > b.getMin()));
            assertTrue(bars.stream().anyMatch(b -> b.getOrientation() == Orientation.VERTICAL && b.getMax() > b.getMin()));
            assertTrue(form.getContent().getBoundsInLocal().getWidth() > form.getViewportBounds().getWidth());
            assertTrue(form.getContent().getBoundsInLocal().getHeight() > form.getViewportBounds().getHeight());
            form.setHvalue(1);
            form.setVvalue(1);
            chartStage.getScene().getRoot().layout();
            assertEquals(1, form.getHvalue());
            assertEquals(1, form.getVvalue());
            form.setHvalue(0);
            form.setVvalue(0);
            String screenshot = System.getProperty("coa.review.screenshot");
            if (screenshot != null)
            {
                var image = chartStage.getScene().snapshot(null);
                var buffered = new java.awt.image.BufferedImage((int) image.getWidth(), (int) image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < image.getHeight(); y++)
                {
                    for (int x = 0; x < image.getWidth(); x++)
                    {
                        buffered.setRGB(x, y, image.getPixelReader().getArgb(x, y));
                    }
                }
                javax.imageio.ImageIO.write(buffered, "png", Path.of(screenshot).toFile());
            }
            return null;
        });
    }

    @Test
    void maintenanceDraftAndJsonDraftBothSurviveTheImportAddRoute() throws Exception
    {
        FxTestSupport.onFx(() ->
        {
            edit(2);
            field("coaReviewName").setText("Pending JSON proposal name");
            button("coaReviewBack").fire();
            return null;
        });
        await(() -> !((ComboBox<?>) panel.root().lookup("#chartOfAccountsSelection")).isDisabled());
        FxTestSupport.onFx(() ->
        {
            panel.onImportAddSuggestion(ImportAddSuggestion.capture("Literal maintenance name"));
            return null;
        });
        await(() -> "Literal maintenance name".equals(maintenance.readFormStateForTests().name()));
        FxTestSupport.onFx(() ->
        {
            assertEquals("Literal maintenance name", maintenance.readFormStateForTests().name());
            assertEquals("", maintenance.readFormStateForTests().code());
            assertTrue(maintenance.hasUnsavedChanges());
            openJson();
            layoutChart();
            assertEquals("Pending JSON proposal name", field("coaReviewName").getText());
            button("coaReviewBack").fire();
            assertEquals("Literal maintenance name", maintenance.readFormStateForTests().name());
            return null;
        });
    }

    @Test
    void missingDonorIncreaseSideOpensTheRedBlockersAccountEditorAndImportsTheCorrection() throws Exception
    {
        String source = """
                {"chartOfAccounts":[{"accountNumber":"9100","name":"Checking setup","accountType":"BANK",
                  "effectiveIncreaseSide":"DEBIT","currency":"USD"}]}
                """;
        long before = accountCount();
        reviewNewChartSource(source);
        await(() -> button("coaReviewFixAccount") != null && !button("coaReviewFixAccount").isDisabled());
        FxTestSupport.onFx(() ->
        {
            Label blocker = (Label) panel.root().lookup("#coaReviewBlockingMessage");
            assertTrue(blocker.getText().contains("9100 — Checking setup"));
            assertRed(blocker);
            check("coaReviewAcknowledged").setSelected(true);
            assertTrue(button("coaReviewNext").isDisabled());
            button("coaReviewFixAccount").fire();
            assertEquals(1, pages().getSelectionModel().getSelectedIndex());
            return null;
        });
        await(() -> combo("coaReviewNormalBalance") != null && combo("coaReviewNormalBalance").isFocused());
        FxTestSupport.onFx(() ->
        {
            assertEquals("9100", field("coaReviewCode").getText());
            assertNull(combo("coaReviewNormalBalance").getValue());
            combo("coaReviewNormalBalance").setValue(NormalBalance.DEBIT);
            button("coaReviewApply").fire();
            return null;
        });
        await(() -> status().startsWith("Account changes applied"));
        assertEquals(before, accountCount());
        FxTestSupport.onFx(() ->
        {
            check("coaReviewAcknowledged").setSelected(true);
            assertFalse(button("coaReviewNext").isDisabled());
            button("coaReviewNext").fire();
            button("coaReviewCommit").fire();
            return null;
        });
        await(() -> panel.interchangeStatusForTests().getText().startsWith("Imported reviewed accounts"));
        try (Jpa jpa = new Jpa(database); var em = jpa.em())
        {
            assertEquals(NormalBalance.DEBIT, em.createQuery(
                    "select a.normalBalance from Account a where a.code = '9100'", NormalBalance.class).getSingleResult());
        }
        assertEquals(source, Files.readString(file));
    }

    @Test
    void unreadableSourceShowsRedAndOpensFileSelectionForTheCorrectedFile() throws Exception
    {
        reviewNewChartSource("{\"chartOfAccounts\": [");
        await(() -> button("coaReviewFixSource") != null && button("coaReviewFixSource").isVisible());
        FxTestSupport.onFx(() ->
        {
            Label wizardStatus = (Label) panel.root().lookup("#coaReviewStatus");
            assertTrue(wizardStatus.getText().contains("Malformed Chart of Accounts JSON"));
            assertRed(wizardStatus);
            assertRed(panel.interchangeStatusForTests());
            button("coaReviewFixSource").fire();
            return null;
        });
        await(() -> button("coaReviewChooseFile") != null && button("coaReviewChooseFile").isFocused());
        Files.writeString(file, """
                {"chartOfAccounts":[{"accountNumber":"9100","name":"Checking setup","accountType":"BANK",
                  "increaseSide":"DEBIT","currency":"USD"}]}
                """);
        FxTestSupport.onFx(() ->
        {
            button("coaReviewChooseFile").fire();
            assertFalse(panel.interchangeStatusForTests().getPseudoClassStates()
                    .contains(WorkspaceTextContrastEnforcer.ERROR_TEXT));
            button("coaReviewNext").fire();
            button("coaReviewNext").fire();
            return null;
        });
        await(() -> proposals() != null && proposals().getItems().size() == 1);
    }

    @Test
    void donorDocumentConflictShowsRedAndReturnsToFileSelection() throws Exception
    {
        reviewNewChartSource("""
                {"chartOfAccounts":[{"accountNumber":"9100","name":"Checking setup","accountType":"BANK",
                  "increaseSide":"DEBIT","currency":"USD"}],"accounts":[]}
                """);
        await(() -> {
            var repair = panel.root().lookup("#coaReviewChooseCorrectedSource");
            return repair != null && repair.isVisible();
        });
        FxTestSupport.onFx(() -> {
            var repair = (Button) panel.root().lookup("#coaReviewChooseCorrectedSource");
            var blocker = (Label) panel.root().lookup("#coaReviewBlockingMessage");
            assertTrue(blocker.getText().contains("does not match"));
            assertRed(blocker);
            repair.fire();
            return null;
        });
        await(() -> button("coaReviewChooseFile") != null && button("coaReviewChooseFile").isFocused());
    }

    @Test
    void csvButtonUsesTheSameRedBlockerAndCommitsTheReviewedCorrection() throws Exception
    {
        file = Files.writeString(directory.resolve("simple.csv"), """
                code,name,type,normal_balance,subtype
                0910,CSV Checking,ASSET,,BANK
                """);
        FxTestSupport.onFx(() ->
        {
            approveDiscardDialog();
            button("coaImportCsvButton").fire();
            assertEquals("Choose CSV…", button("coaReviewChooseFile").getText());
            button("coaReviewNext").fire();
            assertFalse(combo("coaJsonImportMode").getItems().contains(CoaImportMode.MAP_CODES));
            combo("coaJsonImportMode").setValue(CoaImportMode.CREATE_NEW_CHART);
            button("coaReviewNext").fire();
            return null;
        });
        await(() -> button("coaReviewFixAccount") != null && !button("coaReviewFixAccount").isDisabled());
        FxTestSupport.onFx(() ->
        {
            assertRed((Label) panel.root().lookup("#coaReviewBlockingMessage"));
            button("coaReviewFixAccount").fire();
            assertEquals("0910", field("coaReviewCode").getText());
            combo("coaReviewNormalBalance").setValue(NormalBalance.DEBIT);
            button("coaReviewApply").fire();
            return null;
        });
        await(() -> status().startsWith("Account changes applied"));
        FxTestSupport.onFx(() ->
        {
            check("coaReviewAcknowledged").setSelected(true);
            button("coaReviewNext").fire();
            button("coaReviewCommit").fire();
            return null;
        });
        await(() -> panel.interchangeStatusForTests().getText().startsWith("Imported reviewed accounts"));
        try (Jpa jpa = new Jpa(database); var em = jpa.em())
        {
            assertEquals(org.nonprofitbookkeeping.model.AccountFunction.BANK, em.createQuery(
                    "select a.accountFunction from Account a where a.code = '0910'",
                    org.nonprofitbookkeeping.model.AccountFunction.class).getSingleResult());
        }
    }

    private static void approveDiscardDialog()
    {
        Platform.runLater(() -> Window.getWindows().stream().filter(Window::isShowing)
                .map(window -> window.getScene().getRoot()).filter(DialogPane.class::isInstance)
                .map(DialogPane.class::cast).findFirst()
                .ifPresent(dialog -> ((Button) dialog.lookupButton(ButtonType.OK)).fire()));
    }

    private void reviewNewChartSource(String source) throws Exception
    {
        file = Files.writeString(directory.resolve("new-company-chart.json"), source);
        FxTestSupport.onFx(() ->
        {
            button("coaReviewPrevious").fire();
            button("coaReviewPrevious").fire();
            approveDiscardDialog();
            button("coaReviewChooseFile").fire();
            button("coaReviewNext").fire();
            combo("coaJsonImportMode").setValue(CoaImportMode.CREATE_NEW_CHART);
            button("coaReviewNext").fire();
            return null;
        });
    }

    private void assertRed(Label label)
    {
        var root = chartStage.getScene().getRoot();
        WorkspaceTextContrastEnforcer.refresh(root);
        root.applyCss();
        var color = (Color) label.getTextFill();
        assertTrue(color.getRed() > color.getGreen() + 0.2 && color.getRed() > color.getBlue() + 0.2,
                () -> label.getText() + " rendered with " + color);
    }

    @Test
    @SuppressWarnings("unchecked")
    void showAccountUsesSourceIdentityAfterTheProposalTableIsSorted()
    {
        FxTestSupport.onFx(() ->
        {
            TableView<Object> table = (TableView<Object>) proposals();
            TableColumn<Object, ?> name = table.getColumns().get(2);
            name.setSortType(TableColumn.SortType.DESCENDING);
            table.getSortOrder().add(name);
            table.sort();
            pages().getSelectionModel().select(2);
            layoutChart();
            TableView<org.nonprofitbookkeeping.interchange.InterchangeValidationMessage> diagnostics =
                    (TableView<org.nonprofitbookkeeping.interchange.InterchangeValidationMessage>) panel.root().lookup("#coaJsonValidationMessages");
            var error = diagnostics.getItems().stream().filter(message -> message.code().equals("COA_SUBTYPE_INCOMPATIBLE")).findFirst().orElseThrow();
            diagnostics.getSelectionModel().select(error);
            button("coaReviewShowDiagnosticAccount").fire();
            layoutChart();
            assertEquals("9300", field("coaReviewCode").getText());
            assertEquals("Net assets proposal", field("coaReviewName").getText());
            return null;
        });
    }

    private void layoutChart()
    {
        var root = chartStage.getScene().getRoot();
        root.applyCss();
        root.layout();
    }

    private void assertReviewStaysInChartWindow()
    {
        var next = assertInstanceOf(Button.class, panel.root().lookup("#coaReviewNext"));
        assertSame(chartStage.getScene(), next.getScene());
        assertEquals(List.of(chartStage), Window.getWindows().stream()
                .filter(Window::isShowing).filter(Stage.class::isInstance).map(Stage.class::cast)
                .filter(window -> window.getOwner() == workspaceStage || window.getOwner() == chartStage)
                .toList(), "Chart import review must stay in the existing Chart of Accounts window");
    }

    private void edit(int row)
    {
        proposals().getSelectionModel().clearAndSelect(row);
        button("coaReviewEdit").fire();
        layoutChart();
    }

    private void await(BooleanSupplier condition) throws Exception
    {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(40);
        while (!FxTestSupport.onFx(() ->
        {
            layoutChart();
            return condition.getAsBoolean();
        }))
        {
            assertTrue(System.nanoTime() < until, "Chart review did not finish: " + FxTestSupport.onFx(this::status));
            Thread.sleep(25);
        }
    }

    private long accountCount()
    {
        try (Jpa jpa = new Jpa(database); var em = jpa.em())
        {
            return em.createQuery("select count(a) from Account a", Long.class).getSingleResult();
        }
    }

    private String status()
    {
        return panel.root().lookup("#coaReviewStatus") instanceof Label label ? label.getText()
                : ((Label) panel.root().lookup("#coaInterchangeStatus")).getText();
    }
    private void openJson()
    {
        panel.importJsonButtonForTests().fire();
    }

    private Button button(String id) { return (Button) panel.root().lookup("#" + id); }
    private TextField field(String id) { return (TextField) panel.root().lookup("#" + id); }
    private CheckBox check(String id) { return (CheckBox) panel.root().lookup("#" + id); }
    private TabPane pages() { return (TabPane) panel.root().lookup("#coaReviewPages"); }
    private TableView<?> proposals() { return (TableView<?>) panel.root().lookup("#coaJsonPreviewTable"); }
    @SuppressWarnings("unchecked")
    private ComboBox<Object> combo(String id) { return (ComboBox<Object>) panel.root().lookup("#" + id); }

    private TableRow<?> proposalRow(int index)
    {
        return proposals().lookupAll(".table-row-cell").stream().filter(TableRow.class::isInstance).map(TableRow.class::cast)
                .filter(row -> !row.isEmpty() && row.getIndex() == index).findFirst().orElseThrow();
    }

    private static void assertHorizontalBar(TableView<?> table)
    {
        assertTrue(table.lookupAll(".scroll-bar").stream().filter(ScrollBar.class::isInstance).map(ScrollBar.class::cast)
                .anyMatch(bar -> bar.getOrientation() == Orientation.HORIZONTAL && bar.isVisible() && bar.getMax() > bar.getMin()));
    }
}
