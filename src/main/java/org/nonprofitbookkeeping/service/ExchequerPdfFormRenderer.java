package org.nonprofitbookkeeping.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.nonprofitbookkeeping.report.ReportForm;
import org.nonprofitbookkeeping.report.ReportTableModel;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Renders the same named sections used in Report Library as printable Letter pages. */
public final class ExchequerPdfFormRenderer
{
    private static final Color INK = new Color(20, 38, 53);
    private static final Color BAND = new Color(40, 61, 80);
    private static final Color LIGHT = new Color(238, 241, 244);
    private static final Color BORDER = new Color(206, 213, 220);
    private static final Color WARNING = new Color(255, 239, 208);

    private final FinancialReportDisplayFormat format;

    public ExchequerPdfFormRenderer(FinancialReportDisplayFormat format)
    {
        this.format = format;
    }

    public byte[] render(ReportForm form)
    {
        var buffer = new ByteArrayOutputStream();
        var document = new Document(form.landscape() ? PageSize.LETTER.rotate() : PageSize.LETTER, 40, 40, 36, 35);
        try
        {
            PdfWriter.getInstance(document, buffer);
            document.addTitle(form.title());
            document.open();
            heading(document, form);
            for (int index = 0; index < form.sections().size(); index++)
            {
                var section = form.sections().get(index);
                if (form.separateSections())
                {
                    if (index > 0)
                    {
                        document.newPage();
                        heading(document, form);
                    }
                    paragraph(document, section.subtitle(), 9, false, 4);
                }
                document.add(table(section, form.separateSections() && index == 0));
            }
            for (String note : form.notes()) paragraph(document, note, 8, false, 4);
            if (form.printableSignOff())
            {
                var signoff = new PdfPTable(2);
                signoff.setWidthPercentage(100);
                signoff.setKeepTogether(true);
                signoff.setSpacingBefore(18);
                signoff.addCell(signature("Prepared by                                      Date"));
                signoff.addCell(signature("Reviewed by                                     Date"));
                document.add(signoff);
            }
            document.close();
            return buffer.toByteArray();
        }
        catch (DocumentException ex)
        {
            throw new IllegalStateException("Could not render the workbook PDF.", ex);
        }
        finally
        {
            if (document.isOpen()) document.close();
        }
    }

    private static void heading(Document document, ReportForm form) throws DocumentException
    {
        for (var line : form.heading().lines())
        {
            boolean primary = line.style() == ReportTableModel.HeaderStyle.PRIMARY;
            paragraph(document, line.text(), primary ? 11 : 9, primary, 4);
        }
        paragraph(document, form.title(), 23, true, 7);
    }

    private PdfPTable table(ReportTableModel section, boolean compact) throws DocumentException
    {
        var table = new PdfPTable(section.columns().size());
        float[] widths = new float[section.columns().size()];
        for (int i = 0; i < widths.length; i++) widths[i] = (float) section.columns().get(i).preferredWidth();
        table.setWidths(widths);
        table.setWidthPercentage(100);
        table.setSpacingBefore(6);
        table.setSplitLate(false);

        PdfPCell title = cell(section.title().toUpperCase(java.util.Locale.ROOT), BAND, Color.WHITE, true, false);
        title.setColspan(section.columns().size());
        table.addCell(title);
        for (var column : section.columns()) table.addCell(cell(column.label(), LIGHT, INK, true, numeric(column)));
        table.setHeaderRows(2);

        for (var row : section.rows())
        {
            boolean detail = row.style() == ReportTableModel.RowStyle.DETAIL;
            Color background = switch (row.style())
            {
                case STATUS_WARNING -> WARNING;
                case DETAIL -> Color.WHITE;
                default -> LIGHT;
            };
            for (var column : section.columns())
            {
                Object value = row.value(column.key());
                String shown = value == null ? ""
                        : column.format() == ReportTableModel.ValueFormat.MONEY && value instanceof BigDecimal money
                        ? format.formatMoney(money) : value instanceof LocalDate date ? format.formatDate(date)
                        : value instanceof BigDecimal decimal ? decimal.toPlainString() : value.toString();
                var body = cell(shown, background, INK, !detail, numeric(column));
                if (compact)
                {
                    body.setPaddingTop(3);
                    body.setPaddingBottom(3);
                }
                table.addCell(body);
            }
        }
        return table;
    }

    private static boolean numeric(ReportTableModel.Column column)
    {
        return column.format() == ReportTableModel.ValueFormat.MONEY || column.format() == ReportTableModel.ValueFormat.NUMBER;
    }

    private static PdfPCell cell(String text, Color background, Color foreground, boolean bold, boolean right)
    {
        var cell = new PdfPCell(new Phrase(text, font(8.5f, bold, foreground)));
        cell.setBackgroundColor(background);
        cell.setBorder(com.lowagie.text.Rectangle.BOTTOM);
        cell.setBorderWidth(.35f);
        cell.setBorderColor(BORDER);
        cell.setPadding(4);
        cell.setHorizontalAlignment(right ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
        return cell;
    }

    private static PdfPCell signature(String label)
    {
        var cell = new PdfPCell(new Phrase("_____________________________________\n" + label, font(8, false, INK)));
        cell.setPadding(5);
        cell.setBorder(com.lowagie.text.Rectangle.NO_BORDER);
        return cell;
    }

    private static void paragraph(Document document, String value, float size, boolean bold, float spacing)
            throws DocumentException
    {
        if (value.isBlank()) return;
        var paragraph = new Paragraph(value, font(size, bold, INK));
        paragraph.setSpacingAfter(spacing);
        document.add(paragraph);
    }

    private static Font font(float size, boolean bold, Color color)
    {
        return new Font(Font.HELVETICA, size, bold ? Font.BOLD : Font.NORMAL, color);
    }
}
