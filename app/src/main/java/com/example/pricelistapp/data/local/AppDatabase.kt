package com.example.pricelistapp.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        User::class,
        DeviceCache::class,
        CategoryEntity::class,
        SupplierEntity::class,
        CustomerEntity::class,
        ProductEntity::class,
        ProductVariantEntity::class,
        ProductNoteEntity::class,
        SupplierPriceHistEntity::class,
        CustomerPriceHistEntity::class,
        ProductAuditTrailEntity::class
    ],
    version = 9,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun deviceCacheDao(): DeviceCacheDao
    abstract fun categoryDao(): CategoryDao
    abstract fun supplierDao(): SupplierDao
    abstract fun customerDao(): CustomerDao
    abstract fun productDao(): ProductDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                val instance = Room.databaseBuilder(
                    appContext,
                    AppDatabase::class.java,
                    "pricelist_db"
                )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        // This is called when the SQLite database schema is first created.
                    }
                })
                .build()

                kotlinx.coroutines.runBlocking {
                    // Always ensure default categories are initialized on app install / db creation
                    SampleDataInitializer.initializeDefaultCategories(appContext, instance)

                    // Conditionally initialize sample product, supplier, and customer data
                    if (SampleDataConfig.ENABLE_SAMPLE_DATA) {
                        SampleDataInitializer.initializeSampleDataIfNeeded(appContext, instance)
                    }
                }

                INSTANCE = instance
                instance
            }
        }
    }
}
