# Interface operation matrix

Status: reconciled to current production architecture through P20-S3 JavaFX permission gating. Historical phase notes remain in archived plans and completed slice documents; this file describes current reachable production behavior.

## Scope and authority

- `ProductionWorkspaceWindow` is the production shell. The retired `MainWindow` is only a deprecated session-compatibility facade and owns no production chrome, routing, Find/command-palette, authentication UI, date-range selector, or import/export commands.
- `ApplicationSessionContext` / `UiSessionState` own shared desktop session facts used by current production.
- `AppPanelId.JOURNAL_PANE` is the one canonical Journal destination. `LEDGER_REGISTER` and `TXN_EDITOR` remain compatibility aliases only and normalize to the same Journal tab.
- The former top-level Schedules panel/destination and the generic Import/Export Jobs destination are eliminated. Their historical schema/compatibility data is not itself a production destination.
- `PanelHost` owns reusable canonical tabs. On a tab change it calls `onPanelShownFrom(origin, title)`, whose default delegates to `onPanelShown()`; same-tab reselection calls `onPanelShown()`. Existing panels retain their activation behavior.
- `PanelFactory` applies shared production UI compliance, including company-owned table state, while panels with richer existing binders retain their single authoritative state owner.
- `UiServiceRegistry` supplies current service authorities. Compatibility repositories/services may remain only where a current production or interchange path still consumes them.

## Contextual accounting period

Period Close owns the month selector, Set Active Period action and applied fiscal-range label when enabled. With Period Close hidden, Administration → Preferences provides the month selector and Set Active Period. The global toolbar has no period controls/status. Applying a period changes shared defaults only. Use Active Period separately copies them into close dates. Entry/review/custom-date drafts retain their contents.

Period-dependent workflow defaults are governed by the [date matrix](accounting/period-and-correction-policy.md#workflow-date-defaults-p10-c2): accounting starts, cutoff ends, explicit historical facts and detached custom export ranges. These controls never waive guarded service validation.

Period Close and Dashboard show the same Open / Partially closed / Closed coverage,
including adjacent closed ranges. Dashboard's Cash Balances link navigates to
matching range history. Journal closed-date Save/Delete/Reversal failures offer
View Closed Range; navigation preserves drafts and never reopens or retries.
Reopen Selected captures its scope/inputs before background work and disables
conflicting commands until it finishes. Stale responses cannot replace current
company/database state. See [period policy](accounting/period-and-correction-policy.md#close-state-display-and-navigation-p10-c4).

## Global commands

| Command/source | Current behavior | Authority / boundary |
|---|---|---|
| New | Enabled only when the active panel declares a real New capability and the current session has that panel's required permission. | Active `AppPanel.commandCapabilities()` + `requiredPermission(...)`; panel `onNew`; guarded service remains authoritative. |
| Save | Enabled only when the active panel declares a real Save capability and the current session has that panel's required permission. | Active `AppPanel.requiredPermission(...)` + panel `onSave`; guarded service remains authoritative. |
| Validate | Journal-only non-mutating validation command; no write permission is added merely because it is global. | Canonical Journal editor/service validation; not a posting or approval workflow. |
| Copy/Paste | Native JavaFX text-control behavior. | Focused standard text control; production shell does not intercept `Ctrl+C`/`Ctrl+V`. |
| Close All Tabs | Closes closable workspace tabs with dirty-state protection. | `ProductionWorkspaceWindow` / `PanelHost`. |
| Find / command palette | Not installed or advertised. | Retired with legacy shell authority in P17-C11. |
| Database create/open/switch/recovery | Prepares and validates the target database/service bundle before activation. | `DatabaseSessionController`, migration/location services, `UiServiceRegistry`, company-session validation. |
| Import / export | Format-specific production actions; there is no generic Jobs workflow. | `ImportExportOrchestrationService` plus format-specific preview/review/commit services. |


### JavaFX authorization presentation

Production global and panel-local mutation controls reflect the same fixed `ApplicationPermission` policy enforced by guarded services. `UiPermissionGate` reads the shared current authenticated session and refreshes on login/logout/company-role rebind. A disabled JavaFX control is explanatory presentation only; the service boundary remains authoritative. Read/navigation/preview controls remain available, report/export actions require `EXPORT`, and presentation preference Apply/Save requires `UI_PREFERENCE_WRITE`.

## Production command capability matrix

`Close All Tabs` is shell-owned. Panel-owned capabilities are exact and must never be enabled as placeholders.

| Destination | New | Save | Validate | Notes |
|---|---:|---:|---:|---|
| Dashboard | yes | no | no | New opens the canonical Journal entry workflow. |
| Journal | yes | yes | yes | Retired Ledger Register/Transaction Editor aliases normalize here. |
| Events / Activities → Accounting | no | no | no | Read-only Activity-linked accounting, related configured-bank context, Journal drill-through and navigation to Events / Activities maintenance. |
| Banking | yes | yes | no | New/Save follows Accounts, Bank journal or Reconcile. Reconcile has Statement setup and Match entries views sharing one account/session draft. Manual bank statement entry is inline in Statement setup; global Save targets that active entry. The compact selector and selected view expose at most two actual split leaves; statement import/review actions remain panel-local. |
| Asset Register | yes | yes | no | Stable asset identity and governed lifecycle operations. |
| Inventory | yes | item editor only | no | Stable item identity and governed movement/lifecycle operations. |
| Property Custody | yes | custody event draft | no | Save Custody Event appends assignment/confirmation/loan/return/transfer/removal history; Correct Selected appends a replacement. |
| Chart of Accounts | New Account on accounts page; New/Clone Chart are local actions | account or native chart details, by current page | no | BOOKKEEPING_WRITE native chart create/edit/clone and full account definitions in an owned non-retired viewed chart; stable chart/account IDs; explicit COMPANY_ADMIN Make Active Chart. Direct JSON import/export coexist with native controls; export uses the viewed chart. Delete Account removes one unused DRAFT definition; Delete Draft Chart removes the entire unused non-current DRAFT with atomic audit, mapping cleanup and operational/history protection. The toolbar survives production subview changes. JSON new/merge modes are explicit; merge can target an owned draft without activation. |
| Funds | yes | yes | no | Stable fund ID editing with protected delete/deactivation rules; Fund Transfers navigation preserves the Fund draft. |
| Fund Transfers | yes | yes | no | Same-company internal allocations, retained history, dated reversal and Journal drill-through. Linked transfers cannot be edited/deleted; reverse then enter a corrected transfer. |
| Events / Activities → Manage Events | yes | yes | no | New Event, name/code search and Edit over stable Activity IDs; referenced/interchange-linked history deactivates rather than deletes. |
| Budget Editor | no | DRAFT only | no | Save owns the selected Fund/Event scope while retaining other scopes; version creation/activation/archive remain explicit panel actions. |
| Recognition Assistant | no | selected preview proposal only | no | Save Selected Recognition and File/toolbar Save accept the same canonical prepaid/deferred proposal; Preview is non-mutating. |
| Merchant Settlement Assistant | no | ready unchanged preview only | no | Save Settlement and File/toolbar Save create the same canonical payout/fee/optional evidenced NMR-discharge transaction. Chargebacks/refunds route to Journal correction. |
| Budget Categories, Payees / Counterparties, Merchants | yes | yes | no | Existing stable-ID maintenance services. |
| Administration — Preferences | no | yes | no | Capabilities follow the selected inner tab. |
| Administration — Plugins | no | no | no | Security administrators manage SCA Reports for the desktop user. Changes apply at restart. |
| Administration — Company/User maintenance | yes | yes | no | Stable durable-record maintenance. |
| Administration — NMR Policies | yes | new version only | no | Save Policy Version; retained terms read-only, End Selected Version saves a reasoned interval change. COMPANY_ADMIN. |
| Administration — Authentication | no | yes | no | Selected Authentication exposes Save Timeout, with separate Save Password. |
| Administration — Ownership repair | no | ready repair only | no | Save Ownership Assignment retains confirmation and DATABASE_ADMIN. |
| Reconciliation | no | selected Review / Checks subpane | no | Save Unresolved or Save Review; finalized history is read-only. |
| Import | no | valid confirmed selected format | no | Save Accepted COA Rows, Save Previewed SCLX Import, or Save Previewed Bank Review use existing commit confirmations. |
| Review Opening Balances in Company Setup or Administration | no | Save Opening Balance Sign-off after a ready preview and acknowledgement | no | Sign-off records one immutable audit fact. BOOKKEEPING_WRITE. |
| Period Close | no | selected Review Evidence draft | no | Save Review records snapshot-bound factual references/reasons through audit history; Save Closed Range/Reopen remain explicit independent operations. |
| Report Library, Budget vs Actual, Depreciation Runs, Audit History, Bank Transactions, Diagnostics, Help | no | no | no | Run/review/navigation commands remain panel-local. |

## Canonical panel matrix

| Destination | Production panel / role | Query authority | Write authority | Persistence notes |
|---|---|---|---|---|
| Dashboard | `DashboardHomePanel` | Dashboard/report/fund query services | navigation only | No fictional values or second data path. |
| Journal | `JournalWorkspaceCompliancePanel` -> `JournalWorkspacePanel` | `TransactionEntryService.search/load`, reference-data services, reconciliation projection | `TransactionEntryService`, `TransactionCorrectionService` | `Txn`/`TxnSplit` are canonical. Explicit selected-line Fund/Event tagging and same-split name/code filters preserve complete transaction rows; choice refresh preserves drafts. Cleared facts are read-only service projections in Journal. |
| Events / Activities → Accounting | `EventAccountingPanel` | `EventAccountingQueryService` over company-scoped canonical Activity-tagged `TxnSplit` rows plus configured `CompanyBankAccount` split context | none | Read-only. Income/expense retain signed natural-balance amounts; related bank rows require configured `ASSET + BANK function + DEBIT normal` authority and are contextual rather than inferred Activity allocation. |
| Banking | `BankingPanel` | `BankConfigurationService`, account lookup, `BankReviewQueryService` | bank/configuration services; explicit navigation to import/review | Bank statement import is non-posting until explicit reviewed-row acceptance. |
| Budget Editor | `BudgetEditorPanel` | `BudgetPlanService` | draft/revision/save/activate/archive via same service | Stable `BudgetPlan.id`; retained archived history. |
| Recognition Assistant | `RecognitionAssistantPanel` | `SupplementalRecognitionService` over `SupplementalOpenItemQueryService` | `TransactionEntryService` through the selected proposal | Preview is transient. Accepted entries are canonical transactions with supplemental item effects; correction remains Journal-owned. |
| Merchant Settlement Assistant | `MerchantSettlementAssistantPanel` | `MerchantSettlementAssistantService` over canonical merchant RECEIVABLE and NMR OTHER_LIABILITY items | `TransactionEntryService.enterAfterLockedValidation(...)` | Preview fingerprint is revalidated under the company lock; exact retry retains one canonical transaction. Reconciliation owns bank clearing; Journal correction owns chargebacks/refunds. |
| Budget Categories | `BudgetCategoriesPanel` | `BudgetCategoryLookupService` | `BudgetCategoryAdminService.save(...)` | Stable category IDs; active/inactive retention, effective dates and audit history. |
| Payees / Counterparties | `CounterpartiesPanel` | `CounterpartyAdminService.listForMaintenance()` | `CounterpartyAdminService.save(...)` | Company-owned stable/portable IDs, contact/kind editing, audited lifecycle retention and Journal choice refresh. |
| Merchants | `MerchantsPanel` | `MerchantAdminService.listForMaintenance()` | `MerchantAdminService.save(...)` | Company-owned stable/portable IDs, name/notes, audited deactivation retention and mixed-line Journal choice/label refresh. |
| Budget vs Actual | `BudgetVsActualPanel` | active budget plus canonical ledger actuals in company fiscal/accounting-period and selected Fund/Event context | none | Mutually exclusive scopes prevent double counting; no calendar-year substitution. |
| Asset Register | `AssetsRegisterPanel` | `FixedAssetService` | fixed-asset lifecycle/depreciation/correction services | Asset-linked transactions are domain-governed. |
| Inventory | `InventoryPanel` | `InventoryService` | inventory movement/lifecycle services | Financial movements require Event or explicit Non-event, with independent optional Budget on the offset split; both lines retain the item Fund. Preview, history and reversal use canonical tags, and financial movements link atomically to canonical transactions. |
| Property Custody | `PropertyCustodyPanel` | `PropertyCustodyService` | fixed-asset lifecycle and inventory movement evidence | Custody-only events never post accounting; removals cite existing canonical source records. |
| Chart of Accounts | interchange wrapper + `ChartOfAccountsPanel` / inline `NativeChartEditorPane` | account/chart services and scoped complete definitions | `ChartAdminService` audited atomic create/edit/clone; `AccountAdminService` selected-chart full definition Save; existing CompanyAdminService activation | Native is primary. New/cross-company clones are DRAFT with zero openings/fresh identities; no financial history/bank links copied. Stable IDs, retirement/deactivation explanations, history checks, scope capture and retained drafts. JSON remains directly visible for compatibility. Draft Delete Account and Delete Draft Chart remove only unused definitions/adjuncts/mappings with atomic audit and operational-reference protection; production toolbar retention and explicit JSON targets are regression-tested. |
| Fund Transfers | `FundTransfersPanel` | `FundTransferService.list()/choices()` | `FundTransferService.save()/reverse()` | Atomic canonical ledger and existing transfer facts, BOOKKEEPING_WRITE, stable request IDs, current-company restrictions, period protection and correction history. |
| Funds | Funds administration panel | fund lookup/admin services | `FundAdminService` | Stable IDs; unused delete only after usage checks, otherwise deactivate. |
| Events / Activities → Manage Events | `ActivitiesPanel` | `ActivityLookupService` | `ActivityAdminService` | Stable Activity ID; code/name are mutable. Delete requires no `TxnSplit` or Activity `interchange_identity` references; otherwise deactivate/reactivate. |
| Reconciliation | reconciliation workspace | current reconciliation query/workspace services | current reconciliation finalization/matching services | Matching and cleared-state mutation remain reconciliation-owned. |
| Period Close | `PeriodCloseRunsPanel` | `PeriodCloseRangeService`, packet readiness and immutable review audit facts | guarded close/reopen; `CloseReviewEvidenceService.save` | BOOKKEEPING_WRITE guards Save Review/close/reopen; EXPORT guards preview/history. Close revalidates canonical content while holding the database write guard, requires an exact-scope matching review, zero blockers and reasons for all warnings. New CALCULATED ends must match the shared company fiscal range; CUSTOM and historical facts retain explicit dates. External documents remain self-attested. |
| Bank Transactions | current bank-transaction workspace | canonical configured-bank split projection plus statement-review facts | explicit reviewed-row acceptance/correction routes only | No second bank ledger. |
| Import | `ImportPreviewPanel` and format-specific review surfaces | transient frozen preview state plus current target facts | format-specific atomic commit service | Preview is intentionally transient; accepted facts become H2 authority. |
| Review Opening Balances | `OpeningBalancesReview` in Company Setup and Administration, with source checks in the five owning workspaces | `OpeningConversionService` over account openings, configured banks, fixed assets, inventory and supplemental schedules | `OpeningConversionService.saveAcceptance(...)` from either review | The service revalidates the ready preview fingerprint. The immutable `OPENING_CONVERSION_ACCEPTED` audit fact is SCLX-portable. Repairs use the owning editor. |
| Report Library | report library panels/services | report query/execution services | report export; CoreAccountingPacketService exports statements and operational sections from one snapshot | Accounting packet uses independent Packet start/end dates and all funds/events, requires EXPORT and a new destination; exceptions appear in the manifest and a dedicated table. No close-readiness certification. Explicit report dates may detach from shell-selected accounting period. |
| Administration | `AdministrationPanel` | preferences/company/user/database-transfer services | owning service of selected tab | No second shell identifier or preference store. |
| Diagnostics | diagnostics/recovery query surfaces | `DiagnosticsQueryService` and current session/database services | explicit typed recovery/database actions | Failed/cancelled recovery retains prior active bundle. |

## Import and export operation matrix

[Complete category masters](P27-S4D2-category-portability.md) use existing SCLX File export and Import/Save. Exact master counts include unused/inactive categories; restored metadata is visible in Budget Categories and retained Budget/Journal labels. No new Save action or authority is introduced.

SCLX [budget metadata portability](P27-S4B-budget-metadata.md) uses the existing File export and Import/Save routes. Preview reports full plan/line history counts; imported lifecycle facts do not execute the Budget Editor's activation/archive commands. Full metadata retains saved fiscal dates, archived state, notes and times; older files retain the reduced compatibility contract. No new panel or Save authority is introduced.

[Transfer portability](P27-S4C-transfer-portability.md) uses those same routes and BOOKKEEPING_WRITE Save. Export/Preview report exact transfer counts; Fund Transfers displays restored saved/reversal links. Restoration does not execute interactive transfer Save/Reverse or post duplicate accounting. Legacy unlinked operational facts make a target populated; they cannot be silently treated as an empty company.

| Format / operation | Preview/review boundary | Commit/write authority | Important invariant |
|---|---|---|---|
| Chart of Accounts CSV | frozen COA preview with source/company/chart/target identity | `CoaCsvImportService` guarded outer commit + caller-owned `AccountAdminService` transaction | Accepted commit requires `BOOKKEEPING_WRITE`; preview remains non-mutating; accepted rows commit atomically and drift requires new preview. |
| Chart of Accounts JSON | inline setup/proposals/editor/diagnostics; Apply/Cancel and multi-delete proposals; review acknowledgment | guarded `ChartOfAccountsJsonImportService.commit(...)` revalidates immutable source/target-bound edits and atomically writes chart/accounts/identities; export remains read-only | Requires `BOOKKEEPING_WRITE`; Apply is transient; global Save applies in Edit and imports reviewed proposals when ready; source/target drift and errors block; export requires `EXPORT`; no transaction-history transfer. |
| OFX/QFX | strict statement preview and configured-account validation | guarded `BankStatementReviewService` commit | accepted durable review requires `BOOKKEEPING_WRITE`; preview remains non-mutating and import does not auto-post ledger transactions. |
| Mapped CSV | mapping/parse preview | guarded mapping-profile create/replace/active-state service + `BankCsvReviewService` delegation to guarded `BankStatementReviewService` commit | mapping-profile mutations and accepted durable review require `BOOKKEEPING_WRITE`; list/preview remain non-mutating; production composition uses the current-session guard. |
| Normalized CSV | normalized identity/validation preview | guarded `NormalizedBankCsvReviewService.commit(...)` | accepted durable review requires `BOOKKEEPING_WRITE`; preview remains non-mutating and preserves external IDs/PAYEEID and governed review facts. |
| Reviewed statement acceptance | selected durable statement row | guarded `ReviewedStatementAcceptanceService` + caller-owned canonical `TransactionEntryService` seam | accepted row requires `BOOKKEEPING_WRITE`; preview remains non-mutating; one explicit canonical transaction acceptance; reconciliation retains cleared-state ownership. |
| SCLX | complete target-company preview, ownership gate, per-record classification/resolution | guarded `SclxImportCommitService` outer atomic target-company graph commit | Accepted commit requires `BOOKKEEPING_WRITE`; a nonempty NMR policy extension also requires `COMPANY_ADMIN`, reflected in selected-format Save readiness; nested import helpers remain outer-governed; `NEW`/`IDENTICAL`/`CONFLICT` decisions are revalidated with no partial commit. |
| Whole database transfer | explicit backup/restore preparation | guarded `DatabaseAdministrationService` -> supported H2 `DatabaseTransferService` / session activation path | post-login backup, restore-copy creation, and validated-copy activation require `DATABASE_ADMIN`; preserves full database including compatibility data; activation only after validation; outer login-gate select/create/retry remains pre-authentication. |

There is no production `UiWorkspaceDataStore` generic job list and no generic Import/Export Jobs route.

## Durable-record lifecycle rule

Row context menus and the visible **Row actions** or **Open Source Record**
controls reuse the selected record's existing open, edit or draft-review
route. Clipboard actions copy only the named record value. Showing a row
menu leaves the current selection and drafts in place. Posting, matching,
completion and deletion use their existing confirmation and service paths.

Every production durable-record maintenance surface exposes either a real governed lifecycle/correction operation or visible explanatory copy describing why physical deletion is unavailable. A disabled placeholder Delete is not acceptable.

Current examples:

- accounts retain stable IDs and use Active/deactivation for referenced history;
- budget versions retain archived history;
- bank/configuration, inventory, and fixed-asset records preserve history through domain lifecycle operations;
- funds delete only when unused, otherwise deactivate;
- **Manage Companies** at sign-in authenticates an Administrator. **Delete Company…** uses `COMPANY_DELETE`, shows the effect of deleting chart setup from an inactive company, and rechecks the review and protected references before committing. Chart setup audit and security events retain their company ID and code. **Deactivate Company** and **Reactivate Company** use `COMPANY_LIFECYCLE`. Deactivation keeps company and accounting records in the database. In the workspace, **Company Admin** uses company-scoped `COMPANY_ADMIN` for profile and reporting defaults.
- Journal transaction correction follows the configured direct-delete versus reversal policy and service protections.

## Company UI state and formatting

- Company money/date preferences are H2-backed and consumed through `CompanyUiFormat`.
- Company table order/width/sort and production split-pane state are H2-backed through the established binders.
- Machine/session preferences such as theme or top-level window geometry remain outside accounting persistence.
- Company switching rebuilds company-bound workspace state so formatting and layout ownership do not remain attached to the prior company.

## Compatibility classifications retained after P17-C11

- `MainWindow`: deprecated non-JavaFX session compatibility facade only.
- `DateRange` / `DateRangeContext`: retained for intentional Report Library explicit-range behavior.
- `DateRangeSelector` / `DateRangeUtil`: retired dead legacy shell/editor helpers.
- P22-S5 retired the unconsumed `ScheduleEligibilityService` and `AppPanelId.SCHEDULES` executable compatibility seams. Historical schedule schema/account metadata remains retained without a Schedules destination.
- Supplemental receivable/payable/prepaid/deferred/other lifecycle is maintained inside Journal and reported through Report Library/Dashboard; there is no separate Open Items or Schedules editor. P23-S4 supplemental reports expose control-account reconciliation and stable-transaction repair navigation to Journal, with summary actions disabled and a resizable, horizontally/vertically scrollable table. Legacy SCLX allocation exceptions require a separate explicit acknowledgment and remain NOT READY until reviewed repair.
- legacy reconciliation-run repositories/services: retained only where current SCLX/comparison/history compatibility paths consume them; they are not the canonical reconciliation workspace authority.
- legacy period-close-run repositories/services: retained for compatibility/history where consumed; `PeriodCloseRangeService` remains canonical production close-state authority.

## Verification rule

When current production behavior and an older completed-phase statement disagree, current `main`, migrations/tests, and the owning current service boundary win. Correct the governing document rather than restoring retired UI or duplicate authority merely to satisfy stale documentation.


### P25-S2 payment references

Journal saves optional per-bank-line method, textual check/reference and issue/delivery facts through canonical TransactionEntryService. Search accepts reference and issuing account code/name on the same split. GL Detail reports/exports structured facts. Existing Delete/correction permission, closed-period and reconciliation gates remain in force. Generic reversal preserves reference evidence; automatic replacement of a referenced instrument is blocked with instructions to reverse then enter a new reference. No stale accounting policy or delivery mutation workflow is introduced. See [payment contract](accounting/payment-references.md).


## P25-S3 check exceptions

Bank Reconciliation → Checks / Exceptions provides company/bank-scoped factual age, delivery and evidence review, linked Void/Reissue with required reason and confirmation, correction history and unresolved bank errors/differences. Canonical check correction and review services own atomic writes; reconciliation alone owns cleared state. Linked history cannot be deleted or edited. Typed table values, company formatting/state, independent vertical dividers, horizontal table scrolling and live permission gates apply. D04 stale-triggered accounting is unavailable. See [check contract](accounting/check-exceptions.md).


## P17-C13 Save coverage

All production panes/subpanes are audited in [pane Save coverage](ui/pane-save-coverage.md). Every editable draft has a visible Save route to the existing service; shared details state their owning save scope. Selected-tab Save labels/readiness propagate through composite panes to File/toolbar controls. Inventory Save requires an open item editor, Budget Save requires DRAFT, and read-only panes explain disabled Save. Explicit operational saves and import confirmations remain distinct from profile edits; no new persistence or accounting policy is introduced.

## P25-S4B policy configuration

Administration -> NMR Policies uses `NmrPolicyService` / company-owned `NmrPolicyVersion` (V81). New Version is blank; Save Policy Version publishes through selected-subpane File/toolbar routing. End Selected Version has its own Save End Date dialog; failed validation retains its inputs. Terms cannot be edited/deleted; visible retention and SCLX omission help explains why. These controls save configuration and factual audit only, with no seeded rate or accounting entry. See [scope and manual checks](P25-S4B-nmr-policy-configuration.md).


### P25-S4E entered NMR flags

Journal Save retains explicitly entered NMR flags. The current SCLX export and Import Save/File routes now preserve those line facts; preview includes the source marked-line count. Existing bookkeeping permission, conflict, company, period/reconciliation and atomicity controls apply. Optional policy versions retain their separate company-administration guard. No pane, table, command or draft scope is added. See [S4E contract](P25-S4E-nmr-line-portability.md).


### P25-S4F explicit NMR item detail

Journal Other Liabilities exposes a stable-ID NMR recipient choice. Selecting it explicitly designates that item; its linked liability line supplies account, fund and event. Save Entry/File Save writes all facts atomically through existing canonical entry/correction, with unchanged permissions, Delete/Reverse protections and dirty handling. Apply Existing Item retains the designation for a payment allocation. A blank recipient remains unclassified; an NMR line flag alone does not create an obligation.

Report Library **NMR Liabilities** is read-only and uses existing Export rather than Save. It shows cutoff item/recipient/event detail, full account/fund GL coverage and actionable legacy/gap transaction rows; controls never use truncated detail. SCLX Preview/Save preserves versioned recipient facts with existing exact item/correction relationships and explicit conflicts. See [S4F](P25-S4F-nmr-item-detail.md).

### P25-S4G settlement facts and period report

Journal Other Liabilities exposes optional **NMR movement** and **NMR evidence** columns. Both participate in dirty tracking and existing Save Entry/File Save; no independent Save or persistence is introduced. Merchant discharge requires Merchant on the exact linked Entry Line and a nonblank external evidence pointer. Apply Existing Item retains item/recipient only and leaves these new facts blank. Existing permissions, period/reconciliation, correction and audit controls apply.

Report Library **NMR Period Movements** uses Start/End dates and existing Generate/Export, typed transaction drill-through, remembered table state and company formatting. Summary/control totals remain complete with detail-limit disclosures. Corrections net their original category on their own dates; the corrections column is informational. SCLX Preview/Save preserves the versioned facts and Merchant links with explicit conflicts. See [S4G owner checks](P25-S4G-nmr-settlement-evidence.md).

### P25-S4H merchant receivable facts

Journal Receivables adds optional Merchant role, observed withholding/evidence and comma-separated 1-based payout/fee/NMR-discharge line references. Save Entry/File Save persists all facts with the transaction; cell commits protect drafts. Apply Existing Item leaves these facts blank. Existing permissions, ownership, correction/Delete/Reverse, closed-period and reconciliation protections remain authoritative. The touched subpane has an actual company-remembered controls/table divider and independent two-axis overflow. Observation editing uses company money formatting and preserves four-decimal precision; blank remains unknown, zero explicit.

Report Library **Merchant Receivable Movements** is read-only with Start/End, Generate/Export and owning-transaction drill-through. It derives full opening/gross/payout/fee/confirmed-discharge/remaining totals from existing canonical and supplemental effects. It shows latest uncancelled recorded observation/date/evidence without adding observations or treating them as a financial balance. Legacy/unexplained facts remain visible; detail limits disclose truncation and retain full totals/GL controls. Existing SCLX Preview Save preserves role, observation/evidence and exact component links with strict conflicts. See [S4H](P25-S4H-merchant-withholding.md).


## P25-S4I native Journal create retries

Journal Save Entry/File Save remains the sole shared accounting Save. One UUID per New draft prevents duplicate native creates, including a retry after a committed response was lost. In-flight Save/New/Edit/Delete and editor controls disable, shell capabilities update, and direct command routing is guarded. Failure retains the draft; changed input after an already accepted create is rejected until the saved transaction is opened or New starts a distinct entry. No new pane, menu entry, persistence path or permission is introduced. See [S4I](P25-S4I-nmr-acceptance.md).

## P25-S5B functional expenses

Journal Entry Lines **Expense function** uses the existing transaction-wide Save Entry and File/toolbar Save. AR/OA/FR are explicit expense-only choices; blank is Unclassified. Function-only commits protect drafts; copies/reload, permissions, busy guards and correction/protected-date rules apply. Four-decimal accounting precision survives cell editing and function-only Save while company display remains formatted. No new pane or independent Save is introduced.

Report Library **Functional Expenses** is read-only: select Start/End, Fund and Event, Run, Export, or Open Selected in Journal. It shows full function/Unclassified/GL totals, gross unknown diagnostics and disclosed detail limits. Existing formatted-table scrolling/company state apply. Generated expenses without explicit function input remain Unclassified. SCLX uses existing Preview/Save with strict supported facts and Keep target. See [S5B](P25-S5B-functional-expenses.md).

## P26-S1 acquisition Save and navigation

Asset Register exposes explicit acquisition route, BANK or existing debit choices, source transaction and full claimed/remaining amounts. Save Asset and File/toolbar Save share non-mutating preview, confirmation and asynchronous atomic acceptance. Busy Save/New/editor/table guards, request retention, visible errors, dirty protection, company formatting with exact four-decimal edit values and live BOOKKEEPING_WRITE permission gates apply. Open Acquisition in Journal performs real navigation. Remove Acquisition Link requires a reason and authoritative eligibility; retained-history explanation replaces physical Delete. Existing table/editor and register/history dividers preserve independently scrollable regions; table columns retain company layout. Existing SCLX Preview/Save handles portable links. See [S1](P26-S1-asset-acquisitions.md).


## P29-S2 work-pane composition

[Workspace simplification](P29-S2-workspace-simplification.md) governs the Inspector-free shell, menu/submenu styling, two-section maximum and overflow access in every destination and tab. Named views retain the owning controller, service, permission, Save scope and dirty-state behavior listed above.

## P29-C7 resizable control headers

Action/form headers expose their own horizontal resize handle in affected
production panels and nested Administration views. The original business body
retains its independent split, selection, draft, Save and permission behavior.
Each header has both-axis overflow and a company/database-scoped saved divider.
Journal's existing header divider is retained; title/status strips remain chrome.
See [audit and owner checks](P29-C7-resizable-panel-headers.md).

## P29-C8 overflow and review details

Tables support independent horizontal column access even with no rows. Existing
form ScrollPanes remain the single owner inside work tabs; inner viewports have
no whole-window minimum. Preferred-width grids scroll instead of squeezing their
fields; status/descriptive labels and action captions wrap. Event Accounting's
Journal/bank/lifecycle/scope statuses remain visible, and Closeout review facts
expands to show the unchanged details. These are read-only observations rather
than a close authorization or new accounting command.

## P29-C9 Period Close evidence hierarchy

Review Evidence, Draft References and Recorded Reviews are sibling tabs in Period
Close, backed by one existing evidence controller. Snapshot and Save actions stay
in Review Evidence; draft fields/references and retained history keep their
original independent splits. Shared Save follows valid draft capability in all
three evidence contexts, with unchanged permission, busy and stale-scope guards.
The top controls use one local both-axis scroll pane with wrapped status/period
text. The visible Import name retains the IMPORT_PREVIEW compatibility route.

Import account/profile refresh retains a compatible active profile by stable ID
for the same selected bank target. Changing targets or deactivating the profile
must not restore an incompatible choice. Preview and commit still use the
existing frozen-source/profile validation authority. See [Import workflow
regressions](P29-C10-import-workflow-coverage.md).

Journal Save publishes asynchronous completion through AppPanel/PanelHost to the
footer, while immediate command results remain compatible. Results from inactive
or replaced panel instances are ignored, and workspace changes clear prior footer
text without cancelling writes. Entry retains rejected drafts and displays the
service reason. See [C11 checks](P29-C11-journal-save-feedback.md).

P27-C9 Import Exchequer CSV opens an alternate review page with Proposed Entries, Edit Entry and Original Source/Diagnostics work pages. Back/Resume preserves edits. Delete Proposed Entry removes only an uncommitted proposal. Explicit Commit Reviewed Entries and global Save use the same guarded, source-checked atomic canonical import; successful entries are subsequently maintained in Journal. See [Exchequer CSV](P27-C9-exchequer-csv.md).

P27-C11 Journal Additional Details and Exchequer Edit Entry maintain informational transfer/check reference and source statement/incoming dates through the existing full Save. Transaction date shares the existing accounting date; reconciliation still owns bank-cleared flags. Import Proposed Entries exposes Split 1–4 columns plus a Show Splits action; the canonical batch commit preserves every meaningful source split. SCLX exports/imports the optional journalInformation-v1 extension. See [C11](P27-C11-journal-information.md).


P27-C15 Exchequer Edit Entry contextual Save routes to Apply Entry Changes,
validating/accepting that whole proposal without writing Journal. Proposed Entries
Save and Commit Reviewed Entries retain the existing atomic confirmation/commit.
Unapplied changes survive refresh but block that commit; Cancel restores the last
applied record. Grey source suggestions require real eligible IDs or explicit
optional clearing; exact unique matches may auto-resolve. Multi-select Delete
removes only selected transient proposals. See [C15](P27-C15-import-suggestions.md).

P27-C16 preserves grey import hints and invalid proposal rows through the
production text-contrast pass, including painted skin text and selected/reused
cells. This is presentation only; command routing and canonical writes remain
as specified above. See [C16](P27-C16-import-review.md).

P27-C17 CSV review Add links open existing Chart of Accounts, Funds, Budget
Categories, Events / Activities, Merchants or Payees tabs. They perform navigation,
not record writes or New against an existing target draft. Source edits survive;
returning reloads references in the original company/database while preserving
Updated markers. Existing target New/Save retains service/permission authority.
See [C17](P27-C17-lookup-add-navigation.md).

P27-C18 Budget Categories uses that activation boundary for caller-aware Return
(Import, Journal or the actual preceding workspace). Return only navigates; no
Save/discard or parallel navigation history is introduced. Its existing
company-scoped maintenance query includes active/inactive rows; activation/Show
All reset search, Refresh preserves search, all list reloads retain dirty editor
fields, and Save reveals the saved row. Empty/filter/load-error states differ.
Import retains its existing reference reload and draft/Updated-marker behavior.
See [C18](P27-C18-category-list-return.md).

C18 also applies caller-aware Return and draft-safe list refresh to the remaining
Import Add destinations: Chart of Accounts (through its interchange wrapper),
Funds, Events / Activities, Merchants and Payees / Counterparties. Small shared
UI helpers own return-button presentation and list feedback only; existing tab
activation, company-scoped services and record IDs retain all authority. Search
resets on entry/Show All/Save; Refresh retains search. Asynchronous loads retain
newer editor changes and ignore superseded results. Chart selection is retained;
no chart activation, New, Apply or Journal write occurs on navigation/refresh.
Maintenance includes inactive records while Import's eligible choice rules stay
authoritative. See [C18](P27-C18-category-list-return.md).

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
