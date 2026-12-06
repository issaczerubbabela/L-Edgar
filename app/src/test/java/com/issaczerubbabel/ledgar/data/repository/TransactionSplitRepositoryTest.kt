package com.issaczerubbabel.ledgar.data.repository

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.issaczerubbabel.ledgar.data.local.SheetSyncDatabase
import com.issaczerubbabel.ledgar.data.local.entity.AccountRecord
import com.issaczerubbabel.ledgar.data.local.entity.CapturedTransaction
import com.issaczerubbabel.ledgar.split.SplitMath
import com.issaczerubbabel.ledgar.util.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TransactionSplitRepositoryTest {

    private lateinit var db: SheetSyncDatabase
    private lateinit var splitRepo: TransactionSplitRepositoryImpl
    private lateinit var captureRepo: CaptureRepositoryImpl
    private var accountId = 0L

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), SheetSyncDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        splitRepo = TransactionSplitRepositoryImpl(db, db.transactionSplitDao(), db.expenseDao(), db.captureDao())
        captureRepo = CaptureRepositoryImpl(
            db, db.captureDao(), db.merchantRuleDao(), db.accountAliasDao(), db.expenseDao(), db.unparsedAlertDao(), {}
        )
        accountId = db.accountDao().insert(AccountRecord(groupName = "Accounts", accountName = "HDFC Savings", initialBalance = 0.0))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun confirmCaptureWithSplitAndDeductAsEachPersonPays() = runBlocking {
        val now = 1_760_000_000_000L
        val debitId = db.captureDao().insert(
            CapturedTransaction(
                sources = "NOTIF",
                sender = "HDFC Bank",
                rawText = "Sent Rs.1200.00",
                rawHash = "debit-1200",
                capturedAt = now,
                txnTime = now,
                amount = 1200.0,
                direction = "DEBIT",
                channel = "UPI",
                merchantRaw = "DINNER PLACE",
                merchantNorm = "DINNER PLACE",
                accountId = accountId
            )
        )
        val draft = SplitMath.equalDraft(120000L, listOf("Alice", "Bob", "Charlie"), includeSelf = true)

        val expenseId = captureRepo.confirm(
            debitId,
            CaptureEdits(
                type = TransactionType.EXPENSE,
                category = "Food & Snacks",
                accountId = accountId,
                description = "Group Dinner",
                splitDraft = draft
            )
        )
        assertNotNull(expenseId)
        val initialTx = db.expenseDao().getById(expenseId!!)!!
        assertEquals(1200.0, initialTx.amount, 0.001)

        // Pending map reflects ₹900 owed across 3 people
        val pending0 = splitRepo.observePendingByExpenseId().first()[expenseId]!!
        assertEquals(90000L, pending0.pendingPaise)
        assertEquals(3, pending0.unpaidCount)

        // Alice pays ₹300 -> Expense immediately drops to ₹900 and is marked unsynced
        val shares = splitRepo.getSplitForExpense(expenseId)!!.orderedShares
        val aliceOutcome = splitRepo.setSharePaid(shares[0].id, paid = true)!!
        assertTrue(aliceOutcome.nowPaid)
        assertEquals(90000L, aliceOutcome.remainingExpensePaise)
        val afterAlice = db.expenseDao().getById(expenseId)!!
        assertEquals(900.0, afterAlice.amount, 0.001)
        assertFalse(afterAlice.isSynced)

        // Bob repays via GPay CREDIT capture -> marks Bob paid, drops to ₹600, resolves credit capture
        val creditId = db.captureDao().insert(
            CapturedTransaction(
                sources = "UPI_APP",
                sender = "Google Pay",
                rawText = "BOB paid you ₹300",
                rawHash = "credit-bob-300",
                capturedAt = now + 86_400_000L,
                txnTime = now + 86_400_000L,
                amount = 300.0,
                direction = "CREDIT",
                channel = "UPI",
                merchantRaw = "BOB",
                merchantNorm = "BOB"
            )
        )
        assertTrue(splitRepo.markSharePaidFromCapture(shares[1].id, creditId, now + 86_400_000L))
        assertEquals(600.0, db.expenseDao().getById(expenseId)!!.amount, 0.001)
        assertEquals("SPLIT_REPAYMENT", db.captureDao().getById(creditId)!!.status)

        // Unmarking Bob restores ₹900 AND returns his CREDIT capture to PENDING
        splitRepo.setSharePaid(shares[1].id, paid = false)
        assertEquals(900.0, db.expenseDao().getById(expenseId)!!.amount, 0.001)
        assertEquals("PENDING", db.captureDao().getById(creditId)!!.status)

        // Mark all paid -> Expense settles at user's exact ₹300 share, no longer pending
        assertTrue(splitRepo.markAllPaid(splitRepo.getSplitForExpense(expenseId)!!.split.id))
        assertEquals(300.0, db.expenseDao().getById(expenseId)!!.amount, 0.001)
        assertNull(splitRepo.observePendingByExpenseId().first()[expenseId])
    }

    @Test
    fun softDeletedExpenseDisappearsFromPendingSplits() = runBlocking {
        val expenseId = db.expenseDao().insert(
            com.issaczerubbabel.ledgar.data.local.entity.ExpenseRecord(
                date = "2026-11-10",
                type = TransactionType.EXPENSE,
                category = "Food & Snacks",
                description = "Lunch",
                amount = 800.0,
                accountId = accountId,
                remarks = ""
            )
        )
        splitRepo.saveSplit(expenseId, SplitMath.equalDraft(80000L, listOf("Alice"), includeSelf = true))
        assertEquals(40000L, splitRepo.observePendingByExpenseId().first()[expenseId]!!.pendingPaise)

        db.expenseDao().markTransactionDeletedById(expenseId)
        assertTrue(splitRepo.observePendingByExpenseId().first().isEmpty())
    }
}
