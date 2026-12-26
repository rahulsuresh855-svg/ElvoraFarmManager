package com.elvora.farmmanager.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.elvora.farmmanager.data.local.entity.BatchFlushEntity
import com.elvora.farmmanager.data.local.entity.BatchWithFlushes
import com.elvora.farmmanager.data.local.entity.CustomerEntity
import com.elvora.farmmanager.data.local.entity.ExpenseEntity
import com.elvora.farmmanager.data.local.entity.FarmSettingsEntity
import com.elvora.farmmanager.data.local.entity.HarvestRecordEntity
import com.elvora.farmmanager.data.local.entity.InventoryItemEntity
import com.elvora.farmmanager.data.local.entity.InventoryItemWithTransactions
import com.elvora.farmmanager.data.local.entity.InventoryTransactionEntity
import com.elvora.farmmanager.data.local.entity.PaymentEntity
import com.elvora.farmmanager.data.local.entity.ProductEntity
import com.elvora.farmmanager.data.local.entity.ProductReturnEntity
import com.elvora.farmmanager.data.local.entity.ProductionBatchEntity
import com.elvora.farmmanager.data.local.entity.SaleEntity
import com.elvora.farmmanager.data.local.entity.SaleItemEntity
import com.elvora.farmmanager.data.local.entity.SaleWithDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = 1")
    fun observeSettings(): Flow<FarmSettingsEntity?>

    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun getSettings(): FarmSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: FarmSettingsEntity)
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY id ASC")
    fun observeAll(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE isActive = 1 ORDER BY id ASC")
    fun observeActive(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY id ASC")
    suspend fun getAll(): List<ProductEntity>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getById(id: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(product: ProductEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(product: ProductEntity): Long

    @Update
    suspend fun update(product: ProductEntity)

    @Query("DELETE FROM products")
    suspend fun deleteAll()
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE isActive = 1 ORDER BY name ASC")
    fun observeActive(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAll(): List<CustomerEntity>

    @Query("SELECT * FROM customers WHERE id = :id")
    fun observeById(id: Long): Flow<CustomerEntity?>

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getById(id: Long): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(customer: CustomerEntity): Long

    @Update
    suspend fun update(customer: CustomerEntity)

    @Delete
    suspend fun delete(customer: CustomerEntity)

    @Query("DELETE FROM customers")
    suspend fun deleteAll()
}

@Dao
interface ProductionBatchDao {
    @Query("SELECT * FROM production_batches ORDER BY inoculationDate DESC, id DESC")
    fun observeAll(): Flow<List<ProductionBatchEntity>>

    @Transaction
    @Query("SELECT * FROM production_batches ORDER BY inoculationDate DESC, id DESC")
    fun observeAllWithFlushes(): Flow<List<BatchWithFlushes>>

    @Transaction
    @Query("SELECT * FROM production_batches WHERE id = :id")
    fun observeWithFlushes(id: Long): Flow<BatchWithFlushes?>

    @Query("SELECT * FROM production_batches ORDER BY inoculationDate DESC, id DESC")
    suspend fun getAll(): List<ProductionBatchEntity>

    @Query("SELECT * FROM production_batches WHERE id = :id")
    suspend fun getById(id: Long): ProductionBatchEntity?

    @Query("SELECT * FROM production_batches WHERE batchCode = :code LIMIT 1")
    suspend fun getByCode(code: String): ProductionBatchEntity?

    @Query("SELECT COUNT(*) FROM production_batches")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(batch: ProductionBatchEntity): Long

    @Update
    suspend fun update(batch: ProductionBatchEntity)

    @Delete
    suspend fun delete(batch: ProductionBatchEntity)

    @Query("DELETE FROM production_batches")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFlush(flush: BatchFlushEntity): Long

    @Query("SELECT * FROM batch_flushes WHERE batchId = :batchId AND flushNumber = :flushNumber LIMIT 1")
    suspend fun getFlush(batchId: Long, flushNumber: Int): BatchFlushEntity?

    @Query("SELECT * FROM batch_flushes ORDER BY batchId, flushNumber")
    suspend fun getAllFlushes(): List<BatchFlushEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlushes(flushes: List<BatchFlushEntity>)

    @Update
    suspend fun updateFlush(flush: BatchFlushEntity)

    @Query("DELETE FROM batch_flushes")
    suspend fun deleteAllFlushes()
}

@Dao
interface HarvestDao {
    @Query("SELECT * FROM harvest_records ORDER BY harvestDate DESC, id DESC")
    fun observeAll(): Flow<List<HarvestRecordEntity>>

    @Query("SELECT * FROM harvest_records WHERE harvestDate BETWEEN :startDay AND :endDay ORDER BY harvestDate DESC, id DESC")
    fun observeInRange(startDay: Long, endDay: Long): Flow<List<HarvestRecordEntity>>

    @Query("SELECT * FROM harvest_records ORDER BY harvestDate DESC, id DESC")
    suspend fun getAll(): List<HarvestRecordEntity>

    @Query("SELECT * FROM harvest_records WHERE harvestDate BETWEEN :startDay AND :endDay ORDER BY harvestDate DESC, id DESC")
    suspend fun getInRange(startDay: Long, endDay: Long): List<HarvestRecordEntity>

    @Query("SELECT * FROM harvest_records WHERE id = :id")
    suspend fun getById(id: Long): HarvestRecordEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: HarvestRecordEntity): Long

    @Update
    suspend fun update(record: HarvestRecordEntity)

    @Delete
    suspend fun delete(record: HarvestRecordEntity)

    @Query("DELETE FROM harvest_records")
    suspend fun deleteAll()
}

@Dao
interface SaleDao {
    @Transaction
    @Query("SELECT * FROM sales ORDER BY saleDate DESC, id DESC")
    fun observeAllWithDetails(): Flow<List<SaleWithDetails>>

    @Transaction
    @Query("SELECT * FROM sales WHERE id = :id")
    fun observeWithDetails(id: Long): Flow<SaleWithDetails?>

    @Transaction
    @Query("SELECT * FROM sales WHERE customerId = :customerId ORDER BY saleDate DESC, id DESC")
    fun observeByCustomerWithDetails(customerId: Long): Flow<List<SaleWithDetails>>

    @Query("SELECT * FROM sales ORDER BY saleDate DESC, id DESC")
    fun observeAll(): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales ORDER BY saleDate DESC, id DESC")
    suspend fun getAll(): List<SaleEntity>

    @Query("SELECT * FROM sales WHERE id = :id")
    suspend fun getById(id: Long): SaleEntity?

    @Query("SELECT * FROM sales WHERE saleDate BETWEEN :startDay AND :endDay ORDER BY saleDate DESC, id DESC")
    suspend fun getInRange(startDay: Long, endDay: Long): List<SaleEntity>

    @Query("SELECT COUNT(*) FROM sales")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSale(sale: SaleEntity): Long

    @Update
    suspend fun updateSale(sale: SaleEntity)

    @Delete
    suspend fun deleteSale(sale: SaleEntity)

    @Query("DELETE FROM sales")
    suspend fun deleteAllSales()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<SaleItemEntity>)

    @Query("SELECT * FROM sale_items")
    fun observeAllItems(): Flow<List<SaleItemEntity>>

    @Query("SELECT * FROM sale_items")
    suspend fun getAllItems(): List<SaleItemEntity>

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    suspend fun getItemsForSale(saleId: Long): List<SaleItemEntity>

    @Query("SELECT * FROM sale_items WHERE id = :id")
    suspend fun getItemById(id: Long): SaleItemEntity?

    @Update
    suspend fun updateItem(item: SaleItemEntity)

    @Query("DELETE FROM sale_items")
    suspend fun deleteAllItems()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayment(payment: PaymentEntity): Long

    @Query("SELECT * FROM payments ORDER BY paymentDate DESC, id DESC")
    fun observeAllPayments(): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments ORDER BY paymentDate DESC, id DESC")
    suspend fun getAllPayments(): List<PaymentEntity>

    @Query("SELECT * FROM payments WHERE customerId = :customerId ORDER BY paymentDate DESC, id DESC")
    fun observePaymentsByCustomer(customerId: Long): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments WHERE saleId = :saleId")
    suspend fun getPaymentsForSale(saleId: Long): List<PaymentEntity>

    @Query("DELETE FROM payments")
    suspend fun deleteAllPayments()
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY expenseDate DESC, id DESC")
    fun observeAll(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE expenseDate BETWEEN :startDay AND :endDay ORDER BY expenseDate DESC, id DESC")
    fun observeInRange(startDay: Long, endDay: Long): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses ORDER BY expenseDate DESC, id DESC")
    suspend fun getAll(): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE expenseDate BETWEEN :startDay AND :endDay ORDER BY expenseDate DESC, id DESC")
    suspend fun getInRange(startDay: Long, endDay: Long): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getById(id: Long): ExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(expense: ExpenseEntity): Long

    @Update
    suspend fun update(expense: ExpenseEntity)

    @Delete
    suspend fun delete(expense: ExpenseEntity)

    @Query("DELETE FROM expenses")
    suspend fun deleteAll()
}

@Dao
interface InventoryDao {
    @Query("SELECT * FROM inventory_items ORDER BY category ASC, name ASC")
    fun observeAllItems(): Flow<List<InventoryItemEntity>>

    @Transaction
    @Query("SELECT * FROM inventory_items ORDER BY category ASC, name ASC")
    fun observeAllWithTransactions(): Flow<List<InventoryItemWithTransactions>>

    @Query("SELECT * FROM inventory_items ORDER BY category ASC, name ASC")
    suspend fun getAllItems(): List<InventoryItemEntity>

    @Query("SELECT * FROM inventory_items WHERE id = :id")
    suspend fun getItemById(id: Long): InventoryItemEntity?

    @Query("SELECT * FROM inventory_items WHERE sku = :sku LIMIT 1")
    suspend fun getItemBySku(sku: String): InventoryItemEntity?

    @Query("SELECT * FROM inventory_items WHERE productId = :productId AND category = 'FINISHED_MUSHROOM' LIMIT 1")
    suspend fun getFinishedMushroomItemForProduct(productId: Long): InventoryItemEntity?

    @Query("SELECT * FROM inventory_items WHERE category = 'FINISHED_MUSHROOM' ORDER BY id ASC LIMIT 1")
    suspend fun getDefaultFinishedMushroomItem(): InventoryItemEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemIgnore(item: InventoryItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItem(item: InventoryItemEntity): Long

    @Update
    suspend fun updateItem(item: InventoryItemEntity)

    @Delete
    suspend fun deleteItem(item: InventoryItemEntity)

    @Query("SELECT * FROM inventory_transactions ORDER BY transactionDate DESC, id DESC")
    fun observeAllTransactions(): Flow<List<InventoryTransactionEntity>>

    @Query("SELECT * FROM inventory_transactions ORDER BY transactionDate DESC, id DESC")
    suspend fun getAllTransactions(): List<InventoryTransactionEntity>

    @Query("SELECT * FROM inventory_transactions WHERE itemId = :itemId ORDER BY transactionDate DESC, id DESC")
    fun observeTransactionsForItem(itemId: Long): Flow<List<InventoryTransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(tx: InventoryTransactionEntity): Long

    @Query("DELETE FROM inventory_transactions")
    suspend fun deleteAllTransactions()

    @Query("DELETE FROM inventory_items")
    suspend fun deleteAllItems()
}

@Dao
interface ProductReturnDao {
    @Query("SELECT * FROM product_returns ORDER BY returnDate DESC, id DESC")
    fun observeAll(): Flow<List<ProductReturnEntity>>

    @Query("SELECT * FROM product_returns ORDER BY returnDate DESC, id DESC")
    suspend fun getAll(): List<ProductReturnEntity>

    @Query("SELECT * FROM product_returns WHERE returnDate BETWEEN :startDay AND :endDay ORDER BY returnDate DESC, id DESC")
    suspend fun getInRange(startDay: Long, endDay: Long): List<ProductReturnEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(productReturn: ProductReturnEntity): Long

    @Delete
    suspend fun delete(productReturn: ProductReturnEntity)

    @Query("DELETE FROM product_returns")
    suspend fun deleteAll()
}
