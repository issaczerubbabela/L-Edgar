package com.issaczerubbabel.ledgar.ui.screens

/**
 * One release, in Keep a Changelog sections. The in-app changelog shows [added], [changed] and
 * [fixed]; [developer] notes only appear in CHANGELOG.md. ChangelogMarkdownTest keeps CHANGELOG.md
 * in step with this list, and the release workflow publishes that file's section as release notes.
 */
data class ChangelogRelease(
    val version: String,
    val date: String,
    val added: List<String> = emptyList(),
    val changed: List<String> = emptyList(),
    val fixed: List<String> = emptyList(),
    val developer: List<String> = emptyList()
)

val changelogReleases: List<ChangelogRelease> = listOf(
    ChangelogRelease(
        version = "v1.10.0",
        date = "2026-12-07",
        added = listOf(
            "Auto-capture: reads Amazon Pay Balance payments, gift cards and cashback from Amazon Pay's emails"
        ),
        developer = listOf(
            "Auto-capture: AmazonPayEmailParser on real emails, AccountHint for aliases by source, CaptureKinds for cashback (#181)"
        )
    ),
    ChangelogRelease(
        version = "v1.9.0",
        date = "2026-12-07",
        added = listOf(
            "Auto-capture: a payment's bank SMS and Google Pay alert become one capture, with who you paid",
            "Auto-capture: reads HDFC NEFT, NetBanking and RD debits, which landed under Alerts we couldn't read",
            "Auto-capture: reads HDFC's alert emails through Gmail, when you turn on Read bank emails",
            "Splits: split an Expense when you confirm, log or edit it, and its spend drops as each person pays you back",
            "Auto-capture: a repayment from someone in a Split offers Mark paid, without logging it as Income"
        ),
        fixed = listOf(
            "Auto-capture: payment requests, offers and game bonuses, mandates and pending refunds aren't captured",
            "Auto-capture: reads Google Pay's real notifications for money received and Autopay"
        ),
        developer = listOf(
            "Auto-capture design for email, Amazon Pay and merged alerts (#176): Alert, Not-a-payment alert, ADR-0012",
            "Auto-capture: NotAPayment phrase list checked by ParserRegistry.read before any parser (#177)",
            "Auto-capture: GmailNotification, BankEmails and HdfcEmailParser, tested on real HDFC emails with digits blanked (#180)",
            "Transaction splits: Room v30 split tables, SplitMath, SplitRepaymentMatcher, Splits hub, Budget/Ledger badges, ADR-0013",
            "Splits: Save asks to re-balance a split Expense whose amount changed, so a repayment can't overwrite it (SplitMath.needsRebalance)"
        )
    ),
    ChangelogRelease(
        version = "v1.8.1",
        date = "2026-11-28",
        added = listOf(
            "Budget: Repeats still due before payday, and a Daily pace that leaves room for them",
            "Repeating: suggests repeats found in your Ledger, made a Repeat rule in one tap"
        ),
        changed = listOf(
            "Daily reminder: says how many captures are waiting, and Review opens To review",
            "Categories: Delete asks first when a Category is in use, and Undo brings it back"
        ),
        fixed = listOf(
            "Add Transaction: saves on today's date when the screen was left open past midnight",
            "Auto-capture: a saved rule no longer files captures under a Category you've removed",
            "Budget: offers to raise spendable when Funds start mid-cycle, so Set aside isn't counted twice"
        ),
        developer = listOf(
            "CurrentDate source and LogDateState replace dates read once (#22); CyclePace is the one Daily pace (#135)",
            "Pure RepeatFinder (#98), SpendableTopUp (#156), WaitingCaptures (#161) and Dropdown usage counts (#160), tested"
        )
    ),
    ChangelogRelease(
        version = "v1.8.0",
        date = "2026-11-27",
        added = listOf(
            "Funds: label money for a purpose in More > Funds, holding a whole account or a fixed amount of one",
            "Funds: each Fund shows its holdings, this cycle's planned and transferred amounts, and its history",
            "Funds: after a Transfer out of a Fund's account, Keep earmarked labels the money where it landed",
            "Accounts: an Account's page shows Free next to its balance once you have a Fund",
            "Budget: a Your money card splits your money into Funds, This cycle and Free, Account by Account",
            "Budget: a Set aside section shows each Fund's planned contribution and what is still to transfer",
            "Stats: tap a Fund in Saved by Fund, or in the Budget tab's Set aside, to open its page",
            "Budget: Plan this cycle sets each Fund's planned contribution, adds a New fund, and Carry over copies them",
            "Database Setup: a hint asks you to redeploy the script when a Backup had to skip your Funds"
        ),
        changed = listOf(
            "Stats: money moved into a Fund's Account counts as Saved and money taken out comes off it, with Saved by Fund",
            "Budget: Left to spend takes off money Set aside, and spending from a Fund's Account leaves the cycle",
            "Budget: Start new cycle asks for your whole salary, since Set aside now comes out of it"
        ),
        fixed = listOf(
            "Accounts: renaming one updates its transactions in the Sheet, and Re-send to Sheet repairs older renames",
            "Budget: an expense dated after the Salary cycle ends no longer comes off this cycle's Left to spend"
        ),
        developer = listOf(
            "Funds: glossary terms (Fund, Holding, Set aside, Free, Unallocated) and ADR-0011, Funds are labels on Account money",
            "Funds: Room v28 adds funds, fund_holdings and fund_plans, with FundMath, FundRepository and Fund figures in CycleSummary",
            "Funds: backed up to the Sheet's Fund tabs (script version 3) and restored on Import by Account name and cycle start date",
            "Funds: StatsReport counts Set aside as Saved via FundMath and passes the Funds snapshot to the cycle view (#153)",
            "Funds: budgetHome and planBuckets build the Budget and Plan state, and every Left to spend gets the Funds snapshot (#41)",
            "Funds review: Free counts only Included holdings, releases reduce Saved, one TransactionSnapshot mapper, atomic saveFund"
        )
    ),
    ChangelogRelease(
        version = "v1.7.0",
        date = "2026-11-27",
        added = listOf(
            "Web version (web folder): view and edit transactions, Stats, Budget and Accounts from a PC or iPad browser",
            "Auto-capture: switch a capture to a Transfer, or open it in full with Edit",
            "Auto-capture: a merchant you keep confirming as a Transfer to one Account is suggested that way next time",
            "Auto-capture: guesses Category and Description from what you logged before, like Lunch or Tea",
            "To review: up to 2 other guessed titles show as chips under a card, and tapping one uses it",
            "Auto-capture: an alert from your bank's app with an unknown account number suggests your Account",
            "To review: each Confirm sharpens the guesses on waiting captures, never changing what you picked",
            "Auto-capture: a capture you already logged by hand says so, and Same one links it instead of adding it twice",
            "Auto-capture: a debit and credit between your own Accounts pair up as one Transfer, even from the notification",
            "Ledger: changing a captured transaction's Category or type teaches Auto-capture, as a Confirm would"
        ),
        changed = listOf(
            "To review: captures grouped by day with Confirm day, compact rows and Ready / Needs a pick filters",
            "To review: the bulk sheet lists Check captures that are Ready unticked, so you can tick them in too"
        ),
        fixed = listOf(
            "Auto-capture: a bank alert saying \"debited ... NAME credited\" is filed as an Expense, not Income",
            "Auto-capture: a payment to a UPI ID shows who you paid instead of Payment"
        ),
        developer = listOf(
            "web/: Vite + React client on the Apps Script contract, with ported account, bucket and Stats maths, tests and a mock script",
            "Web workflow tests and builds web/ on each change and publishes it to GitHub Pages from main",
            "ParsingUtils.directionOf picks whichever debit/credit word comes first, shared by Generic/HDFC/Axis parsers",
            "ParsingUtils.vpaOf reads the \"to VPA/UPI ID handle@psp\" payee for Generic/HDFC/Axis debits, tested on synthetic alerts",
            "Merchant rules are keyed by merchant and direction and can mean a Transfer (Room 26 → 27, migration tested)",
            "TransferPairMatcher pairs a confirmed Transfer with its other half (ADR-0006 accepted); CaptureConfirmer shares Undo",
            "Capture predictor: pure HistoryMatch (R2), NaiveBayesCategorizer, DescriptionGuesser and AccountGuesser, unit tested",
            "ADR-0010 \"Only a saved rule reaches High\"; guesses live in traceJson via CaptureTrace, adding no migration",
            "CaptureIngestor.reguessPending runs after each Confirm (CaptureReguessTest); a picked Category or other Account pins the type",
            "Pure LedgerMatcher finds the logged Transaction a capture repeats; a link is status LINKED, no migration",
            "Pure CaptureInbox groups To review by day and builds its filters, bulk sheet and TalkBack sentence, unit tested",
            "Pure TransferSuggestions reuses TransferPairMatcher's rules; a Split is kept in traceJson, so no migration",
            "LedgerEditLearner in ExpenseRepository teaches rules from Category/type edits via MerchantRuleTeacher, as Confirm does",
            "CaptureIngestor notifies High Transfer rules; CaptureActionHandler confirms them with the inbox's pairing",
            "LedgerEditLearner teaches each rule in its own Room transaction, best effort via the shared bestEffort helper"
        )
    ),
    ChangelogRelease(
        version = "v1.6.0",
        date = "2026-10-13",
        added = listOf(
            "Daily reminder: an evening nudge if nothing was logged today, showing Left to spend, with a Log now button",
            "Daily reminder: confirming an auto-captured transaction counts as logging, so the reminder stays quiet",
            "Add Transaction: a Repeat chip for rent, SIPs or salary, which then adds itself on each date",
            "Repeating (in More): see what's coming, pause, edit or delete a repeat, and set it to Ask me first",
            "Ledger: a chip shows Ask me first repeats waiting for Add, Edit & add or Skip",
            "Repeats stay on this phone for now: a reinstall keeps the transactions they added but not the repeats",
            "To review: swipe a card right to Confirm or left to Dismiss, and Undo any decision for 5 seconds",
            "To review: tap a card's title to rename it, with descriptions you've used before as suggestions",
            "Auto-capture: a merchant you renamed keeps that name on its later captures and their notifications",
            "Add Transaction and Quick Add: add, subtract, multiply or divide on the keypad, then = and save the result",
            "Add Transaction: the Note sheet suggests descriptions you've used, and fills their usual Category and Account"
        ),
        changed = listOf(
            "Search: find Categories, Accounts and amounts, and narrow with Type, Date, Category, Account and Amount chips",
            "Search: totals show Spent and Earned the way Stats counts them, and your search stays after rotating"
        ),
        developer = listOf(
            "CONTEXT.md defines Repeat rule and Repeating transaction, and Merchant rules remember a renamed description",
            "Daily reminder: ReminderRules.message is pure and unit tested; MainActivity takes an open-Add-Transaction extra",
            "Repeat rules: local-only recurring_rules table (Room 24 → 25), pure RepeatSchedule, repository and migration tests",
            "UndoableDeletes became UndoableActions on an injected app scope, tested with kotlinx-coroutines-test",
            "Merchant rules keep a description (Room 25 → 26); pure DescriptionSuggestions is ready for #82 to reuse",
            "CaptureRepositoryImplTest, UndoableActionsTest and DescriptionSuggestionsTest cover renames, Undo and suggestions",
            "AmountInput: pure evaluateAmount (× ÷ before + −, BigDecimal, half-up to the paisa) with tests for entry and limits",
            "DescriptionSuggestions.fill keeps the user's own Category and Account choices and never changes them on an edit",
            "TransactionSearch: pure matching, chips, date presets and Stats-rule totals, tested; the SQL search query is gone"
        )
    ),
    ChangelogRelease(
        version = "v1.5.0",
        date = "2026-10-12",
        changed = listOf(
            "Ledger (was Trans.): the month is the title; tap it for a 12-month grid. Bookmarks moves to the ⋮ menu",
            "Ledger: theme colours throughout, plain weekday headers, and day headers without the repeated month",
            "Ledger: waiting captures show as a small chip, the Trip card is compact, and an empty month offers Add",
            "Ledger: the Ledger tab stays highlighted on Search, Bookmarks and the capture inbox",
            "Monthly: shows the year of the Ledger's month, and its arrows step a year keeping the month",
            "Monthly: tap a month or week to open it on Daily, with a separate arrow to show its weeks",
            "Search: results are grouped by date, with the month in each header since they span all time",
            "Ledger: Filter opens over the month you're looking at; the separate Filter and Filtered screens are gone",
            "Ledger: the summary reads Income, Expenses and Net, and amounts use Indian grouping without \".00\"",
            "Ledger: transactions look the same here, in Search, Bookmarks and on Account pages, and a tap opens one sheet",
            "Ledger: a transaction's sheet has Copy for today and Copy for its date, and Bookmark says what it'll do",
            "Ledger: the confirm before deleting several transactions names how many and their Net",
            "Ledger: Change date, category, account or description say what they'll change and what they skip"
        ),
        added = listOf(
            "Ledger: TalkBack reads each transaction, day and Calendar cell as one sentence that says Income or Expense",
            "Undo a deleted transaction for 5 seconds on the Ledger, Search, Bookmarks, Account pages and Edit",
            "Ledger: ✕ or Back leaves selection, and Select all in <month> picks every row on screen",
            "Ledger: filter the month on screen by category and account, shown as removable chips under the tabs",
            "Search: pick a date range instead of typing dates, and see your words highlighted in the results",
            "Calendar: tap a day to see its transactions, open one in place, or Add on that day without pinning the date"
        ),
        fixed = listOf(
            "Search: the keyboard stays down after you close a transaction, so it never covers Undo",
            "Ledger: big amounts show in full instead of being cut off",
            "Ledger: a day's transactions keep their order after a Sync",
            "Ledger: a Calendar day where you spent more than you earned shows a minus, in short readable amounts",
            "Ledger: Change category no longer gives a Transfer a category or an Expense an income one",
            "Ledger: with large text, Calendar days and rows grow instead of cutting off dates and amounts",
            "Monthly: amounts are stacked so none are cut off, weeks run Sunday to Saturday, and a future year says so",
            "Ledger: Filter finds Food paid from HDFC, not every Food and every HDFC one, and finds renamed categories"
        ),
        developer = listOf(
            "Glossary: Net (the Ledger's raw Income minus Expenses) and Ledger (the tab that lists every Transaction)",
            "Ledger: a pure Ledger module builds the summary, day groups and Calendar cells off the main thread, with tests",
            "Ledger: one shared Transaction row and transaction sheet in ui/components; the Ledger module builds their contents",
            "A delete offering Undo lives in the UndoableDeletes singleton until final, so Undo never races a Sync",
            "Ledger: a pure batch plan decides which selected rows a change fits; the DAO guards category and account writes",
            "Ledger: filter matching, options and chips live in the Ledger module, with tests; old filter screens deleted",
            "Ledger: Search's date groups, range label and match highlighting come from the Ledger module, with tests",
            "Ledger: Add transaction takes an optional prefillDate for one Transaction; a shared DaySheet hosts the day",
            "Ledger: Monthly's months and weeks come from the Ledger module, with tests; MonthlyViewModel merged away",
            "Ledger: the month grid and capture chip text come from the Ledger module; hard-coded header colours removed",
            "Ledger: spoken labels for rows, days, cells and Monthly come from the Ledger module, with tests"
        )
    ),
    ChangelogRelease(
        version = "v1.4.0",
        date = "2026-10-09",
        added = listOf(
            "Dropdowns: an Account group can count as Liability, such as a credit card or loan",
            "Reconcile: type what your bank shows and a Balance adjustment closes the gap without rewriting history",
            "Reconcile: Start fresh from today sets a new starting balance after a long break",
            "Accounts: each Account says when you last reconciled it, with a dot after 30 days",
            "Accounts: transfers naming an account you don't have are listed, so you can pick the right one",
            "Net worth: the trend over 6M, 1Y or All, where your money is, and this month's biggest movers"
        ),
        changed = listOf(
            "Accounts: the list, an Account's page and Net worth all show the same balance for an Account",
            "Accounts: a Transaction changes a balance only when dated after its As-of date, however late you log it",
            "Accounts: Liabilities come from the Liability role, and an overpaid card lowers them",
            "Accounts: Assets, Liabilities and Total leave out Accounts that aren't included in totals",
            "Net worth (was Overall Stats): cash flow leaves out money moved between your own Accounts",
            "Income and expense amounts are lighter on dark backgrounds, so they're easier to read",
            "Account page: Balance today, Transfer and Add buttons, and one scrolling statement in place of the chart",
            "Account page: each month shows Opening, In, Out and Closing that add up, and rows show the balance after",
            "Accounts: a Net worth card with this month's change, and collapsible groups with their subtotals",
            "Accounts: drag Accounts and groups in Edit order; Show/Hide and Delete live in an Account's edit form",
            "Accounts: one Add/Edit form; a Liability asks for the Amount owed, and the Initial balance is set once",
            "Accounts: Archive or Delete… in the edit form; Delete… moves an Account's transactions or deletes them"
        ),
        fixed = listOf(
            "Accounts: old transfers that only saved the destination's name count on that Account everywhere",
            "Accounts: totals and balances add up to the paisa, with no stray digits or −₹0.00",
            "Backups keep when each Account was last reconciled, so an Import no longer forgets it",
            "Accounts: a group whose Accounts are all archived or hidden no longer shows an empty ₹0.00 card"
        ),
        developer = listOf(
            "AccountMath: one pure module for balances, totals, statements, net worth, cash flow and movers, with tests",
            "Room 23 → 24: reconciledAt, Liability roles from the old keywords, and Transfers linked to their destination",
            "Adjustment Transaction type (ADR-0009): syncs with its sign, moves only Account balances, never Stats or Buckets",
            "formatMoney: exact ₹ amounts with Indian grouping, a true minus and an optional +, with tests",
            "Accounts tab and Account page state come from Android-free AccountsTab and AccountPage, with tests",
            "AccountForm: the form's validation, signs and delete rule are Android-free, with tests; AddAccountScreen is gone",
            "Reconcile: pure outcome and sheet logic, written by AccountRepository in one Room transaction, with tests",
            "Apps Script: _accounts gains Reconciled At after Last Backed Up; an older Sheet reads it as blank",
            "NetWorthScreen: Android-free state for the Net worth screen, with tests; the Overall Stats files are gone",
            "Net worth charts set In/Out and line colours explicitly, and groups below zero stay listed so shares add up"
        )
    ),
    ChangelogRelease(
        version = "v1.3.2",
        date = "2026-10-05",
        changed = listOf(
            "More: sync status, Trips, Auto-capture and your data tools on one screen, with settings behind the gear",
            "Settings: grouped into Appearance, Security, Sync & backup, About and a Danger zone",
            "Erase all local data (was Reset All Data): sits in the Danger zone and needs you to type ERASE",
            "Theme option \"System MUI\" is now \"System default\""
        ),
        developer = listOf(
            "More tab: MoreScreen and SettingsScreen split, with new features added in one place (MoreFeatures)"
        )
    ),
    ChangelogRelease(
        version = "v1.3.1",
        date = "2026-10-05",
        added = listOf(
            "Trips: a Summary tab with charts by Category, Paid vs Share and spend by day",
            "Trips: every person has a colour, shown on their expenses, balances and payments",
            "Trips: tap Does this settle everyone? or a payment to see how the balances add up",
            "Trips: export a statement for one person, a balances CSV or a PDF report"
        ),
        changed = listOf(
            "Trips: Custom split replaces Adjust and Exact. Type an amount to lock it; the rest splits equally",
            "Trips: roomier screens that adapt to small phones, large fonts and tablets",
            "Changelog: shorter entries, each under the version it shipped in"
        ),
        developer = listOf(
            "Trip tables 22 → 23: person colours, and Adjust / Exact splits become Custom with every Share unchanged",
            "TripMath gains the Custom split, settle-up check and ledgers; TripSummary and TripExports have tests",
            "ChangelogMarkdownTest enforces the changelog style: length, sentence count, capitals, no repeats, ordered dates",
            "Changelog rebuilt from the release tags (0.x into 1.0.0, 1.0.1-1.0.2 into 1.1.0, auto-capture into 1.2.0)",
            "ui-ux-pro-max design skill (nextlevelbuilder/ui-ux-pro-max-skill) in .claude/skills",
            "Trip glossary: Suggested payment, Member colour and Locked amount in CONTEXT.md"
        )
    ),
    ChangelogRelease(
        version = "v1.3.0",
        date = "2026-10-01",
        added = listOf(
            "Trips: log shared payments with who paid and who was in",
            "Trips: split equally, give one person a bit extra, or enter exact amounts",
            "Trips: see balances and the fewest payments to settle up, and pay what you owe by UPI",
            "Trips: share a summary or a CSV, then post only your share to Transactions",
            "Trips: a banner on Trans. while a trip is active, and Add to trip in the review inbox"
        ),
        developer = listOf(
            "Trip tables (migration 21 → 22), a pure TripMath module and TripRepository, with tests",
            "ADR-0008 (post your share, not what you paid) and the Trip terms in CONTEXT.md",
            "pstack and poteto-mode agent skills in .claude/skills"
        )
    ),
    ChangelogRelease(
        version = "v1.2.0",
        date = "2026-10-01",
        added = listOf(
            "Auto-capture: bank and UPI alerts become suggestions in a review inbox. Turn it on in More > Auto-capture",
            "Auto-capture: reads HDFC, City Union Bank, Axis, Google Pay, Paytm and bank SMS alerts",
            "Auto-capture: learns your categories from what you confirm, and Always use this saves a rule",
            "Auto-capture: confirm from a notification; the lock screen hides the amount",
            "Auto-capture: suggestions keep the alert's date and exact amount",
            "Auto-capture: alerts it couldn't read are listed in More > Auto-capture"
        ),
        changed = listOf(
            "Add Transaction keeps the date you picked for your next entry"
        ),
        fixed = listOf(
            "Picked dates no longer slip to the day before in some time zones",
            "The release build no longer crashes when auto-capture starts"
        ),
        developer = listOf(
            "Auto-capture: notification listener, per-bank parsers, categorization and local-only tables (docs/AUTO_CAPTURE.md, ADRs 0005–0007)",
            "Migration 20 → 21 adds the capture tables and repairs development installs",
            "R8 keep rules for Gson's TypeToken, and the release variant's lint errors cleared",
            "The release workflow prints apksigner's output and checks the signing certificate",
            "/daily-idea and /daily-ship commands, and the mattpocock agent skills"
        )
    ),
    ChangelogRelease(
        version = "v1.1.0",
        date = "2026-09-26",
        added = listOf(
            "Stats: a redesigned tab with Cycle, Week, Month and Year views",
            "Stats: Left to spend or Left over, a spending pace chart, and Where it went",
            "Stats: a spending calendar, Paid from, period bars and your biggest expenses",
            "Stats: tap a category or bucket to see its details and transactions",
            "Chart colours: five palettes for the Stats charts",
            "Categories and account groups can count as saving, refund or savings",
            "Budget: salary cycles with buckets, a daily pace and past cycles",
            "Budget: cycles and buckets back up to your Sheet",
            "Add Transaction: a keypad-first layout and a searchable category picker",
            "Add Transaction and Quick Add show the category's bucket and what's left in it",
            "Two-way sync: edits made in the Sheet come to the phone",
            "Sync conflicts wait for you to resolve them instead of one side winning",
            "Settings: Sync now, Resolve sync conflicts and Find duplicate transactions",
            "Accounts: set the exact time a starting balance applies from",
            "App Lock with fingerprint, screen lock or an app PIN, and a re-lock timeout",
            "A changelog in Settings"
        ),
        changed = listOf(
            "Stats animates between periods, and follows Android's animation setting",
            "Quick Add uses the same keypad as Add Transaction",
            "Export moved to Settings as Export to CSV, with its own month picker",
            "The Budget tab replaces the Total tab",
            "Amounts use Indian digit grouping (₹1,20,000)",
            "The app opens straight into Log Transaction",
            "Text in History and Monthly scales with your screen",
            "Update your Apps Script from Database Setup: two-way sync needs it"
        ),
        fixed = listOf(
            "Stats: period comparisons, chart scales, the budget line and the card/cash split",
            "Sync: no more duplicate rows, lost edits or stuck deletes",
            "A fresh install no longer overwrites your Sheet's accounts, categories and budgets",
            "Importing from Sheets reads both row layouts without crashing or duplicating",
            "Account balances respect the exact time a starting balance applies from",
            "Editing an account no longer blanks its details",
            "App Lock unlocks reliably and no longer crashes when you toggle it",
            "Transfers, blank categories and Back navigation behave correctly",
            "Quick Settings quick add, the Trans. tab and the date picker behave correctly"
        ),
        developer = listOf(
            "Stats logic in a pure, tested StatsReport module, with StatsPeriod for period stepping",
            "Two-way sync by Transaction ID (ADR-0003), with migrations 18 → 19 and 19 → 20",
            "Bucket-budget tables with migration and cycle tests",
            "CONTEXT.md glossary and ADRs 0001–0004",
            "Kotlin 2.3, Compose BOM 2026.06.01 and Room 2.8.5, with all deprecations cleared",
            "Release workflow: a vX.Y.Z tag publishes a signed APK as a GitHub Release",
            "A staging build type for testing R8 builds, and debug builds that install side by side",
            "versionCode derived from versionName, and CI builds claude/** branches",
            "collectAsStateWithLifecycle on every screen, and a hook that enforces the changelog"
        )
    ),
    ChangelogRelease(
        version = "v1.0.0",
        date = "2026-04-09",
        added = listOf(
            "Log expenses, income and transfers, offline first",
            "Google Sheets sync, and import of transactions, accounts and budgets from your Sheet",
            "History in Daily, Calendar, Monthly and Total views",
            "Insights and Overall Account Stats with charts",
            "Accounts with groups, running balances and statements",
            "Budgets per category",
            "Search, bulk edit and bookmarks",
            "Quick Log: a home-screen widget, a Quick Settings tile and an app shortcut",
            "Manage categories, account groups and payment modes",
            "Import and export CSV",
            "Light, dark and Red themes"
        ),
        developer = listOf(
            "Room database, Vico charts and date-parsing tests"
        )
    )
)
