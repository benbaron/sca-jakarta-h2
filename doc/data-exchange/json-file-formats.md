# JSON import and export formats

Use this reference to identify an exchange file, choose the matching screen and check its fields. The sample files contain fictional test data. Use a test company or database to try an import. Dates use `YYYY-MM-DD` and timestamps use UTC with a `Z` suffix, except for the source CSV dates specified by a bank mapping profile.

[Download all 18 sample files as a ZIP](../archive/sca-ledger-json-samples.zip).

| Sample file | Root identifier | Where to use it |
|---|---|---|
| [chart-of-accounts.json](samples/chart-of-accounts.json) | `format: "SCA-COA"`, `version: "1.0"` | **Chart of Accounts → Import Chart JSON / Export Chart JSON** |
| [Legacy Chart of Accounts JSON](samples/chart-of-accounts-legacy.json) | Unversioned `chartOfAccounts` array | **Chart of Accounts → Import Chart JSON** |
| [Full company SCLX](samples/sample-active-company.sclx) | `format: "SCLX"`, export version `"1.3"` | **File → Export Active Company to SCLX** and **Import → Preview SCLX…**. The Import chooser also accepts `.json` for SCLX content. |
| [funds.sclx](samples/funds.sclx) | SCLX with a `funds` payload | **Funds → Import SCLX / Export SCLX** |
| [payees.sclx](samples/payees.sclx) | SCLX with a `counterparties.counterparties` payload in the application extensions | **Payees / Counterparties → Import SCLX / Export SCLX** |
| [donors.sclx](samples/donors.sclx) | SCLX with individual and organizational donor contacts in `counterparties.counterparties` | **Payees / Counterparties → Import SCLX / Export SCLX** |
| [merchants.sclx](samples/merchants.sclx) | SCLX with a `counterparties.merchants` payload in the application extensions | **Merchants → Import SCLX / Export SCLX** |
| [banking.sclx](samples/banking.sclx) | SCLX with `bankConfiguration` and chart data | **Banking → Import SCLX / Export SCLX** |
| [events.sclx](samples/events.sclx) | SCLX with an `activities` payload in the application extensions | **Events / Activities → Import SCLX / Export SCLX** |
| [budget-categories.sclx](samples/budget-categories.sclx) | SCLX with a `budgetCategories` payload in the application extensions | **Budget Categories → Import SCLX / Export SCLX** |
| [inventory.sclx](samples/inventory.sclx) | SCLX with an `inventory` extension | **File → Export Active Company to SCLX** and **Import → Preview SCLX…** |
| [property-custody.sclx](samples/property-custody.sclx) | SCLX with a `propertyCustody` extension and its inventory subjects | **File → Export Active Company to SCLX** and **Import → Preview SCLX…** |
| [fixed-assets.sclx](samples/fixed-assets.sclx) | SCLX with `fixedAssets` and `assetAcquisitions` extensions | **File → Export Active Company to SCLX** and **Import → Preview SCLX…** |
| Bank CSV mapping profiles ([signed amount](samples/bank-csv-profile-signed.sclx), [debit and credit](samples/bank-csv-profile-debit-credit.sclx)) | SCLX with a `bankCsvMappingProfile` extension | **Import → Save CSV Profile…** loads the mapping for the selected bank account. |
| Legacy bank CSV mapping profiles ([signed amount](samples/bank-csv-profile-signed.json), [debit and credit](samples/bank-csv-profile-debit-credit.json)) | `format: "SCA-BANK-CSV-PROFILE"`, `version: "1.0"` | **Import → Save CSV Profile…** also accepts the earlier format. |
| [Accounting Packet manifest](samples/manifest.json) | `packetVersion: "accounting-4"` | **Report Library → Export Accounting Packet (all funds/events)** includes this metadata in the ZIP. |

The guided Company Setup pages link to the same workspace import and export actions. Preview a file in its owning workspace, review the destination company and then confirm the import. Editing or renaming a file does not change its format identifier. Whole-database backups and bank statement files use their own formats. [Database transfer](database-transfer.md) · [Bank statement formats](bank-statement-interchange.md)

## Chart of Accounts JSON

The native `SCA-COA` format carries one chart definition. Export uses **View chart**. The import wizard can create a new draft chart, merge by code or apply explicit code mappings. Review proposals before choosing **Done**. A new draft is activated separately on the Chart of Accounts page. [Chart of Accounts contract](chart-of-accounts-json.md)

| Object or field | Type and meaning |
|---|---|
| `format`, `version` | Required strings `SCA-COA` and `1.0`. |
| `chart.name`, `chart.chartVersion`, `chart.currency` | Required strings. `chartVersion` labels the chart and is independent of the JSON format version. `currency` must match the target company, for example `USD`. |
| `chart.status` | Required `DRAFT`, `ACTIVE` or `RETIRED` string. It describes the source chart. |
| `accounts` | Array of account definitions. Each requires `code`, `name`, `type` and `normalBalance`. |
| `type`, `subtype`, `normalBalance` | Use `ASSET`, `LIABILITY`, `EQUITY`, `INCOME`, `EXPENSE` or portable `BANK` for `type`. `BANK` maps to an asset with a banking function. Optional `subtype`, such as `CASH`, and required `DEBIT` or `CREDIT` must be compatible with the account type. |
| `parentCode`, `posting`, `active` | The optional parent refers to a code in the chart. A parent with children is nonposting. `posting` and `active` are booleans that default to `true` on import. |
| `effectiveFrom`, `effectiveTo`, `description` | Optional date strings and description text. |
| `openingBalance` | Exported as a two-decimal string such as `"125.50"`. Import accepts a decimal string or JSON number that fits the two-decimal field exactly. An omitted balance defaults to zero. Nonzero opening values may require confirmation. These are account opening fields. Journal entries are entered or imported through Journal and its import workflows. |

Legacy input uses `chartOfAccounts` and properties such as `accountNumber`, `name`, `accountType`, `increaseSide`, `parentAccountId`, `currency` and `openingBalance`. The importer uses `chartOfAccounts` as the source list when the file also contains the donor's redundant `rootAccounts`, `accountNames` or `accounts`. The app exports the native `SCA-COA` shape. [Legacy field mapping and example shape](chart-of-accounts-json.md#3-actual-donor-compatibility-shape) · [Legacy test fixture](../../src/test/resources/data-exchange/coa-json/valid/donor-generated.json)

## SCLX active-company exchange

A `.sclx` file is UTF-8 JSON. The reader accepts version strings `"1.0"`, `"1.2"` and `"1.3"`. The writer and all SCLX samples use `"1.3"` at the root. Application extensions can have independent integer versions, such as inventory version 2. The export covers the active company and its owned charts, including inactive accounts and draft or retired charts. Version 1 of the `charts` extension records chart definitions and membership, so accounts with the same code can be distinguished by their portable IDs. [SCLX contract](sclx.md) · [All-charts wire contract](../P27-C8-sclx-all-charts.md)

| Root member or record | Fields in the native export |
|---|---|
| `format`, `version`, `exportedAt` | `"SCLX"`, `"1.3"`, and the export timestamp. |
| `organization` | `organizationId`, `code`, `name`, `baseCurrency`, `fiscalYearStart`. |
| `chartOfAccounts[]` | `accountId`, `code`, `name`, `type`, `subtype`, `increaseSide`, `parentAccountId`, `currency`, `openingBalance`, `posting`, `active`. `increaseSide` is the normal balance. |
| `funds[]` | `fundId`, `code`, `name`, `type`, `parentFundId`, `active`, `effectiveFrom`, `effectiveTo`, `restrictionText`. |
| `budgets[]` | `budgetId`, `name`, integer `fiscalYear`, `version`, `active`, `lines`. Each line has `lineId`, `accountId`, `fundId`, `activityId`, `categoryCode`, `periodMonth` (`YYYY-MM`) and `amount`. |
| `transactions[]` | `transactionId`, `transactionDate`, `description`, `reference`, `status`, `correctionType`, `correctionOfTransactionId`, `lines`. Each line has `lineId`, `accountId`, `fundId`, `activityId`, `counterpartyId`, `debit`, `credit` and `memo`. |
| `extensions` | `version` is an integer. Application payloads are under `scaJakartaH2`. Individual extensions can have their own version. |

The native export uses plain decimal strings for amounts, such as `"25.5"` and `"0"`. Optional values may appear as `null`. Use exact portable IDs for references. Each transaction's debit and credit totals must agree, and the receiving app validates its accounts, funds and history rules before commit. [Accounting and validation rules](sclx.md#7-transactions-zero-values-and-generated-balancing-lines) · [SCLX serializer](../../src/main/java/org/nonprofitbookkeeping/interchange/sclx/SclxJsonSerializer.java)

Application extensions describe activities, parties, supplemental items, bank configuration, statement facts, reconciliations, fixed assets, inventory, close history, audit history, payment references, journal information, budgets and transfers. Retain extensions when transferring full company history. Legacy readers may handle some extensions differently. [Application extensions](sclx.md#8-application-extensions) · [Later extension contracts](sclx.md#p23-s5-versioned-supplemental-lifecycle) · [Legacy SCLX 1.3 fixture](../../src/test/resources/data-exchange/sclx/valid/sclx-1.3.json)

The full company sample has active and retired charts that both contain account `1000`. Each has its own `accountId`, which matches its chart membership and the corresponding transaction or bank links.

## Workspace setup SCLX

The six setup formats share the SCLX 1.3 envelope shown in the downloadable sample files. Workspace exports use `.sclx`. The import chooser also accepts earlier workspace files with a `.json` suffix when they contain the same SCLX payload. Each contains one workspace's master data. The importer checks selected section membership and shape, and **Import reviewed records** commits the checked file to the current company while preserving its company profile. Use the corresponding workspace to import the file. `budgets` and `transactions` are empty for all six, and `funds` contains records only in a Funds export. For the five nonbanking formats, `chartOfAccounts` and both arrays in `extensions.scaJakartaH2.charts` are empty. [Section writer and reader](../../src/main/java/org/nonprofitbookkeeping/interchange/sclx/SetupDataTransfer.java)

### Funds `funds.sclx`

Data is in the top-level `funds` array. `fundId` is the portable identity and `parentFundId` refers to another included fund. Fund `type` is `UNRESTRICTED`, `TEMP_RESTRICTED`, `PERM_RESTRICTED`, `DESIGNATED`, `EVENT` or `OTHER`. `active` is boolean. `parentFundId`, `effectiveFrom`, `effectiveTo` and `restrictionText` can be `null`. [Fund types](../../src/main/java/org/nonprofitbookkeeping/model/FundType.java)

### Payees and counterparties `payees.sclx`

Records are in `extensions.scaJakartaH2.counterparties.counterparties`. Each has a portable `counterpartyId`, `displayName`, boolean `active`, and `kind` of `PERSON`, `ORG` or `OTHER`. `email`, `phone` and `notes` are optional text values. The sibling `merchants` and `transactionLineMerchants` arrays are empty. [Party extension](sclx.md#82-counterparties-and-merchants-extension)

### Donors `donors.sclx`

Store donor contacts in **Payees / Counterparties** using `kind: "PERSON"` for an individual or `kind: "ORG"` for an organization. They use the same SCLX counterparty fields as payees. Contribution dates, amounts and fund allocations travel with Journal transactions in a full-company file. To associate a transaction with the donor, reference the contact's portable `counterpartyId` on its lines. [Donor contacts sample](samples/donors.sclx) · [Party and transaction links](sclx.md#82-counterparties-and-merchants-extension)

### Merchants `merchants.sclx`

Records are in `extensions.scaJakartaH2.counterparties.merchants`. Each has a `merchantId`, `name`, boolean `active` and nullable `notes`. The sibling `counterparties` and `transactionLineMerchants` arrays are empty. Transaction-to-merchant links travel with full-company SCLX. [Party extension](sclx.md#82-counterparties-and-merchants-extension)

### Banking `banking.sclx`

`extensions.scaJakartaH2.bankConfiguration` contains `banks` and `accounts` arrays. For each configured account, `bankId` refers to an included bank when populated. `ledgerAccountId` refers to `chartOfAccounts[].accountId`. Chart membership and any necessary parent ledger accounts travel with those links. The configured account's `openingBalance` is a separate value from the linked ledger account's `openingBalance`. Statements, their imports, and reconciliations use separate banking workflows or the full SCLX file. [Bank configuration contract](sclx.md#84-bank-configuration-extension) · [Chart membership rules](../P27-C8-sclx-all-charts.md)

| Record | Required base fields | Optional fields and links |
|---|---|---|
| Bank | `bankId`, `name`, `active` | `routingNumber`, `address`, `website`, `contactName`, `contactPhone`, `contactEmail`, `notes` |
| Configured bank account | `bankAccountId`, `name`, `openingBalance`, `active` | `bankId`, `ledgerAccountId`, `nickname`, `institutionName`, `accountType`, `lastFour`, `maskedAccountNumber`, `openingDate`, `statementImportFormat`, `ofxBankId`, `ofxAccountId`, `notes` |
| Bank's linked ledger account | SCLX chart account fields | For a bank ledger account, `type` is `BANK`. `parentAccountId` is the portable identity of the parent when one is present. |
| `extensions.scaJakartaH2.charts` | `version: 1`, `charts`, `accounts` | Chart row fields are `chartId`, `name`, `chartVersion`, `status`, `selected`. Membership rows have `accountId` and `chartId`. `activeChartName` and `activeChartVersion` accompany the selected chart when retained. |

### Events and activities `events.sclx`

Records are in `extensions.scaJakartaH2.activities`. Each has `activityId`, `code`, `name` and boolean `active`. Journal assignments and event accounting history belong to the full company exchange. [Activities extension](sclx.md#81-activities-extension)

### Budget categories `budget-categories.sclx`

`extensions.scaJakartaH2.budgetCategories` contains integer `version: 1` and a `categories` array. Every record includes `categoryId`, `code`, `name`, boolean `active`, `effectiveFrom`, `effectiveTo`, `description`, `createdAt` and `updatedAt`. Effective dates and description may be `null`. Codes are unique within a company without regard to case. Plans and budget lines travel through full-company SCLX. [Budget category master contract](sclx.md#p27-s4d2-complete-category-masters)

## Inventory and property in full-company SCLX

Use the full-company SCLX route for Inventory, Property Custody and the Asset Register. The examples are complete SCLX files. They include the linked company accounts, funds, and records needed to resolve portable references. Use a test database to explore the samples because saving the preview can also import accompanying records.

### Inventory `inventory.sclx`

`extensions.scaJakartaH2.inventory` has integer `version: 2`, `items` and `movements`. Import also accepts inventory extension version 1, which carries the older fixed-unit fields. [Inventory sample](samples/inventory.sclx) · [Inventory extension contract](inventory-sclx.md)

| Record | Fields |
|---|---|
| `items[]` | `itemId`, `name`, `itemType`, `quantity`, `unit`, `unitValue`, `carryingValue`, `valuationMethod`, `financialTreatment`, `acquisitionDate`, `condition`, `status`, `inventoryAccountId`, `fundId`, `createdAt`, `updatedAt`. Optional `custodian`, `storageLocation`, `notes`. |
| `movements[]` | `movementId`, `itemId`, `movementDate`, `movementType`, `quantityChange`, `resultingQuantity`, `unitValue`, `valueChange`, `resultingCarryingValue`, `createdAt`. Optional `transactionId` and `notes`. |

Version 2 uses `MOVING_WEIGHTED_AVERAGE`, with `CAPITALIZED_INVENTORY` or `EXPENSED_SUPPLY` treatment. Movement types are `RECEIPT`, `ISSUE` and `ADJUSTMENT`. Quantity and value changes can be signed. An item's `inventoryAccountId` and `fundId` resolve to top-level records. A movement's `itemId` resolves to an included item and any `transactionId` resolves to an included Journal transaction. [Item model](../../src/main/java/org/nonprofitbookkeeping/model/InventoryItem.java) · [Movement model](../../src/main/java/org/nonprofitbookkeeping/model/InventoryMovement.java)

### Property Custody `property-custody.sclx`

`extensions.scaJakartaH2.propertyCustody` has integer `version: 1` and an `events` array. Each event requires exactly one subject, `fixedAssetId` or `inventoryItemId`, resolved to an asset or inventory item in the same file. Include the referenced event for a correction and the referenced movement when a custody event has an inventory movement. [Property custody sample](samples/property-custody.sclx) · [Custody parser](../../src/main/java/org/nonprofitbookkeeping/interchange/sclx/SclxPropertyCustody.java)

| Fields | Contents |
|---|---|
| `eventId`, `eventType`, `eventDate`, `quantity`, `createdAt` | Portable identity, event type, effective date, nonnegative decimal quantity and UTC creation time. `eventType` is `ASSIGNMENT`, `CONFIRMATION`, `LOAN`, `RETURN`, `TRANSFER` or `REMOVAL`. |
| `fixedAssetId`, `inventoryItemId`, `correctionOfEventId`, `inventoryMovementId` | Portable references. Supply exactly one subject and add the correction or movement links when applicable. |
| `condition`, `confirmationStatus`, `actor`, `accountingTreatment` | Required facts. Confirmation is `NOT_REQUIRED`, `PENDING`, `CONFIRMED` or `EXCEPTION`. Treatment is `CUSTODY_ONLY`, `FIXED_ASSET_LIFECYCLE`, `INVENTORY_MOVEMENT` or `EXPENSED_NO_VALUE`. |
| `guardianName`, `guardianEmail`, `guardianPhone`, `location`, `confirmationDueDate`, `confirmationDate`, `expectedReturnDate`, `removalReason`, `authorizationReference`, `notes` | Optional custody details. |

### Fixed assets `fixed-assets.sclx`

`extensions.scaJakartaH2.fixedAssets` has integer `version: 1` with `assets` and `depreciationRuns`. Include the linked chart accounts, fund and any completed depreciation transaction. [Fixed assets sample](samples/fixed-assets.sclx) · [Fixed-asset extension contract](sclx.md#87-fixed-assets-and-completed-depreciation-extension)

| Record | Fields |
|---|---|
| `assets[]` | `assetId`, `assetAccountId`, `accumulatedDepreciationAccountId`, `depreciationExpenseAccountId`, `fundId`, `name`, `acquisitionDate`, `acquisitionCost`, `salvageValue`, `usefulLifeMonths`, `depreciationMethod`, `openingAccumulatedDepreciation`, `status`, `notes`, `createdAt`, `updatedAt`. The method is `STRAIGHT_LINE`. Status is `ACTIVE`, `DISPOSED` or `INACTIVE`. |
| `depreciationRuns[]` | `depreciationRunId`, `assetId`, `runDate`, `depreciationAmount`, `transactionId`, `notes`, `createdAt`. `transactionId` identifies the associated Journal transaction. |
| Optional `assetAcquisitions` extension | Integer `version: 1` and `assets` entries with `assetId` and `source`. Use `REGISTER_ONLY`, `NEW_PURCHASE` or `EXISTING_ENTRY`. The purchase and existing-entry sources also supply the acquisition transaction's `lineId`. |

[Acquisition provenance contract](sclx.md#p26-s1-asset-acquisition-provenance)

## Bank CSV mapping profile SCLX

The profile describes a separate bank CSV file’s headers and parsing rules. Choose the target configured bank account in Import, load the profile with **Save CSV Profile…**, then use it with **Preview Mapped Bank CSV…**. The populated extension is `extensions.scaJakartaH2.bankCsvMappingProfile`. Both `extensions.version` and `bankCsvMappingProfile.version` are the integer `1`. Put the mapping fields in the `profile` object. Leave any `chartOfAccounts`, `funds`, `budgets` and `transactions` arrays empty. The selected bank account determines where the app saves the mapping. [Mapped bank statement workflow](bank-statement-interchange.md#10-mapped-source-csv)

| Field | Type and rule |
|---|---|
| `profileName` | Required nonblank string up to 160 characters. A name and version identify a saved profile for that bank account. |
| `delimiter` | Required string. Use comma (`,`), semicolon (`;`), vertical bar (`\|`) or `TAB`. The spelling `"\\t"` is also accepted for tab. |
| `encoding` | Required `UTF-8`, `US-ASCII` or `WINDOWS-1252`. This field describes the CSV encoding. |
| `dateFormats`, `locale` | Required array of one to ten Java date patterns in trial order, such as `yyyy-MM-dd`. Locale-sensitive patterns need a `locale` such as `en-US`. |
| `decimalSeparator`, `groupingPolicy` | Optional `.` or `,` and `REJECT` or `ALLOW`. Defaults are `.` and `REJECT`. |
| `amountMode`, `debitCreditConvention` | Required `SIGNED_AMOUNT` or `DEBIT_CREDIT`. The latter requires `CREDIT_MINUS_DEBIT_ASSET_ACCOUNT`. Each source row supplies one nonnegative debit or credit value, with the other column blank. The normalized amount is credit minus debit. |
| `fixedCurrency`, `fixedAccountId` | Optional constant strings. Each must be supplied either as a constant or through the matching column. A constant takes precedence over the column. Currency is a three-letter code. Account ID is the bank's source identifier as text. |
| `trimFields`, `blankAsNull` | Optional booleans that default to `true`. |
| `columns` | Required object mapping the field names below to CSV header strings. The CSV requires a header row. Matching ignores case, leading and trailing space, and runs of repeated whitespace. |

Supply `postedDate` or `transactionDate`. For `SIGNED_AMOUNT`, supply `amount` with deposits positive and withdrawals negative. For `DEBIT_CREDIT`, supply both `debit` and `credit` column names. Available optional mappings are `sourceTransactionId`, `transactionType`, `payeeName`, `memo`, `checkNumber` and `reference`. Map `currency` and `accountId` if their constants are absent. The profile rejects unknown keys and multiple mappings to the same normalized header. A statement import uses one account and one currency. [Profile parser](../../src/main/java/org/nonprofitbookkeeping/interchange/bank/BankCsvMappingProfileDefinition.java) · [CSV parser](../../src/main/java/org/nonprofitbookkeeping/interchange/bank/BankCsvParser.java)

The signed amount sample gets the account and currency from CSV columns. The debit and credit sample supplies fixed values for both. Earlier standalone files put the same mapping fields at the top level alongside `"format": "SCA-BANK-CSV-PROFILE"` and `"version": "1.0"`. **Save CSV Profile…** reads both forms.

## Accounting Packet `manifest.json`

**Report Library → Export Accounting Packet (all funds/events)** writes a ZIP with CSV reports, an XLSX workbook and a JSON manifest. The manifest is exported report metadata. Use Chart JSON, SCLX or the workspace setup files to import accounting or setup data. [Packet writer](../../src/main/java/org/nonprofitbookkeeping/service/CoreAccountingPacketService.java)

| Fields | Contents |
|---|---|
| `packetVersion`, `applicationVersion` | String packet format version and installed application version. The current packet version is `accounting-4`. |
| `companyCode`, `companyName`, `periodStart`, `periodEndInclusive`, `balanceCutoff`, `scope`, `createdAt` | Company and report scope strings, ISO dates and UTC creation timestamp. |
| `snapshotSha256`, `dataRevision` | String identifiers for the captured snapshot and assessed accounting content. |
| `automatedReadiness`, `status`, `readinessBasis`, `recordedReviewBasis` | Text describing the assessment, its status and its basis. |
| `readinessBlockers`, `readinessWarnings`, `ledgerCapacity`, `assetInventoryCustodyCapacity` | Integer findings counts and reporting row capacities. |
| `exceptions` | Array of objects with `severity`, `area`, `reference` and `detail` strings. |
| `sections`, `omittedSections` | Arrays identifying the included and omitted report sections. |
| `budgetBasis`, `bankMetadataBasis`, `precision`, `csvSafety` | Text describing report calculation and output conventions. |
