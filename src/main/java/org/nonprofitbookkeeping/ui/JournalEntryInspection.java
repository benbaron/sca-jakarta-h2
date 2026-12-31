package org.nonprofitbookkeeping.ui;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import org.nonprofitbookkeeping.service.ApplicationPermission;
import org.nonprofitbookkeeping.service.TransactionSupplementalLineView;
import org.nonprofitbookkeeping.service.TransactionView;

import java.util.List;
import java.util.function.Function;

/** Read-only Journal view. Its data and controls are independent of the current draft. */
final class JournalEntryInspection extends BorderPane
{
    private final Button edit = new Button("Edit Journal Entry");

    JournalEntryInspection(long id, Runnable back, Runnable editEntry)
    {
        setId("journalEntryInspection");
        var heading = new Label("Journal entry #" + id + " (read-only)");
        heading.getStyleClass().add("panel-title");
        var close = new Button("Back to Journal");
        close.setId("journalInspectionBack");
        close.setOnAction(event -> back.run());
        edit.setId("journalInspectionEdit");
        edit.setOnAction(event -> editEntry.run());
        UiPermissionGate.gate(edit, ApplicationPermission.BOOKKEEPING_WRITE, "Edit a journal entry");
        edit.setDisable(true);
        setTop(new VBox(6, heading, new FlowPane(8, 6, close, edit)));
        setCenter(new Label("Loading journal entry…"));
    }

    void display(TransactionView view, CompanyUiFormat format)
    {
        var details = new GridPane();
        details.setHgap(12);
        details.setVgap(8);
        details.setPadding(new Insets(8));
        add(details, "Date", format.formatDate(view.date()));
        add(details, "Payee", view.payeeName());
        add(details, "Memo", view.memo());
        add(details, "Status", view.status());
        add(details, "Transfer / check reference", view.information().transferOrCheckReference());
        add(details, "Statement date", format.formatDate(view.information().statementDate()));
        add(details, "Incoming date", format.formatDate(view.information().incomingDate()));
        add(details, "Debit total", format.formatMoney(view.debitTotal()));
        add(details, "Credit total", format.formatMoney(view.creditTotal()));

        var lines = new TableView<>(FXCollections.observableArrayList(view.lines()));
        lines.setId("journalInspectionLines");
        lines.getColumns().setAll(List.of(
                column("Account", 220, (TransactionView.Line line) -> line.accountCode() + " — " + line.accountName()),
                column("Fund", 150, TransactionView.Line::fundName),
                column("Event", 150, TransactionView.Line::activityName),
                column("Merchant", 150, TransactionView.Line::merchantName),
                column("Debit", 105, line -> format.formatMoney(line.debit())),
                column("Credit", 105, line -> format.formatMoney(line.credit())),
                column("Check / transfer #", 150, line -> line.payment() == null ? "" : line.payment().reference()),
                column("Cleared", 120, line -> format.formatDate(line.bankClearedOn())),
                column("Notes", 230, TransactionView.Line::notes)));

        var tabs = new WorkPaneTabs("journalInspectionTabs");
        tabs.addPane("Entry", details).addPane("Entry Lines", lines);
        if (!view.supplementalLines().isEmpty())
        {
            var supplemental = new TableView<>(FXCollections.observableArrayList(view.supplementalLines()));
            supplemental.setId("journalInspectionSupplemental");
            supplemental.getColumns().setAll(List.of(
                    column("Kind", 160, TransactionSupplementalLineView::kind),
                    column("Description", 240, TransactionSupplementalLineView::description),
                    column("Counterparty", 175, TransactionSupplementalLineView::counterparty),
                    column("Reference", 140, TransactionSupplementalLineView::reference),
                    column("Amount", 120, item -> format.formatMoney(item.amount())),
                    column("Due date", 120, item -> format.formatDate(item.dueDate())),
                    column("Notes", 230, TransactionSupplementalLineView::notes)));
            tabs.addPane("Supplemental Details", supplemental);
        }
        setCenter(tabs);
        CompanyTableStateBinder.applyProductionPanel(tabs, AppPanelId.JOURNAL_PANE);
        PanelViewport.prepare(tabs, "journal-inspection");
        edit.setDisable(false);
    }

    void showError(Throwable failure)
    {
        var message = new Label("Could not load the journal entry. " + UiErrors.safeMessage(failure));
        message.setWrapText(true);
        ErrorAction.mark(message, true);
        setCenter(message);
    }

    private static void add(GridPane form, String label, String value)
    {
        Label text = new Label(value == null ? "" : value);
        text.setWrapText(true);
        form.addRow(form.getRowCount(), new Label(label), text);
    }

    private static <T> TableColumn<T, String> column(String title, double width, Function<T, String> text)
    {
        var column = new TableColumn<T, String>(title);
        column.setId(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(row -> new ReadOnlyStringWrapper(text.apply(row.getValue())));
        return column;
    }
}
