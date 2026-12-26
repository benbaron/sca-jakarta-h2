# Report Library

## Purpose

The Report Library is the single production surface for financial and operational reports. Reports read authoritative H2-backed query services and semantic templates; they do not create a second ledger or reporting data store.

## Optional SCA reports

The standard distribution has 20 reports. Balance Sheet, Income Statement,
Transactions List, Bank Account Activity, Fund Transfers and the accounting
packet remain available. The optional provider adds five reports and two layouts.

| Optional item | Where it appears |
| --- | --- |
| Workbook Summary and WorkbookTables | Report Library and company default report choices |
| Checks and Transfers | Report Library and company default report choices |
| NMR Liabilities and NMR Period Movements | Report Library and company default report choices |
| Balance Sheet and Income Statement forms | Workbook layout checkbox on the existing statements |

### Install and remove

1. Open **Administration → Plugins** as a security administrator.
2. Choose **Install plugin…** and select the matching
   `*-sca-reports.jar`. Select the small reports package, not the application.
3. Check **Next start** and restart using the normal launcher. Open **Report Library**.

The installer copies the package to this desktop account. You can move the
download afterwards. **Enable SCA reports on next start** toggles availability
without removing the copy. **Update plugin…** replaces it after validation.
**Uninstall…** asks for confirmation and removes only the managed copy.
Changes apply after restarting all application windows for this desktop user.
Other desktop users choose their own installation. Existing accounting records,
imports, and previously exported documents remain unchanged.

The package must come from the same build as the application. If an upgrade
changes the report files, the application skips the incompatible package.
Choose **Update plugin…** to repair it. If a saved default is unavailable,
the company opens Trial Balance. The manager shows the current session and
next start separately. For a legacy classpath installation, first restart
without the optional classpath entry or `-DreportPlugin` option.

### Build and deployment

Run `mvn clean package` with a JDK to create the application and optional
provider under `target`. Distribute the provider separately. Keep it off the
ordinary launcher classpath. The managed copy lives in
`${user.home}/.nonprofitbookkeeping/plugins/sca-reports.bin`. It contains a
one-byte enabled flag and the original JAR. The application checks runtime
files against a SHA-256 index generated from the staged provider at build
time. It uses a verified in-memory snapshot, so replacing the file cannot
alter open reports. The manager supports the SCA provider only. Trusted
administrators can still use the explicit Maven launch option
`mvn -Pui "-DreportPlugin=/absolute/path/to/provider.jar" javafx:run`.
This executes classpath code directly, outside the managed verification path.

### Acceptance check

1. Launch without the provider. Verify that the five optional reports are
   absent in Report Library and Company Admin. Run Balance Sheet and Income
   Statement and check that both work without a Workbook layout control.
2. Install the provider in Administration → Plugins and restart. Preview both layouts, export a PDF and run
   WorkbookTables. Verify the schedule tabs and the separate XLSX sheets.
3. Save Workbook Summary as a company's default report. Disable the provider in Administration → Plugins, restart and check that Trial Balance opens for that company.

### Provider contract

For explicit launcher installations, Java ServiceLoader discovers `org.nonprofitbookkeeping.report.ReportPlugin`
once on the application classpath. The service descriptor and Workbook Summary
template ship only with the optional provider. Providers must be stateless.
The host owns company selection, queries, headings, preview and export.
Conflicting claims and attempts to replace a core report fail registration.
This first version supports the enumerated optional report slots and the two
statement layouts. Adding a new report ID still requires a host change.
Use `mvn clean verify` without the launch property to exercise the provider
regressions and both packaged classpaths.

## Typed catalog

`ReportDefinition` is the selectable report catalog. Every entry identifies:

- a stable report ID and display name;
- core-service or semantic-template execution;
- as-of-date or date-range behavior;
- whether a fund filter applies;
- whether a maximum-row parameter applies.
- whether the report accepts a stable-ID account, fixed-asset, or inventory filter.

A report must not appear in the catalog unless a real core service projection or semantic template exists. The UI must not expose selectable “Report not implemented” entries.

## Request and execution boundary

P16-S6 aligns the default Report Library date request with fiscal authority. When no explicit `DateRangeContext` range is supplied, the default start is the active company fiscal-year start and the default end/as-of is the end of the shell-selected accounting period, both from the same immutable `FiscalPeriodRange` used by budget comparison. P17-C9 extends that default authority through the life of an open Report Library panel: while those dates remain untouched defaults, a change to `ActivePeriodContext` recalculates the fiscal start/period end and regenerates the selected report. Editing either Report Library date explicitly detaches that open panel from later shell-period changes. A panel initialized from an explicit `DateRangeContext` range starts detached. This prevents a later shell-period change from overwriting a deliberate report-specific request.

`ReportRequest` remains the immutable validated parameter set shared by preview, export, and Journal drill-through. Preview and every export format consume the exact same request; export does not recalculate dates from the wall clock or silently substitute a newer shell period after the operator has edited report dates. It contains:

- the typed report definition;
- normalized start/end or as-of dates;
- an All Funds selection or a persisted fund ID/code/name;
- a bounded row limit where applicable.
- a typed `None`, `AccountSelection`, `FixedAssetSelection`, or `InventorySelection` domain filter. Account, asset/item, and control-account choices retain persisted IDs; status remains the domain enum.
- optional company heading and additional header lines for human-readable output.

`ReportExecutionService` executes that request through `FinancialReportService` or `WorkbookSemanticReportService` and returns one `ReportResult`. Export reuses the current result when its request still matches the controls; otherwise it executes the newly validated request once.

## Parameters

- Trial Balance, Fixed Asset Register, Inventory On Hand & Valuation, Accounts Receivable, Accounts Payable, Prepaid Expenses, Deferred Revenue, Other Assets, and Other Liabilities use an as-of date.
- Balance Sheet uses a comparative range: the beginning column is the day before the selected start and
  the ending column is the selected end date. Income Statement uses the same selected range.
- General Ledger Detail, Income Statement, Workbook Summary, WorkbookTables, Transactions List, Bank Account Activity, Checks and Transfers, Fund Transfers, Fixed Asset Depreciation History & Schedule, and Inventory Movement History use a date range.
- Fund filtering is available where the underlying report has a meaningful single-fund projection.
- General Ledger and semantic ledger-list reports expose a maximum row count from 1 through 5000.
- General Ledger Detail and Transactions List expose one active-company posting-account selector. The
  default is **All accounts**; choosing a specific active or inactive historical account retains its
  persisted ID and applies the same predicate to preview and export.
- Fund Transfers, Checks and Transfers, and WorkbookTables use all funds so their company-wide schedules stay comparable.
- The four asset/inventory reports expose optional control-account, asset/item, and current/as-of status filters. The UI choices are loaded from the active company only.

### Report headings

All Report Library reports show the active company name and the selected date
scope, with fund and other filters when applicable. In **Parameters**, enter a
**Company heading** to change the printed name for this session, or leave it
blank to use the active company's display name. Use **Header lines** for up to
four optional captions, such as the reporting organization or review status.
Choose **Preview Report** to open or refresh the preview window. Export uses the same validated
parameters. Company selection and authorization still determine the figures.

The header appears in the preview, PDF, text, and Excel output. WorkbookTables
applies it to each schedule. CSV retains its existing column headers and
machine-readable rows. The Accounting Packet uses its own dates and retains
the selected company's identity in its manifest. Report titles are generic.
The active company's data or a user-entered heading can include an
organization's name.

The format review covered the core statements and ledger reports, the workbook
summary and activity reports, banking and transfers, fixed assets and inventory,
property, supplemental open items, NMR, merchant receivables, functional
expenses, and the WorkbookTables schedules. The standard preview and PDF still
use each report's appropriate table or printable form. The common headings
identify the same company and date scope across them.

## Fixed-asset and inventory predicates

P16-S15 adds four specialized projections without introducing a reporting store. Their immutable request, semantic value table, preview, TEXT/CSV/PDF/XLSX export, and Journal drill-through context are shared.

### Supplemental open-item reports

P22-S5 adds six domain-named as-of reports: **Accounts Receivable**, **Accounts Payable**, **Prepaid Expenses**, **Deferred Revenue**, **Other Assets**, and **Other Liabilities**. They are not generic Schedules reports. All six use one `SupplementalOpenItemQueryService` and the same lifecycle projection consumed by Dashboard and Apply Existing Item. P23-S3 includes original allocations and derived inverse effects on their own transaction dates, preserving earlier balances after later corrections. Increases/reductions are net of their respective corrections; a reversal dated before its source is identified in the row explanation.

Each row exposes logical Item ID, opening transaction/date, human entry reference, counterparty, description/reference, total increases, total reductions/recognition, current open balance, applicable due/start/end dates, derived status, notes, and any reconciliation diagnostic. `OPEN`, `CLOSED`, `OVER_APPLIED`, `UNMATCHED_REDUCTION`, `INCONSISTENT`, and `UNMATCHED_LEGACY` are derived presentation states rather than mutable persisted workflow statuses. Legacy/unmatched rows remain visible but do not become authoritative Dashboard balances.

The report table keeps typed date/money values so JavaFX/PDF/XLSX formatting continues to use the active company's display contract. Text and CSV are generated from the same immutable `ReportRequest` and projection.

### Fixed Asset Register

An asset row qualifies when its `FixedAsset.company.code` is the active company, acquisition date is on or before the as-of date, and optional fund, fixed-asset account, asset ID, and status-as-of filters match. Status as of the report date is reconstructed from immutable Sale/Retirement lifecycle events and their dated canonical reversals. Recognized cost is acquisition cost while the asset is in service and zero after an unreversed final disposition. Accumulated depreciation is opening accumulated depreciation plus completed `FixedAssetDepreciationRun` amounts through the as-of date. Unreversed impairment events through that date are shown separately and included in recognized contra value. Book value is `max(recognized cost - accumulated depreciation - unreversed impairment, 0)`.

Displayed domain gross, contra, and net totals reconcile to natural-balance amounts on the qualifying source assets' fixed-asset and accumulated-depreciation control accounts through the same date. Reversal transactions net through their own canonical splits. Status filters and row limits may display fewer assets than those shared control accounts contain, so the exact displayed-domain-minus-ledger difference is retained. A fund-scoped control total excludes account opening balance because `Account.openingBalance` has no fund dimension; the excluded amount is labeled separately.

### Fixed Asset Depreciation History & Schedule

Completed depreciation rows select persisted runs whose run date is in the inclusive request range and retain their canonical transaction IDs. Impairment rows select immutable lifecycle events; a canonical reversal in the range appears as its own negative row even when the original impairment predates the range. One schedule-summary row per qualifying asset is calculated at the end date using the persisted straight-line basis, accumulated completed runs, unreversed impairment, and remaining depreciable amount. It states the next monthly amount and estimated remaining periods but creates no future transaction and claims no posted future date.

The reconciliation is the same end-date domain contra value and canonical accumulated-depreciation control-account balance used by the register. It is not the sum of the displayed range rows, because that would mix period activity with an as-of balance.

### Inventory On Hand & Valuation

An item qualifies when its `InventoryItem.company.code` is the active company, acquisition date is on or before the as-of date, and optional fund, inventory account, item ID, and current status filters match. Quantity and unit value come from the latest persisted `InventoryMovement` on or before the as-of date. If the first movement is later, the prior quantity is reconstructed exactly as `first resulting quantity - first quantity change`; an item with no movement uses its persisted item facts. Valuation is `quantity × unit value` at four decimal places.

Displayed domain value reconciles to natural-balance canonical activity plus account opening balance on the qualifying inventory control accounts through the as-of date. The report separately totals selected movements without a canonical transaction. Fund-scoped opening balance and all remaining differences stay explicit.

### Inventory Movement History

A movement row qualifies through its active-company-owned item, inclusive movement date range, and optional fund, inventory account, item ID, and current item-status filters. Signed domain value is `quantity change × persisted movement unit value`; receipt/upward adjustment is positive and issue/downward adjustment is negative. A populated transaction link displays the real canonical transaction ID. A null link is labeled **Nonfinancial / no canonical transaction** and is never replaced with a synthetic identifier.

Displayed domain movement net reconciles to canonical natural-balance split activity on the qualifying inventory control accounts within the same inclusive range. The report also shows the exact unlinked-movement net. Account activity without a matching displayed movement, nonfinancial history, filters, and row limits therefore remain visible as differences rather than being inferred away.

## Governed bank and fund-transfer predicates

P16-S13 preserves the legacy stable IDs and workbook template IDs so saved selections and donor traceability remain intact, but the visible names and results must state only what current authoritative facts can prove.

### Bank Account Activity (legacy ID `all-checks-transfers`)

The schema does not contain a durable check-number/type classification that can distinguish checks from every other bank-function account movement. The former **All Checks/Transfers** title is therefore retired. **Bank Account Activity** selects exactly:

- a persisted `TxnSplit` whose account has `AccountFunction.BANK`;
- a canonical `Txn` owned by the active company;
- a transaction date within the immutable request range, inclusive;
- the selected fund when a fund filter is present.

It returns the bank-function split itself, not every split in the transaction. Corrections and reversals appear only when their own canonical bank-function splits satisfy the same predicate. The displayed debit and credit totals are calculated only from the returned bank-function rows; a row limit therefore limits both the detail and its explicitly labeled displayed total. No memo, payee, reference string, or amount pattern is treated as proof that a movement was a check or transfer.

Cash presentation is independent of the banking function: Balance Sheet cash breakout uses `AccountType.ASSET` plus `AccountSubtype.CASH`. Therefore an `ASSET :: BANK :: !CASH` account remains bank-operational but is not included in the cash subtotal, while an `ASSET :: CASH` account such as petty cash is included without becoming statement/reconciliation eligible.

### Fund Transfers (legacy ID `fund-transfers`)

A row qualifies only when an explicit `FundTransfer` is `POSTED`, has a non-null canonical `postedTxn`, the transaction and both funds belong to the active company, and the transfer date is within the immutable request range, inclusive. Draft, void, ordinary multi-fund journal activity, and unlinked records are excluded.

Each selected transfer expands into two report legs: a negative source-fund effect and an equal positive destination-fund effect. Per-fund totals are the sum of those explicit legs and the all-funds net must be zero. The request row limit selects complete transfer records; both legs and their totals are then emitted so a transfer pair is never truncated into an unbalanced report.

Preview, TEXT, CSV, PDF, XLSX, and Journal drill-through retain the same `ReportRequest`. Export never reclassifies rows or widens company/date/fund scope.

## Formatting and exports

Visible core and semantic report previews use active-company date and money preferences through `CompanyUiFormat` and `FinancialReportDisplayFormat`.

Trial Balance, General Ledger Detail, Balance Sheet, and Income Statement do not display their TEXT
export as the production preview. Each core projection is also mapped directly to an immutable,
UI-neutral table model and rendered as a JavaFX `TableView` with workbook-style colored headers,
section rows, totals, status rows, named columns, wrapping text, and full-text tooltips. General Ledger
Detail exposes every projected field: date, transaction ID, account code/name, fund code/name, payee,
memo, debit, and credit. The model retains typed dates and money until the JavaFX formatting boundary;
the preview never reparses TEXT or CSV.

Balance Sheet and Income Statement add a company-metadata report header above the table. Parent
organization, legal entity, local company/group, currency, and fiscal-quarter context come from the
active `Company`; no organization or branch name is embedded in report code. The Balance Sheet is a
comparative beginning/ending/difference statement with dynamic cash-account breakout, Assets,
Liabilities, calculated Net Worth, period change, Net Income, and a visible reconciliation difference.

Statement categories come from active posting accounts in the active company's active chart, including
zero-activity accounts. Balance Sheet rows use the chart's asset, bank/cash, and liability accounts.
Income Statement income and flat expense rows use their account names. When expense posting accounts
are grandchildren in the chart hierarchy, their parent accounts become category rows and the repeated
posting-account names become dynamic allocation columns. Thus a chart may define three allocation
columns, more, fewer, or none; labels such as Administration, Activity, and Fundraising are data, not
report constants. The Income Statement retains Gross, Cost/Refunds, and Net/Total presentation plus
total-expense, Net Income, change-in-Net-Worth, and difference rows.

Each core preview table remains independently scrollable. Its columns are sortable, resizable, and
reorderable, and their order, width, and sort state are stored for the active company. **Preview Report**
opens a separate, resizable window while the list and parameters stay in Report Library.
Closing Report Library, signing out, or switching company or database closes the old preview.

The donor `SemanticReportFxRenderer` remains a visual reference for the white/blue workbook hierarchy.
Its static `GridPane` and alternate report workspace are not ported. The production correction uses the
existing Report Library plus `TableView` so column interaction, scrolling, tooltips, and company-owned
state follow the application-wide table contract.

CSV remains machine-readable and stable:

- dates remain ISO-8601;
- numeric values remain unadorned decimal strings;
- company currency symbols and grouping are not written into CSV numeric fields.

TEXT, CSV, PDF, and XLSX exports remain available. PDF consumes the same typed table presentation as the
JavaFX preview: core table models pass through directly, while semantic table/section templates are
converted without parsing their text export. Metadata headings, named columns, company-formatted dates
and money, wrapping text, borders, workbook colors, and section/total/status/note emphasis are
preserved. PDF selects a wider landscape page for broad tables. The XLSX adapter continues to consume
stable CSV.

The obsolete `BalanceStmt` and `IncomeStmt` semantic workbook entries and templates are not selectable;
the metadata-driven core Balance Sheet and Income Statement are the maintained financial statements.

## UI state

The Report Library catalog divider and parameter/preview divider are stored in company-owned UI state
under the `reportLibrary.` prefix. Per-report core table layout is stored through the shared company
table-state authority. The panel uses the global date range as its initial date source. When that source is the default `DateRange.ALL`, the open panel follows `ActivePeriodContext` until the operator edits either report date. Report-specific date controls form the actual request, and an explicit edit or explicit initial global range remains detached from later shell-period changes.

## Validation

Required automated coverage includes:

- catalog completeness and no placeholder entries;
- date/fund/row-limit request validation;
- default-following Report Library dates update from `ActivePeriodContext` through the company fiscal-range authority;
- operator-edited or explicitly supplied date ranges remain unchanged across later shell-period changes;
- selected-fund filtering against authoritative ledger data;
- All Accounts and stable-ID single-account filtering for General Ledger Detail and Transactions List;
- company-formatted visible text with stable raw CSV;
- source guardrails for typed catalog/request use and company-owned divider state.
- structured core-table coverage for every core report, complete General Ledger columns, workbook row
  styles, dynamic company table-state binding, and the horizontal parameter/preview divider.
- metadata-only statement headings, comparative Balance Sheet values, zero-activity chart categories,
  chart-hierarchy-derived expense allocation columns, and Net Income/change-in-Net-Worth reconciliation.
- fixed-asset lifecycle/as-of reconstruction, inventory historical quantity, company isolation, stable-ID filters, linked/unlinked identities, exact control-account differences, and semantic preview/CSV parity.

Desktop validation must confirm report selection, parameter visibility, fund loading, preview, all export formats, Journal drill-through context, split-pane resizing, and laptop-width behavior.

For Balance Sheet and Income Statement, desktop validation must also use a company whose metadata and
chart labels do not contain SCA sample names. Confirm the displayed parent organization, legal entity,
group, currency, fiscal quarter, statement rows, and expense allocation columns exactly follow that
company and chart. Change the selected period and confirm the Balance Sheet beginning/end/difference
columns and both statements' reconciliation rows update together.

## P23-S4 supplemental reconciliation and repair

All six supplemental reports expose control-account ledger balance, explained balance, gross unmatched amount and signed difference at the selected cutoff, followed by transaction/split gaps and existing item details. Gross unmatched sums absolute line deficiencies, so offsetting unallocated transactions cannot disguise incompleteness. Account opening balances without lifecycle linkage also remain unmatched. Canonical inverse splits inherit their original coverage only when ordered account/fund/amount correspondence is intact.

A report is COMPLETE only when control coverage reconciles and every item is authoritative and nonnegative. Otherwise it is NOT READY. This is supplemental readiness; the broader P27 close-readiness workflow is separate. CSV exports retain existing item columns and append reconciliation fields and ITEM/CONTROL/GAP record types. Text and table views show the same reconciliation. Item row limits do not truncate readiness evaluation or control/gap diagnostics.

Select a transaction gap and choose **Open Selected in Journal**, or double-click it, to open the canonical transaction by stable ID. Summary rows have no repair action. The table scrolls in both directions and has a draggable header/table divider. Repairs remain subject to Journal correction and closed-period rules. Opening balances require reviewed opening-balance conversion; the report does not fabricate transactions or item links.

## P26-S1 acquisition controls

Asset Register now exposes acquisition source, Journal transaction and full source debit/claimed/remaining controls from canonical splits and register costs. Existing Fixed Asset Register report remains the as-of domain/GL reconciliation authority; a newly acquired asset's cost and canonical debit tie exactly, while explicit register-only/legacy openings may retain explained differences. S1 does not change workbook/form mappings or invent an opening GL balance. See [S1](../P26-S1-asset-acquisitions.md).

## P26-S3 supplemental Fund/Event filters

Accounts Receivable, Accounts Payable, Prepaid Expenses, Deferred Revenue, Other Assets, and Other Liabilities accept the standard stable-ID Fund selector and Event selector. Item inclusion uses the authoritative opening/increase allocation's Fund/Event. Later settlement, recognition, reversal, or correction effects remain in the selected item's balance even if their own split dimensions differ.

Filtered TEXT, CSV, and table output retains the opening Fund/Event and states that control-account reconciliation remains company-wide. This avoids presenting a partial dimension as a complete ledger tie-out when opening and settlement dimensions differ. Row limits apply after the item filter; filters never change canonical lifecycle or accounting facts. See [P26-S3](../P26-S3-event-fund-budgeting.md).

P27-S4D3 contra-account correction: Balance Sheet signs follow the section’s accounting type: debit-positive Assets and credit-positive Liabilities/Equity. Opposite-normal-balance contra accounts reduce their section (for example accumulated depreciation reduces Assets). Trial Balance and General Ledger retain their existing natural debit/credit presentation. The [integrated portability gate](../P27-S4D3-integrated-portability.md) compares the same dated results before/after remapping and recovery.

## Exchequer workbook layouts

Select **Balance Sheet** or **Income Statement**, then enable **Workbook
layout**. The option changes the preview and PDF export. TEXT, CSV, and XLSX
continue to use the standard financial report output. The printed statements
use Letter pages, normally portrait, with distinct tables for their sections.
An Income Statement with additional expense allocation columns uses landscape.
PDF tables repeat section and column headings across page breaks. Printed
statements include optional blank sign-off lines.

The Balance form uses the selected range for its beginning, ending, and change
columns. It shows the existing cash-classified accounts, Assets, Liabilities,
Net Worth, and the cross-statement check. The Income form shows Gross, Cost /
Refunds, Net, expense allocation columns from the chart, and the same
cross-statement difference. The amounts come from the core report model.
Workbook-only classifications, including interest-bearing cash and inventory
cost detail, require source data and are outside this layout slice.

**Checks and Transfers** is a separate report. Select an inclusive reporting
range and optionally a bank ledger account. **Outstanding at the report date**
can contain prior-period payments. **Checks written and transfers sent during
the reporting period** can contain payments that also appear in Outstanding.
Both sections display their own total. The sent total excludes payments
reversed through the cutoff. If an issue date is absent, the Journal date is
shown. A payment can qualify when its outgoing bank allocations carry a
structured CHECK or EFT method and a reference. Allocations with the same
transaction, bank account, method, reference, and issue date roll up to one
instrument. Incomplete classification or inconsistent clearing appears under
review and is excluded from the totals. The report uses stored dated clearing
facts and dated reversals, with the report end date as cutoff. The Bank Account
Activity report remains available for a broader view of bank ledger movement.

### WorkbookTables schedules

Choose **WorkbookTables** in Report Library, set the start and end dates, then
choose **Preview Report**. The **Schedules** tab lists each form and its source. The forms
that sit side by side in the original worksheet appear in separate preview tabs.
PDF starts each schedule on a fresh landscape Letter page and repeats table
headers on continuations. XLSX gives each schedule a named worksheet with
dates and amounts in typed cells. CSV uses one row per populated field, with
the schedule, source basis, and row number identifying that field. Export
includes all schedules regardless of the preview tab.

The report covers all funds in the selected company. Receivables, prepayments,
other assets, deferred revenue, payables, and other liabilities use the
end-date supplemental projections, with open amounts, ledger controls and
unmatched allocations. Inventory and fixed assets show end-date valuations.
Depreciation, inventory movements, property custody, NMR movements, and
transfers between funds use the reporting range. Data capacity limits in the
underlying supporting reports are called out at the affected schedule.

Income Detail and Expense Detail use the active posting accounts, with posted
amounts, account subtotals and recorded budget category, fund, event, and
Journal split references. The Schedules tab identifies remaining workbook
classifications. These include itemized gross receipts, refunds and transaction
fees, cost of sales, recipient FEIN detail and internal/external branch
transfers. In-company fund transfers have their own schedule. Report activity
and controls come from the existing accounting projections.

For desktop acceptance, run WorkbookTables at laptop width, use the tab
overflow control to open the last schedule, and scroll a wide schedule in
both directions. Compare an income subtotal against Income Statement for the
same company and dates, and a supplemental control against its individual
Report Library entry. Open the PDF and XLSX and confirm the same forms and
scope appear on separate pages and worksheets.
