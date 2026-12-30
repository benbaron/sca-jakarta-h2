# UI design rules

P27-C23 chart-level controls must survive actual factory preparation and all
view changes. Keep the wrapper toolbar in its own top region with the established
compact-header policy and bounded local two-axis scrolling; never replace a
layout-owned center containing the toolbar. Enlarged toolbar text must leave usable
account-table/editor viewports.
New/Edit/Clone, Delete Draft Chart and JSON import/export remain visible after
save/cancel/back/commit and return navigation. Import modes use plain labels and
an explicit existing target selector including owned drafts. Delete Draft Chart
is a separate confirmed operation over an entire unused non-current DRAFT; account
edits must be saved/cancelled first, and blockers/results remain inline.

P27-C21 Chart of Accounts exposes native New Chart / Edit Chart / Clone Chart as
primary actions alongside directly visible Import Chart JSON / Export Chart JSON
buttons (P27-C22). Export uses the viewed owned chart, including a draft. Chart forms stay
inline; accounts remain an independently scrollable table/editor split. Owned
DRAFT/ACTIVE charts are editable without activation; global New/Save labels follow
the actual account or chart form. Clone sources identify company, chart name,
version, lifecycle and ID; opening balances always reset to zero. Retained chart/
account/JSON drafts, visible role/scope/busy explanations, explicit Cancel and
draggable header/form dividers use existing company/database state authority.

P27-C22 Delete Account is a genuine audited service operation for unused accounts
in non-current DRAFT charts. Require saved/unchanged fields, explicit confirmation,
company/chart revision and reference revalidation; expose inline blocking reasons.
Children, journal, banking, assets and inventory never cascade. Definition adjuncts
and same-company account import mappings are removed atomically; history/audit is
retained. Pending async delete disables competing actions and retains fields on
cancel/failure/scope change. Other chart states use deactivation.

P27-C20 Chart JSON review uses inline named pages and a persistent header/body
divider with local horizontal/vertical scrolling. Validation and original JSON
use alternative tabs to avoid a third visible section. Needs attention, Ready and
Updated — ready provide non-color state labels alongside grey/black/bold rows.
Apply/Cancel handles whole-account edits; source identities and unsupported facts
remain read-only. Routine import review errors/results stay inline. The native
file chooser remains the only import selection dialog.

This document records cross-cutting UI display and interaction rules for the production SCA bookkeeping application. It applies to every production pane unless a more specific governing document narrows the behavior for a particular domain.

## Work panes and overflow access

P29-S2 replaces the three-column shell with left navigation and the work area. The right Inspector and its controls/shortcut are removed. Every work pane shows at most two major sections, including nested subdivisions. Extra functions use named work panes sharing the same controller and draft. Labels and local command/tool bars are chrome, not additional independent sections. Resizable action/form headers remain chrome; adding a divider above the existing business body does not add a third business/data section.

Every destination and logical tab has horizontal and vertical overflow access when its content exceeds the available size. Forms retain scrolling and tables retain independent horizontal/vertical scrolling; reducing the window must not make controls unreachable. Do not disable a needed scrollbar axis. The earlier obligation to add nested resize bars around every Journal subsection is superseded by the two-section limit. See [P29-S2](P29-S2-workspace-simplification.md) for the complete route review and user checks.

Import uses peer tabs for file selection, bank statements, results, messages,
and approvals. The Exchequer entry editor keeps its fields and split lines
in two center sections. Report Library keeps its list and parameters in the
workspace. **Preview Report** opens a separate top-level window that closes
when its original workspace closes or changes company or database.

Accounts and Editor, Payees and Counterparties, and Merchants and Editor
open in owned, resizable windows. Each keeps a draggable divider between the
record list and its editor. Chart selection and chart-level commands remain
in Chart of Accounts. Closing a maintenance window retains its draft for
reopening from the workspace. The contextual Return action closes the
maintenance window and returns to the originating workspace. A promoted view
uses the center of its own window. Related views share the owning panel's
selected record and draft. Keep the owner in the main workspace when the user
needs its filters or records to set the scope for a secondary window.

Banking uses one window with Accounts, Bank Journal, and Reconcile tabs and a
shared bank account selector. Import opens Choose File, Bank Statements,
Results, Messages, and Approvals and Import independently from the Import
workspace. In Funds, put the SCLX file actions with the Fund commands and keep
one divider between the fund list and editor.

Navigation to Payees and Counterparties, Merchants, Banking, Budget Categories,
Asset Register, Inventory, Audit History, Funds, Fund Transfers, and Chart of
Accounts opens or focuses the resizable workspace directly. Put file actions,
opening balance checks, and Return to Wizard in that workspace. Inventory uses
one window with Items, Movements, and Movement History tabs.

For paired record, editor and history work areas, place the context tab strip
above the divider. Changing context keeps the shared area, selection and draft.
Errors use red text and warnings use a contrasting yellow shade on the current
surface. Preserve the explanatory message and any available recovery action.

## Full text hover tooltips

Every production JavaFX widget with visible non-blank display text should expose that full text in a hover tooltip so clipped, abbreviated, or partially hidden labels remain readable. This applies to labels, buttons, check boxes, radio buttons, menu buttons, table/list/tree cells, combo boxes, choice boxes, date pickers, spinners, and similar non-text-entry controls.

Text boxes and other `TextInputControl` instances are excluded so user-entered or potentially sensitive typed text is not automatically repeated in a tooltip. Controls that already define a custom tooltip may keep it when the tooltip carries more specific help text.

Tooltip popups set their foreground and background together: black text on a
light neutral bubble in light themes, white text on a dark neutral bubble in
dark themes. This includes the skin's painted text, automatic full-text and
custom help tooltips, and existing tooltips reopened after a theme change.
Ordinary workspace foreground rules must not override that pairing.

## Theme text contrast

Fluent Light is the default. Settings offers Fluent Light and Fluent Dark
alongside Primer, Nord, Cupertino, Dracula and JavaFX System Default. Saved
theme selections continue to apply. The Fluent themes use shared semantic
colors in `ui/fluent.css` that map surfaces, controls, and selection states to
the Java-17-compatible AtlantaFX skins. Use a four-pixel radius for controls,
eight-pixel raised surfaces, a two-band keyboard focus ring, and a brand
accent for the active navigation item and primary action. Keep table and form
spacing compact for the desktop bookkeeping layout. Shared Fluent metrics
set 32 px minimums for workspace field and action controls and 40 px
minimums for sign-in controls and guided setup actions. In-cell editors
keep the grid's sizing. Group typography and compound geometry rules in
the Fluent stylesheet, where JavaFX CSS requires literal values.

Data tables and lists retain the brand selection marker when an operator
hovers over a selected row. The keyboard-focused row or cell has a focus
stroke. The focused border belongs to the outer control for compound inputs
such as date pickers and spinners. A field with a known validation error
keeps a distinct error border while focused. Provide the associated
explanation in readable text and keep any recovery link.

Fluent menu bars, row action buttons and right-click row menus share the
popup palette. Inline error and warning messages pair an icon and readable
text with a severity surface. Restoring ordinary status clears the
severity styling.

Wizard headings use a brief eased reveal on step changes. The JVM option
`-Dsca.ui.reduceMotion=true` disables the reveal. Page content and its controls
are available throughout the transition.

Ordinary workspace text uses exact black or white based on the effective
painted background, choosing the greater WCAG contrast. White and pastel
report surfaces use black text, including in dark themes. Transparent
backgrounds inherit the composed ancestor surface. Enforcement runs after
CSS and layout, covers dynamically created controls and avoids modifying a
skin during its construction. Theme changes apply immediately to sign-in,
the workspace and open report previews. The operating system controls
native title bars and file pickers.

Unresolved Exchequer import text is an explicit semantic exception to the
ordinary black/white rule: `import-source-suggestion` value cells and
`import-entry-invalid` rows retain grey after the production contrast pass.
Their painted Text descendants share that role. Use dark grey on light surfaces
and light grey on dark surfaces, adapting to selection backgrounds to maintain
at least 4.5:1 body-text contrast. Resolved/reused cells return to ordinary text;
valid Updated rows retain bold until Refresh. See [C16](P27-C16-import-review.md).

Company Admin errors and deletion blockers use red after the production
contrast pass, including the text painted by the JavaFX skin. The chosen red
maintains at least 4.5:1 contrast against the effective surface. Cancellation
and completion messages use the ordinary foreground.

## Windows rendering compatibility

The desktop launcher selects JavaFX software rendering (`prism.order=sw`) on Windows before starting the toolkit. Owner testing confirmed that software rendering restores controls when the accelerated pipeline produces a blank client area without an exception. This is a process startup default, not a saved theme or accounting preference. An explicit `-Dprism.order` is preserved; Linux and macOS keep their platform defaults. Software rendering can use more CPU. For deliberate hardware testing in Git Bash use `JAVA_TOOL_OPTIONS='-Dprism.order=d3d,sw' mvn -Pui clean compile javafx:run`.

## Preference storage scope

Preferences have two explicit scopes:

- user-machine shell preferences cover theme, native/unified window decoration, and whether window geometry and shell dividers are restored; `UserAppStateStore` owns these values outside H2 because they describe one desktop installation rather than company accounting facts;
- per-company preferences cover money/date display and company-specific table/divider state; H2 `company_ui_preference` and `company_ui_state` rows own these values and restore them only for the active company.

User-interface state that changes how company data is displayed or edited must not be stored only as a global user preference. Conversely, a company switch must not change user-machine theme or top-level window geometry. Settings must label restart-time shell choices, and **Remember window state** must be the sole gate for reading or writing top-level geometry and shell divider state.

Compatibility values such as `defaultPrivilege` and `defaultReopenScope` are not enabled Settings controls until a governed production consumer exists. In particular, a stored privilege label is not authentication or effective authorization.

## Global commands and shortcuts

Every editable pane or subpane exposes its real save operation through a visible **Save** button or **File -> Save** entry. Shared transaction details use the owning editor's Save; the control or help text states that scope. Composite panels route Save to the selected subpane and refresh command availability when selection, readiness or busy state changes. Save must retain the same validation, permissions, confirmation and authoritative service as the existing operation.

Read-only results and history have no independent draft to save. Their Save entry remains disabled with an explanation; supported report/file output uses Export or Backup. Deliberate accounting operations such as closing a period, running depreciation, reversing or matching retain their specific command and confirmation: those commands persist immediately and require no later Save.

An enabled global command must identify a real operation in the active production panel. Panels publish current New, Save, and typed validation support through `AppPanel.commandCapabilities()`; the shell disables unsupported menu and toolbar controls and provides a concise explanation. Composite panels must recalculate capabilities when their selected mode changes.

Default command labels, accelerators, and Help shortcut text come from `GlobalCommandRegistry`; `AppPanel.commandLabel` may supply the selected subpane's specific save scope. Help must not advertise an uninstalled shortcut. The workspace must not intercept standard Copy/Paste accelerators merely to route them to empty panel hooks; focused JavaFX text controls own their native editing behavior. A handled result is returned only after a declared operation has been invoked successfully; undeclared commands and thrown failures return a factual not-handled result.

## Panel instructions and help

Keep operating instructions in the [panel and function guide](ui/panel-guide.md),
organized under Markdown function headings for later manual assembly. Remove
redundant introductions, implementation details and development-phase notes from
panels. Put short, control-specific hints in hover tooltips, installed before
permission gating so permission explanations remain authoritative.

Do not reserve a pane, splitter section or empty region for explanatory prose.
Keep current errors, validation, results, confirmation details and status visible.
Where a durable record has no Delete action, retain a brief visible explanation
of its supported correction/deactivation action. Tooltips supplement meaningful
labels and do not hide information required to understand the current result.

Where a consequential control needs more explanation, a focusable information
button can show the same help on tap or keyboard activation, including when
the command is disabled. Row context menus use the record under the pointer or
the focused row on a keyboard menu request. Provide the same actions through
a visible row menu or source-record action. Preserve native text editor menus
and existing validation, permissions, confirmations and selection scope.

## Tables

Every production table must support the following column behavior:

1. Columns are sortable.
2. Columns are resizable.
3. Columns are reorderable.
4. Column sort order, column widths, and column order are remembered in the saved state for the active company.

Table layout requirements:

- Every table has both vertical and horizontal scroll bars when content exceeds the visible area.
- Every table has a bounded, independently scrolling region. A paired major section uses a draggable `SplitPane`; local labels and tools remain with their table so they do not create extra subdivisions.
- Tables must not rely on clipping, oversized minimum widths, or wrapping-only behavior to hide unavailable content.

### Unified Journal implementation

The production Journal is created through `JournalWorkspaceCompliancePanel`, which decorates the service-backed `JournalWorkspacePanel` without replacing its accounting services. The compliance layer must preserve the following behavior:

- Journal opens directly in a resizable window. Journal, Entry, Entry Lines, Additional Details, and Supplemental Details are tabs with their own overflow viewports. Entry is a form and Entry Lines owns the accounting grid;
- each selected work pane retains at most two major sections and the appropriate draggable divider;
- every Journal, entry-line, and supplemental table uses unconstrained resizing, sortable/resizable/reorderable columns, independent table scrolling, and a bounded table region;
- column width, order, sort direction, sort priority, and divider positions are stored through company-owned UI preference state rather than Java global user preferences;
- money and date display/edit behavior uses the active company's `CompanyUiPreferences` through `CompanyUiFormat`.

## Money display and editing

All money amounts in all data views and editors must follow the active company's money display preferences:

1. Displayed amounts include the money symbol configured in preferences.
2. Displayed amounts use the print format configured in preferences.
3. Editable money fields accept entries with or without the currency symbol and with optional decimals. On commit or focus loss, the UI corrects the displayed value to the configured money format rather than refusing otherwise valid numeric input.
4. Displayed money values always show two numerals after the decimal point.
5. These rules affect edit and display formatting only. They do not change the authoritative internal storage format or accounting precision.

## Date display and editing

All date fields in all data views and editors must follow the active company's date display preferences:

1. Displayed dates use the date format selected in Settings.
2. Editable date fields accept commonly accepted date formats.
3. The day/month/year ordering rule is not guessed; it comes from preferences.
4. On commit or focus loss, the UI corrects the displayed date to the configured default date format rather than refusing otherwise valid date input.
5. These rules affect edit and display formatting only. They do not change the authoritative internal storage format.

## Delete controls

Do not add disabled placeholder Delete buttons. A Delete button should be present only when it performs a real supported delete or correction operation through the authoritative service. Non-deletable records should be explained through status/help text or the applicable inactive, disposed, reversal, or correction workflow.

## Accounting period display

Entry dates and reporting cutoffs have different defaults: new accounting drafts
propose period start; recognition/check-review cutoffs and whole-period export
ends use the company fiscal period end. Preserve existing drafts and factual
dates. Bank export dates follow until explicitly edited, including raw text or
clearing a field; normal DatePicker skin/format updates are not manual edits.
See the [workflow defaults matrix](accounting/period-and-correction-policy.md#workflow-date-defaults-p10-c2).

Period selection, Set Active Period and the active-range label belong to the Period Close workspace when enabled. Administration → Preferences provides period selection while Period Close is hidden. Applying a default period preserves the close-date draft and any unsaved review.

Period Close and Depreciation use the same `FiscalPeriodRange` end as reports
and Dashboard, including the fiscal-year cap. Their calculated ranges use the
already selected start; changing Settings does not silently recalculate it.
Startup applies loaded period-start preferences before opening workspace panels.
See [period consistency](accounting/period-and-correction-policy.md#p10-c1-calculated-period-consistency).

Accounting periods must be stated in days, quarters, or years as appropriate for the screen, report, or workflow. The start of each fiscal year or period is calculated from the active company's configured start preference. The Period Close active-period selector chooses an accounting period, not an arbitrary day, and the active period start date is derived from the selected period plus the configured period start day.

## Completed-phase retrofit obligations

These rules apply retroactively to UI surfaces delivered by completed phases. A completed phase is not reopened wholesale, but any corrective slice that touches an existing surface must bring that surface into conformance with this document or record a visible follow-up in `doc/PLAN.md`.

- P00 documentation inventories must identify panels whose table state, money/date formatting, period display, Delete behavior, split-pane/scroll behavior, or full-text hover tooltip behavior is not yet compliant.
- P01 shell and workspace surfaces must store qualifying preferences per company and must not keep company-specific display behavior only in global user state.
- P02 services remain the authority for accounting data and internal precision; UI money/date format correction must never alter service command precision, entity precision, or persisted date types.
- P03 Journal workspace uses the table, money, date, Delete, split-pane, period, and tooltip rules through its production compliance layer.
- P04 budget surfaces and later table-heavy panels must implement sortable/resizable/reorderable table columns with per-company saved state before those panels are considered design-rule complete.

### P10-C4 close-state and affected-range interaction

Period Close and the Dashboard Cash card use the shared inclusive closed-range
coverage projection: Open, Partially closed, Closed. Adjacent closed ranges can
cover the whole selected period; reopened history does not count. Show textual
state with company-formatted dates. The Dashboard link and Journal closed-date
error link navigate to actual range/history rows without applying period defaults,
discarding drafts, reopening or retrying accounting commands. Keep these controls
in their existing sections and preserve horizontal/vertical overflow.

Close/reopen commands capture their service, scope and inputs on the FX thread.
Disable conflicting commands while busy, retain rejected inputs, ignore stale
loads and refresh current range/history/coverage after success. Invalidate old
readiness/review observations; never silently save a review or clear another
company/database draft. Dashboard reloads when shown again.

## Banking pane limit (P27-C13)

The owner's Banking correction counts actual visible split leaves, including control headers. Banking's shared account selector stays compact and locally scrollable without its own divider. Accounts and Bank journal each have one table/detail split. Reconcile separates Statement setup (one form viewport) from Match entries (one split between the two tables). No extra split may surround those work panes. Switching panes retains the same controller, account/session selections and drafts. This is an explicit Banking exception to the control-header rule below.

Routine manual bank statement entry uses an inline editor in Statement setup, with bank date, reference, description and signed amount plus explicit Save statement entry / Cancel entry actions. It shares the existing form viewport and controller; it adds no window or split. Rejected edits remain visible and are scoped by company/database/account/reconciliation. Global Save targets the active inline entry. Completing a reconciliation requires saving or cancelling its unfinished manual entry first.

## P29-C7 independently resizable control headers

Production control headers above a business workspace expose a real horizontal
drag handle (a vertical SplitPane), including nested Administration views. Fixed
scrollable VBox headers and actionable BorderPane headers use the shared viewport
preparation rule. Preserve the existing body splits and draft-owning controller;
retain Journal's existing header split without duplication. Pure title/status
strips do not require a new divider. Both axes scroll when needed. Header scroll
areas must not retain maximum-height caps that defeat expansion. The divider is
saved by company/database and stable route/tab identity, using the existing UI
state guard. See the [audit and checks](P29-C7-resizable-panel-headers.md).

## P29-C8 scroll ownership and responsive text

A tab reuses an existing form ScrollPane rather than wrapping it in a competing
viewport. Inner sections do not inherit the whole-window minimum size. Grid
forms retain their preferred minimum width; overflow is local and both axes
remain available. Outside table cells, descriptive/status labels and button
captions wrap instead of truncating. Banking action groups wrap as rows.

Empty tables must retain horizontal access to their columns. The shared public
TableViewSkin extension exposes a horizontal fallback only when the table is
empty and its columns overflow; populated tables retain their native row/column
scrolling. No fake rows, table data changes or offscreen vertical scrollbar.
Event Accounting keeps every review status visible, with verbose read-only
details available in an expandable section. See [C8 checks](P29-C8-overflow-wrapping.md).

## P29-C9 Period Close hierarchy

Review Evidence, Draft References and Recorded Reviews are peer tabs, with one
controller and retained draft state. The Period Close top form owns both-axis
scrolling; status/period text wraps and remains vertically reachable. Import is
the visible name of the existing IMPORT_PREVIEW route.

Import account/profile refresh retains a compatible active profile by stable ID
for the same selected bank target. Changing targets or deactivating the profile
must not restore an incompatible choice. Preview and commit still use the
existing frozen-source/profile validation authority. See [Import workflow
regressions](P29-C10-import-workflow-coverage.md).

Journal command feedback distinguishes an in-flight Save from its terminal
saved/updated/blocked/failed outcome. Entry shows validation failures without
requiring navigation to a hidden Journal header. Background list refresh must
not overwrite completed command feedback. Footer text/tooltips belong to the
current workspace; late results from an obsolete owner cannot replace them.


## P27-C15 import source suggestions

Exchequer lookup hints and their final values share the same native combo field.
Grey source text is not a selection or a fabricated ID. Resolve unique exact
matches only among eligible active references, preserve explicit choices/clearing,
and invalidate stale IDs on refresh. Supplied optional hints require a choice or
Clear. Whole-record Apply accepts into the transient batch; Cancel restores its
last applied draft. Unapplied edits survive refresh without acceptance and block commit. Proposed rows have
textual status plus normal/grey/bold rendering; Refresh reloads/revalidates and
removes the update marker without another acceptance. Selection highlights retain
readable contrast. Multi-select proposal deletion leaves source and Journal intact.
No extra window/pane. See [C15](P27-C15-import-suggestions.md).

## P27-C17 import lookup maintenance links

CSV review record selectors offer Add beside the native dropdown and optional
Clear: Account, Fund, Budget Category, Event, Merchant and Payee open their
existing maintenance tabs. Fixed Expense Function choices have no Add action.
Opening a destination preserves source and destination drafts; use its existing
New/Save commands. Returning to Import reloads eligible choices in the original
company/database without applying an entry or clearing Updated markers. Explicit
Refresh Review retains its marker-clearing meaning. Both-axis overflow and
permission explanations remain available. See [C17](P27-C17-lookup-add-navigation.md).

## P27-C18 Budget Categories list and return

Budget Categories opens with every active and inactive category owned by the
selected company. Show All clears search and reloads; Refresh retains the search.
Both retain unsaved editor fields. Save clears a stale search and selects the
saved category. Display the visible/total count and distinguish no company
categories, a search miss and a load failure. Do not expose another company's
categories to populate an empty list. The Return button names and opens the
actual caller, including Import or Journal, without saving/discarding the draft.
Same-tab reselection retains that destination. See [C18](P27-C18-category-list-return.md).

C18 applies the same contract to every Import Add destination: Chart of Accounts,
Funds, Events / Activities, Merchants and Payees / Counterparties, as well as
Budget Categories. Maintenance includes inactive records in the existing company
(or viewed chart) scope. Searchable lists clear search on entry/Show All/Save;
Refresh keeps the filter. Unfiltered lists reload all records. Every reload
preserves editor drafts, including edits during asynchronous requests. Counts
and distinct empty/search/load-error messages explain visibility. Return names
the actual caller and only navigates; same-tab reselection keeps that caller.
Chart browsing/activation, saved table-state keys and Import's active/eligible
choices retain their existing scope. See [C18](P27-C18-category-list-return.md).

## P27-C19 Import Add literal Name prefill

Add copies only the displayed unresolved Import suggestion into Name in a new
maintenance draft for Account, Fund, Budget Category, Event, Merchant or Payee.
Preserve literal case and punctuation; leave Code blank and classifications
manual. Existing/cleared/blank choices have no missing-name hint to copy. No
master or Journal write occurs until the existing explicit Save/commit.

The existing DrillThroughCoordinator/PanelHost carries a one-time transient
database/company-scoped handoff to the real AppPanel; the Chart wrapper forwards
it. Clean targets with an unresolved hint start a distinct New record. Dirty targets retain all fields
and show the queued suggestion in their existing header; the existing New action
applies it after the user resolves that draft. Save/Refresh of the prior draft
does not accept a queued suggestion. Guard permission, scope, async completion
and single consumption. Chart creation views the already-active company chart
without activating another chart. Both-axis overflow and return-draft behavior
remain in force. See [C19](P27-C19-import-add-prefill.md).
