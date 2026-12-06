package com.issaczerubbabel.ledgar.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitShareRecord
import com.issaczerubbabel.ledgar.data.local.entity.TransactionSplitWithShares
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionSplitDao {

    /** Every split whose parent Transaction is not soft-deleted, newest Transaction first. */
    @Transaction
    @Query(
        """
        SELECT s.* FROM transaction_splits s
        INNER JOIN expense_records e ON e.id = s.expenseId
        WHERE e.syncAction != 'DELETE'
        ORDER BY e.date DESC, s.id DESC
        """
    )
    fun observeActiveSplits(): Flow<List<TransactionSplitWithShares>>

    @Transaction
    @Query(
        """
        SELECT s.* FROM transaction_splits s
        INNER JOIN expense_records e ON e.id = s.expenseId
        WHERE s.expenseId = :expenseId AND e.syncAction != 'DELETE'
        LIMIT 1
        """
    )
    fun observeForExpense(expenseId: Long): Flow<TransactionSplitWithShares?>

    @Transaction
    @Query("SELECT * FROM transaction_splits WHERE expenseId = :expenseId LIMIT 1")
    suspend fun getForExpense(expenseId: Long): TransactionSplitWithShares?

    @Transaction
    @Query("SELECT * FROM transaction_splits WHERE id = :splitId LIMIT 1")
    suspend fun getById(splitId: Long): TransactionSplitWithShares?

    @Query("SELECT * FROM transaction_split_shares WHERE id = :shareId LIMIT 1")
    suspend fun getShareById(shareId: Long): TransactionSplitShareRecord?

    @Query("SELECT * FROM transaction_split_shares WHERE splitId = :splitId ORDER BY displayOrder, id")
    suspend fun getShares(splitId: Long): List<TransactionSplitShareRecord>

    /** Recently used participant names, newest first, for quick suggestions in the split editor. */
    @Query(
        """
        SELECT personName FROM transaction_split_shares
        WHERE TRIM(personName) != ''
        GROUP BY LOWER(TRIM(personName))
        ORDER BY MAX(id) DESC
        LIMIT :limit
        """
    )
    fun observeRecentPeople(limit: Int = 20): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSplit(split: TransactionSplitRecord): Long

    @Update
    suspend fun updateSplit(split: TransactionSplitRecord)

    @Query("DELETE FROM transaction_splits WHERE expenseId = :expenseId")
    suspend fun deleteForExpense(expenseId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShares(shares: List<TransactionSplitShareRecord>)

    @Update
    suspend fun updateShare(share: TransactionSplitShareRecord)

    @Query("DELETE FROM transaction_split_shares WHERE splitId = :splitId")
    suspend fun deleteSharesForSplit(splitId: Long)
}
