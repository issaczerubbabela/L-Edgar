# SheetSync Architecture

This document describes the current architecture of the application, including module boundaries, runtime flows, sync behavior, and the Room database model.

## 1. High-Level Architecture

SheetSync follows an offline-first architecture:

- UI writes to local Room database immediately.
- ViewModels observe Room-backed Flows/StateFlows for reactive UI.
- WorkManager performs background synchronization to Google Apps Script.
- Google Apps Script persists/reads from Google Sheets.

```mermaid
graph TD
    U[User Interaction] --> UI[Jetpack Compose Screens]
    UI --> VM[ViewModels]
    VM --> REPO[Repositories]
    REPO --> ROOM[(Room Database)]

    VM --> WM[WorkManager Enqueue]
    WM --> SW[SyncWorker]
    SW --> API[Retrofit ApiService]
    API --> GAS[Google Apps Script Web App]
    GAS --> GS[(Google Sheets)]

    REPO --> API
    API --> REPO
    REPO --> VM
    VM --> UI
```

## 2. Layer Responsibilities

### Presentation Layer

- Built with Jetpack Compose + Navigation.
- Primary top-level destinations:
  - Trans (History: Daily, Calendar, Monthly)
  - Stats (Insights)
  - Budget (salary-cycle buckets; sub-screens: Start cycle, Plan buckets, Bucket detail)
  - Accounts
  - More (sync status, features, data tools) and Settings, opened from the gear on More
  - Review inbox and Auto-capture settings, reached from a banner on Trans, a badge on the Trans tab and More (see [AUTO_CAPTURE.md](AUTO_CAPTURE.md))
- Form-heavy flows are managed in ViewModels with reactive state.

### Domain/Application Layer (Repository contracts)

- Repository interfaces abstract data operations.
- ViewModels depend on repositories, not DAOs.
- Business logic examples:
  - Duplicate detection during import
  - Budget aggregation and progress computation
  - Account running-balance calculations

### Data Layer

- Room as source of truth for:
  - expense_records
  - account_records
  - budgets
  - dropdown_options
- Retrofit handles:
  - Transaction sync (insert/update/delete)
  - Transaction import
  - Dropdown import
  - Budget import

### Background Execution

- `SyncTriggers` (started in `SheetSyncApp`) watches Room: any Transaction waiting to sync requests a Sync, and any change to accounts, dropdowns, budgets or transactions requests a Backup. Screens never schedule sync work. All work is queued through `SyncScheduler`. `SyncWorker` sends pending Transaction changes. It's queued with `APPEND_OR_REPLACE`, so a running Sync is never cancelled, and it retries with exponential backoff.
- `BackupWorker` replaces the Sheet's accounts, dropdowns, budgets, bucket-budget tabs (cycles, buckets and category routing) and Fund tabs (Funds, holdings and Planned contributions). It runs as a separate, delayed job, so a failing Backup can't hold Transactions back. Before a phone's first Backup, `SheetListsMerger` adds the Sheet's accounts, dropdowns and budgets that the phone lacks (matched by name), and takes in the Sheet's salary cycles and Funds if it has none, so a fresh install's defaults can never replace the Sheet's real lists.
- Sync is two-way and safe to repeat (ADR-0003). Every Transaction has a permanent Transaction ID (`syncId`, assigned by a Room trigger) shared with the Sheet's ID column. `TransactionSyncer` Pulls when needed (app open, "Sync now", rows without an ID yet, or after a stale refusal) and merges each ID three ways in `SheetMerge`, then Pushes pending changes as `upsert`/`delete_ids` by ID. Each upsert carries the row revision the phone last agreed on (`syncedRevision`), and the script refuses it as stale if the row changed since, so a Sheet edit is merged rather than overwritten. A Transaction is only settled if its `localVersion` (raised by a SQLite trigger on every change) hasn't moved since Sync read it.

## 3. Navigation Architecture

```mermaid
flowchart TD
    A[App Start] --> B[Trans / History]
    A --> C[Stats / Insights]
    A --> BG[Budget]
    A --> D[Accounts]
    A --> E[More] --> E2[Settings]

    B --> B1[Log Transaction]
    BG --> BG1[Start Cycle]
    BG --> BG2[Plan Buckets]
    BG --> BG3[Bucket Detail]

    D --> D1[Account form: add / edit, Archive, Delete…]
    D --> D2[Account page] --> D2a[Reconcile sheet]
    D2 --> D1
    D --> D3[Net worth]

    E --> E1[Dropdown Management]

    Q[Quick Surfaces] --> Q1[QuickLogActivity]
    Q[Quick Surfaces] --> Q2[Quick Settings Tile]
    Q[Quick Surfaces] --> Q3[Home Widget]
    Q[Quick Surfaces] --> Q4[App Shortcut]
```

## 4. Transaction Lifecycle

```mermaid
sequenceDiagram
    participant User
    participant LogScreen
    participant LogVM as LogViewModel
    participant Repo as ExpenseRepository
    participant Room as ExpenseDao/Room
    participant WM as WorkManager
    participant Worker as SyncWorker
    participant API as ApiService
    participant GAS as Apps Script
    participant Sheet as Google Sheets

    User->>LogScreen: Save transaction
    LogScreen->>LogVM: save()
    LogVM->>Repo: save/update(record, isSynced=false, syncAction=INSERT|UPDATE)
    Repo->>Room: insert/update
    Room-->>LogVM: local write complete
    Room-->>WM: SyncTriggers sees the unsynced row → SyncScheduler.requestSync() (APPEND_OR_REPLACE; a delayed BackupWorker too)

    WM->>Worker: run doWork()

    opt Pull (app open, Sync now, unlinked rows)
        Worker->>API: importRecords(transactions)
        API->>GAS: GET (under lock: assign missing IDs)
        GAS-->>Worker: rows with id + revision, scriptVersion 2
        Worker->>Room: apply SheetMerge steps (version-checked, one Room transaction)
    end

    alt pending INSERT/UPDATE (batches of 50)
        Worker->>API: syncRecords(upsert, transactions with base revision)
        API->>GAS: POST (under lock)
        GAS->>Sheet: overwrite row with that ID, or append; refuse rows changed since base
        GAS-->>Worker: ok, revisions, stale
        Worker->>Room: markSyncedIfUnchanged(id, localVersion, revision)
        opt any stale
            Worker->>API: Pull and merge (conflict or settle)
        end
    end

    alt pending DELETE
        Worker->>API: syncRecords(delete_ids, ids)
        GAS->>Sheet: delete rows by ID (missing = already gone)
        Worker->>Room: finishDeleteIfUnchanged(id, localVersion)
    end
```

## 5. Import Flows

### Google Sheets Import

1. Settings triggers importFromSheets.
2. Repository imports dropdowns, accounts and budgets and overwrites the local lists, then bucket_budgets (cycles with nested buckets and categories), replacing the local cycle tables.
3. Transactions come in through the same Pull as every Sync (`TransactionSyncer`), merged by Transaction ID; conflicts appear in More.

### CSV Import

1. Settings picks CSV file.
2. CsvParser parses header-based columns.
3. Records inserted via repository.
4. Optional duplicate skipping based on toggle.

## 6. Database Model (Room)

```mermaid
erDiagram
    ACCOUNT_RECORDS ||--o{ EXPENSE_RECORDS : fromAccountId
    ACCOUNT_RECORDS ||--o{ EXPENSE_RECORDS : toAccountId
    ACCOUNT_RECORDS ||--o{ EXPENSE_RECORDS : accountId

    ACCOUNT_RECORDS {
        long id PK
        string groupName
        string accountName
        double initialBalance
        string initialBalanceDate
        bool isHidden
        bool includeInTotals
        string reconciledAt
    }

    EXPENSE_RECORDS {
        long id PK
        string date
        string type
        string category
        string description
        double amount
        long accountId FK
        long fromAccountId FK
        long toAccountId FK
        string remarks
        bool isSynced
        string remoteTimestamp
        string syncAction
        long localVersion
        string syncId UK
        string syncedRevision
        string sheetConflictJson
    }

    BUDGETS {
        long id PK
        string monthYear
        string category
        double amount
    }

    BUDGET_CYCLES ||--o{ BUDGET_BUCKETS : cycleId
    BUDGET_BUCKETS ||--o{ BUCKET_CATEGORIES : "bucketId, cycleId"

    BUDGET_CYCLES {
        long id PK
        string startDate
        string endDate
        double spendableAmount
        string closedAt
    }

    BUDGET_BUCKETS {
        long id PK
        long cycleId FK
        string name
        string note
        int colorIndex
        string emoji
        double allocatedAmount
        int sortOrder
    }

    BUCKET_CATEGORIES {
        long id PK
        long cycleId FK
        long bucketId FK
        string category
    }

    FUNDS ||--o{ FUND_HOLDINGS : fundId
    ACCOUNT_RECORDS ||--o{ FUND_HOLDINGS : accountId
    FUNDS ||--o{ FUND_PLANS : fundId
    BUDGET_CYCLES ||--o{ FUND_PLANS : cycleId

    FUNDS {
        long id PK
        string name
        string emoji
        int colorIndex
        double targetAmount
        string dueDate
        string archivedAt
        int sortOrder
        string createdDate
    }

    FUND_HOLDINGS {
        long id PK
        long fundId FK
        long accountId FK
        string kind
        double amount
        double openingAmount
        string startDate
    }

    FUND_PLANS {
        long fundId PK
        long cycleId PK
        double plannedAmount
    }

    DROPDOWN_OPTIONS {
        long id PK
        string optionType
        string name
        int displayOrder
    }

    ACCOUNT_RECORDS ||--o{ CAPTURED_TRANSACTIONS : accountId
    ACCOUNT_RECORDS ||--o{ ACCOUNT_ALIASES : accountId

    CAPTURED_TRANSACTIONS {
        long id PK
        string rawHash UK
        double amount
        string direction
        string merchantNorm
        string accountHint
        long accountId FK
        string suggestedCategory
        long suggestedToAccountId "suggested Transfer's other Account"
        double confidence
        string status
        long confirmedExpenseId
    }

    MERCHANT_RULES {
        string merchantNorm PK
        string direction PK "DEBIT or CREDIT"
        string category
        string type "Expense, Income or Transfer"
        long toAccountId "Transfer's other Account, nullable"
        string origin
        int streak
        string description "renamed title, nullable"
    }

    ACCOUNT_ALIASES {
        string alias PK
        long accountId FK
    }

    UNPARSED_ALERTS {
        long id PK
        string sender
        string rawText
        string rawHash UK
        long capturedAt
    }
```

## 7. Table-Level Details

### expense_records

- Purpose: transaction ledger and sync state tracking.
- Important behavior:
  - Soft delete for sync by setting syncAction=DELETE.
  - Hard delete after successful remote delete.
  - isSynced + syncAction drives worker behavior.
  - Triggers: `localVersion` rises on every change; a Transaction inserted unsynced gets a `syncId`.
  - `syncedRevision` is the Sheet row revision both sides last agreed on; `sheetConflictJson` holds the Sheet's version while in a Sync conflict.

### account_records

- Purpose: logical accounts for transfer and balance calculations.
- Used by:
  - Account listing and detail statement screens.
  - Transfer transactions (fromAccountId/toAccountId).
- Balances, totals, statements and net worth are worked out only in the pure `account/AccountMath`, from the
  snapshots `AccountRepository.getAccountBook()` reads. An `Adjustment` Transaction (ADR-0009) moves only its
  `accountId`'s balance. An Account is a Liability when its group's `dropdown_options.role` is `LIABILITY`;
  v24 gave that role to groups whose names matched the old keywords and added `reconciledAt` (null until Reconciled).
- Screens read their state from Android-free builders over the same book: `AccountsTab`, `AccountPage`,
  `NetWorthScreen` and `ReconcileSheet` (in `viewmodel/`), each with a unit test. Reconcile and Start fresh are
  pure in `account/Reconcile`; `AccountRepository.reconcile` / `startFresh` write the result in one Room transaction.

### budgets

- Purpose: monthly budget configuration.
- Unique index: (monthYear, category).
- Includes both category-level entries and total-budget semantics from app logic.

### budget_cycles / budget_buckets / bucket_categories

- Purpose: salary-cycle bucket budgeting. A cycle is the money to spend between two paydays,
  a bucket is a named pot inside one cycle, and bucket_categories routes expense categories into buckets.
- A cycle with a null closedAt is the running one. It stays running past its endDate until the next
  cycle is started, so spend logged after payday is never orphaned.
- Buckets belong to a cycle (not shared across cycles), so a closed cycle is immutable history and
  "carry over" is a copy.
- One category per bucket is enforced by the unique index on bucket_categories (cycleId, category),
  which is case-insensitive (NOCASE) because category names are matched ignoring case elsewhere.
  The composite foreign key (bucketId, cycleId) -> budget_buckets(id, cycleId) keeps the repeated
  cycleId honest. Assigning uses REPLACE, so a category moves between buckets instead of duplicating.
- Categories with no row are "Unbucketed", a virtual bucket that is derived, never stored.
- Spent and remaining amounts are derived from expense_records over the cycle's date range, not stored.
- No per-row sync fields: like budgets, these are backed up wholesale rather than tracked per record.
- Cycle rules live in data/bucket/ as pure functions: CycleCalendar (day counts, pace, overdue),
  CycleSummaryBuilder (derives spend per bucket from expense_records), CyclePace (the one Daily pace, after the
  Repeat rules still due before the cycle ends), CycleTransitions (validation and the
  closing rule when a new cycle starts) and SalaryDetector. BucketBudgetRepository.startCycle runs the
  close-open-carry-over sequence in one Room transaction.
- v16 -> v17 migration (data/local/migration/BucketBudgetMigration.kt) creates the tables and seeds the
  first cycle from the most recent month in budgets. The budgets table itself is left untouched.

### Bucket budget sync (Google Sheets)

- Backed up wholesale on every sync and restored wholesale on import, like budgets. Stored in three
  sheets (`_cycles`, `_buckets`, `_bucket_categories`) but sent and returned as one nested list of
  cycles, each holding its buckets, each holding its category names, so a restore never re-links ids.
- Request: `{action: "backup", target: "bucket_budgets", records: [], cycles: [...]}`. Cycles travel in
  `cycles` and `records` stays empty on purpose: a script deployed before this target existed treats
  `records` as transactions and would append junk rows to the transaction sheet. With `records`
  empty that older script does nothing.
- The app trusts a reply only if it carries the new script's marker (`type: "bucket_budgets_backed_up"`
  for a backup, `type: "bucket_budgets"` for a fetch). Without it the app reports "script outdated" and
  carries on; an outdated script never fails the whole sync.
- Date and free-text columns are written as plain text so Sheets does not turn ISO dates into Date cells
  or parse notes and category names that start with `=` as formulas.
- Restore treats the sheet as untrusted (data/bucket/BucketBackup.kt): malformed cycles are dropped,
  categories are de-duplicated per cycle ignoring case, and at most one cycle can come back running.
  An empty or outdated sheet never wipes local cycles. On a device with no cycles, the restored monthly
  budgets are carried across as on upgrade.
- The script exists twice: `scripts/AppsScript.gs` and the copy in `AppsScriptSetupScreen.kt` that users
  paste in. `scripts/tests/bucket-budgets.test.js` runs both against a fake spreadsheet, in India and Los
  Angeles time zones, and fails if they drift. It also runs the pre-change script from
  `scripts/tests/fixtures/` to prove the compatibility above. `BucketBudgetContractTest` and the test
  share golden request/response files, so a field renamed on either side fails a test.

### funds / fund_holdings / fund_plans

- Purpose: Funds, labels on Account money that live outside Salary cycles (terms in `CONTEXT.md`; ADR-0011). Added in database v28.
- A holding is `WHOLE` (the Account's balance is the holding) or `FIXED` (`amount` of a shared Account). `openingAmount` is
  history only: a holding's value is never more than its Account balance or fixed amount. A Fund holds an Account once
  (unique `fundId, accountId`), and `FundRepository.saveHolding` keeps an Account the WHOLE holding of one Fund at most and
  never both whole and in part. Deleting a Fund, Account or cycle cascades to its holdings and plans.
- `fund_plans` is a Planned contribution per (Fund, cycle). Carry over on Start cycle copies the active Funds' plans.
- No Transaction is linked to a Fund. All the maths (holding values, Fund balances, Set aside, draws, Your money, Free,
  shortfalls) lives in the pure `fund/FundMath`. `CycleSummaryBuilder` takes an optional `FundsSnapshot`: without one every
  figure is as before; with one, Expenses drawn from a Fund's whole Account leave the cycle, Set aside comes off Left to
  spend, and Planned contributions come off Unallocated.
- Backed up wholesale like bucket budgets, to `_funds`, `_fund_holdings` and `_fund_plans` (target `funds`, SCRIPT_VERSION 3),
  sent nested in `funds` with `records` empty. Holdings are keyed by Account name and plans by cycle start date, because Import
  rebuilds those ids; `FundsRestorer` restores Funds after Accounts and cycles, and puts the phone's own Funds back when the
  Sheet has none or the script predates Funds. An outdated script makes `BackupWorker` skip Funds and Settings ask for a
  redeploy. `scripts/tests/funds.test.js` and `FundContractTest` share golden request/response files.

### dropdown_options

- Purpose: configurable app dictionaries.
- optionType values currently cover:
  - EXPENSE_CATEGORY
  - INCOME_CATEGORY
  - ACCOUNT_GROUP
  - PAYMENT_MODE

### captured_transactions / merchant_rules / account_aliases / unparsed_alerts

- Purpose: auto-capture (see [AUTO_CAPTURE.md](AUTO_CAPTURE.md)). Added in database v19 (the first three) and v20.
- `captured_transactions` holds a parsed alert until the user confirms or dismisses it (`status`: PENDING,
  CONFIRMED, DISMISSED, DUPLICATE, POSSIBLE_DUPLICATE, TRIP, PAIRED, LINKED). `rawHash` is unique, which is the
  same-alert dedupe. Only a Confirm creates an `expense_records` row (`confirmedExpenseId`), in one Room
  transaction. A confirmed Transfer's other half becomes PAIRED in that same transaction and shares its
  `confirmedExpenseId` (ADR-0006). A capture for a Transaction the user had already logged becomes LINKED
  with that Transaction's id and writes no row; POSSIBLE_DUPLICATE is a waiting capture that matched one on
  arrival, so it was never notified. No migration: both are status strings.
- `merchant_rules` is keyed by (`merchantNorm`, `direction`) since v27; `origin` is USER, LEARNED or CANDIDATE
  (a candidate is a run of confirmations, never matched). A Transfer rule stores its other Account in `toAccountId`.
- None of these tables is sent to the Sheet or covered by `BackupWorker`.

### trips / trip_members / trip_expenses / trip_expense_shares / trip_settlements

- Purpose: splitting a trip's shared costs (terms in `CONTEXT.md` under Trips; ADR-0008). Added in database v22; v23 added
  `trip_members.colorIndex` and `trip_expense_shares.locked`.
- Amounts are whole paise. `trip_expenses.splitMode` is `EQUAL` or `CUSTOM`; before v23 it could also be `ADJUST` or
  `EXACT`, which the 22 -> 23 migration converts (`trip/LegacySplit`) so every stored Share is unchanged. In a Custom
  split a `trip_expense_shares` row with `locked = 1` holds the Locked amount in `inputPaise`; everyone else splits the rest.
- All the maths (Shares, Balances, the Settle-up plan and its check, ledgers, chart numbers, export text) lives in the pure
  `trip/` package (`TripMath`, `TripSummary`, `TripExports`) and is unit tested without Android.
- Only Post writes to `expense_records` (the user's Share, `trip_expenses.postedExpenseId` links back); none of these tables is
  sent to the Sheet or covered by `BackupWorker`.

### transaction_splits / transaction_split_shares

- Purpose: splitting a single Expense Transaction paid by the user for a group (terms in `CONTEXT.md` under Transaction splits; ADR-0013). Added in database v30 (`SplitMigration`).
- Local-only like Trips and Repeat rules. Linked 1-to-1 to `expense_records(id)` with `ON DELETE CASCADE`; active queries filter out `syncAction = 'DELETE'`.
- All split maths (equal split with exact paisa distribution, locked custom splits, effective expense deduction) lives in the pure `split/SplitMath`. Marking a share paid atomically updates `expense_records.amount = totalPaidPaise − sum(paidPaise)` so Ledger, Budget Buckets, Stats, Account balances, Google Sheets (`_responses`), and `web/` stay in agreement automatically.
- `capture/pair/SplitRepaymentMatcher` matches waiting `CREDIT` captures to unpaid shares in To review; marking paid resolves the capture as `SPLIT_REPAYMENT` without logging a duplicate Income row.

## 8. Dependency Injection Graph (Conceptual)

```mermaid
graph TD
    H[Hilt] --> DB[SheetSyncDatabase]
    H --> DAO1[ExpenseDao]
    H --> DAO2[AccountDao]
    H --> DAO3[BudgetDao]
    H --> DAO4[DropdownOptionDao]
    H --> DAO5[BucketBudgetDao]
    H --> NET[Retrofit ApiService]
    H --> WMF[HiltWorkerFactory]

    DAO1 --> R1[ExpenseRepositoryImpl]
    DAO2 --> R2[AccountRepositoryImpl]
    DAO3 --> R3[BudgetRepositoryImpl]
    DAO4 --> R4[DropdownOptionRepositoryImpl]
    DAO5 --> R5[BucketBudgetRepositoryImpl]
    NET --> R1

    R1 --> VM1[LogViewModel]
    R1 --> VM2[History/Insights/Settings]
    R2 --> VM3[Accounts ViewModels]
    R3 --> VM4[Budget/Total ViewModels]
    R4 --> VM5[Dropdown + QuickLog]

    WMF --> SW[SyncWorker]
    R1 --> SW
    R3 --> SW
    R4 --> SW
    NET --> SW
```

## 9. Operational Notes

- The app is intentionally resilient to intermittent connectivity due to local-first persistence + queued sync.
- Remote endpoint changes (Apps Script redeploy) require pasting the new URL into Database Setup (Sheets).
- Sync includes not only transactions but also dropdown and budget backup to support restore scenarios.
