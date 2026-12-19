package org.nonprofitbookkeeping.interchange.coa;

import org.nonprofitbookkeeping.interchange.InterchangeMessageSeverity;
import org.nonprofitbookkeeping.interchange.InterchangeValidationMessage;
import org.nonprofitbookkeeping.interchange.csv.CsvRecordReader;
import org.nonprofitbookkeeping.model.AccountSubtype;
import org.nonprofitbookkeeping.model.AccountType;
import org.nonprofitbookkeeping.model.NormalBalance;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads the simple chart definition CSV into rows suitable for the shared account review. */
final class SimpleCoaCsv
{
    static final String EDITABLE_VALUE = "COA_CSV_EDITABLE_VALUE";
    private static final List<String> REQUIRED = List.of("code", "name", "type", "normal_balance");
    private static final Set<String> HEADERS = Set.of("code", "name", "type", "normal_balance",
            "parent_code", "posting", "subtype");

    private SimpleCoaCsv()
    {
    }

    static Document parse(String text, int maxAccounts, List<InterchangeValidationMessage> messages)
    {
        var records = CsvRecordReader.read(text, ',', new CsvRecordReader.Limits(
                "Chart of Accounts CSV", HEADERS.size(), maxAccounts + 1, 32_768, 8_192, (maxAccounts + 1L) * HEADERS.size()))
                .stream().filter(record -> !record.original().isBlank()).toList();
        if (records.isEmpty()) throw new IllegalArgumentException("Chart of Accounts CSV needs a header and at least one account.");
        var header = records.get(0);
        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < header.fields().size(); i++)
        {
            String name = header.fields().get(i).strip().toLowerCase(Locale.ROOT);
            if (!HEADERS.contains(name)) throw new IllegalArgumentException("Unknown chart CSV column '" + name + "'.");
            if (columns.putIfAbsent(name, i) != null)
                throw new IllegalArgumentException("Duplicate chart CSV column '" + name + "'.");
        }
        var missing = REQUIRED.stream().filter(name -> !columns.containsKey(name)).toList();
        if (!missing.isEmpty()) throw new IllegalArgumentException("Chart CSV is missing required columns " + String.join(", ", missing) + ".");
        if (records.size() == 1) throw new IllegalArgumentException("Chart of Accounts CSV needs at least one account.");

        Set<String> codes = new HashSet<>();
        records.subList(1, records.size()).forEach(record -> codes.add(value(record, columns, "code")));
        Set<String> used = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        for (var record : records.subList(1, records.size()))
        {
            if (record.fields().size() != columns.size())
                throw new IllegalArgumentException("Chart CSV line " + record.lineNumber() + " has "
                        + record.fields().size() + " fields. Expected " + columns.size() + " from the header.");

            String code = value(record, columns, "code");
            String sourceCode = code;
            if (sourceCode.isEmpty() || !used.add(sourceCode))
            {
                sourceCode = "CSV row " + record.lineNumber();
                while (codes.contains(sourceCode) || !used.add(sourceCode)) sourceCode += "_";
            }
            String path = "$.accounts[" + rows.size() + "]";
            AccountType type = enumValue(AccountType.class, value(record, columns, "type"),
                    record, path + ".type", "type", messages);
            NormalBalance balance = enumValue(NormalBalance.class, value(record, columns, "normal_balance"),
                    record, path + ".normalBalance", "normal_balance", messages);
            String subtypeText = value(record, columns, "subtype");
            boolean bank = subtypeText.equalsIgnoreCase("BANK");
            AccountSubtype subtype = bank ? null : enumValue(AccountSubtype.class, subtypeText,
                    record, path + ".subtype", "subtype", messages);
            Boolean posting = switch (value(record, columns, "posting").toLowerCase(Locale.ROOT))
            {
                case "" -> null;
                case "true" -> true;
                case "false" -> false;
                default -> {
                    problem(record, path + ".posting", "an invalid posting value. Use true or false", messages);
                    yield null;
                }
            };
            rows.add(new Row(sourceCode, code, value(record, columns, "name"), type, balance,
                    value(record, columns, "parent_code"), posting, subtype, bank));
        }
        return new Document(List.copyOf(rows), columns.containsKey("parent_code"), columns.containsKey("subtype"));
    }

    private static String value(CsvRecordReader.Record record, Map<String, Integer> columns, String name)
    {
        Integer index = columns.get(name);
        return index == null || index >= record.fields().size() ? "" : record.fields().get(index).strip();
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String token, CsvRecordReader.Record record,
            String path, String column, List<InterchangeValidationMessage> messages)
    {
        if (token.isEmpty()) return null;
        try
        {
            return Enum.valueOf(type, token.toUpperCase(Locale.ROOT));
        }
        catch (IllegalArgumentException ex)
        {
            problem(record, path, "unrecognized " + column + " value '" + token + "'", messages);
            return null;
        }
    }

    private static void problem(CsvRecordReader.Record record, String path, String issue,
            List<InterchangeValidationMessage> messages)
    {
        messages.add(new InterchangeValidationMessage(InterchangeMessageSeverity.ERROR, EDITABLE_VALUE, path,
                "CSV line " + record.lineNumber() + " has " + issue + ".", true));
    }

    record Document(List<Row> rows, boolean hasParent, boolean hasSubtype) {}

    record Row(String sourceCode, String code, String name, AccountType type, NormalBalance balance,
            String parent, Boolean posting, AccountSubtype subtype, boolean bank) {}
}
