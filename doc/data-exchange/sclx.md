# SCLX company-data interchange contract

P27-C8 supersedes the earlier single-selected-chart export restriction: active-company export includes **all company-owned charts and accounts**, including DRAFT, RETIRED, unused charts and inactive accounts. SCLX stays 1.3; named chart/status/selection and complete membership are carried in the documented application `charts` version-1 extension. UUID-qualified account identities keep equal codes in different charts distinct. Legacy files without the extension retain single-chart import mapping. Foreign ownership still blocks export. See [C8 wire contract and owner checks](../P27-C8-sclx-all-charts.md). Historical single-chart restrictions below describe prior files/behavior, not current all-chart export.

P27-C4 makes export-failure details fully wrapped, selectable and scrollable in a resizable dialog. Bank-ledger chart failures identify the configured bank account and direct review to Banking / Bank accounts and Company Admin. No bank link or history is automatically changed; see [banking export diagnosis](../P27-C4-banking-export-diagnostics.md).

P27-C3 clarifies selected-chart identity: guards compare persisted chart/company IDs across Hibernate proxy boundaries. New Journal choices use that same selected chart. Genuine different-chart references remain blocking errors with record/chart context; codes are never silently remapped and history is not rewritten. See [Journal/SCLX chart consistency](../P27-C3-sclx-chart-consistency.md).

## 1. Purpose and authority

This document governs SCLX import and export for the SCA Bookkeeping Program. SCLX is a portable, company-level business-data format. It is not a database backup, a Chart of Accounts-only document, or a bank-statement format.

The authoritative application data remains the current H2 database and the canonical services described in `doc/persistence-authority-inventory.md`. The donor repository is compatibility evidence only. P15 uses donor commit `c697630ec1f784ebe8338d7300da6c9ac801b180`.

Normative terms **MUST**, **MUST NOT**, **SHOULD**, and **MAY** have their ordinary requirements meaning.

## 2. Format identification and versions

An SCLX document is UTF-8 JSON whose root object contains both:

- `"format": "SCLX"`, matched exactly after JSON string decoding; and
- a supported `version` string.

Filename and extension are hints only. A `.sclx` or `.json` suffix never overrides root content.

Readers MUST accept versions `1.0`, `1.2`, and `1.3`. Unknown, missing, malformed, pre-1.0, and future versions are blocking errors. Readers MAY tolerate unknown bounded fields for forward compatibility, but MUST warn and MUST NOT interpret them as canonical data.

Writers MUST emit SCLX `1.3`. Writers MUST NOT emit 1.0 or 1.2.

Scoped exchanges also use the SCLX 1.3 envelope. Funds, Payees / Counterparties, Merchants, Banking, Events / Activities and Budget Categories expose their own import and export commands. Bank CSV mapping profiles carry a version-1 `bankCsvMappingProfile` application extension and load through **Save CSV Profile…** for the selected bank account. [Scoped file formats and examples](json-file-formats.md)

## 3. Active-company scope

SCLX export represents exactly one selected active company. Export MUST fail before writing when any included record has no unambiguous ownership path to that company or references a record owned by another company.

The intended supported business scope is:

- company/organization identity and fiscal settings;
- every chart and account owned by the selected company, including unused/inactive/retired records;
- funds and fund hierarchy;
- budget categories, plans, and lines;
- activities, counterparties, and merchants used by included company records;
- canonical `Txn` and `TxnSplit` history, correction links, and supported supplemental lines;
- company bank configuration, reviewed bank-statement facts, import issues, matching/reconciliation facts, and cleared state;
- fixed assets and completed depreciation runs;
- inventory items and movements;
- company period-close ranges and factual close/reopen history; and
- factual audit events that can be proven to belong to the selected company.

P15-S0 found that several current tables lack an unambiguous company owner. Those sections MUST remain blocked from active-company export until the nondestructive P15-S1 ownership migration and cross-company checks are complete. The detailed audit is in `doc/persistence-authority-inventory.md`.

## 4. Explicit exclusions

SCLX MUST NOT contain:

- application users, password hashes, authentication credentials, roles, or login state;
- JavaFX layout, table, divider, recent-company, or other UI preferences;
- Flyway history, H2 internals, JDBC URLs, database passwords, or database file paths;
- source-machine absolute paths;
- raw document attachments or arbitrary executable content;
- the compatibility `JournalTransaction`/`PostingLine` ledger as a second authority;
- compatibility open-item or former Schedules authority;
- generic Import/Export Jobs or a generic durable job log; or
- records belonging to another company.

Unsupported donor sections MUST be reported by section and count. When a section is an array, preview
MUST also identify each unsupported record by its stable source path so an explicit record-level
disposition can remove only the selected record. Unsupported facts MUST NOT be silently converted into
unrelated application concepts.

## 5. Portable identity and references

Portable identities MUST be stable external strings, not local numeric primary keys. Each exported object type MUST use a documented identity such as company code plus format-owned external ID, account code, fund code, or another stable business key.

Canonical transactions, counterparties, merchants, banks, configured bank accounts, reviewed import batches, statement lines, import issues, fixed assets, and completed depreciation runs use durable UUID `portableId` values assigned independently of local numeric primary keys. Reconciliation sessions and matches use UUID portable identities enforced directly on their native tables. Existing rows receive identities during the nondestructive migration sequence, and new rows receive them at creation or from database defaults. SCLX identities namespace those UUIDs by company. Mutable names, account labels, source paths, and local row numbers are presentation or provenance data and never durable identity. Budget plans use company code, fiscal year, and version code; budget lines use their plan identity plus category code, optional fund identity, and optional period month.

The current deterministic snapshot writes every company-owned budget plan and line. Budget lines preserve `categoryCode`, optional fund reference, optional `periodMonth`, and exact `BigDecimal` amount; the current normalized budget model has no direct account relation, so `accountId` remains absent rather than being inferred. Canonical transactions preserve status, deterministic debit/credit lines, and explicit `REVERSAL` or `REPLACEMENT` correction relationships. Transaction-line ordinals are assigned only after sorting by stable business content and never by a serialized database identifier. Supplemental-detail identities similarly use the exported transaction identity plus a deterministic transaction-local ordinal after sorting by persisted line order and exported business content. Company activities use company code plus activity code as their portable identity, and transaction-line `activityId` values resolve to the exported activity extension. Company counterparties and merchants use company-scoped UUID identities. A transaction header payee is repeated as the standard `counterpartyId` on each exported transaction line, while line-level merchant relationships are preserved separately under the governed party extension.

`FixedAsset` and `FixedAssetDepreciationRun` each have an intrinsic UUID portable identity. A fixed asset identity never uses `fixed_asset.id`, asset name, account name, fund name, or a mutable combination of asset fields. A completed depreciation-run identity never uses `fixed_asset_depreciation_run.id` and is independent of the linked canonical transaction identity; the transaction reference describes accounting provenance rather than serving as the run identity.

`extensions.scaJakartaH2.fixedAssets` version 1 is included in selected-company SCLX 1.3 export. It contains `assets` and `depreciationRuns`. Asset entries preserve the intrinsic asset identity, name, acquisition date and cost, salvage value, useful life, depreciation method, opening accumulated depreciation, status, notes, creation/update timestamps, and references to the selected active chart's asset, accumulated-depreciation, and depreciation-expense accounts plus the company-owned fund. Completed-run entries preserve their intrinsic run identity, asset reference, run date, positive depreciation amount, canonical transaction reference, notes, and creation timestamp. Local numeric IDs and mutable labels are never emitted as references. Cross-company assets, accounts, funds, runs, or transaction provenance are blocking export errors.

Within a document:

- every required identity MUST be present and nonblank;
- identities MUST be unique within their entity type and namespace;
- every reference MUST resolve to exactly one included object or an explicitly selected local mapping;
- references MUST NOT resolve across companies; and
- local H2 IDs MUST NOT be serialized as portable identities.

An import preview classifies incoming records as:

- `NEW`: no local external identity exists;
- `IDENTICAL`: the same external identity and normalized content already exist;
- `CONFLICT`: the identity exists but normalized content differs;
- `DUPLICATE`: the input repeats an identity or canonical transaction fingerprint; or
- `UNRESOLVED`: a required reference or mapping is missing.

`IDENTICAL` records are idempotent skips. `CONFLICT`, unresolved required references, and exact duplicates are blocking until an explicit supported resolution is selected. Probable duplicates are warnings requiring review.

Source-specific identity lookup is not allowed to hide an already-persisted intrinsic portable UUID.
When no matching `interchange_identity` row exists, preview also checks the incoming intrinsic UUID (or
the governed deterministic fallback used by older donor identities) against the native company-owned
record. An identical counterparty or merchant is reused and receives the missing source identity in the
same import transaction. Differing native records enter the same record-level **Keep target** / **Take
SCLX** conflict workflow; protected accounting-history types do not offer an unsafe source replacement.
A native UUID owned by another company remains a blocking ownership conflict. Commit rechecks the native
UUID, local record, and company owner inside the caller-owned transaction before any imported business
write, so a stale preview cannot fall through to a database uniqueness violation.

## 6. Account-reference modes

SCLX 1.3 retains `BANK` as the portable account `type` token for compatibility. Internally the token maps to `AccountType.ASSET` plus `AccountFunction.BANK`; the independent account `subtype` continues to carry `CASH` or another financial/schedule classification. Export maps any internal `BANK`-function account back to portable type `BANK`. This permits `ASSET :: BANK :: !CASH` without changing the SCLX 1.3 wire contract.

Import supports exactly two account-reference modes:

### 6.1 `AS_IS`

The SCLX account reference is resolved without translation. For a new or empty target company, the imported chart may create the referenced accounts under the governed Chart of Accounts rules. For an existing company, a direct resolution is limited to an already imported identical identity; all other reuse is displayed as an explicit mapping.

### 6.2 `MAPPED`

The user supplies an explicit source-to-target account mapping. Every used source account reference MUST map to one active target account. The preview MUST display every mapping and every unmapped or multiply mapped source reference. Mapping MUST NOT be inferred solely from account names.

The selected mode and complete effective mapping MUST be included in the operation result and factual audit record.

The production existing-company option is a nondestructive, identity-aware merge. Existing unrelated
transactions, budgets, parties/merchants, banking, assets, inventory, reconciliation, period-close facts,
and audit history do not block import merely because they exist.
Preview distinguishes `CREATE` from `MAPPED`, offers only type/balance/active/posting-compatible target
choices, and requires a fresh preview plus explicit approval of the complete effective mapping. The
**Target / Select** cell is a combo box whenever one or more safe alternate targets exist; its initial
value is the preview's default, and selecting another target has no effect until **Re-preview with SCLX
Choices** recomputes the complete preview. The mapping Detail cell wraps and retains a full-text tooltip
while the table keeps normal horizontal scrolling. The
import preserves target organization settings and chart metadata, records durable SCLX identities for
reused accounts/funds, and adds the remaining governed graph atomically. A direct ownerless Activity
assigned to the selected active import company is treated as target master data, not evidence of a
different historical company. An identical code/name/active Activity is reused and receives the incoming
durable identity. Every governed identity is classified independently: `IDENTICAL` is reused without a
write, `NEW` is imported, and `CONFLICT` requires a record-by-record **Keep target** or **Take SCLX**
choice followed by a fresh preview. **Take SCLX** is offered only where the canonical writer can safely
apply the incoming master-data version; protected accounting-history records explain why that choice is
unavailable. Cross-company ownership, closed-period, finalized-reconciliation, incompatible account/fund
mapping, period-overlap, and unresolved-reference conflicts remain blocking integrity rules.
Any non-identical import into a populated target also requires the explicit **Import into existing
company (preserve settings)** confirmation; mapping approval does not imply that broader consent.

## 7. Transactions, zero values, and generated balancing lines

Canonical imported transactions MUST be balanced, have at least two nonzero posting lines, and satisfy current transaction, closed-period, correction, and reconciliation protections.

The reader recognizes the bounded SCLX 1.3 dialect emitted by the governed donor workbook exporter.
Compatibility normalization occurs after strict JSON/version parsing and before structure validation; the
SHA-256 remains the hash of the exact source bytes. Preview and final confirmation report every applied
decision with stable `SCLX_DONOR_*` codes.

The compatibility boundary:

- accepts a numeric `exportedAt` only as exact epoch seconds with at most nanosecond precision and
  normalizes it to RFC 3339 UTC;
- maps donor account aliases (`Number`, `Name`, `Type`, `Parent`, `IncreaseSide`, and
  `OpeningBalance`) and donor fund defaults to canonical import fields, including the donor account-type
  alias `REVENUE` as canonical `INCOME`;
- maps donor `people` to canonical counterparties and preserves transaction person links;
- converts donor `[year, month, day]` arrays to ISO dates and donor `POSTED` status to canonical
  `ENTERED`;
- preserves donor transaction references in the canonical transaction memo;
- assigns otherwise fundless donor transaction lines to the uniquely named `General Fund`, and blocks
  when that fund cannot be identified;
- preserves the target company's currency and fiscal-year start when the donor omits those settings; and
- skips noncanonical donor budget shells only when every contained amount is zero, while removing their
  workbook-only transaction annotations. A non-zero donor budget remains blocking.

Donor transaction rows with no nonzero posting lines are workbook annotations, not ledger facts. They
are removed before transaction-date validation and reported as
`SCLX_DONOR_NONPOSTING_TRANSACTIONS_SKIPPED`. A missing or invalid date on a transaction that does have a
posting line remains a blocking canonical error.

Populated unsupported donor root sections remain blocking. Array entries are reported at paths such as
`$.assets[0]`, so **Drop record** can be applied to exactly one entry; they are never silently
reinterpreted as unrelated canonical data.

The owner-supplied standalone workbook bridge follows the same boundary. Its assumed Cash/Asset
counter-entry is a generated line inside the owning unbalanced transaction, never another top-level
transaction. It exports only dated posting transactions within the workbook reporting period, emits
canonical `INCOME` rather than `REVENUE`, omits empty donor budget shells, and emits supplemental detail
only when a workbook ledger reference resolves to an exported transaction. Workbook schedules that lack
the account, fund, date, depreciation, or transaction linkage required for a lossless canonical record
are excluded and disclosed instead of guessed.

## 8. Application extensions

Readers MAY preserve unknown extension namespaces for a same-operation round trip, provided they were bounded, preserved exactly, and reported.

Standard SCLX fields MUST be used when they can faithfully express the fact. Extensions MUST NOT duplicate or override standard fields.

### 8.1 Activities extension

`extensions.scaJakartaH2.activities` is an array containing every activity owned by the selected company, including inactive activities needed for historical interpretation. Entries are ordered by activity code and contain exactly:

- `activityId`: `activity:<company-code>:<activity-code>` using the governed portable-identity encoding;
- `code`: the company-scoped activity code;
- `name`: the activity display name; and
- `active`: the persisted active/inactive state.

A canonical transaction line with an activity writes `activityId` in the standard transaction-line DTO. Every nonblank `activityId` MUST resolve to exactly one entry in this extension. Duplicate activity identities, cross-company activities, malformed entries, and unresolved references are blocking export errors. Activity records contribute to the operation entity counts, and the `ACTIVITIES` section is no longer reported as deferred.

P21-S1 Activity administration does not replace this interchange addressing rule. The local H2 `Activity.id` is the stable identity used by Journal relationships and administration edits, while SCLX continues to derive the exported portable address from the selected company and the Activity's **current** code. Renaming an Activity therefore updates the next exported `activityId` and every exported transaction-line reference consistently without changing `TxnSplit.activity_id`. Source-specific `interchange_identity` rows remain durable import/idempotency traceability linked to the local Activity ID; they are not a second current Activity identity. Because deleting such a row would sever that traceability, an Activity with an Activity `interchange_identity` may be deactivated but is not physically deletable.

### 8.2 Counterparties and merchants extension

`extensions.scaJakartaH2.counterparties` is an object with exactly three arrays:

- `counterparties`: every counterparty owned by the selected company, including inactive records. Each entry contains `counterpartyId`, `displayName`, `kind`, nullable `email`, nullable `phone`, nullable `notes`, and `active`.
- `merchants`: every merchant owned by the selected company, including inactive records. Each entry contains `merchantId`, `name`, nullable `notes`, and `active`.
- `transactionLineMerchants`: line-level merchant relationships. Each entry contains `lineId` and `merchantId`.

Counterparty identities use `counterparty:<company-code>:<portable-uuid>` and merchant identities use `merchant:<company-code>:<portable-uuid>`. Arrays are ordered by portable identity, and line-merchant links are ordered by transaction-line identity. Mutable names are presentation data only.

When a canonical transaction has a header payee, each exported transaction line writes that payee's `counterpartyId`. This repetition is intentional because the governed export DTO carries the standard counterparty reference on transaction lines rather than the transaction header. A line-level `Merchant` is not collapsed into that counterparty reference; it is preserved by `transactionLineMerchants`, allowing both relationships to coexist.

Every nonblank transaction-line `counterpartyId` MUST resolve to exactly one exported counterparty. Every merchant link MUST resolve to exactly one exported transaction line and one exported merchant, and a line may have at most one merchant link. Duplicate identities, malformed extension objects, omitted referenced masters, and cross-company relationships are blocking export errors. Counterparties and merchants contribute separately to export counts, and the `COUNTERPARTIES` section is no longer reported as deferred.

### 8.3 Supplemental transaction details extension

`extensions.scaJakartaH2.supplementalDetails` is an array containing every persisted `TxnSupplementalLine` whose canonical transaction belongs to the selected company. Each entry contains the following base fields, plus the optional versioned `lifecycle` object described below:

- `supplementalDetailId`: `supplemental-detail:<transaction-id>:<ordinal>` using the governed portable-identity encoding;
- `transactionId`: the canonical exported transaction identity;
- `lineOrder`: the persisted non-negative transaction-local display order;
- `kind`: one of `RECEIVABLE`, `PAYABLE`, `PREPAID_EXPENSE`, `DEFERRED_REVENUE`, `OTHER_ASSET`, or `OTHER_LIABILITY`;
- nullable `entryRef`, `counterparty`, `reference`, and `notes` text;
- required `description`;
- non-negative exact decimal `amount`;
- nullable `dueDate`; and
- nullable paired `startDate` and `endDate`.

The supplemental-detail identity never uses `txn_supplemental_line.id`. Details are grouped by canonical transaction, sorted by persisted `lineOrder` and then by all exported business fields, and assigned a positive deterministic ordinal. Lifecycle-linked rows additionally sort by item UUID, effect and canonical linked-split order. Exact duplicate rows remain byte deterministic because their exported content is identical and only the sequential ordinal distinguishes them.

Every `transactionId` MUST resolve to exactly one exported canonical transaction. Both start and end dates are present or absent together, and start MUST NOT follow end. Negative amounts, unsupported kinds, duplicate identities, malformed fields, cross-company transactions, and details whose transaction is outside the selected snapshot are blocking export errors. Supplemental details contribute to export counts, and `SUPPLEMENTAL_DETAILS` is no longer reported as deferred.

### 8.4 Bank configuration extension

`extensions.scaJakartaH2.bankConfiguration` is an object with exactly `banks` and `accounts` arrays. It contains every selected-company bank and configured bank account, including inactive records needed to interpret history. Bank entries preserve durable `bankId`, name, routing/contact/address fields, notes, and active state. Configured-account entries preserve durable `bankAccountId`, optional bank and ledger-account references, labels, masking and last-four display data, opening date and balance, supported statement-import format, OFX bank/account identifiers, notes, and active state.

Bank and configured-account arrays are ordered by durable UUID identity. Every optional `bankId` and `ledgerAccountId` MUST resolve within the selected-company snapshot. Mutable institution names, configured-account labels, and masked numbers are presentation data only. Duplicate identities, cross-company ownership, inactive-chart ledger references, malformed fields, and unresolved references are blocking export errors. Banks and configured bank accounts contribute separately to export counts, and `BANK_CONFIGURATION` is no longer reported as deferred.

### 8.5 Reviewed bank-statement facts extension

`extensions.scaJakartaH2.bankStatementFacts` is an object with exactly four arrays: `importBatches`, `statementLines`, `issues`, and `transactionLineClearance`. Import batches preserve durable identity, optional configured-account reference, source filename and SHA-256 or equivalent persisted hash, source format, optional variant/version/encoding, source institution/bank/account/type, currency, statement dates and balances, configured-account match/confirmation facts, review status and timestamps, line/accept/reject/issue counts, and notes. Statement lines additionally preserve optional currency and correction action/reference facts. The source filesystem path and importing-user identity are explicitly excluded. Older SCLX documents that omit the P15-S6 metadata remain valid and import those fields as absent/false.

Statement lines preserve durable identity and batch/account references plus the persisted source row, FITID or source transaction ID, deterministic fingerprint, statement account identifier, transaction and posted dates, exact amount, transaction type, name, memo, check/reference values, review status, disposition note, and optional accepted or matched canonical transaction references. Import issues preserve severity, code, message, source row, timestamps, and their batch/statement references. Transaction-line clearance entries preserve only non-default clearance facts: exported line identity, cleared flag/date, and optional reviewed statement-line reference.

Arrays are ordered by durable identity or exported transaction-line identity. Every reference MUST resolve within the selected-company export; `ACCEPTED` statement lines require an accepted transaction, `MATCHED` lines require a matched transaction, and each transaction line may have at most one clearance entry. Duplicate identities, cross-company facts, malformed status/format values, negative counts, omitted masters, and unresolved references are blocking export errors. Batches, statement lines, and issues contribute to entity counts; clearance entries are relationships rather than additional entities. `BANK_STATEMENT_FACTS` is no longer reported as deferred.

### 8.6 Reconciliation extension

`extensions.scaJakartaH2.reconciliation` is an object with exactly `sessions` and `matches` arrays. Sessions preserve durable identity, configured-account reference, statement date range and optional ending balance, mismatch policy, lifecycle status, notes, beginning/book/cleared/difference balances, and timestamps. Matches preserve durable identity, session reference, optional statement-line and transaction-line references, match status, resolution note, and timestamps. At least one statement-line or transaction-line reference is required for every match.

Sessions and matches are ordered by durable UUID identity. Date ranges, policies, statuses, ownership, and all references are strictly validated. Duplicate identities, cross-company sessions, matches outside an exported session, and references to omitted statement or transaction lines are blocking export errors. Sessions and matches contribute separately to export counts, and `RECONCILIATION` is no longer reported as deferred.

### 8.7 Fixed assets and completed depreciation extension

`extensions.scaJakartaH2.fixedAssets` is an object with exactly `assets` and `depreciationRuns` arrays. It contains every fixed asset owned by the selected company, including inactive and disposed records needed to interpret history, plus every completed depreciation run for those assets. It does not create future schedules or inferred depreciation entries.

Each asset entry contains exactly `assetId`, `assetAccountId`, `accumulatedDepreciationAccountId`, `depreciationExpenseAccountId`, `fundId`, `name`, `acquisitionDate`, `acquisitionCost`, `salvageValue`, `usefulLifeMonths`, `depreciationMethod`, `openingAccumulatedDepreciation`, `status`, nullable `notes`, `createdAt`, and `updatedAt`. Each depreciation-run entry contains exactly `depreciationRunId`, `assetId`, `runDate`, `depreciationAmount`, `transactionId`, nullable `notes`, and `createdAt`. Current book value and total accumulated depreciation remain derived from the persisted opening amount and completed runs; they are not serialized as a second accounting authority.

Asset and run arrays are ordered by their intrinsic UUID portable identities. Every account reference MUST resolve to the selected company's exported active chart, every fund reference MUST resolve to an exported company fund, every run MUST resolve to an exported fixed asset, and every run transaction MUST resolve to the canonical transaction created for that completed run. The run keeps its own identity; `transactionId` is accounting provenance and never substitutes for `depreciationRunId`. Local numeric IDs, mutable names, and content-derived ordinals are prohibited as portable identity.

Negative costs, salvage outside zero through acquisition cost, unsupported useful lives or methods, nonpositive run amounts, duplicate identities, cross-company records, and unresolved references are blocking export errors. Fixed assets and completed depreciation runs contribute separately to export counts, and `FIXED_ASSETS` is no longer reported as deferred.

### 8.8 Inventory extension

`extensions.scaJakartaH2.inventory` contains the selected company's inventory items and movement history. Current exports write extension version 2 with weighted-average valuation fields. Import also accepts version 1. Items and movements use intrinsic UUID portable identities and retain account, fund, quantity, value, status, condition, transaction provenance, timestamps and notes. Cross-company records and unresolved account, fund, item or canonical transaction references block export. [Inventory extension fields](inventory-sclx.md) · [Sample SCLX file](samples/inventory.sclx)

### 8.9 Period-close extension

`extensions.scaJakartaH2.periodClose` version 1 contains authoritative calculated or custom close ranges and their factual close/reopen events. Ranges and events use their intrinsic UUID identities namespaced by company. Range status, close and reopen actors/timestamps/reasons, event type, and event-to-range references are preserved. Legacy accounting-period and close-run compatibility records are not substituted for this authority.

### 8.10 Factual audit-history extension

`extensions.scaJakartaH2.auditHistory` version 1 contains every `AuditEvent` whose `company_id` is the selected company. It contains one `events` array. Each entry contains `auditEventId`, `occurredAt`, `actor`, `actionType`, `entityType`, optional `entityId`, `summary`, optional `beforeValue`, optional `afterValue`, and optional `reason`.

`auditEventId` is `audit-event:<company-code>:<portable-uuid>` using the intrinsic UUID added to `audit_event`; it never uses `audit_event.id`, a mutable summary, or the polymorphic `entityId`. Events are ordered by `occurredAt` and then portable UUID. The polymorphic entity type and identifier are preserved as factual subject text and are not rewritten into a reference to an unrelated SCLX object. This prevents a legacy local ID from being presented as a portable foreign key.

Application-global audit rows, unresolved historical rows with no company owner, legacy `ApprovalAuditRecord` workflow records, users, roles, authentication facts, and UI state are not included. Duplicate identities, blank required fields, unsupported extension fields, and any event owned by another company are blocking export errors. Audit events contribute to exact entity counts, and `AUDIT_HISTORY` is no longer reported as deferred.

## 9. Deterministic SCLX 1.3 output

For a fixed export request, fixed operation timestamp, and unchanged database state, output bytes MUST be identical.

The following are fixed:

- root field order;
- array order;
- money format;
- date and time zone;
- Unicode NFC normalization; and
- the `exportedAt` fixed once at operation start and supplied to the serializer.

A repeat initiated later normally has a different `exportedAt`; callers that require byte comparison MUST use the same explicit export context. The operation result MUST separately report the SHA-256 hash of the exact final bytes.

## 10. Atomic writing and overwrite protection

Export MUST:

1. validate the complete document before opening the destination;
2. reject a destination that is a directory, symlink escape, active database file, or otherwise prohibited path;
3. refuse to replace an existing file unless the user explicitly confirms overwrite;
4. write to a uniquely named temporary file in the destination directory;
5. flush and close the temporary file and request durable sync where supported;
6. compute SHA-256 from the bytes that will be committed;
7. atomically move the temporary file into place when supported, with a safe same-directory fallback; and
8. remove the temporary file after any failure.

A failed export MUST leave the pre-existing destination unchanged.

### 10.1 Production selected-company export route

The production File menu exposes **Export Active Company to SCLX…** only when an active database and selected company are available. The action uses the current `SclxFileExportService`; it does not serialize panel state, reuse the database-transfer service, or open a generic Import/Export Jobs surface.

The file chooser is labeled **SCLX Active Company Files** and normalizes the destination to `.sclx`. Replacing an existing file requires explicit confirmation that names the exact destination. The export runs away from the JavaFX application thread and the menu action remains disabled while it is running.

The completion result displays the selected company code, SCLX version, fixed operation timestamp, exact destination, byte count, SHA-256, included record counts, warning count, governed deferred sections, and explicit exclusions. Deferred sections remain visible warnings until their P15-S4 mapping is implemented; the UI MUST NOT imply that those records were exported.

### 10.2 Production non-mutating import-preview route

The production **Import Preview** workspace exposes **Preview SCLX…**. Its open chooser is labeled
**SCLX Active Company Files** and accepts `.sclx` and `.json` candidates, but recognition remains
content-based: the root format and supported version are authoritative.

The JavaFX action captures the selected target company before background work begins and calls
`SclxImportPreviewService` through the shell-owned composition root. Preview parses and validates the
bounded source, performs one read-only target-company query, and makes no H2 changes. The workspace
shows:

- exact entity counts by governed section plus total entities, references, relationships, and unsupported sections;
- every external identity disposition as `NEW`, `IDENTICAL`, or `CONFLICT`, with a record-by-record
  winner selector for each conflict and explicit availability of the source winner;
- every account and fund mapping with `CREATE`, `AS_IS`, `MAPPED`, `CONFLICT`, or `UNRESOLVED` resolution
  and a **Target / Select** combo for every safe alternate target;
- transaction posting-line, zero-value-line, balance, closed-period, and finalized-reconciliation diagnostics; and
- every warning and blocking error in a two-column table with its stable code/source path and a
  disposition combo.

The message disposition defaults to **No change**. **Ignore** is available only for nonblocking
messages; it cannot bypass a canonical invariant. **Make suggested correction** is available only for a
bounded correction implemented by policy. **Drop record** removes the nearest explicitly identified
array record (or the identified root section) from the in-memory import view. The source file remains
unchanged. **Re-preview with SCLX Choices** applies message dispositions, mapping targets, and conflict
winners together, then reparses and revalidates from the exact source bytes. An unsupported selection or
a message that changed identity becomes a new blocking diagnostic rather than being silently accepted.
The retained preview records every effective non-default disposition, and commit reuses those decisions
while re-reading the same SHA-256 source.

The status text names the source, SCLX version, explicit target company, recommended account mode,
new/mapped/identical/error totals, and whether the preview is blocked. It always states that no data was
changed. The existing COA commit action is disabled after an SCLX preview. C1 initially exposed no
SCLX commit control; C10 enables the complete commit only after every exported section has a governed
canonical writer.

### 10.3 P15-S5-C2 core transactional-import boundary

`SclxImportCommitService` re-reads and re-previews the exact source immediately before commit. A
changed SHA-256, changed target company, blocking validation message, non-empty unsupported section,
or newly populated target prevents the operation from entering its transaction. The first core
boundary supports only:

- the source organization profile applied to the explicit existing target while retaining the
  target company code;
- the active Chart of Accounts metadata, accounts, and account hierarchy under `AS_IS` rules;
- funds and fund hierarchy under `AS_IS` rules; and
- balanced `ENTERED` canonical transactions whose nonzero lines resolve to those accounts and funds.

Accounts and funds are written parent-before-child. Canonical transactions are created through the
caller-owned transaction overload of `TransactionEntryService`, so command validation, ownership,
closed-period protection, signed split conversion, and factual transaction audit behavior remain in
the established accounting service. Zero-value source lines are not posted, but their identical
external identity may be recorded without a local row so a repeated import remains deterministic.

The organization, every created account/fund/transaction/posted line, and every deliberately skipped
zero line receive a source-specific `interchange_identity` in the same transaction. A successful
operation writes one company-owned `SCLX_CORE_IMPORTED` factual audit event containing the source,
version, SHA-256, and counts. An identical second import is a committed no-op and creates no duplicate
business rows, identities, or operation audit event.

Target-setting preservation applies only to an active Chart of Accounts that actually exists. If a
populated target company has no active chart, import creates one and assigns its required name,
version, owner, and active status from the governed SCLX chart metadata before any accounts are
written. It must not persist a nameless chart merely because some unrelated target record makes the
company populated.

This boundary rejects budgets, activities, counterparties, merchants, supplemental details, banking,
reconciliation, fixed assets, inventory, period-close facts, imported audit history, correction
relationships, and non-empty unknown sections. Those facts are not dropped or partially imported;
later P15-S5 slices must add their canonical writers and round-trip tests before the production SCLX
commit action is enabled.

### 10.4 P15-S5-C3 transaction-linked detail import boundary

P15-S5-C3 extends the same caller-owned transaction to the governed transaction-linked application
extensions. Before any H2 write, the commit service strictly validates the exact `activities`,
`counterparties`, and `supplementalDetails` shapes, including all activity/counterparty/merchant
references, one merchant per transaction line, one canonical header counterparty per transaction,
and supplemental-detail transaction references and semantics.

The import creates company-owned activities, counterparties, and merchants before canonical
transactions. Counterparty and merchant intrinsic UUIDs are recovered from their governed portable
identities when possible, with deterministic UUID fallback for older compatible identities. The
standard repeated transaction-line `counterpartyId` values resolve to the canonical transaction
header payee; line activity and merchant references flow through `TransactionLineCommand`.
Supplemental details flow through `TransactionSupplementalLineCommand`, including their persisted
non-negative `lineOrder`, and remain owned by `TransactionEntryService` inside the import transaction.

Every activity, counterparty, merchant, and supplemental detail receives a source-specific
`interchange_identity` in the same transaction. A successful operation writes one company-owned
`SCLX_TRANSACTION_DETAILS_IMPORTED` event. Identical reimport remains a no-op. A skipped zero-value
line is rejected if it carries activity, counterparty, or merchant facts because those relationships
cannot be preserved without a canonical posting line.

C3 still rejects budgets, banking and reconciliation, fixed assets and depreciation, inventory,
period-close facts, imported audit history, correction relationships, populated unknown sections,
and populated target-company merge. The JavaFX SCLX commit action remains absent.

### 10.5 P15-S5-C4 budget import boundary

This section records the historical core-only compatibility boundary, still used when budgetMetadata is absent. [P27-S4B](../P27-S4B-budget-metadata.md) extends it with exact plan dates/state/notes/times and cross-calendar month validation when full metadata is present.

P15-S5-C4 extends the same caller-owned transaction to the governed standard `budgets` section.
Before mutation, `SclxBudgetImportData` validates plan and line identities, required fields, four-digit
fiscal years, one active version per fiscal year, category/fund/month scope uniqueness, fund
references, calendar-year period months, and exact `DECIMAL(19,4)` amounts. A non-null budget-line
`accountId` is blocking because the normalized `BudgetLine` authority has no account relationship and
the deterministic application exporter deliberately leaves that field absent.

Legacy SCLX without budgetCategories carries `categoryCode` on a budget line without a category master or
display name. In that compatibility path, the importer creates one company-owned
`BudgetCategory` for each referenced code and initially uses that same code as its display name. It
does not infer a category name from an account, activity, or another mutable label.

Budget categories and plans are created through caller-owned overloads on
`BudgetCategoryAdminService` and `BudgetPlanService`. Plans preserve name, fiscal year, version, and
active state. Lines preserve category code, optional fund, optional period month, and exact amount.
Inactive source plans become editable `DRAFT` plans because the standard SCLX boolean does not
distinguish local draft from archived state. The local required plan date range is the source fiscal
calendar year; those support fields are not presented as additional portable SCLX facts.

Every budget plan and line receives a source-specific `interchange_identity` in the same transaction.
Supporting category rows are canonical local master data rather than fabricated SCLX entities and do
not receive a source identity. A successful operation writes one company-owned
`SCLX_BUDGETS_IMPORTED` event, and an identical reimport remains a no-op.

C4 still rejects banking and reconciliation, fixed assets and depreciation, inventory, period-close
facts, imported audit history, correction relationships, populated unknown sections, and populated
target-company merge. The JavaFX SCLX commit action remains absent.

### 10.6 P15-S5-C5 fixed-asset import boundary

P15-S5-C5 extends the same caller-owned transaction to
`extensions.scaJakartaH2.fixedAssets` version 1. Before mutation, the importer strictly validates the
asset and completed-run shapes, identities, account/fund/transaction references, supported status and
depreciation values, nonnegative `DECIMAL(19,4)` asset amounts, positive run amounts, timestamps, and
one completed run per asset and run date.

Assets are recreated through the caller-owned `FixedAssetService` boundary after accounts and funds
exist. Their intrinsic portable UUID, source creation/update timestamps, name, acquisition facts,
method, opening accumulated depreciation, status, notes, account references, and fund reference are
preserved. Completed runs are written only after canonical source transactions exist and preserve
their own portable UUID, asset, run date, amount, transaction provenance, notes, and creation time.
The importer never calculates a new depreciation amount or creates another ledger transaction for an
already-completed source run.

Every imported asset and completed run receives a same-transaction `interchange_identity`. A
successful operation writes one company-owned `SCLX_FIXED_ASSETS_IMPORTED` event, and an identical
reimport remains a no-op. C5 still rejects banking and reconciliation, inventory, period-close facts,
imported audit history, correction relationships, populated unknown sections, and populated-target
merge. The JavaFX SCLX commit action remains absent.

### 10.7 P15-S5-C6 inventory import boundary

P15-S5-C6 extends the caller-owned transaction to `extensions.scaJakartaH2.inventory` version 1. Before mutation, the importer strictly validates item and movement shapes, identities, enum values, exact decimals, timestamps, account/fund/item references, and optional canonical transaction provenance.

Items are recreated through `InventoryService` after their account and fund dependencies exist. Movement history is then written through the same caller-owned service boundary after items and canonical source transactions exist. The importer preserves intrinsic UUIDs, source timestamps, factual quantities and values, item lifecycle fields, movement types, notes, and transaction provenance. It does not synthesize an initial receipt, recompute the source movement history, or create another canonical transaction.

Every item and movement receives a same-transaction `interchange_identity`. A successful operation writes one company-owned `SCLX_INVENTORY_IMPORTED` event, and an identical reimport remains a no-op. C6 still rejects banking and reconciliation, period-close facts, imported audit history, correction relationships, populated unknown sections, and populated-target merge. The JavaFX SCLX commit action remains absent.

### 10.8 P15-S5-C7 banking and reconciliation import boundary

P15-S5-C7 extends the same caller-owned transaction to
`extensions.scaJakartaH2.bankConfiguration`, `bankStatementFacts`, and `reconciliation`. Before any
mutation, `SclxBankingImportData` validates the exact extension shapes, durable identities, enums,
dates, timestamps, `DECIMAL(19,4)` values, source counts, status-required transaction links, and every
reference between configured accounts, import batches, statement lines, issues, canonical
transactions/splits, reconciliation sessions, and matches.

Banks and configured accounts are recreated through caller-owned `BankConfigurationService` seams
after their chart accounts exist. Reviewed batches, statement lines, and issues are then recreated
through `BankImportReviewService` without normalizing the already-reviewed source or creating another
ledger transaction. Source-machine path and importing-user values remain excluded, while the governed
source name/hash/format, review dispositions, counts, intrinsic UUIDs, and timestamps are preserved.

Transaction-line cleared state is restored through `BankClearedStateService` only after canonical
transactions and statement facts exist. Native reconciliation sessions and matches are written last
through `BankReconciliationWorkspaceService`, preserving their portable UUIDs, statement range,
policy, status, balance snapshot, resolution facts, and timestamps without recalculating or reopening
a finalized source session.

Every bank, configured account, import batch, statement line, issue, reconciliation session, and
match receives a same-transaction `interchange_identity`. A successful operation writes one
company-owned `SCLX_BANKING_RECONCILIATION_IMPORTED` event, and an identical reimport remains a no-op.
C7 still rejects period-close facts, imported audit history, correction relationships, populated
unknown sections, and populated-target merge. The JavaFX SCLX commit action remains absent.

### 10.9 P15-S5-C8 period-close import boundary

P15-S5-C8 extends the same caller-owned transaction to
`extensions.scaJakartaH2.periodClose` version 1. `SclxPeriodCloseImportData` strictly validates the
complete extension before mutation: exact fields, durable identities, ISO dates/timestamps, range
kind and status, date order, reopen chronology, actor/reason lengths, event references, and
non-overlapping active closed ranges.

Every range must have exactly one `CLOSED` event whose actor, reason, and timestamp equal the range's
close facts. A `REOPENED` range must additionally have exactly one matching `REOPENED` event. The
caller-owned `PeriodCloseRangeService` seam restores these already-authoritative facts directly after
the imported ledger graph exists. It preserves intrinsic UUIDs and source facts without replaying
interactive close/reopen policy, recalculating ranges, or synthesizing duplicate audit events.

Every imported range and event receives a same-transaction `interchange_identity`. The target reader
and commit boundary both treat existing period-close rows as populated-company data. A successful
operation writes one company-owned `SCLX_PERIOD_CLOSE_IMPORTED` event, and an identical reimport
remains a no-op. C8 still rejects imported audit history, correction relationships, populated unknown
sections, and populated-target merge. The JavaFX SCLX commit action remains absent.

### 10.10 P15-S5-C9 factual-audit-history import boundary

P15-S5-C9 extends the same caller-owned transaction to
`extensions.scaJakartaH2.auditHistory` version 1. `SclxAuditHistoryImportData` strictly validates the
complete extension before mutation: exact fields, durable identities, bounded ISO timestamps, and
bounded required and optional factual text.

The caller-owned `AuditHistoryService` seam restores already-authoritative company-owned facts after
the imported business graph exists. Each event preserves its intrinsic UUID, source timestamp,
actor, action and entity labels, optional local factual entity label, summary, values, and reason.
Import does not replay the historical command, manufacture related business rows, or reinterpret the
source-local `entityId` as a portable foreign key.

Every imported event receives a same-transaction `interchange_identity`. The imported facts remain
distinct from the one new company-owned `SCLX_AUDIT_HISTORY_IMPORTED` event that records the local
operation. Existing audit-history-only targets are populated targets, and an identical reimport
remains a no-op. C9 still rejects correction relationships, populated unknown sections, and
populated-target merge. The JavaFX SCLX commit action remains absent.

### 10.11 P15-S5-C10 correction and complete production-import boundary

P15-S5-C10 completes the selected-company writer with transaction correction relationships. Before
mutation, `SclxCorrectionImportData` requires every correction reference to resolve within the source,
allows only `REVERSAL` and `REPLACEMENT`, enforces canonical source statuses, permits at most one of
each relationship per original, requires a reversal for every replacement, and rejects cycles.

After all transactions exist, a caller-owned `TransactionCorrectionService` seam restores the native
`Txn.reversalOf` and `Txn.replacementFor` relationships. It does not replay reverse/replace commands,
create extra transactions, or manufacture historical audit rows. A successful complete import writes
one distinct local `SCLX_IMPORTED` operation fact; an identical reimport remains a no-op.

The production Import Preview workspace exposes **Save Previewed SCLX Import…** only while it retains the
exact source path and a nonblocking identity-aware preview. A `MAPPED` preview additionally requires explicit approval of every displayed
account/fund mapping after the last mapping selection and fresh preview. In guarded production composition, the current authenticated username is the authoritative actor for the new local import and canonical transaction audit facts; the displayed actor is read-only. Historical actor values inside imported period-close/audit-history extensions remain source facts and are preserved.
Confirmation names the source, fixed target, SHA-256, entity count, target-preservation rule, and atomic
rollback risk. Commit runs away from the JavaFX thread and the service re-reads and re-previews the exact
approved mapping and conflict-choice set before beginning the transaction. A changed source, changed target,
changed selected record, changed mapping, or new blocking diagnostic prevents mutation. Success reports target, created/mapped/identical counts and
SHA-256; failure reports rollback, and both success and rollback invalidate the approved preview.
Selecting an already-open Journal or other workspace after a successful import invokes its normal
`onPanelShown()` refresh hook. The Journal then re-queries `TransactionEntryService` for the active
company, so newly committed canonical transactions appear without closing and recreating the tab.
When ownership repair blocks the first preview, **Re-preview Same SCLX** reruns the retained normalized
source path and applied account/fund selections and record-level conflict choices without reopening the file chooser.

## 11. Import transaction boundary and results

Preview and validation MUST make no H2 changes. Commit MUST use one caller-owned transaction for the documented import boundary and route financial records through canonical services. A late failure MUST roll back all records in that boundary.

For P15-S5-C2, rollback includes target profile changes, Chart of Accounts metadata, accounts, funds,
canonical transactions and splits, transaction audit events, interchange identities, and the single
operation audit event. The service returns an explicit rolled-back result with zero created/updated
counts and a blocking `SCLX_COMMIT_ROLLED_BACK` message.

For P15-S5-C3, the same rollback boundary additionally includes activities, counterparties,
merchants, supplemental transaction rows, their relationships, and their interchange identities.

For P15-S5-C4, the same rollback boundary additionally includes created budget categories, normalized
budget plans and lines, their interchange identities, and the C4 operation audit event.

For P15-S5-C5, the same rollback boundary additionally includes fixed assets, completed depreciation
runs, their intrinsic portable metadata and interchange identities, and the C5 operation audit event.

For P15-S5-C6, the same rollback boundary additionally includes inventory items, movement history,
their intrinsic portable metadata and interchange identities, and the C6 operation audit event.

For P15-S5-C7, the same rollback boundary additionally includes banks, configured bank accounts,
reviewed statement batches/lines/issues, transaction-line cleared state, reconciliation sessions and
matches, their intrinsic portable metadata and interchange identities, and the C7 operation audit
event.

For P15-S5-C8, the same rollback boundary additionally includes authoritative period-close ranges,
their factual close/reopen events, intrinsic UUIDs, interchange identities, and the C8 operation audit
event. No interactive close/reopen audit rows are synthesized during restoration.

For P15-S5-C9, the same rollback boundary additionally includes imported factual audit events, their
intrinsic UUIDs and source timestamps, their interchange identities, and the distinct C9 operation
audit event. No historical business command is replayed during restoration.

For P15-S5-C10, the same rollback boundary additionally includes native reversal/replacement links and
the final `SCLX_IMPORTED` operation event. A failure after either relationship is written rolls back
the complete C2-C10 company graph, including all imported factual audit history and identities.

The result MUST report at least:

- source name, detected format/version, byte count, and SHA-256;
- target database and company identity without exposing credentials;
- account mode and mappings;
- counts read, accepted, created, updated, skipped-identical, skipped-zero, skipped-nonposting, generated, duplicate, warning, error, unsupported, and excluded;
- generated balancing lines;
- unresolved references and conflicts; and
- final commit or rollback state.

## 12. Security and resource limits

The default hard limits are:

| Limit | Value |
|---|---:|
| File size | 256 MiB |
| JSON nesting depth | 32 |
| JSON number length | 128 characters |
| JSON string length | 4 MiB per value |
| Total entities | 1,000,000 |
| Transactions | 250,000 |
| Transaction lines | 1,000,000 |
| Accounts or funds | 100,000 each |
| Portable identity length | 160 Unicode code points |
| General text field | 1 MiB unless the DTO defines less |

Input MUST be strict UTF-8. A UTF-8 BOM MAY be stripped with a warning; UTF-16, UTF-32, invalid byte sequences, and replacement-character decoding are rejected.

Money MUST be finite decimal text, have at most four fractional digits for transactional facts, and fit H2 `DECIMAL(19,4)` (`d-999999999999999.9999` through `999999999999999.9999`). Account opening balances additionally MUST fit the current `DECIMAL(19,2)` column unless a later migration changes that authority. NaN, infinity, exponent overflow, and silent rounding are prohibited.

Business dates MUST be valid ISO local dates. Instants MUST include an offset and are normalized to UTC. Dates outside `1900-01-01` through `9999-12-31` are rejected.

Malformed JSON, duplicate required object keys, unsupported versions, duplicate identifiers, missing references, hierarchy cycles, and limit violations are blocking errors.

## 13. Difference from other exchange types

- **Whole-database transfer** preserves every company and database record, including application administration and compatibility schema. SCLX carries selected company business data only.
- **Chart of Accounts JSON** carries chart structure only and never transaction history.
- **Bank-statement interchange** carries external statement activity for durable review and never represents a double-entry ledger.

The four entry points, DTO families, previews, confirmations, and result labels MUST remain visibly distinct.

## 14. Current deterministic file-export API

P15-S4 exposes selected-company file export through `SclxFileExportService` and an immutable
`SclxExportRequest`. The request fixes the destination, operation timestamp, and explicit overwrite
confirmation before snapshot reconstruction begins. `SclxJsonSerializer` validates the complete DTO
and emits the governed root/member order, stable entity order, UTF-8/LF/two-space formatting, ISO
dates and instants, and plain-string decimal values. Application extension map keys are sorted and
unsupported extension value types are rejected rather than serialized through reflection.

The file service rejects directories, symbolic-link traversal, active H2 database files, non-regular
targets, and an existing destination without explicit overwrite confirmation. It writes and forces a
uniquely named same-directory temporary file, computes SHA-256 from the exact final bytes, uses an
atomic replacing move when available, restores the previous destination if the safe fallback fails,
and removes temporary artifacts after failure.

`SclxExportResult` reports the final destination, format/version, fixed export timestamp, portable
organization identity, byte count, SHA-256, exact governed entity counts, deferred-extension warnings, and the
governed explicit-exclusion section list. Deferred extension sections are reported as warnings until
their selected-company snapshot mappings are implemented; policy exclusions are reported separately
and are not silently treated as exported empty sections.

## 15. Production selected-company export route

The production File menu exposes **Export Active Company to SCLX…**. The save chooser is labeled
**SCLX Active Company Files** and proposes a company-scoped `.sclx` filename. This route is distinct
from whole-database backup, Chart of Accounts JSON, and bank-statement exchange.

The UI fixes the selected company code, active database path, destination, operation timestamp, and
overwrite decision before the background task begins. A later company or database selection cannot
silently retarget that operation; the fixed-scope operation either completes for the captured scope or
fails without committing the destination. Existing files require explicit replacement confirmation.

The action is unavailable without an active database and nonblank selected company and remains disabled
while its export is running. Completion presents the exact company, SCLX version, timestamp, destination,
byte count, SHA-256, included record counts, validation messages, deferred governed sections, and explicit
exclusions. Deferred sections remain visible warnings and are not represented as implemented empty data.

## P23-S4 legacy allocation acknowledgment

Older producers and exports made before P23-S5 do not preserve item/split/effect linkage. Preview identifies each nonzero imported line mapped to a supplemental control-account subtype with `SCLX_UNALLOCATED_CONTROL_LINE`, including transaction, line and amount. Such historical imports require the explicit **Preserve incomplete historical allocations (review and repair required)** acknowledgment in addition to existing mapping/company approvals. A new preview clears that acknowledgment.

Commit without acknowledgment rejects incomplete control allocations atomically. Acknowledged commit preserves historical facts through the dedicated entry-service exception and audits source name, SHA-256 and the missing-linkage reason. It does not infer item IDs or effects, waive other validation, or claim completeness. Supplemental reports remain NOT READY until reviewed repairs explain the ledger. Identical reimport remains a no-write operation. Normal Journal and generated-entry calls cannot acquire the exception through ordinary entry arguments. P23-S5 lifecycle-aware documents follow the contract below.


## P23-S5 versioned supplemental lifecycle

An existing `supplementalDetails` record may include:

```json
"lifecycle": {
  "version": 1,
  "itemId": "11111111-1111-4111-8111-111111111111",
  "itemEffect": "INCREASE",
  "transactionLineId": "<portable lineId in this detail's transaction>"
}
```

All four fields are required together. `version` is integer 1; `itemId` is the intrinsic canonical UUID (not an amount, name or generated match); `itemEffect` is INCREASE or DECREASE. `transactionLineId` must resolve to a nonzero split of this record's `transactionId`. Its control subtype must match the kind (`PREPAID_EXPENSE` uses account subtype `PREPAID`), its normal-balance direction must match the effect, and positive allocations must not exceed its absolute amount. An item cannot change kind. Unknown versions/fields, malformed UUIDs, dangling/foreign transaction-line references and inconsistent directions are rejected. Omitted/null `lifecycle` means legacy detail; it never creates an item identity.

The outer SCLX writer remains 1.3; lifecycle is an independently versioned, optional application extension within the existing detail record. The existing detail portable identity and content fingerprint include this object, so changed allocations require existing supported conflict resolution rather than silently reusing old linkage. Keeping a target transaction retains its complete protected target record; unsupported source replacement remains blocked.

Linked transactions and their inverse chains export canonical split order. Portable line ordinals sort numerically, including orders above nine. This retains the original-to-inverse split correspondence required for control reconciliation, including repeated account/fund pairs with different allocations. Other transactions retain their prior deterministic ordering. Older snapshots whose line order differs must undergo normal preview conflict review; old identities are never silently remapped.

Import stages commands and correction relationships within the existing company-locked database transaction. The scoped history writer validates each accounting command, ownership, open period, subtype/direction and per-line allocation immediately, then checks complete coverage and effective item balances after the entire history exists. File order does not substitute for accounting date. New canonical inverses inherit the original allocations and cannot duplicate lifecycle detail. Any failure rolls back masters, ledger, links, identities and audit facts together. Normal Journal/generated writes still validate immediately. No new table or second ledger is introduced.

Preview suppresses the legacy acknowledgment only for fully explained control lines, including valid inverse coverage. Gaps still require the S4 acknowledgment and remain NOT READY. Acknowledgment cannot waive malformed linked data or excess applications. Native foreign-company identities are blocked by existing preview ownership checks; item ownership and final effective balances are rechecked at commit. Reimport is idempotent. Full-database backup remains the recovery mechanism; SCLX is not a complete backup.

### Workbook producer compatibility

Read-only inspection of `benbaron/SCFX-SCA-Data-Exchange-Format` at `109b99e360d2bf5eaf6bbf829c3e808c29e7c2e0` found the active v14 macro at `SCLX-VBA-Macro-Package/SCLX_Ledger_IO_v14_canonical_import.bas`. It exports canonical supplemental detail but no intrinsic item UUID/effect/split lifecycle object. It therefore remains a reduced-information producer under S4 acknowledgment. No workbook row/name/amount inference is added and no VBA change is needed to keep importing it. The repository's `SCLX-specification-package/sclx-1.3-ledger.json` permits application extensions; this optional object does not require changing the core schema version.

A future workbook bridge must persist these identities and correction links before claiming lifecycle round-trip fidelity. Current Excel/VBA import/export is not asserted to preserve the new object. Preserve the original lifecycle-aware SCLX file and database backup if passing through a legacy consumer. This slice changes the Java application and its governed specification only; the external exporter repository was inspected but not modified.


### P25-S1 transfer portability limit

Canonical four-line internal allocation transactions and their dated reversal relationships use the existing SCLX transaction authority. [P27-S4C](../P27-S4C-transfer-portability.md) adds operational FundTransfer facts, intrinsic UUIDs, request provenance and canonical links. FUND_TRANSFERS is included, with exact export/preview counts; legacy files without the extension retain ledger-only compatibility. No new writable ledger or posting workflow is introduced. See [Internal fund transfers](../funds/internal-fund-transfers.md).


### Structured bank-line payment references (P25-S2)

Optional `extensions.scaJakartaH2.paymentReferences` version 1 carries a `lines` array. Every entry has exactly `lineId`, `method`, `reference`, `issuedOn`, `deliveredOn`. Method is CHECK/EFT/CARD/CASH/OTHER; reference is text or null, preserving zeros/alphanumerics; dates are ISO text or null. Delivery requires an issue date and cannot precede it. CHECK requires a reference. Line must resolve to a nonzero BANK posting. Canonical commit enforces outgoing issued checks and issuing-account uniqueness after restoring reversal relationships; retained reversals copy facts without creating a second instrument reservation. No memo parsing or promotion of bank-statement review references occurs. Preview includes normalized facts in transaction/line identity; selected existing target history remains intact, and reimport is idempotent. Import/export are atomic and malformed/unsupported facts cannot silently disappear. Legacy files have unknown payment facts left absent. See [payment contract](../accounting/payment-references.md). External VBA/workbook producers are not changed or claimed to retain this optional extension.


### P25-S3 payment review facts

`paymentReferences` version 2 adds exactly `evidenceReference`, `reviewedOn`, `reviewNote` to every version-1 line fact. Optional values are text/null and the review date is ISO/null. Evidence reference is at most 500 characters and review note at most 1000; a review date requires a note and cannot precede a known issue date. Export writes version 2; import accepts versions 1 and 2. Normalized non-null review facts affect conflict identity; all-null additions retain version-1 identity. Existing correction extension carries check reissue relationships, restored before instrument reservation validation. External evidence is a pointer, not an attachment or proof verification. See [check contract](../accounting/check-exceptions.md).

## P25-S4C retained NMR policy configuration

SCLX 1.3 optionally carries `extensions.scaJakartaH2.nmrPolicies` with integer `version: 1` and a `versions` array. Absence means no policy changes. Each entry includes `policyVersionId` (`nmr-policy-version:<company>:<native-uuid>`), original lowercase SHA-256 `requestHash`, `savedAt` (ISO instant at H2 microsecond precision), `savedBy`, `policyCode`, `category`, `validFrom`, optional `validTo`, explicit decimal `rate`, ISO `currency`, `dateBasis`, `roundingRule`, `eligibility`, `exemptions`, `recipient`, `reporting`, `merchantPath`, `sourceReference`, `authority` and `sourceDate`. Current inclusive validity is distinct from the original request hash: ending a version must not recompute that hash. Rates serialize as plain decimal text and retain up to four decimal places; terms use the configuration service's required fields and bounds. No defaults are supplied.

Export is scoped to the selected company and ordered by native UUID. Export summary counts policy versions; Import Preview lists each version/count and validates the strict extension before Save. Duplicate native UUIDs, malformed metadata, unsupported fields/version and overlapping source or retained target intervals block import. Saved source actor/time are retained; the operation audit names the current authenticated importer. Source facts do not imply external approval.

Nonempty policy imports require COMPANY_ADMIN (ADMIN/MANAGER) as well as BOOKKEEPING_WRITE; preview/export remain read operations. Identical native UUID/content is reused; repeated imports of identical saved versions are no-ops. Explicitly kept conflicts remain visible on later previews rather than recording a mismatched source hash as identical. Changed existing history, including end dates, offers Keep target only. It cannot overwrite or extend policy history; use the existing reasoned End Selected Version action before retrying a successor blocked by target dates. Foreign-company native UUID reuse rejects. Commit rechecks under the company lock; policy rows, identities, factual history and operation audit are atomic with the governed import. Compatibility constructors without authenticated authority cannot import policies.

See [S4C contract and owner testing](../P25-S4C-nmr-policy-sclx.md). Whole-database backup still retains all records. This extension carries saved configuration only and creates no NMR assessment, collection, remittance or accounting entry. Existing governed SCLX ledger sections keep their established behavior; full financial NMR portability remains gated separately.


## P25-S4E — Entered NMR transaction-line flags

Optional `extensions.scaJakartaH2.transactionNmr` contains exactly integer `version: 1` and `lineIds`, an array of unique nonblank IDs of nonzero canonical posting lines. Listed lines retain NMR `true`; unlisted lines are `false` on newly created transactions. Export sorts the IDs deterministically and omits the extension if none are marked. Missing extension supports older files; explicit null, unsupported fields/version, invalid shapes, duplicate/unknown/ambiguous IDs and zero/two-sided/negative postings reject before Save. This is independent of optional `nmrPolicies`.

Normalized marked flags participate in existing transaction and line conflict hashes; unmarked legacy hashes remain compatible. Changed or missing flags on retained source history require explicit Keep target, preserving the entire target transaction. Import does not clear retained flags from an older file. Restore flags through the existing canonical history writer in its atomic company-owned transaction; amounts, dimensions, supplemental allocations and correction links retain their existing controls. Preview reports the source marked-line count, and its current Save/File action commits the accepted import. No new command, schema, rate calculation, automatic NMR entry or claim of complete liability detail is introduced. See [S4E contract and owner checks](../P25-S4E-nmr-line-portability.md). External consumers are not claimed to preserve this optional extension; keep the original file/database backup.


## P25-S4F — Explicit NMR supplemental item designation

Each existing `extensions.scaJakartaH2.supplementalDetails[]` entry may carry `nmr`, an object with exactly integer `version: 1` and nonblank text `recipientId`. This addresses an exported company-owned Counterparty by its existing portable identity. Presence explicitly designates an OTHER_LIABILITY item allocation as NMR. It requires the existing complete `lifecycle` object and an event on the exact linked canonical line. The stable item must retain one recipient/account/fund/event across all source and retained allocations. Canonical saves additionally require a credit-normal liability account. No policy FK/default/rate or independently writable balance exists.

Export omits `nmr` for unclassified detail and sorts facts through the existing deterministic supplemental order. Missing means unknown classification; explicit null, unsupported version/fields/shapes, unresolved recipient/event or mixed item dimensions block preview/Save. Normalized designation affects complete-transaction and supplemental-detail conflict hashes. Legacy transactions without it retain compatible hashes. Missing/changed designation on retained source history requires explicit Keep target, preserving the target transaction.

Commit resolves recipient IDs through existing company-owned master import and writes the allocation metadata in the same atomic canonical history operation, retaining item identity, event tags and dated reversal effects. Imported inverses preserve original account/fund/event correspondence. Exact retry adds no ledger, metadata or audit records. Preview identifies explicit NMR allocation counts separately from line flags and optional policy versions. External workbook/VBA consumers are not claimed to retain the new object; preserve the original lifecycle-aware file and database backup. See [S4F contract](../P25-S4F-nmr-item-detail.md).

## P25-S4G — NMR movement and settlement evidence

Supplemental `nmr` accepts version 1 unchanged, or exactly `version: 2`, `recipientId`, `movement`, `evidenceReference`. In version 2 the last two fields must be text or null. Supported movement names are COLLECTION, BRANCH_REMITTANCE, MERCHANT_DISCHARGE, REFUND, ADJUSTMENT. Nonnull evidence is trimmed, nonblank and at most 500 characters; unsupported versions/fields/shapes and effect mismatches block Preview/Save. Merchant discharge requires evidence and the existing canonical line Merchant relationship. Imported lifecycle inverses preserve their source Merchant as well as account/fund/event; preflight and canonical history validation both enforce this relationship.

Export emits version 2 only when movement/evidence is present; otherwise it retains version 1. Version 2 with both additions null normalizes to version 1 for compatible identities. Facts participate in both supplemental-detail and complete-transaction hashes. Changed/missing retained facts require explicit Keep target. Preview reports classified source allocations separately from NMR designation and flags. Atomic import, restart, exact retry and rollback retain facts and original Merchant references without requiring any policy version or new permission. Amounts/corrections remain canonical; period reports are derived, not imported balances. External consumers are not claimed to retain these optional facts. See [S4G](../P25-S4G-nmr-settlement-evidence.md).

## P25-S4H — Merchant receivable settlement facts

Existing supplemental details may carry optional `merchantSettlement`, exactly `version: 1`, `role`, `withheldUnconfirmed`, `evidenceReference`, `components`. Role is GROSS_RECEIPT on a RECEIVABLE INCREASE, or SETTLEMENT on DECREASE. `withheldUnconfirmed` is null or nonnegative exact decimal text with at most four decimal places (within NUMERIC(19,4)); nonnull requires nonblank evidence text of at most 500 characters. Explicit zero differs from unknown null. Evidence may otherwise be text/null. Components is an array of exactly `kind` and nonblank portable `lineId`, with supported PAYOUT/FEE/NMR_DISCHARGE and distinct lines. GROSS_RECEIPT has no components.

Receivable must have debit-normal ASSET classification and existing Merchant/Event relationships. Each component is a whole debit line of the same transaction, Merchant/Fund/Event: PAYOUT uses a debit-normal BANK asset, FEE a debit-normal EXPENSE, NMR_DISCHARGE an existing fully evidenced MERCHANT_DISCHARGE liability allocation. Component totals cannot exceed the owning receivable allocation and one line cannot be claimed by multiple items. Stable receivable items retain account/fund/event/Merchant across allocations. Strict shape/value/link/preflight and final canonical validation agree; correction inverses retain original component relationships and opposite amounts.

Export sorts component links deterministically and preserves exact observation decimals. Normalized facts participate in existing complete-transaction and supplemental-detail hashes; reordered links/equivalent decimal representation normalize consistently. Older absence preserves compatible identities and does not infer new classification. Changed/missing retained facts require explicit Keep target; no overwrite. Existing Preview/Save reports the explicit fact count and atomically imports canonical accounting, metadata, identity and factual audit under BOOKKEEPING_WRITE, without a policy record. Restart, retry and rollback preserve the graph. Observations and derived report balances are never imported as independent financial authority. External consumers are not claimed to retain optional metadata; retain the original SCLX/database backup. See [S4H owner checks](../P25-S4H-merchant-withholding.md).


## P25-S4I native Journal create receipts

Existing intrinsic transaction/audit UUIDs and the full opaque factual audit reason preserve native create-receipt provenance, including its versioned normalized-input hash. No new SCLX field or independent request record is added. Round-trip/restart/exact import retry retain the graph and receipt without new accounting. The native hash binds the original company and native master IDs: interchange with remapped IDs does not promise replay of a source client command in the target database. A mismatching request rejects rather than duplicating imported accounting. Whole-database restore retains complete native replay state. Existing Preview/Save, Keep target, authorization and rollback remain authoritative. See [S4I](../P25-S4I-nmr-acceptance.md).

## P25-S5B expense functions

Optional `extensions.scaJakartaH2.expenseFunctions` has exactly `version: 1` and `lines`, an array of exactly `{lineId, code}` facts. Codes are case-sensitive AR/OA/FR, each intrinsic line ID occurs once and resolves to a nonzero one-sided EXPENSE posting. Unknown codes, null/extra fields, unsupported versions, duplicate/dangling/nonexpense links and reversal purposes different from their source reject. No core-schema or donor free-text `usedFor` semantics change.

Export is sparse and deterministic. Classified transactions and their inverses retain canonical source split order, including multiple purposes on one account, so inverse linkage survives amount-sign changes. Functions participate in existing complete transaction identities; absent legacy metadata retains compatible old hashes and imports as Unclassified. Changed/missing accepted facts conflict and explicit Keep target preserves the whole target transaction. Serializer, preview and final canonical import enforce eligibility/ownership/history. Preview reports supported fact count; BOOKKEEPING_WRITE import needs no policy or administration permission. Restart, exact reimport, native receipt provenance and atomic late-failure rollback are tested. External consumers are not assumed to retain this optional extension; retain the original SCLX/database backup. See [S5B](../P25-S5B-functional-expenses.md).

## P26-S1 asset acquisition provenance

Optional `extensions.scaJakartaH2.assetAcquisitions` has exactly `version: 1` and `assets`. Each asset occurs once with `{assetId, source}` for REGISTER_ONLY or `{assetId, source, lineId}` for NEW_PURCHASE/EXISTING_ENTRY. IDs are intrinsic fixed-asset and canonical transaction-line IDs. No allocated amount is duplicated: acquisitionCost supplies each claim. Exact source names, shapes, resolved references, matching company/account/Fund/date, positive one-sided debit-normal ASSET/FIXED_ASSET entry and aggregate capacity are required. The existing fixedAssets extension remains version 1. Absence keeps old identities and null provenance without inferred backfill.

Facts participate in whole FIXED_ASSET identity, so changed/missing metadata conflicts and explicit Keep target retains the target asset/link. Final caller-owned restoration validates against actual retained target line amounts and all existing claims, then rechecks after dependent domain history so generated entries cannot become acquisition sources. Import never reposts purchases. Any late failure rolls back register/accounting/link/audit/identity writes. Restart/reimport and native audit receipt provenance survive; as with Journal receipts, remapped target native master IDs do not promise replay of source-client commands. Old external readers are not claimed to preserve the optional metadata. Broader lifecycle portability remains P27-S4. See [S1](../P26-S1-asset-acquisitions.md).

## P26-S4 prepaid and deferred recognition

The Recognition Assistant adds no schedule/configuration extension. A saved proposal is an ordinary portable canonical transaction with the existing expense-function, Fund/Event/Budget, and supplemental lifecycle facts. Export/import therefore preserves the recognition debit/credit, `DECREASE` item link, dimensions, correction graph, and native request receipt through the existing sections. A discarded preview has no durable fact to export. Exact reimport is a no-op and does not post recognition again. See [S4](../P26-S4-prepaid-deferred-recognition.md).

## P27 integrated portability gate

The [P27-S4 field inventory](../P27-S4-portability-audit.md) records feature-level coverage, exact deliberate exclusions, source-local audit provenance and remaining completion gaps. S4B adds full budget plan/line metadata and S4C adds operational transfer links. Audit history preserves close-review JSON and close proof as historical text. [S4D1](../P27-S4D1-review-payload-validation.md) shares strict validation of the recognized CLOSE_REVIEW_RECORDED / CloseReview pair across Preview, commit parsing, restoration, export and history. The nested version-1 payload must have exact fields/types, valid dates/instants/hashes/attestation, unique references/findings, WARNING-only reasons and a consistent retained-command fingerprint; duplicate members/trailing JSON/type coercion and missing/unsupported fields reject before mutation. The original bounded JSON text is retained, not rewritten. Unrelated audit actions remain opaque, with empty/whitespace/Unicode text preserved. Source findings/revisions/backup hashes remain historical and never authorize target close. Fingerprint consistency does not authenticate source documents. Existing imported text already lost by an older trimming reader cannot be reconstructed or silently repaired; retain original files/backups. S4D2 category-master coverage and S4D3 combined compatibility/recovery acceptance remain incomplete. Do not describe SCLX as a complete database backup or claim P27 portability complete based on individual section support.

`ClosePortabilityAuditTest` exercises actual-file review/close/reopen import and exact retry/restart, target close revalidation, and all-row/all-column/trigger comparison after a two-company whole-database backup/restore. Whole-database recovery retains native identities and request retries; a source-bound native command fingerprint inside imported audit text is not remapped target authorization.

## P27-S4B complete budget plan/line history

Optional `extensions.scaJakartaH2.budgetMetadata` has exactly `version: 1`, `plans` and `lines`. It completely covers the standard budget/line identities when present. Plan entries contain exactly budgetId, periodStart, periodEnd, status (DRAFT/ACTIVE/ARCHIVED), activatedAt, archivedAt, notes, createdAt and updatedAt. Line entries contain exactly lineId, notes, createdAt and updatedAt. Notes and activation/archive times may explicitly be null; other dates/times are required ISO values in years 1900–9999. Notes preserve exact text and support up to one MiB per field. No raw numeric database IDs are exported.

Duplicate/dangling/partial identities, unsupported shape/version, contradictory core active flag, invalid activation/archive state, inverted dates and out-of-range months reject before commit. Timestamps must fit stored microsecond precision; notes are bounded by UTF-8 bytes and are never trimmed. Cross-calendar months are validated against the exact saved plan dates rather than fiscal-year number. Sparse legacy absence preserves the previous calendar-year/active-or-draft import behavior and original normalized hashes. Missing optional historical activation/archive timestamps remain unknown instead of being manufactured.

Metadata participates in whole-plan and line identities, with each line also binding its plan metadata. Changed or stripped facts conflict; explicit Keep target preserves retained history, and source-only enriched lines beneath a kept plan are blocked visibly. Take source is unavailable for normalized budget history. Exact file retry/restart remains a no-op. The caller-owned BudgetPlanService import restores exact state, notes and timestamps after normal scope/ownership/one-active-version validation, without replaying lifecycle commands or creating accounting. Preview reports plan/line metadata counts; existing BOOKKEEPING_WRITE Save, file/target revalidation and atomic rollback remain authoritative. See the [contract and owner checks](../P27-S4B-budget-metadata.md).

Budget Category master names, description, effective dates/status and timestamps remain outside this plan/line extension; core SCLX carries referenced category codes only. S4D2 now preserves that separate master graph through budgetCategories v1; the plan/line extension itself still carries no master fields.

## P27-S4C operational transfer history

`extensions.scaJakartaH2.fundTransfers` has exactly version 1 and transfers. Each entry contains transferId (`fund-transfer:<company>:<intrinsic-uuid>`), date, fromFundId, toFundId, exact positive amount, nullable memo, stored DRAFT/POSTED/VOID status, nullable transactionId, nullable paired requestId/requestHash, createdAt and updatedAt. Source timestamps retain microsecond precision. V91 backfills UUIDs nondestructively; no original accounting or lifecycle fact is changed. Historical DRAFT/VOID rows without accounting links remain unlinked; POSTED requires a canonical transaction.

Parser/preview reject unknown versions/fields/status, duplicate/dangling identities/links/requests, inconsistent amounts/dates/directions/accounts, and incomplete original/reversal chains. Metadata also binds each complete canonical transaction identity. Explicit Keep target preserves retained metadata/accounting; incompatible kept links block, and Take source is unavailable for transfer history. Global request collisions and foreign UUID ownership block before commit and are rechecked transactionally. Source request hashes bind original native IDs and remain provenance after remapping; exact native retry is not promised in the target database. Absence preserves old hashes and does not infer a transfer from ordinary ledger lines.

The existing outer BOOKKEEPING_WRITE Save restores canonical transactions/corrections first, attaches metadata through FundTransferService, validates actual target history, records identities and commits one complete graph. It never replays interactive Save/Reverse or duplicates ledger entries. Retry/restart, legacy compatibility, explicit conflicts and late rollback are covered by SclxFundTransfersTest, FundTransferSclxTest and FundTransferMigrationTest. Existing File export, Import Preview/Save and Fund Transfers expose the retained history and counts. Keep the original enriched file/database backup when using readers that may discard optional metadata.

## P27-S4D2 complete category masters

Optional `extensions.scaJakartaH2.budgetCategories` has exactly `version: 1` and `categories`. Each row has `categoryId` (`budget-category:<company>:<intrinsic UUID>`), `code`, `name`, boolean `active`, nullable `effectiveFrom`, `effectiveTo`, `description`, and required `createdAt`/`updatedAt`. V92 nondestructively supplies intrinsic UUIDs to existing rows. Export includes every company-owned category, not only referenced masters. Null/empty/Unicode/whitespace text and persisted microsecond times remain exact. Codes and names fit 64/200 characters; description fits one MiB UTF-8; timestamps/dates use 1900–9999 bounds. Unique case-insensitive codes and UUIDs, exact fields/types/version and ordered effective dates validate before mutation. When present, masters must cover all Budget and transaction category codes exactly once; unused rows are supported.

The master carries its own source/native identity. Matching native facts can be reused without duplicate rows; occupied codes with different identity, source changes and native target edits require explicit Keep target. Foreign/unowned global UUIDs and stale retained identities block. Take source is unavailable. Import restores master metadata before Budget/transaction references, through caller-owned BudgetCategoryAdminService, with actual target rechecks, source identities and outer audit in one transaction. It does not replay live Save, reactivate historical categories or create accounting/category audit events. Retained target IDs/metadata survive explicit Keep target.

Core category-code references and preexisting financial identity hashes are unchanged. Without the extension, legacy import still creates referenced categories using code as name; absent metadata never deletes or overwrites retained masters, and unused facts cannot be inferred. A legacy round trip cannot certify complete enriched-master fidelity. Older readers may reject or discard this optional section; retain the enriched source and whole-database backup. `budget_category_alias` is an unused compatibility dictionary with no production reader/writer, deliberately excluded from selected-company SCLX; whole-database recovery preserves it. Export/Preview include exact category counts. Existing bookkeeping permission, populated-target consent, conflict/mapping/revalidation and rollback apply. See [contract and owner checks](../P27-S4D2-category-portability.md); parent S4 and P28 still require S4D3.

P27-S4D3 integrated acceptance: canonical transaction-line memo imports preserve the saved nullable text exactly, including empty strings and surrounding Unicode whitespace. This does not change identifier normalization, accounting, identity-hash compatibility or previously accepted target records. [Combined graph/recovery contract](../P27-S4D3-integrated-portability.md) defines source-fact comparisons and deliberate full-database-only state.

## P27-C11 informational journal headers

`extensions.scaJakartaH2.journalInformation` version 1 contains `transactions`, each keyed by the base `transactionId`, with optional `transferOrCheckReference` (text, at most 200 characters), ISO `statementDate` and ISO `incomingDate`. At least one fact is present. These are source information, not structured bank payment issuance or authoritative cleared-state changes. The base transaction's `transactionDate` remains the accounting date. Unknown fields/versions, malformed dates, unresolved/duplicate transaction IDs and non-text references are blocking errors. No extension means empty information for compatibility. The facts participate in transaction content identity and source conflicts; existing complete-target retention applies. Native export emits all nonempty information and round trips it without loss or bank-clearance inference. See [C11](../P27-C11-journal-information.md).

Native journal acceptance requires whole-cent debit/credit values (at most two meaningful decimal places, allowing trailing zeros). SCLX preview blocks fractional-cent posting amounts; it does not silently round imported ledger lines. This is application acceptance policy, not a new official SCLX version or an extension to its decimal syntax.
