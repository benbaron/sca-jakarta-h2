# Dashboard Workspace

## Purpose

The production dashboard is a read-only operational overview for an SCA nonprofit bookkeeping database. Its visual specification is the approved dashboard reference drawing. Numbered callouts and explanatory annotations in that drawing are not application controls and are intentionally omitted.

## Architecture

The dashboard is separated into three layers:

- `DashboardHomePanel` builds the active JavaFX dashboard and binds a completed projection.
- `DashboardQueryService` defines the read-only query boundary.
- `JpaDashboardQueryService` obtains authoritative values from H2 inside one explicit read transaction. Every financial projection is scoped by the active persisted `Company`; the company code is never used merely as display metadata while ledger queries remain global.

The JavaFX panel contains no SQL. Accounting derivation remains in the service layer rather than in cell factories or click handlers.

## Visual structure

The workspace contains:

1. Cash Balances.
2. Year-to-date surplus or deficit with a monthly trend.
3. Budget Performance.
4. Open Items with counts and monetary totals.
5. Recent Transactions.
6. Bank Reconciliation Status.
7. Budget vs Actual.
8. Quick Links.
9. First-month checklist.

The left navigation uses vector icons and a blue selected state. The right Inspector is removed under P29-S2. Green, amber, red, blue, and neutral gray cues communicate status without relying on color alone; text labels and icons remain present.

All production icons are dependency-free JavaFX `SVGPath` graphics created by `UiIcons`. No external font or image resource is required.

## Dashboard navigation contract

Dashboard links are genuine navigation actions rather than decorative or self-targeting controls:

- the Recent Transactions footer is labeled **View Journal** and opens the canonical `JOURNAL_PANE` destination;
- **New Transaction** and **Enter Journal Entry** enter the existing unified Journal workflow. Retired `LEDGER_REGISTER` / `TXN_EDITOR` identifiers may still carry compatibility intent internally, but Dashboard-visible text must not advertise separate Ledger Register or Transaction Editor workspaces;
- **Import SCLX File** opens the governed Import Preview workflow. SCLX is a portable JSON business-data document whose filename/extension is only a hint, so Dashboard copy must not describe SCLX as a workbook-only operation;
- **Reconcile Bank Account** opens Bank Reconciliation, and the Budget vs Actual footer opens the corresponding production view;
- the Quick Links card has no **All Quick Links** footer because Dashboard is already the complete quick-link surface and an enabled link back to the current Dashboard would not perform a genuine operation.

These navigation controls do not write accounting data. Their destination panels remain responsible for any governed mutation or import acceptance.

## Workspace chrome

The application chrome follows the compact white-and-blue reference design:

- Segoe UI is requested on Windows, with the JavaFX platform fallback used elsewhere.
- Menus and toolbars use white surfaces, subtle gray separators, and flat controls.
- Navigation and the tabbed work area are the only shell `SplitPane` children.
- Each work pane has overflow access instead of forcing other shell regions outside the window.
- Initial dividers use compact pixel-oriented sidebar targets rather than fixed 20/80 percentages.
- Dividers remain visible and draggable after startup. Safe user-adjusted positions are remembered in the existing app-state file; unsafe remembered positions that would clip sidebars or crowd the center fall back to responsive defaults.
- The native operating-system title bar retains the user's Windows accent color.

`WorkspaceWindowSizingPolicy` limits startup to a laptop-friendly size inside the primary screen's visual bounds. A normal desktop opens at no more than 1180 by 760 logical pixels; smaller screens use 90 percent of their usable width and height. The window is centered and its minimum dimensions are also capped to the available screen.

## Responsive behavior

P29-S2 groups the eight cards into four named work panes: Overview, Budget, Open items / Reconciliation, and Recent transactions / Links. Each shows two cards separated by a draggable divider. Every pane has horizontal and vertical overflow access; each table retains independent scrolling. The navigation is resizable/collapsible and never overlays the work area. Historical grid geometry helpers remain compatibility references rather than the production Dashboard composition.

P29-C13 adds a **First month** work pane with one scrollable checklist. The
Cash Balances card in Overview shows its progress and links to the pane while
milestones remain. The existing Overview remains the initial view, and the
four paired views retain their controls and dividers.

## First-month milestones

The company projection checks the selected company’s saved records across its
history. It reloads on return to Dashboard. The checklist shows completion for
an active selected chart, at least two active posting accounts on that chart,
an active Fund, an entered Journal transaction, a configured active bank
account with owned bank and ledger links, and a finalized reconciliation for
one such account.

Saved nonzero ledger or configured bank opening balances and an existing
opening-balance sign-off make the opening review step applicable. The saved
Company Setup sign-off marks that step complete. **Run first reports** opens
Report Library below the saved milestone count. Report runs are transient.

## Active-period and company scope

The shared active-period value selected in Period Close is the selected accounting-period **start**. Dashboard projects through that selected period's calculated end, using the same company fiscal-year start month/day authority as Budget and Event Accounting. All canonical transaction, fund-class, bank, budget, recent-transaction, running-balance, and monthly-result queries require the active `Txn.company`; another company in the same H2 database must not affect any Dashboard amount or row.

The period state in Cash Balances is derived from the company fiscal range plus authoritative `period_close_range` facts. A selected period is `CLOSED` when the union of current closed ranges covers every day (including adjacent ranges), `PARTIALLY_CLOSED` when only part overlaps, and `OPEN` otherwise. When Period Close is enabled, the status links to the matching close-range history. Otherwise the status is plain text. Dashboard refreshes on return.

## Derived transaction columns

### Balance

For the displayed transaction window, the service derives an aggregate running balance across posted bank-function accounts. Ordering is stable by transaction date and transaction database ID. The service first calculates the posted bank balance immediately before the oldest displayed transaction, then applies each displayed transaction's posted bank delta in chronological order.

When no bank account exists, the balance cannot be established reliably, or the displayed transaction is not posted, the cell is blank.

**Book Cash** is a financial-statement measure, not a banking-operation measure: it sums posted `ASSET` accounts classified with subtype `CASH`. A bank-function account with a non-CASH subtype is excluded from Book Cash but still participates in banking/reconciliation.

**Reconciled Cash** is derived from current canonical cleared-state authority: non-bank cash is included at book value, while `BANK + CASH` splits contribute only when reconciliation-owned `TxnSplit.bankCleared` is true. **Unreconciled Difference** is signed `Book Cash - Reconciled Cash`, so it represents the remaining uncleared bank-cash delta without consulting legacy reconciliation-run snapshots.

### Affects Bank

The indicator is shown only when the transaction is posted and at least one line references an account whose operational function is `BANK`. Otherwise the cell is blank.

### Affects Budget

The indicator is shown only when the transaction is posted and at least one income or expense line references a budget category. Otherwise the cell is blank.

Reversed and other non-posted history remains visible but does not claim current balance, bank, or budget effects.

## Fund-class balances

The inspector's unrestricted, restricted, and designated values represent net assets by fund classification. The query includes posted equity, income, and expense lines and converts their debit-positive storage signs into net-asset effects. It does not sum every line in a balanced transaction, which would incorrectly collapse ordinary same-fund activity to zero.

## Reconciliation and open-item authority

The reconciliation-status card reads `bank_reconciliation_session` joined to the company-owned configured bank account and shows the current session status and difference amount. It does not read legacy `reconciliation_run` rows.

The old `open_item_snapshot` table is compatibility data and is not a current Dashboard authority. P22-S5 restores Open Items from `txn_supplemental_line` lifecycle allocations through the same `SupplementalOpenItemQueryService` used by Report Library. The card shows the six authoritative domains—Receivables, Payables, Prepaid Expenses, Deferred Revenue, Other Assets, and Other Liabilities. For the selected period end, the Dashboard counts authoritative items with a positive open balance and sums only those positive balances by supplemental kind. Closed items remain authoritative but contribute zero count/amount; over-applied or inconsistent diagnostic rows are visible in the corresponding reports and are not silently folded into Dashboard totals. `REVERSED` and future transactions contribute nothing. When a company has no lifecycle-aware authoritative item rows, the card remains explicitly unavailable; retained `open_item_snapshot` rows do not make it available.

## Budget values

P04 supplies authoritative budget-target amounts through active `budget_plan` and `budget_line` rows. Dashboard Budget Performance and YTD Budget vs Actual projections read the selected active normalized budget version and canonical ledger actuals through `DashboardQueryService`; when no active budget version exists, the dashboard shows the documented neutral no-budget state rather than inventing values.

## Data and safety rules

- All money uses `BigDecimal`.
- Posted balances use stable database IDs, active-company ownership, and posted transaction status.
- The dashboard never inserts, updates, deletes, posts, reverses, or migrates accounting records.
- Database startup and recovery behavior remains in the production workspace shell.
- A failed database selection still leads to the recovery dashboard, where a database can be retried, selected, or created.

## Validation

Material changes require:

- repository tests for dashboard projections and accounting derivations;
- navigation-compliance tests that reject retired Dashboard-visible workspace terminology and self-targeting enabled links;
- responsive layout, shell allocation, and startup-window geometry tests;
- `mvn clean verify` through GitHub Actions;
- a desktop JavaFX visual check at wide, medium, and narrow sizes, including 100%, 125%, and 150% display scaling.
