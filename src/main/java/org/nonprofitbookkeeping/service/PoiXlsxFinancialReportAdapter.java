package org.nonprofitbookkeeping.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.nonprofitbookkeeping.report.ReportForm;
import org.nonprofitbookkeeping.report.ReportTableModel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * XLSX adapter using Apache POI directly.
 */
public class PoiXlsxFinancialReportAdapter implements FinancialReportExportAdapter
{
    @Override
    public FinancialReportExportFormat format()
    {
        return FinancialReportExportFormat.XLSX;
    }

    /** Exports independent report schedules as named worksheets with typed dates and amounts. */
    public byte[] render(ReportForm form)
    {
        try (var workbook = new XSSFWorkbook(); var out = new ByteArrayOutputStream())
        {
            var bold = workbook.createFont();
            bold.setBold(true);
            var text = workbook.createCellStyle();
            text.setWrapText(true);
            var heading = workbook.createCellStyle();
            heading.cloneStyleFrom(text);
            heading.setFont(bold);
            var date = workbook.createCellStyle();
            date.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
            var money = workbook.createCellStyle();
            money.setDataFormat(workbook.createDataFormat().getFormat("#,##0.00"));
            var moneyTotal = workbook.createCellStyle();
            moneyTotal.cloneStyleFrom(money);
            moneyTotal.setFont(bold);

            for (var schedule : form.sections())
            {
                var sheet = workbook.createSheet(schedule.title());
                for (int index = 0; index < schedule.columns().size(); index++)
                {
                    var definition = schedule.columns().get(index);
                    double characters = Math.max(definition.label().length() + 2, definition.preferredWidth() / 6);
                    sheet.setColumnWidth(index, (int)(Math.min(72, characters) * 256));
                }
                int rowIndex = writeHeading(sheet, form.heading().lines(), schedule.title(), schedule.subtitle(),
                        schedule.columns().size());
                var headers = sheet.createRow(rowIndex++);
                for (int index = 0; index < schedule.columns().size(); index++)
                {
                    var cell = headers.createCell(index);
                    cell.setCellValue(schedule.columns().get(index).label());
                    cell.setCellStyle(heading);
                }
                sheet.createFreezePane(0, rowIndex);
                for (var record : schedule.rows())
                {
                    Row row = sheet.createRow(rowIndex++);
                    boolean total = record.style() == ReportTableModel.RowStyle.TOTAL;
                    for (int index = 0; index < schedule.columns().size(); index++)
                    {
                        var column = schedule.columns().get(index);
                        Object value = record.value(column.key());
                        if (value == null) continue;
                        var cell = row.createCell(index);
                        if (total) cell.setCellStyle(heading);
                        if (value instanceof LocalDate day)
                        {
                            cell.setCellValue(day);
                            cell.setCellStyle(date);
                        }
                        else if (value instanceof Number number)
                        {
                            var decimal = new BigDecimal(number.toString());
                            // Excel limits numeric cells to 15 significant digits. Preserve larger values as text.
                            if (decimal.stripTrailingZeros().precision() > 15)
                            {
                                cell.setCellValue(decimal.toPlainString());
                            }
                            else
                            {
                                cell.setCellValue(decimal.doubleValue());
                                if (column.format() == ReportTableModel.ValueFormat.MONEY)
                                    cell.setCellStyle(total ? moneyTotal : money);
                            }
                        }
                        else
                        {
                            cell.setCellValue(value.toString());
                            cell.setCellStyle(total ? heading : text);
                        }
                    }
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
        catch (IOException ex)
        {
            throw new IllegalStateException("Could not build the workbook schedules export.", ex);
        }
    }

    private static void metadata(Sheet sheet, int row, String text, int columns, CellStyle style, int chars)
    {
        var line = sheet.createRow(row);
        var cell = line.createCell(0);
        cell.setCellValue(text);
        cell.setCellStyle(style);
        line.setHeightInPoints(sheet.getDefaultRowHeightInPoints() * Math.max(1, (text.length() + chars - 1) / chars));
        if (columns > 1)
            sheet.addMergedRegion(new CellRangeAddress(row, row, 0, columns - 1));
    }

    private static int writeHeading(Sheet sheet, List<ReportTableModel.HeaderLine> lines,
            String title, String subtitle, int columns)
    {
        int row = 0;
        var wrap = sheet.getWorkbook().createCellStyle();
        wrap.setWrapText(true);
        int chars = Math.max(12, java.util.stream.IntStream.range(0, columns)
                .map(sheet::getColumnWidth).sum() / 320);
        for (var line : lines)
        {
            metadata(sheet, row++, line.text(), columns, wrap, chars);
        }
        metadata(sheet, row++, title, columns, wrap, chars);
        if (!subtitle.isBlank())
        {
            metadata(sheet, row++, subtitle, columns, wrap, chars);
        }
        return row;
    }

    @Override
    public byte[] render(String reportName, String textPreview, String csvBody)
    {
        return renderWithHeading(reportName, csvBody, List.of());
    }

    public byte[] renderWithHeading(String reportName, String csvBody, List<ReportTableModel.HeaderLine> lines)
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("Report");
            List<List<String>> rows = parseCsv(csvBody == null ? "" : csvBody);

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);

            int maxCols = rows.stream().mapToInt(List::size).max().orElse(1);
            int headerRow = lines.isEmpty() ? 0 : lines.size() + 1;
            int r = headerRow;
            for (List<String> values : rows)
            {
                Row row = sheet.createRow(r);
                for (int c = 0; c < values.size(); c++)
                {
                    Cell cell = row.createCell(c);
                    cell.setCellValue(values.get(c));
                    if (r == headerRow)
                    {
                        cell.setCellStyle(headerStyle);
                    }
                }
                r++;
            }

            for (int c = 0; c < maxCols; c++)
            {
                sheet.autoSizeColumn(c);
            }
            if (headerRow > 0)
            {
                writeHeading(sheet, lines, reportName, "", maxCols);
            }
            sheet.createFreezePane(0, headerRow + 1);

            workbook.write(out);
            return out.toByteArray();
        }
        catch (IOException ex)
        {
            throw new IllegalStateException("Could not build XLSX export via Apache POI.", ex);
        }
    }

    static List<List<String>> parseCsv(String csv)
    {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;

        for (int i = 0; i < csv.length(); i++)
        {
            char c = csv.charAt(i);
            if (quoted)
            {
                if (c == '"')
                {
                    if (i + 1 < csv.length() && csv.charAt(i + 1) == '"')
                    {
                        cell.append('"');
                        i++;
                    }
                    else
                    {
                        quoted = false;
                    }
                }
                else
                {
                    cell.append(c);
                }
            }
            else
            {
                if (c == '"')
                {
                    quoted = true;
                }
                else if (c == ',')
                {
                    row.add(cell.toString());
                    cell.setLength(0);
                }
                else if (c == '\n')
                {
                    row.add(cell.toString());
                    rows.add(row);
                    row = new ArrayList<>();
                    cell.setLength(0);
                }
                else if (c != '\r')
                {
                    cell.append(c);
                }
            }
        }

        if (cell.length() > 0 || !row.isEmpty())
        {
            row.add(cell.toString());
            rows.add(row);
        }

        return rows;
    }
}
