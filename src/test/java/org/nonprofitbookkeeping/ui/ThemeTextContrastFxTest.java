package org.nonprofitbookkeeping.ui;

import javafx.application.Application;
import javafx.collections.FXCollections;
import javafx.css.PseudoClass;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.nonprofitbookkeeping.model.UiThemePreference;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThemeTextContrastFxTest
{
    @BeforeAll
    static void setupFx()
    {
        FxTestSupport.initToolkitOrSkip();
    }

    @AfterAll
    static void restoreJavaFxTheme()
    {
        FxTestSupport.onFx(() ->
        {
            Application.setUserAgentStylesheet(Application.STYLESHEET_MODENA);
            return null;
        });
    }

    @Test
    void computesReadableTextForWhiteAndDarkSurfacesUnderEveryTheme()
    {
        for (UiThemePreference preference : UiThemePreference.values())
        {
            assertComputedForeground(preference, Color.BLACK);
            assertComputedForeground(preference, Color.WHITE);
        }
    }

    @Test
    void fluentPrimaryActionAndNavigationUseBrandPaintAndVisibleFocus()
    {
        FxTestSupport.onFx(() ->
        {
            Button primary = new Button("Preview Report");
            primary.getStyleClass().add("primary-action");
            Button navigation = new Button("Reports");
            navigation.getStyleClass().addAll("navigation-item", "navigation-item-selected");
            VBox workspace = new VBox(primary, navigation);
            workspace.getStyleClass().add("production-workspace");
            WorkspaceTextContrastEnforcer.install(workspace);
            Scene scene = new Scene(workspace, 400, 200);
            scene.getStylesheets().add(getClass().getResource("/ui/styles.css").toExternalForm());

            for (UiThemePreference theme : new UiThemePreference[]{UiThemePreference.FLUENT_LIGHT,
                    UiThemePreference.FLUENT_DARK})
            {
                AtlantaFxThemeManager.apply(theme);
                AtlantaFxThemeManager.styleWorkspace(workspace, theme);
                WorkspaceTextContrastEnforcer.apply(workspace, AtlantaFxThemeManager.isDark(theme));
                settle(workspace);

                Color brand = Color.web(theme == UiThemePreference.FLUENT_LIGHT ? "#0f6cbd" : "#115ea3");
                assertEquals(brand, primary.getBackground().getFills().get(0).getFill());
                assertEquals(Color.WHITE, primary.getTextFill());
                Color selection = theme == UiThemePreference.FLUENT_LIGHT ? brand : Color.web("#9ccfff");
                assertEquals(selection, navigation.getBackground().getFills().get(0).getFill());
                assertEquals(2, navigation.getBackground().getFills().size());
                SurfaceContrastAssertions.assertReadable(primary);
                SurfaceContrastAssertions.assertReadable(navigation);

                PseudoClass focused = PseudoClass.getPseudoClass("focused");
                for (Button button : new Button[]{primary, navigation})
                {
                    button.pseudoClassStateChanged(focused, true);
                    workspace.applyCss();
                    var rings = button.getBorder().getStrokes();
                    assertEquals(2, rings.size(), theme + " focus ring and gap");
                    assertEquals(2, rings.get(0).getWidths().getTop());
                    assertNotEquals(rings.get(0).getTopStroke(), rings.get(1).getTopStroke());
                    button.pseudoClassStateChanged(focused, false);
                }
            }
            return null;
        });
    }

    @Test
    void fluentSelectionStaysVisibleOnHoverAndKeyboardFocus()
    {
        FxTestSupport.onFx(() ->
        {
            var items = FXCollections.observableArrayList("Operating Checking", "Savings");
            var table = new TableView<>(items);
            var column = new TableColumn<String, String>("Account");
            column.setCellValueFactory(cell -> new javafx.beans.property.SimpleStringProperty(cell.getValue()));
            table.getColumns().add(column);
            var list = new ListView<>(items);
            var workspace = fluentWorkspace(table, list);
            for (var theme : List.of(UiThemePreference.FLUENT_LIGHT, UiThemePreference.FLUENT_DARK))
            {
                applyFluentTheme(workspace, theme);
                table.getSelectionModel().select(0);
                list.getSelectionModel().select(0);
                table.getFocusModel().focus(0);
                list.getFocusModel().focus(0);
                settle(workspace);
                var row = (TableRow<?>) table.lookupAll(".table-row-cell").stream()
                        .filter(node -> node instanceof TableRow<?> value && value.isSelected()).findFirst().orElseThrow();
                var cell = (ListCell<?>) list.lookupAll(".list-cell").stream()
                        .filter(node -> node instanceof ListCell<?> value && value.isSelected()).findFirst().orElseThrow();
                for (var selected : List.of(row, cell))
                {
                    var rest = selected.getBackground().getFills();
                    assertEquals(2, rest.size());
                    selected.pseudoClassStateChanged(PseudoClass.getPseudoClass("hover"), true);
                    selected.getParent().applyCss();
                    var hover = selected.getBackground().getFills();
                    assertEquals(rest.get(0), hover.get(0), "Hover keeps the selection indicator");
                    assertNotEquals(rest.get(1).getFill(), hover.get(1).getFill());
                    selected.pseudoClassStateChanged(PseudoClass.getPseudoClass("hover"), false);
                }
                for (var owner : List.of(table, list))
                    owner.pseudoClassStateChanged(PseudoClass.getPseudoClass("focus-within"), true);
                workspace.applyCss();
                assertEquals(row.getBackground().getFills().get(0).getFill(), row.getBorder().getStrokes().get(0).getTopStroke());
                assertEquals(cell.getBackground().getFills().get(0).getFill(), cell.getBorder().getStrokes().get(0).getTopStroke());
            }
            return null;
        });
    }

    @Test
    void fluentFieldsShareStatesAndGuidedFormsUseLargerTargets()
    {
        FxTestSupport.onFx(() ->
        {
            var input = new TextField("Memo");
            var combo = new ComboBox<String>();
            var date = new DatePicker();
            var choice = new ChoiceBox<String>();
            var spinner = new Spinner<>(1, 10, 1);
            var action = new Button("Next");
            var navigation = new VBox(action);
            navigation.getStyleClass().add("wizard-navigation");
            var workspace = fluentWorkspace(input, combo, date, choice, spinner, navigation);
            for (var theme : List.of(UiThemePreference.FLUENT_LIGHT, UiThemePreference.FLUENT_DARK))
            {
                applyFluentTheme(workspace, theme);
                assertTrue(action.getHeight() >= 40);
                for (Region field : List.of(input, combo, date, choice, spinner))
                {
                    var focused = PseudoClass.getPseudoClass(field == input || field == choice ? "focused" : "focus-within");
                    var hover = PseudoClass.getPseudoClass("hover");
                    field.pseudoClassStateChanged(focused, false);
                    workspace.applyCss();
                    var rest = field.getBorder().getStrokes().get(0).getTopStroke();
                    field.pseudoClassStateChanged(hover, true);
                    workspace.applyCss();
                    assertNotEquals(rest, field.getBorder().getStrokes().get(0).getTopStroke(), field.getClass().getSimpleName());
                    field.pseudoClassStateChanged(focused, true);
                    field.pseudoClassStateChanged(ErrorAction.INVALID_FIELD, true);
                    workspace.applyCss();
                    var rings = field.getBorder().getStrokes();
                    assertEquals(2, rings.size());
                    assertNotEquals(rings.get(0).getTopStroke(), rings.get(1).getTopStroke());
                    field.pseudoClassStateChanged(ErrorAction.INVALID_FIELD, false);
                    field.pseudoClassStateChanged(focused, false);
                    field.pseudoClassStateChanged(hover, false);
                    workspace.applyCss();
                    var enabled = field.getBackground();
                    field.setDisable(true);
                    workspace.applyCss();
                    assertNotEquals(enabled, field.getBackground());
                    field.setDisable(false);
                }
            }
            return null;
        });
    }

    @Test
    void fluentStatusUsesReadableSeveritySurfaceAndClearsItOnSuccess()
    {
        FxTestSupport.onFx(() ->
        {
            PanelStatus message = new PanelStatus();
            var workspace = fluentWorkspace(message);
            for (var theme : List.of(UiThemePreference.FLUENT_LIGHT, UiThemePreference.FLUENT_DARK))
            {
                applyFluentTheme(workspace, theme);
                message.error("Choose a ledger account.");
                settle(workspace);
                assertNotNull(message.getGraphic());
                assertTrue(message.getGraphic().getStyleClass().contains("error"));
                assertNotNull(message.getBackground());
                SurfaceContrastAssertions.assertReadable(message);
                message.warning("Review the balance.");
                settle(workspace);
                assertTrue(message.getGraphic().getStyleClass().contains("warning"));
                SurfaceContrastAssertions.assertReadable(message);
                message.setText("Saved.");
                settle(workspace);
                assertTrue(message.getGraphic() == null);
                assertTrue(message.getBackground() == null || message.getBackground().isEmpty());
            }
            return null;
        });
    }

    private VBox fluentWorkspace(javafx.scene.Node... children)
    {
        VBox workspace = new VBox(children);
        workspace.getStyleClass().add("production-workspace");
        WorkspaceTextContrastEnforcer.install(workspace);
        Scene scene = new Scene(workspace, 540, 640);
        scene.getStylesheets().add(getClass().getResource("/ui/styles.css").toExternalForm());
        return workspace;
    }

    private static void applyFluentTheme(VBox workspace, UiThemePreference theme)
    {
        AtlantaFxThemeManager.apply(theme);
        AtlantaFxThemeManager.styleWorkspace(workspace, theme);
        WorkspaceTextContrastEnforcer.apply(workspace, AtlantaFxThemeManager.isDark(theme));
        settle(workspace);
    }

    @Test
    void semanticTextColorsSurvivePaintedTextAndReusedBoundSkinAcrossThemes()
    {
        FxTestSupport.onFx(() ->
        {
            javafx.application.Platform.setImplicitExit(false);
            Label hint = new Label("Unmapped CSV value");
            hint.styleProperty().bind(new javafx.beans.property.SimpleStringProperty("-fx-font-size: 13px;"));
            Label rowText = new Label("Needs attention");
            Label error = new Label("Cannot delete the selected company.");
            VBox reusedRow = new VBox(rowText);
            VBox workspace = new VBox(hint, reusedRow, error);
            workspace.getStyleClass().add("production-workspace");
            WorkspaceTextContrastEnforcer.install(workspace);
            Scene scene = new Scene(workspace, 400, 200);
            scene.getStylesheets().add(getClass().getResource("/ui/styles.css").toExternalForm());
            Stage stage = new Stage();
            try
            {
                stage.setScene(scene);
                stage.show();
                for (UiThemePreference theme : UiThemePreference.values())
                {
                    AtlantaFxThemeManager.apply(theme);
                    AtlantaFxThemeManager.styleWorkspace(workspace, theme);
                    boolean dark = AtlantaFxThemeManager.isDark(theme);
                    workspace.setStyle("-fx-background-color: " + (dark ? "#24292f" : "white") + ";");
                    WorkspaceTextContrastEnforcer.apply(workspace, dark);
                    for (boolean unresolved : new boolean[] { true, false, true })
                    {
                        hint.getStyleClass().remove("import-source-suggestion");
                        reusedRow.getStyleClass().remove("import-entry-invalid");
                        if (unresolved)
                        {
                            hint.getStyleClass().add("import-source-suggestion");
                            reusedRow.getStyleClass().add("import-entry-invalid");
                        }
                        error.pseudoClassStateChanged(WorkspaceTextContrastEnforcer.ERROR_TEXT, unresolved);
                        settle(workspace);
                        for (Label label : new Label[] {hint, rowText})
                        {
                            if (unresolved)
                            {
                                assertNotEquals(Color.BLACK, label.getTextFill(), theme + " semantic grey");
                                assertNotEquals(Color.WHITE, label.getTextFill(), theme + " semantic grey");
                            }
                            else
                            {
                                assertEquals(dark ? Color.WHITE : Color.BLACK, label.getTextFill(),
                                        theme + " resolved text returns to normal");
                            }
                            Text painted = (Text) label.lookup(".text");
                            assertNotNull(painted);
                            assertEquals(label.getTextFill(), painted.getFill(), theme + " painted semantic foreground");
                            SurfaceContrastAssertions.assertReadable(label);
                        }
                        Color errorColor = (Color) error.getTextFill();
                        if (unresolved)
                        {
                            assertTrue(errorColor.getRed() > errorColor.getGreen()
                                    && errorColor.getRed() > errorColor.getBlue(), theme + " error text is red");
                        }
                        else
                        {
                            assertEquals(dark ? Color.WHITE : Color.BLACK, errorColor, theme + " ordinary status text");
                        }
                        Text paintedError = (Text) error.lookup(".text");
                        assertNotNull(paintedError);
                        assertEquals(errorColor, paintedError.getFill(), theme + " painted error foreground");
                        SurfaceContrastAssertions.assertReadable(error);
                    }
                }
            }
            finally
            {
                stage.close();
            }
            return null;
        });
    }

    @Test
    void automaticAndCustomTooltipPopupsRemainReadableAcrossThemeChanges()
    {
        FxTestSupport.onFx(() ->
        {
            javafx.application.Platform.setImplicitExit(false);
            Label automatic = new Label("Full display text");
            Button help = new Button("Action with help");
            Tooltip custom = new Tooltip("Concise control instructions");
            help.setTooltip(custom);
            VBox workspace = new VBox(automatic, help);
            workspace.getStyleClass().add("production-workspace");
            FullTextTooltipInstaller.install(workspace);
            WorkspaceTextContrastEnforcer.install(workspace);
            Scene scene = new Scene(workspace, 400, 200);
            scene.getStylesheets().add(getClass().getResource("/ui/styles.css").toExternalForm());
            Stage stage = new Stage();
            try
            {
                stage.setScene(scene);
                stage.show();
                for (UiThemePreference preference : UiThemePreference.values())
                {
                    AtlantaFxThemeManager.apply(preference);
                    boolean dark = AtlantaFxThemeManager.isDark(preference);
                    AtlantaFxThemeManager.styleWorkspace(workspace, preference);
                    WorkspaceTextContrastEnforcer.apply(workspace, dark);
                    settle(workspace);
                    for (Tooltip tooltip : new Tooltip[] { automatic.getTooltip(), custom })
                    {
                        try
                        {
                            tooltip.show(tooltip == custom ? help : automatic,
                                    stage.getX() + 30, stage.getY() + 80);
                            var popupRoot = tooltip.getScene().getRoot();
                            popupRoot.applyCss();
                            popupRoot.layout();
                            Label bubble = (Label) tooltip.getSkin().getNode();
                            SurfaceContrastAssertions.assertReadable(bubble);
                            assertEquals(dark ? Color.WHITE : Color.BLACK, bubble.getTextFill(),
                                    preference + " tooltip foreground after theme change");
                            Text paintedText = (Text) bubble.lookup(".text");
                            assertNotNull(paintedText, preference + " tooltip text");
                            assertEquals(bubble.getTextFill(), paintedText.getFill(),
                                    preference + " painted tooltip foreground");
                        }
                        finally
                        {
                            tooltip.hide();
                        }
                    }
                }
            }
            finally
            {
                stage.close();
            }
            return null;
        });
    }

    private void assertComputedForeground(UiThemePreference preference, Color expected)
    {
        FxTestSupport.onFx(() ->
        {
            AtlantaFxThemeManager.apply(preference);
            Label label = new Label("Ordinary label");
            Button button = new Button("Ordinary button");
            Hyperlink hyperlink = new Hyperlink("Ordinary link");
            Text text = new Text("Ordinary text node");
            TextField input = new TextField("Input text");
            input.setStyle("-fx-background-color: "
                    + (expected.equals(Color.BLACK) ? "white" : "black") + ";");
            Label boundStyleLabel = new Label("Skin-owned style");
            var skinStyle = new javafx.beans.property.SimpleStringProperty("-fx-text-fill: green;");
            boundStyleLabel.styleProperty().bind(skinStyle);
            label.setStyle("-fx-text-fill: green; -fx-font-size: 18px;");
            VBox workspace = new VBox(label, button, hyperlink, text, input, boundStyleLabel);
            WorkspaceTextContrastEnforcer.install(workspace);
            WorkspaceTextContrastEnforcer.apply(
                    workspace,
                    AtlantaFxThemeManager.isDark(preference));
            workspace.getStyleClass().add("production-workspace");
            AtlantaFxThemeManager.styleWorkspace(workspace, preference);
            workspace.setStyle("-fx-background-color: "
                    + (expected.equals(Color.BLACK) ? "white" : "black") + ";");
            Scene scene = new Scene(workspace, 320, 180);
            scene.getStylesheets().add(getClass().getResource("/ui/styles.css").toExternalForm());
            scene.getStylesheets().add(getClass().getResource("/ui/competing-accent.css").toExternalForm());
            settle(workspace);

            Label dynamicallyAdded = new Label("Dynamically added label");
            dynamicallyAdded.setStyle(null);
            Text dynamicallyAddedText = new Text("Dynamically added text");
            workspace.getChildren().addAll(dynamicallyAdded, dynamicallyAddedText);
            settle(workspace);

            assertEquals(expected, label.getTextFill(), preference + " label");
            assertEquals(expected, boundStyleLabel.getTextFill(), preference + " bound skin style");
            SurfaceContrastAssertions.assertReadable(button);
            assertEquals(expected, hyperlink.getTextFill(), preference + " hyperlink");
            assertEquals(expected, text.getFill(), preference + " text node");
            assertEquals(expected, dynamicallyAdded.getTextFill(), preference + " dynamic label");
            assertEquals(expected, dynamicallyAddedText.getFill(), preference + " dynamic text");
            assertEquals(18.0, label.getFont().getSize(), "Unrelated inline styling survives");
            input.lookupAll(".text").stream().filter(Text.class::isInstance)
                    .map(Text.class::cast).forEach(node ->
                            assertEquals(expected, node.getFill(), preference + " input skin text"));

            workspace.setStyle("-fx-background-color: "
                    + (expected.equals(Color.BLACK) ? "black" : "white") + ";");
            WorkspaceTextContrastEnforcer.apply(workspace, !AtlantaFxThemeManager.isDark(preference));
            settle(workspace);
            Color switched = expected.equals(Color.BLACK) ? Color.WHITE : Color.BLACK;
            assertEquals(switched, label.getTextFill(), preference + " live theme switch");
            assertEquals(switched, boundStyleLabel.getTextFill(), preference + " bound skin theme switch");
            assertEquals(switched, dynamicallyAddedText.getFill(), preference + " dynamic theme switch");
            return null;
        });
    }
    @Test
    void whiteReportAndDarkSurfaceRemainReadableInTheSameDarkTheme()
    {
        FxTestSupport.onFx(() ->
        {
            AtlantaFxThemeManager.apply(UiThemePreference.DARK);
            var values = new org.nonprofitbookkeeping.report.template.SemanticReportValueSet();
            var template = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                    "{\"title\":\"White workbook\",\"sections\":[]}");
            var report = (javafx.scene.Parent) new SemanticReportFxRenderer().render(template, values);
            Label outside = new Label("Dark surface");
            var area = new javafx.scene.control.TextArea("White editor content");
            VBox root = new VBox(outside, area, report);
            root.setStyle("-fx-background-color: #24292f;");
            WorkspaceTextContrastEnforcer.install(root);
            WorkspaceTextContrastEnforcer.apply(root, true);
            new Scene(root, 640, 480);
            settle(root);
            area.lookup(".content").setStyle("-fx-background-color: white;");
            settle(root);
            area.lookupAll(".text").stream().filter(Text.class::isInstance)
                    .map(Text.class::cast).forEach(node ->
                            assertEquals(Color.BLACK, node.getFill(), "White editor content uses black text"));
            assertEquals(Color.WHITE, outside.getTextFill());
            var title = (Label) root.lookup(".workbook-report-title");
            assertEquals(Color.BLACK, title.getTextFill(), "White report stays black under a dark theme");
            SurfaceContrastAssertions.assertReadable(title);
            return null;
        });
    }

    static void settle(javafx.scene.Parent root)
    {
        for (int pass = 0; pass < 3; pass++)
        {
            root.applyCss();
            root.layout();
            WorkspaceTextContrastEnforcer.refresh(root);
        }
        root.applyCss();
    }

}
