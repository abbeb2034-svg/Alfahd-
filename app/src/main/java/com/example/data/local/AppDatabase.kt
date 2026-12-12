package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProfileEntity::class,
        NeighborhoodEntity::class,
        ResidentialSquareEntity::class,
        RepresentativeHistoryEntity::class,
        PersonEntity::class,
        IdentityDocumentEntity::class,
        CitizenCardEntity::class,
        AidProgramEntity::class,
        AidBeneficiaryEntity::class,
        AidDistributionEntity::class,
        AppSettingsEntity::class,
        AuditLogEntity::class,
        SyncMetadataEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun neighborhoodDao(): NeighborhoodDao
    abstract fun residentialSquareDao(): ResidentialSquareDao
    abstract fun representativeHistoryDao(): RepresentativeHistoryDao
    abstract fun personDao(): PersonDao
    abstract fun identityDocumentDao(): IdentityDocumentDao
    abstract fun citizenCardDao(): CitizenCardDao
    abstract fun aidDao(): AidDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun syncMetadataDao(): SyncMetadataDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_settings ADD COLUMN headerRightText TEXT NOT NULL DEFAULT 'الجمهورية اليمنية\nمحافظة عدن - مديرية المنصورة\nسجل الفهد الميداني'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN headerLeftText TEXT NOT NULL DEFAULT 'نظام سجل الفهد\nإدارة السكان والمساعدات\nالوثائق الرسمية'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN headerFontFamily TEXT NOT NULL DEFAULT 'Cairo'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN headerFontSizeSp REAL NOT NULL DEFAULT 13.0")
            }
        }

        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN email TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS citizen_cards (id TEXT NOT NULL PRIMARY KEY, personId TEXT NOT NULL, issueDate INTEGER NOT NULL, expiryDate INTEGER NOT NULL, status TEXT NOT NULL, replacedByCardId TEXT, createdBy TEXT, createdByName TEXT NOT NULL, updatedBy TEXT, updatedByName TEXT NOT NULL, notes TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, syncStatus TEXT NOT NULL, syncVersion INTEGER NOT NULL, FOREIGN KEY(personId) REFERENCES people(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_citizen_cards_personId ON citizen_cards(personId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_citizen_cards_personId_status ON citizen_cards(personId, status)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "sijil_alfahd.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object DatabaseSeeder {
    suspend fun ensureSeeded(db: AppDatabase) {
        // No local demo accounts or sample citizen areas are created.
        // Real accounts and organization data must come from the online service.
        if (db.appSettingsDao().getSettingsOnce() == null) {
            db.appSettingsDao().upsert(
                AppSettingsEntity(syncStatus = SyncStatus.SYNCED.dbValue)
            )
        }
    }
}
