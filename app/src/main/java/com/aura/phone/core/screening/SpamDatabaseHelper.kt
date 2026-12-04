package com.aura.phone.core.screening

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import com.aura.phone.core.screening.model.ReputationConfidence
import com.aura.phone.core.screening.model.ReputationRecord
import com.aura.phone.core.screening.model.ReputationSource
import com.aura.phone.core.screening.model.SpamClassification
import com.aura.phone.core.screening.model.TrustedNumberItem

/**
 * Indexed SQLite store for local spam reputation records and trusted allowlist entries.
 * Queries are O(log N) via PRIMARY KEY index on canonical_number and never load the full DB into memory.
 */
class SpamDatabaseHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val TAG = "AuraSpamDb"
        private const val DB_NAME = "aura_spam_shield.db"
        private const val DB_VERSION = 1

        private const val TABLE_REPUTATION = "reputation_records"
        private const val COL_CANONICAL = "canonical_number"
        private const val COL_CLASSIFICATION = "classification"
        private const val COL_CONFIDENCE = "confidence"
        private const val COL_SOURCE = "source"
        private const val COL_SOURCE_LABEL = "source_label"
        private const val COL_CATEGORY = "category"
        private const val COL_VERIFIED_AT = "verified_at"
        private const val COL_EXPIRES_AT = "expires_at"
        private const val COL_REPORT_COUNT = "report_count"
        private const val COL_DATASET_VERSION = "dataset_version"

        private const val TABLE_TRUSTED = "trusted_numbers"
        private const val COL_TRUST_ID = "id"
        private const val COL_TRUST_DISPLAY = "display_number"
        private const val COL_TRUST_LABEL = "label"
        private const val COL_TRUST_ADDED_AT = "added_at"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_REPUTATION (
                $COL_CANONICAL TEXT PRIMARY KEY,
                $COL_CLASSIFICATION TEXT NOT NULL,
                $COL_CONFIDENCE TEXT NOT NULL,
                $COL_SOURCE TEXT NOT NULL,
                $COL_SOURCE_LABEL TEXT NOT NULL,
                $COL_CATEGORY TEXT,
                $COL_VERIFIED_AT INTEGER NOT NULL,
                $COL_EXPIRES_AT INTEGER NOT NULL,
                $COL_REPORT_COUNT INTEGER,
                $COL_DATASET_VERSION TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS idx_reputation_source_exp
            ON $TABLE_REPUTATION ($COL_SOURCE, $COL_EXPIRES_AT)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_TRUSTED (
                $COL_CANONICAL TEXT PRIMARY KEY,
                $COL_TRUST_ID INTEGER NOT NULL,
                $COL_TRUST_DISPLAY TEXT NOT NULL,
                $COL_TRUST_LABEL TEXT,
                $COL_TRUST_ADDED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Safe forward migration preserving user data
        onCreate(db)
    }

    fun lookupReputation(canonicalKey: String): ReputationRecord? {
        if (canonicalKey.isBlank()) return null
        return try {
            readableDatabase.query(
                TABLE_REPUTATION,
                arrayOf(
                    COL_CANONICAL,
                    COL_CLASSIFICATION,
                    COL_CONFIDENCE,
                    COL_SOURCE,
                    COL_SOURCE_LABEL,
                    COL_CATEGORY,
                    COL_VERIFIED_AT,
                    COL_EXPIRES_AT,
                    COL_REPORT_COUNT,
                    COL_DATASET_VERSION
                ),
                "$COL_CANONICAL = ?",
                arrayOf(canonicalKey),
                null,
                null,
                null,
                "1"
            ).use { cursor ->
                if (!cursor.moveToFirst()) return null
                ReputationRecord(
                    canonicalNumber = cursor.getString(0),
                    classification = runCatching { SpamClassification.valueOf(cursor.getString(1)) }
                        .getOrDefault(SpamClassification.UNKNOWN),
                    confidence = runCatching { ReputationConfidence.valueOf(cursor.getString(2)) }
                        .getOrDefault(ReputationConfidence.NONE),
                    source = runCatching { ReputationSource.valueOf(cursor.getString(3)) }
                        .getOrDefault(ReputationSource.UNAVAILABLE),
                    sourceLabel = cursor.getString(4),
                    category = cursor.getString(5),
                    verifiedAtMillis = cursor.getLong(6),
                    expiresAtMillis = cursor.getLong(7),
                    reportCount = if (cursor.isNull(8)) null else cursor.getInt(8),
                    datasetVersion = cursor.getString(9)
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Reputation lookup failed safely", t)
            null
        }
    }

    fun upsertReputation(record: ReputationRecord): Boolean {
        if (record.canonicalNumber.isBlank()) return false
        return try {
            val values = recordToContentValues(record)
            writableDatabase.insertWithOnConflict(
                TABLE_REPUTATION,
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed upserting reputation record", t)
            false
        }
    }

    fun deleteReputation(canonicalKey: String): Boolean {
        if (canonicalKey.isBlank()) return false
        return try {
            writableDatabase.delete(TABLE_REPUTATION, "$COL_CANONICAL = ?", arrayOf(canonicalKey)) >= 0
        } catch (t: Throwable) {
            Log.e(TAG, "Failed deleting reputation record", t)
            false
        }
    }

    fun replaceAuthorizedDataset(version: String, records: List<ReputationRecord>): Boolean {
        if (version.isBlank()) return false
        val db = try {
            writableDatabase
        } catch (t: Throwable) {
            Log.e(TAG, "Database unavailable for transactional update", t)
            return false
        }
        return try {
            db.beginTransaction()
            db.delete(
                TABLE_REPUTATION,
                "$COL_SOURCE = ?",
                arrayOf(ReputationSource.AUTHORIZED_PROVIDER.name)
            )
            for (record in records) {
                if (record.canonicalNumber.isNotBlank()) {
                    db.insertWithOnConflict(
                        TABLE_REPUTATION,
                        null,
                        recordToContentValues(record.copy(datasetVersion = version)),
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                }
            }
            db.setTransactionSuccessful()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Transactional reputation dataset update failed; rolled back", t)
            false
        } finally {
            runCatching { db.endTransaction() }
        }
    }

    fun countReputationRecords(): Int {
        return try {
            readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_REPUTATION", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        } catch (_: Throwable) {
            0
        }
    }

    fun clearAllReputation(): Boolean {
        return try {
            writableDatabase.delete(TABLE_REPUTATION, null, null)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed clearing reputation records", t)
            false
        }
    }

    fun getAllTrusted(): List<TrustedNumberItem> {
        val out = mutableListOf<TrustedNumberItem>()
        try {
            readableDatabase.query(
                TABLE_TRUSTED,
                arrayOf(COL_TRUST_ID, COL_TRUST_DISPLAY, COL_CANONICAL, COL_TRUST_LABEL, COL_TRUST_ADDED_AT),
                null,
                null,
                null,
                null,
                "$COL_TRUST_ADDED_AT DESC"
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        TrustedNumberItem(
                            id = c.getLong(0),
                            number = c.getString(1),
                            canonicalKey = c.getString(2),
                            label = c.getString(3),
                            addedTimestamp = c.getLong(4)
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed reading trusted numbers", t)
        }
        return out
    }

    fun isTrusted(canonicalKey: String): Boolean {
        if (canonicalKey.isBlank()) return false
        return try {
            readableDatabase.query(
                TABLE_TRUSTED,
                arrayOf(COL_TRUST_ID),
                "$COL_CANONICAL = ?",
                arrayOf(canonicalKey),
                null,
                null,
                null,
                "1"
            ).use { it.moveToFirst() }
        } catch (_: Throwable) {
            false
        }
    }

    fun upsertTrusted(item: TrustedNumberItem): Boolean {
        if (item.canonicalKey.isBlank()) return false
        return try {
            val values = ContentValues().apply {
                put(COL_CANONICAL, item.canonicalKey)
                put(COL_TRUST_ID, item.id)
                put(COL_TRUST_DISPLAY, item.number)
                put(COL_TRUST_LABEL, item.label)
                put(COL_TRUST_ADDED_AT, item.addedTimestamp)
            }
            writableDatabase.insertWithOnConflict(TABLE_TRUSTED, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed inserting trusted number", t)
            false
        }
    }

    fun deleteTrusted(canonicalKey: String): Boolean {
        if (canonicalKey.isBlank()) return false
        return try {
            writableDatabase.delete(TABLE_TRUSTED, "$COL_CANONICAL = ?", arrayOf(canonicalKey)) >= 0
        } catch (t: Throwable) {
            Log.e(TAG, "Failed removing trusted number", t)
            false
        }
    }

    private fun recordToContentValues(record: ReputationRecord): ContentValues =
        ContentValues().apply {
            put(COL_CANONICAL, record.canonicalNumber)
            put(COL_CLASSIFICATION, record.classification.name)
            put(COL_CONFIDENCE, record.confidence.name)
            put(COL_SOURCE, record.source.name)
            put(COL_SOURCE_LABEL, record.sourceLabel)
            if (record.category != null) put(COL_CATEGORY, record.category) else putNull(COL_CATEGORY)
            put(COL_VERIFIED_AT, record.verifiedAtMillis)
            put(COL_EXPIRES_AT, record.expiresAtMillis)
            if (record.reportCount != null) put(COL_REPORT_COUNT, record.reportCount) else putNull(COL_REPORT_COUNT)
            if (record.datasetVersion != null) put(COL_DATASET_VERSION, record.datasetVersion) else putNull(COL_DATASET_VERSION)
        }
}
