package com.issaczerubbabel.ledgar.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Creates the local-only Transaction Split tables (ADR-0013). Run by the 29 -> 30 migration in
 * DatabaseModule. Additive and idempotent (IF NOT EXISTS). Statements match Room's generated DDL
 * for TransactionSplitRecords.kt.
 */
object SplitMigration {

    fun createTables(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `transaction_splits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`expenseId` INTEGER NOT NULL, `totalPaidPaise` INTEGER NOT NULL, `selfSharePaise` INTEGER NOT NULL, " +
                "`splitMode` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`expenseId`) REFERENCES `expense_records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_transaction_splits_expenseId` ON `transaction_splits` (`expenseId`)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `transaction_split_shares` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`splitId` INTEGER NOT NULL, `personName` TEXT NOT NULL, `sharePaise` INTEGER NOT NULL, " +
                "`paidPaise` INTEGER NOT NULL, `paidAt` INTEGER, `locked` INTEGER NOT NULL, " +
                "`displayOrder` INTEGER NOT NULL, `linkedCaptureId` INTEGER, " +
                "FOREIGN KEY(`splitId`) REFERENCES `transaction_splits`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_transaction_split_shares_splitId` ON `transaction_split_shares` (`splitId`)"
        )
    }
}
