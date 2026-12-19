# Chart of Accounts CSV import

In **Chart of Accounts**, choose **Import Chart CSV…**. Select a UTF-8,
comma-separated file with one chart’s account definitions. On **Import Mode**,
choose **Create a new chart** and enter its name and version, or **Merge by
code** and select the destination chart. A new chart is saved as a draft.
The **Import Chart JSON…** command accepts the existing compatibility formats.
See [Chart of Accounts JSON](chart-of-accounts-json.md).

Use the header names below in any order, with one account per CSV record.
A UTF-8 byte order mark and Windows line endings are accepted. Use double
quotes around a field containing a comma, newline, or quote. Double an
embedded quote. Keep account codes as text when editing in a spreadsheet so
leading zeros survive export. The [sample](samples/chart-of-accounts.csv)
contains a group, bank accounts, and a credit-normal contra-asset.

| Column | Meaning |
|---|---|
| `code` | Required. Account code, unique within the chart. A merge matches by this code. |
| `name` | Required. Display name. |
| `type` | Required. `ASSET`, `LIABILITY`, `EQUITY`, `INCOME`, or `EXPENSE`. |
| `normal_balance` | Required. `DEBIT` or `CREDIT`. Credit-normal assets include accumulated depreciation. Bank accounts require `DEBIT`. |
| `parent_code` | Optional. Code of a group account in this file or in the merge destination. A blank cell places the account at the top level. |
| `posting` | Optional. `true` for a posting account or `false` for a group that can have children. A blank cell uses the current setting or defaults to `true` for new accounts. |
| `subtype` | Optional. `RECEIVABLE`, `PAYABLE`, `PREPAID`, `DEFERRED_REVENUE`, `INVENTORY`, `FIXED_ASSET`, `OTHER_ASSET`, `OTHER_LIABILITY`, or `CASH`. A blank cell clears the subtype. The `BANK` shorthand sets the Bank function on an asset account and preserves its existing subtype on merge. |

Headers and enumerated values are case-insensitive. Referenced groups can appear
before or after their children. An omitted optional column retains the existing
value on merge. Other account fields, including opening balances, effective
dates, descriptions and active status, carry forward from a matched account.
New accounts begin active with zero opening balance. You can change these
fields explicitly in **Edit Account**.

Review **Create**, **Update**, and **Unchanged** rows on **Proposed Accounts**.
Copy, edit, or remove proposals as needed. Red validation messages open the
affected account or direct you to a corrected file. Corrections in the review
leave the original CSV available in **Original Source and Diagnostics**.

Check **I reviewed the proposed accounts and warnings**, choose **Next**, and
choose **Done**. The wizard rechecks the original file and the selected chart,
then writes the accepted changes in one transaction.
