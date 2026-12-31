# Panel and function guide

This is the Markdown source for panel-level operating instructions. For task-based procedures, use the [Word user manual](../user-manual.docx), the authoritative manual for direct editing and review. Each function
has its own heading so it can be gathered into a manual. Screens show controls,
current results and validation; hover over a control for a short local hint.

## Getting started

Choose **File → Database → Select Database File…** or **Create New Database…**.
Choose an active company and an assigned account at sign-in. Use **Company
Setup** to create or clone a company, or **Manage Companies** to change company
status or review deletion as an Administrator. Open **Administration → Company
Admin** after login to edit the signed-in company’s profile and reporting
defaults. Leave Password blank for an account without a password.

Open destinations through the left navigation or Destinations menu. Journal is
the transaction entry and review workspace. Banking contains Accounts, Bank journal
and Reconcile; the older Bank Reconciliation and Bank Transactions routes open this same workspace. Preview supported imports before accepting them.
File/toolbar Save applies to the active function; explicit action buttons identify
operations with a different scope. A disabled command may require a selection,
a valid preview, or a permission available to another role.

Hover over a control to read its help. Where an information button appears,
select it by mouse, touch or keyboard to show that same explanation. For
supported tables, right-click a populated row or use the keyboard context-menu
command. You can also select a row and open **Row actions** or **Open Source
Record**. Row actions open or copy information about that record. Use the
visible workflow commands to post, match, close or delete records.

In workspaces with two resizable work areas, read the context tabs above the
divider. In Recognition Assistant, Asset Register, Depreciation Runs, Inventory
and Property Custody, changing context keeps the shared area visible and retains
your selections and drafts. Read red error messages before retrying an action.
Yellow warnings identify conditions that need attention. Open **Help** for
step-by-step operating directions, or **User manual (Word)** for full procedures.

## Dashboard

Review the selected company's cash, open items, budget comparison and recent
transactions. Use the named views and links to open the owning workspace. Empty
or unavailable figures describe the current records; they are not sample values.

Open **First month** to see which setup and bookkeeping milestones your
company has completed. While work remains, **Overview** also links to the
checklist. Choose a step to open its workspace, save your work there, then
return to Dashboard to see the updated status. If the company has saved
opening balances or an opening-balance sign-off, the checklist includes
**Review opening balances**. **Run first reports** opens Report Library.

## Journal: register and entry

Search by dates, memo, payee, check/reference, bank, Fund or Event. When Fund and
Event filters are both supplied, the same entry line must match both. Each result
is a complete transaction; its totals include all lines, not just matching lines.
Double-click a transaction or choose **Edit Selected** to open **Entry**.

Select **Journal** in navigation to open or focus its resizable window. Enter the
date and memo in **Entry**, then select **Entry Lines** to add, duplicate, or
remove accounting lines. Enter at least two meaningful lines with balanced debits
and credits. Check the totals and validation in Entry. **Save Entry** is available
on every tab and saves Entry, Entry Lines, Additional Details, and Supplemental
Details together.

## Checkbook Ledger

Open **Checkbook Ledger** from Accounting navigation, select a bank account, and
choose the date range. Each account has its own register. An entry appears when
one of its debit or credit lines uses the selected bank account. The payee can be
a vendor, donor, or other counterparty. **Running balance** comes before **Net amount**.
The opening balance includes the account's ledger opening and activity before From.
The ending balance includes all activity through To. Search by payee, memo, or
check or transfer number to narrow the rows while keeping those balances.

**Cleared** is the clearing date from reconciliation. A blank means the bank
activity has yet to clear in full. **Statement date** is a separate field.
Double-click a row or press Enter to view its saved entry in Journal. To edit,
right-click and select **Edit Journal Entry**. The same commands are available
from **Row actions**.

## Journal: Fund and Event assignments

Select one or more entry lines, search for a Fund or Event by name/code, and use
the corresponding Apply action. Only selected lines change. Fund and Event are
independent; Clear Event preserves Fund. Maintenance and refresh actions retain
the current draft. Fund, Event/Activity and Budget are separate classifications.

## Journal: payment and additional details

Additional Details holds transaction identity, status, Payee and header bank
context. Enter payment method, Check / Reference and issue/delivery dates on each
individual bank line. Check numbers must be unique within the issuing account,
including retained reversed checks. Cleared state is maintained by reconciliation.

## Journal: supplemental details

Check Receivable, Payable, Prepaid Expense, Deferred Revenue, Other Asset or Other
Liability to enable that type's editor. **Add Open Item Detail** creates a draft
row. **Apply Existing Item** links an existing open item. **Remove Detail** removes
the selected draft detail; the owning transaction's Save/correction operation
applies the change. Every supplemental tab saves with the full entry.

Each detail has a stable Item ID, an Increase/Decrease effect, and a **1-based
Ledger Line**: 1 means the first entry line. Existing item links survive SCLX
transfer. An empty table is ready for a new detail when its type is checked.

## Journal: merchant receivables

Merchant role is optional. Receipt or settlement requires Merchant and Event on
the receivable's linked entry line. Enter comma-separated, 1-based payout, fee and
evidenced NMR line numbers. Linked lines must share the Merchant, Fund and Event;
each whole line can be claimed once.

Observed withholding is a dated, nonfinancial fact and requires evidence. Blank
means unknown; zero is an explicit observation. Withholding alone never settles
the receivable or an NMR liability. Save Entry saves these facts with the entry.

## Journal: NMR item designation

In Other Liabilities, choose **NMR recipient** to designate an NMR item explicitly.
The linked line needs an Event and an eligible credit-normal liability account.
Keep recipient, account, Fund and Event consistent across the item's allocations;
use separate items for different dimensions. Blank recipient means unclassified.
An entry line's NMR checkbox does not designate an open item.

Choose the movement explicitly. Merchant discharge requires Merchant on the
linked line and NMR evidence; observed withholding alone is not a discharge.

## Payees / Counterparties and Merchants

Create or edit company-owned names and contact/merchant details. Journal refreshes
choices without discarding its draft when you return. These records are retained
for transaction, import and audit history. Clear Active and Save to retire one;
existing references remain valid while new choices omit inactive records.

## Merchant Settlement Assistant

Select one existing merchant receivable. Enter the actual payout, fee and optional
evidenced NMR discharge, then Preview. Save Settlement accepts the unchanged,
ready preview as one Journal transaction. Bank clearing stays in reconciliation;
chargebacks and refunds use Journal correction.

## Event Accounting

Select the Event/Activity and date range. Review the explicitly event-tagged
Journal splits and double-click a row to open its transaction. This is a read-only
view. Related bank rows come from the same transactions; they are context, not
an assertion that the bank line itself was allocated to the Event. Bank inflow
and outflow use configured bank-account lines.

## Banking and configured bank accounts

Open Banking and use its shared bank/account selector. **Accounts** displays the complete ledger/chart identity, Active status and this account's reconciliation status. Save account details updates its nickname, masked number and active state. Bank / account settings opens full bank/link maintenance. Deactivate records to retain history.

**Bank journal** shows the bank-account portion of canonical Journal entries. Save banking reference edits an eligible instrument without changing amounts or Fund splits. Cleared flag/date are read-only here and updated by Reconcile. Transfers clear separately per bank account. Open complete journal entry for permitted ledger correction or deletion.

Each Banking work pane has at most two visible panes. The shared account selector stays compact. Accounts and Bank journal retain one table/detail divider. Reconcile separates the full-height **Statement setup** form from **Match entries**, whose only divider separates the two tables. Change views without losing the current account, selected records or unsaved setup/reference values.

To enter a bank statement manually, open **Reconcile → Statement setup**, enter its ending date and balance, and click **Start reconciliation**. For a first reconciliation, review and confirm the beginning date and balance. Use **Enter statement manually** to reveal the inline bank-date, reference, description and amount fields. Deposits are positive and withdrawals are negative. Click **Save statement entry** for each bank transaction, or **Cancel entry** to discard the current draft. Global Save targets the entry while its inline editor is active. Failed input remains available for correction, and switching accounts or reconciliations preserves separate unfinished entries. Open **Match entries** to select and match the corresponding journal records.

## Bank Transactions

The former destination now routes into Banking. Statement review and export remain under **Reconcile → Statement setup → Statements / export…**, scoped to the selected account. Export date defaults remain editable. Imported bank dates are source facts. Explicit reviewed acceptance creates a balanced canonical Journal entry; import alone does not post.

## Bank Reconciliation: setup and statement

The former destination now opens **Banking → Reconcile**. Select the intended configured account, then open **Statement setup** and select a saved reconciliation or **New statement**. From the empty matching view, **Open Statement setup** takes you to that form. Import OFX/QFX, mapped CSV or normalized CSV before or after starting the session. Review the imported dates and ending balance or enter them manually, then click **Start reconciliation** for a new session. The first reconciliation requires an explicit opening date and amount and confirmation of the starting journal position and outstanding items. Later statements inherit that account's preceding completed closing statement. Beginning book balance is displayed separately and derives only from Journal.

## Bank Reconciliation: matching and continuation

Open **Reconcile → Match entries** to see the statement and bank-journal tables side by side. Match equal-amount items with **Match and clear**. Fund allocations of one instrument match together. Actual bank clearing dates may differ from journal dates. **Unmatch** restores the previous clearing facts. Outstanding ledger items carry to later statements. **Save progress** preserves unfinished work. Read the status above **Complete reconciliation** for the next step, such as confirming the opening, matching remaining statement entries or resolving an ending balance difference. Completed history stays read-only. You can remove an erroneous unlinked manual statement entry and retain its source and audit history. Use Journal for ledger corrections.

Open **Checks / exceptions…** within Reconcile → Statement setup for the check workflow below. Its review/correction date remains separately editable and is never advanced by a period change.

## Bank Reconciliation: check review, Void and Reissue

Choose an issued-on/before cutoff to find older checks. Age alone never cancels
a check, removes an obligation or changes accounting. Save Review changes only
delivery/evidence facts. References identify external evidence; they are not
attachments and are not independently verified.

Void requires a cancellation reason and reverses the whole selected transaction.
Reissue reverses the check transaction and creates a linked replacement with the
same allocation, avoiding a second expense. Retained correction history cannot
be edited or deleted. Cleared-state changes belong to Match; resolve other bank
errors or differences through the owning bank or Journal workflow.

## Budget Editor and Budget Categories

Choose an explicit draft version, Fund/Event scope and category, edit the amount,
then Save. Create Revision copies the selected active version for editing;
activation affects only the selected draft. A replacement activation archives
the previous active version. Archive Draft retires an abandoned draft. Versions
are retained and archived versions are read-only.

Budget Categories are company-owned classifications used by Budget, Journal,
Inventory and Event cost reporting. Clear Active and Save to retire a category;
its budget, transaction and import references remain intact.

## Budget vs Actual

Compare actual activity through the active accounting period with the active
budget version. Choose Fund and Event filters and Run. General / no event shows
untagged activity separately; scoped results avoid double counting.

## Recognition Assistant

Run through initially uses accounting period end; edit it independently. Service
start/end remain explicit item facts. Changing the active period preserves this draft.

Choose a prepaid or deferred open item and Preview its straight-line installments.
The preview does not create an entry. **Save Selected Recognition** accepts the
selected ready proposal as a Journal transaction. File/toolbar Save has the same
scope. Correct saved recognition through Journal.

## Asset Register and Depreciation Runs

Choosing New bank purchase proposes the active period start only for a new,
untouched acquisition-date draft. Historical/opening dates and manual edits are
retained. Sale/retirement/impairment and reversal dialogs propose the period start.
Review the actual date before accepting accounting.

Choose an acquisition route. Save Asset/File Save saves the register record and
acquisition together. For payable invoices, checks or more complex allocations,
enter Journal first and Link existing entry. Opening / register only creates no
accounting entry; existing links are not guessed.

Assets are retained rather than deleted. Deactivate temporarily stops
depreciation and financial lifecycle actions; Reactivate resumes them. Use Sale
or Retirement for disposal. A disposed asset remains in history until that
lifecycle event is reversed. Depreciation Runs previews and accepts eligible
depreciation through the existing asset workflow.

## Inventory

New movement dates propose accounting period start. Item acquisition dates remain
factual; existing movement and item drafts retain their dates when periods change.

Maintain item identity and review Movement History. Inventory items are retained;
use the appropriate movements to reach zero quantity before deactivation or
disposal. Disposed items remain terminal history.

For financial movements, Event and Budget classify the offset line; both lines
retain the item's Fund. Select an Event or explicitly confirm Non-event. Budget
is independent and optional. Zero-value nonfinancial movements cannot carry
accounting tags. Review the preview before committing or reversing a movement.

## Property Custody

New factual custody events propose today, independently of the accounting period.

Record guardianship, confirmations, loans, returns, transfers and removals.
Custody events do not create accounting entries. A removal must reference the
existing asset lifecycle event or reducing inventory movement that recorded the
accounting treatment. Saved history is retained; Correct Selected records a
replacement rather than rewriting the original event.

## Import and Chart of Accounts interchange

Use **Choose File** for Exchequer CSV, COA CSV, or SCLX. Use **Bank Statements**
for OFX/QFX, mapped CSV, or normalized bank CSV. After previewing, inspect
**Results** and use **Messages** for validation details. Complete the relevant
confirmations and commit from **Approvals and Import**. Previewing leaves the
saved records untouched.

Chart of Accounts JSON is separate from SCLX and whole-database backup. For
MAP_CODES, supply one explicit `sourceCode=targetCode` line for every source code.
Review the target chart and accepted/rejected rows before saving the import.

## Review Opening Balances

Open the last page of **Company Setup** after carrying forward balances and
outstanding items. Start Company Setup from the sign-in screen with a Manager
or Administrator account. For an existing company, open **Administration →
Review Opening Balances** or follow the checklist link on Dashboard. Choose
the cutover date and preview the combined checks.

Each **Check** button opens **Opening Balance Checks** in the owning workspace
at the same date. Use that workspace's editor to address a discrepancy, then
choose **Return to Wizard** to refresh the combined review. Review the refreshed
checks and choose **Save Opening Balance Sign-off** to record the one-time
audit fact. Choose **Finish** to skip sign-off for a company with empty books.

## Period Close: readiness and review evidence

Select an accounting month and choose **Set Active Period** to set shared defaults
for transaction entry, depreciation, Dashboard and following report ranges. The
local date range shows the applied period and its Open / Partially closed / Closed
state. Adjacent closed ranges may cover the whole period. Existing drafts and custom date ranges
are retained. **Use Active Period** separately copies that range into the close
dates. Neither selection action closes or reopens a range.

Preview Readiness to inspect automated findings and open their correction screens.
These findings do not independently verify external evidence or authorize closing.
The sibling tabs **Review Evidence**, **Draft References** and **Recorded Reviews**
share one review draft. Preview the selected dates in Review Evidence, enter
external references, warning reasons and factual self-attestation in Draft
References, then return to Review Evidence to Save Review (or use shared Save
from an evidence tab). Recorded Reviews shows immutable history and retained
details. Switching tabs retains the draft. The top controls have their own
horizontal/vertical scrolling and wrapped status text. Saved reviews cannot be edited or
deleted; start a new review to correct them. Blockers remain blockers.

Save Closed Range requires a current matching review, zero blockers and reasons
for every warning. The close operation rechecks the accounting content before
saving. A reopened range needs a new review before closing again.

Reopen Selected acts on the selected stored range. Commands are unavailable while
a close or reopen is running; rejected inputs remain for correction. The result
refreshes current range/history/coverage. Dashboard's Cash Balances period link
shows the same state and opens matching ranges. Journal closed-date errors offer
View Closed Range, which selects the exact blocking range without discarding the
entry draft. Navigation never reopens a range or retries the accounting operation.

## Audit History

Review factual change history and the selected event's details. Retained history
is read-only. Use the owning business function for corrections.

## Report Library

Select a report and set its parameters. **Preview Report** opens a separate
resizable window. Explicit report dates may differ from the accounting period
selected in Period Close. Changing parameters clears the previous preview.
Choose **Preview Report** again to review the new results.
Export uses the current parameters and chosen format and requires export permission.
Accounting packet export uses its own start/end dates
and includes all funds/events, with exceptions reported in its manifest.

## Workspace SCLX import

Choose **Import SCLX** to open **SCLX Import Review** in the same workspace.
Review the proposed records and messages, then choose **Import reviewed records**
or **Cancel review** to return to the editor. [Exchange formats and samples](../data-exchange/json-file-formats.md)

## Chart of Accounts and Funds

Accounts and funds retain stable identity when their code or name changes.
Deactivate referenced records instead of deleting their history; only unused
funds can be physically deleted. Before deactivating a parent Fund, deactivate
or reparent its active children. Reactivate parents before their children.

## Fund Transfers

Allocate between unrestricted or designated funds in the same company. This
changes fund allocations, not bank balances. History shows the latest 500
transfers. Saved transfers cannot be edited or deleted: Reverse Selected, then
enter a corrected transfer. SCLX preserves transfer history and ledger links;
keep a whole-database backup for complete recovery.

## Events / Activities

Choose New Event, enter a distinct code and name, and Save. Search by name or code.
Annual events may share a name but require different codes. Select a row and Edit
to rename it without changing existing Journal links. Clear Active and Save to
deactivate; select Active and Save to reactivate. Inactive events remain in history
and are omitted from new choices. Delete Unused requires no Journal or durable
interchange references; otherwise deactivate the event.

## Sign-in: Manage Companies

Choose an active company and an **ADMIN** account at sign-in, supply its
password if configured, and select **Manage Companies**. Select a different
company in the list. **Deactivate Company** keeps its records and removes it
from sign-in and workspace choices. **Reactivate Company** restores those
choices. Companies remain visible in Manage Companies when inactive.

Use **Delete Company…** to review permanent removal. For a company with chart
setup, choose **Deactivate Company** first if it is still active. Review the
company name and the counts of charts, account definitions and import mappings
before confirming. The audit trail is retained. Journal entries, bank and period
history, other saved business records and external references appear as blockers
above the list. To manage the company you used for this sign-in, choose
**Return to Sign In** and authenticate through another active company.

## Administration: company profiles, charts and reporting defaults

Edit the signed-in company’s profile and informational EIN in **Company
Admin**. Choose **Save** to apply profile edits or **Discard Changes** to
restore the saved values. Use the workspace **Company** selector to change
which company’s settings you are editing. Maintain bank accounts in Banking.

The active Chart of Accounts controls new account maintenance and chart-targeted
imports. Selecting a draft chart promotes it to active. Existing charts, accounts,
transactions and references remain with their original chart.

Reporting defaults apply when a new Report Library opens. Dates, Fund, row limit,
account, asset and inventory filters remain controlled by the active period or
operator. Choice changes save immediately; Save Reporting Defaults saves the
displayed choices. File Save saves the company profile.

## Administration: Preferences and database transfer

Apply/Save presentation preferences for the active company. Change the connected
database using File → Database so the selected target is validated before it
becomes active.

Legacy stored privilege and default-reopen-scope values are compatibility data,
not preference controls. Authorization comes from the signed-in account's company
role assignments. Reopening uses the selected close range and its actual policy.

Backup Database creates a supported live backup. Restore Database Copy creates
and validates a new copy; it does not overwrite or automatically replace the
active database. Use Switch to Validated Copy when ready.

## Administration: company ownership diagnostics

Review missing or conflicting company ownership before assigning a record.
The active company receiving an import is the target for a directly ownerless
record. No accounting reference changes automatically. Supply an audit note and
assign only the selected record. Stale, already-owned or conflicting records are
rejected without a partial assignment.

## Administration: users, roles and authentication

Users, roles and assignments retain history. End or revoke active non-reserved
assignments before deactivating a user. Reserved accounts retain their fixed
username and active state. ADMIN, MANAGER, ACCOUNTANT and VIEWER are fixed security
roles and cannot be renamed or deactivated.

Assignments apply to the active company and determine the user's effective roles.
ADMIN's assignment is permanent. Other assignment changes retain dated history;
ending/revocation dates cannot be in the future. Account passwords belong to users,
not roles. Only ADMIN sets, replaces or clears them. Save Password updates the
selected account; File → Save Timeout saves only the inactivity timeout.

## Administration: NMR Policies

Record dated source-policy terms and explicit rates/currencies. Saving does not
verify external approval, calculate NMR or create accounting entries. Blank rate
never means zero. Retained versions cannot be edited or deleted. End a version
with a reason, then add a non-overlapping successor. Rule descriptions are recorded
evidence rather than executable calculations. Whole-database backup preserves
these records; SCLX carries saved versions, with company-administration permission
required on import.

## Diagnostics and database recovery

Review the current diagnostic or startup failure. Retry/Repair Current Database,
Select Existing Database or Create New Database as appropriate. A failed or
cancelled recovery leaves the prior active workspace available. The displayed
database path and actual error remain visible for diagnosis.

## Help and keyboard shortcuts

Help displays the currently installed shortcuts and links to this guide and
project documentation. Copy/Paste use the standard shortcuts of the focused
text control. Hover hints supplement field labels; validation and current status
stay visible without hovering.

## Reading closeout facts and scrolling narrow panes

Event Accounting shows current Journal linkage, bank clearing, activity lifecycle
and scope statuses. **Closeout review facts** expands their full read-only details;
an Attention status stays visible while details are collapsed. These facts do not
close an event or authorize an accounting-period close.

Narrow tables expose their own horizontal bar, including empty tables. Settlement
Draft and the Banking editors use one local form scroll owner with horizontal
access to fields. Enlarge a pane or scroll to reach the last column/field; labels
and action captions wrap where space is limited.

## Import Exchequer CSV

Open Import -> Import Exchequer CSV and choose the worksheet CSV. Proposed Entries contains the records to save; Original Source and Diagnostics retains source facts. Exact unique matches to active saved Account/Fund/Budget/Merchant/Payee records are selected automatically. Other source labels appear grey inside their normal combo fields and line-table columns. Select a saved record, or explicitly Clear a supplied optional suggestion. Grey labels do not have saved IDs. Event and expense purpose remain independent explicit choices.

Edit Selected opens the whole record. Apply Entry Changes validates and accepts it immediately into the proposed batch; Cancel Entry Changes restores its last applied fields and lines. Contextual File/toolbar Save on Edit Entry performs Apply. Unapplied edits survive navigation and refresh but block commit until applied or cancelled. Proposed Entries has Ready (normal), Needs attention/Unapplied edits (grey), and valid Updated (bold) rows. Refresh Review reloads choices, preserves accepted IDs/clearing and removes the recent-update marker; it is not another acceptance. Stale or wrong-chart choices become unresolved.

Apply Mappings to Same Source Labels repeats resolved or explicitly cleared selections for the same nonblank source labels. Use Ctrl/Cmd/Shift multi-selection and Delete Selected Entries (N) to remove proposals. Back/Resume retains the draft. Review remaining entries, acknowledge similar Journal entries only after checking them, and choose Commit Reviewed Entries (or File Save from Proposed Entries). Confirm the complete batch. Failure retains proposals and rolls back all writes; success lists Journal IDs. Further corrections use Journal. The source CSV is never edited. See [C15](../P27-C15-import-suggestions.md).

## Journal information and CSV splits

In Journal -> Additional Details, enter Transfer ID / Check #, the informational statement/cleared date and incoming check/transfer date. Transaction date is the same accounting date shown in Entry. Save Entry saves these fields together with the lines. These fields do not mark bank lines cleared; reconciliation owns that state. In Import -> Exchequer review, scroll to Split 1 through Split 4 to inspect proposed allocations; Edit Entry shows each source split and lets you map/edit its line. Reference and source dates are editable before the existing full-batch commit and remain available after opening the saved entry in Journal.
