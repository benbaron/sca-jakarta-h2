package org.nonprofitbookkeeping.ui;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Accordion;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;

/** Operating procedures, shortcuts and links to the user manual. */
public class HelpPanel implements AppPanel
{
    static final String REPOSITORY_URL = "https://github.com/benbaron/sca-jakarta-h2";
    static final String PLAN_URL = REPOSITORY_URL + "/blob/main/doc/PLAN.md";
    static final String UI_RULES_URL = REPOSITORY_URL + "/blob/main/doc/ui_design_rules.md";
    static final String WORKFLOW_URL = REPOSITORY_URL + "/blob/main/doc/workflow/development-workflow.md";

    static final String PANEL_GUIDE_URL = REPOSITORY_URL + "/blob/main/doc/ui/panel-guide.md";
    private static final String USER_MANUAL_URL = REPOSITORY_URL + "/blob/main/doc/user-manual.docx";

    private final VBox root = new VBox(8);
    private final Label linkStatus = new Label();

    public HelpPanel()
    {
        root.setPadding(new Insets(8));
        root.setMinSize(0.0, 0.0);

        Label title = new Label("Help");
        title.getStyleClass().add("panel-title");

        Label shortcuts = wrapped(GlobalCommandRegistry.shortcutHelpText()
                + "\nCopy/Paste use the focused text control.");

        VBox links = new VBox(4,
                externalLink("User manual (Word)", USER_MANUAL_URL),
                externalLink("Panel and function guide", PANEL_GUIDE_URL),
                externalLink("Project repository", REPOSITORY_URL),
                externalLink("Current execution plan", PLAN_URL),
                externalLink("UI design rules", UI_RULES_URL),
                externalLink("Development workflow", WORKFLOW_URL));
        linkStatus.setWrapText(true);
        linkStatus.getStyleClass().add("help-text");

        VBox content = new VBox(10,
                title,
                new Separator(),
                procedures(),
                new Separator(),
                shortcuts,
                new Separator(),
                new Label("Project documentation"),
                links,
                linkStatus);
        content.setPadding(new Insets(4));

        ScrollPane scroll = new ScrollPane(content);
        scroll.setId("helpContentScroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        root.getChildren().add(scroll);
    }

    private static Accordion procedures()
    {
        Accordion topics = new Accordion(
                procedure("Sign in and navigate",
                        "Select your database and sign in to the intended company. Check the user, role, company and DB labels before entering data.",
                        "Open a workspace from the left navigation. Use its context tabs to change views and drag a divider to give a table or editor more room.",
                        "Read the active Save button to see what it saves. Wait for confirmation and check the saved list. If saving fails, correct the retained draft and retry."),
                procedure("Create or clone a company",
                        "At sign-in, authenticate as an ADMIN or MANAGER and choose Company Setup. On a fresh database, start with Default Company.",
                        "Choose Create from scratch or Clone an existing company. Enter the company details. For a clone, review the records and history you want to copy before saving.",
                        "Open the setup editors from the wizard and use Return to Wizard after each step. Select the intended active chart, set up Funds and bank links, and review opening balances. Use Dashboard → First month to check progress."),
                procedure("Back up or restore a database",
                        "Open Administration → Database Transfer → Backup Database. Choose a new ZIP path and wait for the backup to finish.",
                        "To restore, choose Restore Database Copy. Select the backup ZIP and a separate target database path.",
                        "Review the validation result and choose Switch to Validated Copy. Check the active DB, company, Journal entries and reports in the restored copy."),
                procedure("Enter a journal transaction",
                        "Open Journal, choose New Entry and enter the transaction date and description.",
                        "Enter at least two lines with the appropriate accounts and Funds. Put an amount in Debit or Credit on each line, with at most two decimal places. Check that the totals balance.",
                        "Complete any required details, choose Save Entry and verify the transaction in the Journal list."),
                procedure("Import and review journal entries",
                        "Confirm the target company and open Import. Choose the file and import type. For chart definitions, use Import Chart JSON or Import Chart CSV in Chart of Accounts.",
                        "Review the proposed entries and their messages. Correct unmatched choices in the editor or explicitly clear optional suggestions. Apply your changes to each edited proposal.",
                        "Commit the reviewed entries when validation passes, then check Journal for the posted records."),
                procedure("Reconcile a bank account",
                        "In Banking, choose the configured account, then open Reconcile → Statement setup. Load the statement or enter its ending date and balance. For the first reconciliation, confirm the beginning balance and outstanding items.",
                        "Choose Start reconciliation. Use Enter statement manually if needed. Enter deposits as positive amounts and withdrawals as negative amounts.",
                        "Open Match entries and match statement items to Journal items for the same account. Use Save progress to pause. When the balances agree and the required items are resolved, choose Complete reconciliation."),
                procedure("Run and export a report",
                        "Open Report Library and select a report. Verify the company, reporting dates, filters and optional heading text.",
                        "Choose Preview Report. Review the result in its new window. To update it, change the parameters in Report Library and choose Preview Report again.",
                        "Choose the needed export format and save the file. Check the resulting period, totals and headings before sharing it."),
                procedure("Maintain and transfer funds",
                        "Use Funds to create Fund codes and names. Clear Active and Save to retire a referenced Fund while keeping its history.",
                        "In Fund Transfers, choose New and enter the date, source and destination Funds, accounts, amount and explanation. Save and check the transfer in History.",
                        "To correct a saved transfer, select it in History and use Reverse Selected with a date and reason."),
                procedure("Set up and revise a budget",
                        "Create the needed Budget Categories and set the active accounting period. In Budget Editor, choose New Draft, or use Create Revision to copy the active version.",
                        "Choose a draft, Fund/Event scope and category. Enter and save its budget amount. Repeat for the remaining categories and scopes.",
                        "Activate the reviewed draft, then open Budget vs Actual to compare it with posted activity."));
        topics.setId("helpProcedures");
        topics.setExpandedPane(topics.getPanes().get(0));
        return topics;
    }

    private static TitledPane procedure(String title, String... directions)
    {
        VBox steps = new VBox(6);
        for (int i = 0; i < directions.length; i++)
        {
            steps.getChildren().add(wrapped((i + 1) + ". " + directions[i]));
        }
        TitledPane section = new TitledPane(title, steps);
        section.setAnimated(false);
        return section;
    }

    @Override
    public String title()
    {
        return "Help";
    }

    @Override
    public Node root()
    {
        return root;
    }

    private Hyperlink externalLink(String text, String url)
    {
        Hyperlink link = new Hyperlink(text);
        link.setOnAction(event -> openExternal(url));
        return link;
    }

    private static Label wrapped(String text)
    {
        Label label = new Label(text);
        label.setWrapText(true);
        return label;
    }

    private void openExternal(String url)
    {
        if (!Desktop.isDesktopSupported())
        {
            linkStatus.setText("Opening a browser is unavailable on this desktop. Copy this address: " + url);
            return;
        }
        try
        {
            Desktop.getDesktop().browse(URI.create(url));
            linkStatus.setText("Opened " + url);
        }
        catch (IOException | RuntimeException ex)
        {
            linkStatus.setText("Could not open a browser. Copy this address: " + url);
        }
    }
}
