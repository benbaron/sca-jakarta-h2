# Actionable error buttons

Chart JSON review now shows the reason import is blocked beside the import
controls. A chart-wide error belongs in that summary. A row error belongs on
the affected proposal, and its action navigates by source identity so sorting
does not change which account opens. Technical codes and original locations
remain in Validation Messages.

Use a remedy when the application knows the affected record or field and can
take the user to it safely. Use typed error codes and stable record IDs. Open
the relevant editor or review without writing data. Preserve pending work and
re-evaluate the result after correction. When there are two legitimate
resolutions, label both choices and explain their consequences. Errors with
ambiguous causes or no available target should show the facts and next step
without guessing a correction.

| Workflow inspected | Current behavior | Suggested remedy |
|---|---|---|
| [SCLX export](../src/main/java/org/nonprofitbookkeeping/ui/SclxExportCoordinator.java) | Failure window shows detailed record and ownership information. | Link a named bank link to **Banking → Accounts**, an offending journal entry to its editor, or an ownership issue to **Company Ownership Diagnostics**. Route by IDs carried by the validation result. |
| [Exchequer CSV review](../src/main/java/org/nonprofitbookkeeping/ui/ExchequerImportReviewPane.java) | Lookup fields already provide Add links and keep the review when the user returns. | Add **Fix account**, **Fix fund**, or **Review duplicates** to the batch blockers. Select the proposal and allocation before focusing its lookup. Reuse the existing Add flow from there. |
| [Journal](../src/main/java/org/nonprofitbookkeeping/ui/JournalWorkspacePanel.java) | Save validation reports errors and totals inline. Setup links are available separately. | Use **Go to line** for an invalid account, amount or dimension. Use **Open Period Close** for a closed date when the date and period are known. An imbalance can focus the amounts and show the difference without choosing which amount to change. |
| [Period Close](../src/main/java/org/nonprofitbookkeeping/ui/PeriodCloseRunsPanel.java) | The close action is gated by blockers, a current recorded review and warning reasons. Review Evidence is a separate tab. | Add **Open Review Evidence**, **Review warning**, or a source-record link next to the corresponding close blocker. Keep the period and company context. |
| [Banking and reconciliation](../src/main/java/org/nonprofitbookkeeping/ui/BankingWorkspacePanel.java) | The workspace already links to statement import, Journal correction and creation of a missing Journal entry. | Attach those actions to a specific unmatched statement or ledger row. Use **Review selected bank account** for a target mismatch and carry the bank account ID and statement context. |
| [SCLX and bank file import](../src/main/java/org/nonprofitbookkeeping/ui/ImportPreviewPanel.java) | Mapping and approval controls are available, while the disabled-import reason can summarize several prerequisites. | Add **Resolve mapping** for the exact source account or fund, **Review approvals** for incomplete confirmation, and **Preview again** when the source changed. Preserve completed choices that remain valid. |
| [Review Opening Balances](../src/main/java/org/nonprofitbookkeeping/ui/OpeningBalancesReview.java) | Company Setup shows the owning workspace for each check. | The workspace checks use the wizard cutover date. Return to Wizard refreshes the combined results after repair. |
| [Chart deletion](../src/main/java/org/nonprofitbookkeeping/ui/ChartOfAccountsPanel.java) | The deletion guard names protected reference categories. | Offer **Show child accounts** or **Open referencing records** when the service can supply precise IDs. Keep protection decisions in the service. |
| [Database recovery](../src/main/java/org/nonprofitbookkeeping/ui/DatabaseRecoveryPanel.java) | Retry, repair, select and create are already visible remedies. | Keep this pattern. Highlight Retry for a temporary open problem and the available recovery route for a verified migration failure. |

## Implemented remedies

| Workflow | Available action |
|---|---|
| Chart JSON import | A missing or invalid normal balance shows a red blocker with **Edit affected account**, which opens the affected proposal at **Normal balance**. If the JSON cannot be parsed into proposals, **Choose a corrected JSON file** opens the file step. |
| SCLX export | Ownership failures expose Company Ownership Diagnostics. A typed configured bank or Journal identity also opens that record. |
| Exchequer review | Fix account and Fix fund select the proposal and allocation. A possible duplicate reported at commit can open the identified Journal entry. |
| Journal | Go to line selects the missing lookup or invalid amount. For imbalance it opens the amount columns while the validation shows the difference. Closed-period errors use the existing exact-range link. |
| Period Close | Open Review Evidence retains the selected dates. Typed blockers can open readiness findings or the warning by ID. Readiness offers its existing source-record action. |
| Banking and reconciliation | Review a selected unmatched imported statement in statement review or open a selected Journal candidate. A statement target mismatch opens the configured bank account by ID. |
| SCLX and bank import | Resolve mapping selects the unresolved account/fund row. Review approvals focuses the pending confirmation. Preview again retains the existing SCLX draft choices. Bank re-preview uses the same source and the current configured selection. |
| Review Opening Balances | Review Selected Check opens the owning workspace and can select the exact record. Account, bank and open-item row menus open their records. Return to Wizard refreshes the same cutoff. |
| Chart deletion | Show child accounts and Open referencing records list concrete child, Journal and configured bank references. Other reference categories remain in the explanation until a safe record route is available. |
| Database recovery | Retry is the default for an ordinary open problem. A verified migration validation failure identifies the verification problem and emphasizes selecting an existing database. |

## Follow-up audit after the chart import fix

The audit scanned production JavaFX exception handlers, rejected-operation
messages and disabled-action explanations. The entries below trace each gap to
the handler and, for business-rule failures, the service that owns the check.
These findings are from source inspection. The chart import recovery paths have
separate JavaFX regression tests.

| Priority | Where the user gets stuck | Remedy to add |
|---|---|---|
| High | **Company Setup imports.** The SCLX review for Funds, Payees, Merchants, Banking, Events and Budget Categories renders diagnostics in a read-only text area. A file from the wrong setup section leaves the user in review with Cancel as the way back. [Review handler](../src/main/java/org/nonprofitbookkeeping/ui/SetupDataActions.java#L120) · [Section validation](../src/main/java/org/nonprofitbookkeeping/interchange/sclx/SetupDataTransfer.java#L78) | Offer **Choose another SCLX file** from the review. For a known record conflict, offer **Open existing record** with a return to the review. |
| High | **Company Setup clone.** Duplicate company codes and failed clone review or commit appear in the wizard status. The finish handler can reduce several blockers to the first message. [Wizard finish handler](../src/main/java/org/nonprofitbookkeeping/ui/CompanySetupWizard.java#L337) · [Clone validation](../src/main/java/org/nonprofitbookkeeping/interchange/sclx/CompanyCloneService.java#L96) | Offer **Edit company details** for code conflicts, **Review clone choices** for selection conflicts, and **Open Ownership Diagnostics** when the failure identifies an ownership issue. Preserve the entered profile and clone choices. |
| High | **Import → Preview SCLX and bank files.** Pre-preview exceptions clear the results. The mapping, approval and re-preview remedies rely on a preview having loaded. [SCLX handler](../src/main/java/org/nonprofitbookkeeping/ui/ImportPreviewPanel.java#L1773) · [Mapped bank CSV handler](../src/main/java/org/nonprofitbookkeeping/ui/ImportPreviewPanel.java#L2346) | Show **Choose corrected file** for source-format failures. For a known CSV mapping issue, focus the saved profile selector or open the existing mapping setup controls, retaining the bank account and reconciliation context. |
| High | **Banking → Reconcile.** Completion feedback can name a missing starting or ending balance, an inactive account, or unmatched entries. It describes the subpage in text. [Completion checks](../src/main/java/org/nonprofitbookkeeping/ui/BankingWorkspacePanel.java#L1202) | Add **Open Statement setup**, **Review account**, or **Show next unmatched entry** beside the blocker. Carry the selected bank account and reconciliation session. |
| High | **Journal correction and check reissue.** Journal correction failures route closed dates to Period Close, while completed or finalized reconciliation protection returns a text-only rejection. Checks / Exceptions has a general reconciliation action, but its failed correction does not route to the protecting session. [Journal handler](../src/main/java/org/nonprofitbookkeeping/ui/JournalWorkspacePanel.java#L1567) · [Check handler](../src/main/java/org/nonprofitbookkeeping/ui/CheckExceptionsPane.java#L411) · [Protection check](../src/main/java/org/nonprofitbookkeeping/service/TransactionCorrectionService.java#L411) | Return the protecting reconciliation ID and offer **Open reconciliation**. Show the authorized correction choices when the session is finalized. |
| Medium | **Chart JSON document-level validation.** A parsed donor JSON file with contradictory account or root lists reaches the proposal screen. Its document-level error offers Diagnostics, where the format problem is still read-only. [Remedy selection](../src/main/java/org/nonprofitbookkeeping/ui/CoaJsonReviewPane.java#L930) · [Donor checks](../src/main/java/org/nonprofitbookkeeping/interchange/coa/ChartOfAccountsJsonService.java#L1156) | Offer **Choose a corrected JSON file** for these typed validation messages as well as parser exceptions. |
| Medium | **User Admin.** A user or role with active assignments cannot be deactivated. The save error reports the assignment count and leaves the user in the editor. [Save handlers](../src/main/java/org/nonprofitbookkeeping/ui/UserAdminPanel.java#L363) · [User restriction](../src/main/java/org/nonprofitbookkeeping/service/UserAdminService.java#L157) | Offer **Review active assignments** filtered by the selected user or role. Include company context for assignments outside the current company. |
| Medium | **Draft chart and fund deletion.** Whole-chart and Fund delete screens give reference counts or categories. The single-account editor already opens known Journal and bank references. [Draft chart handler](../src/main/java/org/nonprofitbookkeeping/ui/ChartOfAccountsInterchangePanel.java#L305) · [Fund handler](../src/main/java/org/nonprofitbookkeeping/ui/FundsPanel.java#L375) · [Existing account link](../src/main/java/org/nonprofitbookkeeping/ui/ChartOfAccountsPanel.java#L820) | Show **Open referencing records** for known child, Journal and configured bank records. For retained history on a fund, focus **Active** and explain the retirement workflow. |
| Medium | **Manage Companies.** An eligible active chart-only company is told to choose Deactivate Company. For protected records, the review returns category names only. [Deletion handler](../src/main/java/org/nonprofitbookkeeping/ui/CompanyManagementPanel.java#L163) · [Deletion review](../src/main/java/org/nonprofitbookkeeping/service/CompanyAdminService.java#L444) | Offer **Deactivate Company** from the relevant blocker. For protected records, offer a read-only dependency review anchored on the selected company and respect its sign-in restrictions. |
| Medium | **Depreciation Runs.** The batch result carries the asset IDs and per-asset outcome messages. The panel shows counts and retry guidance, then reloads the general preview. [Batch completion](../src/main/java/org/nonprofitbookkeeping/ui/DepreciationRunsPanel.java#L245) · [Result record](../src/main/java/org/nonprofitbookkeeping/service/DepreciationPeriodBatchService.java#L306) | Retain the failed result rows and add **Open asset** in Asset Register. For a closed posting date, link to that period or focus the period choice. |
| Medium | **Inventory, Asset Register, Recognition and Merchant Settlement.** Invalid or inactive account or fund selections can reach the service and return through a generic save or preview error. The relevant selection or setup editor is separate from the error. [Inventory handler](../src/main/java/org/nonprofitbookkeeping/ui/InventoryPanel.java#L679) · [Asset handler](../src/main/java/org/nonprofitbookkeeping/ui/AssetsRegisterPanel.java#L620) · [Recognition handler](../src/main/java/org/nonprofitbookkeeping/ui/RecognitionAssistantPanel.java#L256) · [Settlement handler](../src/main/java/org/nonprofitbookkeeping/ui/MerchantSettlementAssistantPanel.java#L260) | Focus the exact account or fund selector when a different choice is needed. Offer **Open account** or **Open fund** for a saved record whose configuration needs review, and retain the pending operation. |
| Medium | **Budget Editor.** Overlapping all-funds and fund-specific lines produce a save error. The error describes the rule without identifying the conflicting row. [Save handler](../src/main/java/org/nonprofitbookkeeping/ui/BudgetEditorPanel.java#L414) · [Overlap check](../src/main/java/org/nonprofitbookkeeping/service/BudgetPlanService.java#L735) | Return the conflicting line identity and offer **Show conflicting line** within the same budget version. |
| Lower | **Database Transfer.** A destination that already exists reaches the generic failure dialog. The user can restart the operation from the toolbar. [Failure handler](../src/main/java/org/nonprofitbookkeeping/ui/DatabaseTransferCoordinator.java#L300) · [Destination checks](../src/main/java/org/nonprofitbookkeeping/persistence/DatabaseTransferService.java#L69) | Offer **Choose another destination**. For a restore, retain the selected backup and revalidate the new target. |

For ordinary form validation, focus the invalid field on the existing page.
For a protected record, navigate to the record or its evidence and keep the
existing write protections in force. Use typed failures with stable company,
record and date identifiers. Re-entering the originating workspace should
restore the draft and rerun the relevant validation before another save.

### Implemented follow-up

| Workflow | Recovery in the application |
|---|---|
| Company Setup imports | Choose another SCLX file from the inline review. Open known matching local records, then resume review, or explicitly keep the existing records and preview again before committing. |
| Company Setup clone | Edit company details or review the clone choices from the error. For a reported ownership blocker, open Ownership Diagnostics and use Return to Wizard to resume. |
| SCLX and bank file preview | Choose a corrected source when a preview cannot be built. Mapped bank CSV also offers to focus the saved mapping profile. |
| Reconciliation completion | Follow the blocker to the account, statement balance or next unmatched row. The selected account and reconciliation stay in context. |
| Journal correction and check reissue | Open the exact finalized session. A completed legacy reconciliation opens read-only protection details for the Journal entry, with the statement date and source format. |
| Chart JSON document structure | Return to file selection from contradictory account, name, root or effective-side diagnostics. Choose and review the corrected file before importing. |
| User and role deactivation | Review the active assignments for the affected user or role. The action lists other companies with blocking assignments and opens the relevant rows available in the current company. |
| Draft chart and fund deletion | Open known referencing children, Journal entries and configured bank accounts. The Fund panel also focuses Active when an unused delete is blocked and the fund should be retired. |
| Manage Companies | Deactivate an otherwise eligible active company from its deletion feedback. Open a read-only review of protected records for other blockers. |
| Depreciation Runs | The Failed Assets view retains the last failed rows, links to the asset, and links to a known closed accounting range. |
| Inventory, Asset Register, Recognition and Merchant Settlement | Focus the relevant available account or fund selector, or open the saved account or fund for review. The original form retains its edits. |
| Budget Editor | Open the saved overlapping lines in the same budget version, with their category, scope, period and amount. Return to the pending amount in the editor. |
| Database Transfer | Choose another destination after a collision. Restore retains the selected backup and confirms and validates the new destination. |
