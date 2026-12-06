---
status: accepted
---

# Transaction splits deduct the Expense's amount as shares are repaid

When the user pays for a group (a dinner, cab, or tickets via GPay), auto-capture reads the full debit immediately. Only a slice of that payment is the user's own expenditure, yet the full amount has actually left their bank account until friends pay them back. Unlike a multi-expense Trip (ADR-0008), an everyday group bill belongs in the Ledger right away without creating a Trip, and the user needs to see both that the category spend is temporarily inflated and have it shrink immediately as each person pays back.

## Decision

- Store split metadata in two local-only Room tables (`transaction_splits` and `transaction_split_shares`, database v30), linked 1-to-1 to an Expense `ExpenseRecord` with `ON DELETE CASCADE`. All split arithmetic uses whole paise (`Long`) in the pure `split/SplitMath`.
- **Live-deducted amount invariant:** On every split creation, edit, or share repayment toggle, update `expense_records.amount` atomically in the same Room transaction to `totalPaidPaise − sum(paidPaise)` (`selfSharePaise + pendingPaise`).
- Because `ExpenseRecord.amount` itself is updated (`isSynced = false`, `syncAction = UPDATE`), Ledger totals, Budget Buckets, Stats, Account balances, Google Sheets `_responses`, and the web client all stay consistent automatically with no Apps Script schema change.
- Ledger rows, Budget home, and Bucket detail surface the unsettled `pendingSplit` portion so temporarily inflated spending is visibly distinguished from permanent personal spending.
- In Auto-capture's To review inbox, `SplitRepaymentMatcher` matches incoming `CREDIT` captures against unsettled split shares and offers a one-tap **Mark paid** that marks the share paid, deducts the parent Expense, and resolves the capture as `SPLIT_REPAYMENT` without logging a duplicate Income Transaction.

## Considered Options

- **Keep `ExpenseRecord.amount` fixed at the full total and subtract paid shares only inside UI queries.** Rejected: Google Sheets `_responses`, Account balances, Stats, and `web/` would permanently show bloated expenditure unless every consumer joined split metadata.
- **Create a Refund Income Transaction whenever someone pays back.** Rejected: Refunds (ADR-0004) are not tied to an expense Category, so Budget Buckets and Category totals would stay bloated, and the Ledger would fill with repayment clutter.

## Consequences

- For UPI/GPay payments repaid into the same Account, the app's Account balance matches the bank at every stage (before anyone pays, mid-settlement, and once settled).
- If the user pays from one Account (e.g. a Credit Card) and receives repayments into another (e.g. Savings), deducting the Expense lowers the card balance rather than crediting Savings; Net Worth remains exact, and Reconcile (ADR-0009) resolves per-Account drift.
- Split participant metadata is local-only initially (like Trips and Repeat rules), while the deducted Expense amount syncs to Google Sheets as an ordinary Transaction update.
