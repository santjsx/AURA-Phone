package com.aura.phone.core.poster

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.StatFs
import android.util.Log
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterOrbConfig
import com.aura.phone.core.poster.model.PosterPresets
import com.aura.phone.core.poster.model.PosterTypography
import com.aura.phone.core.screening.PhoneNumberNormalizer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

enum class PosterErrorReason {
    UNRESOLVABLE_CONTACT,
    INVALID_IMAGE,
    UNSUPPORTED_FORMAT,
    IMAGE_UNAVAILABLE,
    STORAGE_FULL,
    PERSISTENCE_FAILED
}

data class PosterError(
    val reason: PosterErrorReason,
    val userMessage: String
)

sealed interface PosterSaveResult {
    data class Success(val poster: ContactPoster) : PosterSaveResult
    data class Failure(val error: PosterError) : PosterSaveResult
}

sealed interface PosterPhotoImportResult {
    data class Success(val localFilePath: String) : PosterPhotoImportResult
    data class Failure(val error: PosterError) : PosterPhotoImportResult
}

data class ContactPosterQuery(
    val lookupKey: String? = null,
    val lookupUri: String? = null,
    val contactId: Long? = null,
    val normalizedNumber: String? = null,
    val isSavedContact: Boolean = false
)

enum class PosterResolutionState {
    RESOLVING_CALLER,
    RESOLVING_POSTER,
    POSTER_AVAILABLE,
    NO_CUSTOM_POSTER,
    POSTER_FAILED
}

interface PosterFastCache {
    fun isCacheReady(): Boolean
    fun peekCallPoster(query: ContactPosterQuery): ContactPoster?
    fun isPosterRenderable(poster: ContactPoster): Boolean
    fun listCachedPhotoPosters(): List<ContactPoster> = emptyList()
}

interface PosterRepository {
    fun getPosterForContact(lookupKey: String): Flow<ContactPoster?>
    fun getGlobalPoster(): Flow<ContactPoster>
    fun resolvePoster(lookupKey: String?): Flow<ContactPoster>
    fun observeCallPoster(query: ContactPosterQuery): Flow<ContactPoster?> =
        if (!query.lookupKey.isNullOrBlank()) {
            getPosterForContact(query.lookupKey)
        } else {
            kotlinx.coroutines.flow.flowOf(null)
        }

    suspend fun savePoster(poster: ContactPoster): Boolean
    suspend fun savePosterDetailed(poster: ContactPoster): PosterSaveResult =
        if (savePoster(poster)) PosterSaveResult.Success(poster)
        else PosterSaveResult.Failure(PosterError(PosterErrorReason.PERSISTENCE_FAILED, "Couldn't save the poster. Try again."))

    suspend fun deletePoster(lookupKey: String): Boolean
    suspend fun deletePosterByAssociation(
        lookupKey: String?,
        contactId: Long? = null,
        lookupUri: String? = null
    ): Boolean = if (!lookupKey.isNullOrBlank()) deletePoster(lookupKey) else false

    suspend fun discardImport(path: String) {}
    suspend fun importPhotoAsset(sourceUri: Uri): String?
    suspend fun importPhotoAssetDetailed(sourceUri: Uri): PosterPhotoImportResult {
        val path = importPhotoAsset(sourceUri)
        return if (path != null) {
            PosterPhotoImportResult.Success(path)
        } else {
            PosterPhotoImportResult.Failure(
                PosterError(PosterErrorReason.IMAGE_UNAVAILABLE, "This photo is no longer available.")
            )
        }
    }
}

class LocalPosterRepository(
    private val context: Context,
    private val timeProvider: () -> Long = { System.currentTimeMillis() },
    private val validateBitmapDecode: Boolean = true,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : PosterRepository, PosterFastCache {

    companion object {
        private const val TAG = "AuraPosterRepo"
        private const val PREFS_NAME = "aura_posters"
        private const val KEY_GLOBAL_POSTER = "global_poster_config"
        private const val PREFIX_CONTACT_POSTER = "contact_poster_"
        private const val MIN_REQUIRED_FREE_BYTES = 2L * 1024L * 1024L
        private const val MAX_PHOTO_DIMENSION = 1920
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val writeMutex = Mutex()
    private val cacheLock = Any()
    @Volatile private var cacheReady = false
    @Volatile private var cachedGlobalPoster: ContactPoster? = null
    @Volatile private var cachedContactPosters: Map<String, ContactPoster> = emptyMap()
    private val _postersUpdateSignal = MutableStateFlow(0L)

    fun warmCache() {
        ensureCacheLoaded()
    }

    override fun isCacheReady(): Boolean = cacheReady

    override fun isPosterRenderable(poster: ContactPoster): Boolean {
        val bg = poster.background
        return if (bg is PosterBackground.Photo) {
            val file = File(bg.localFilePath)
            file.exists() && file.isFile && file.length() > 0L
        } else true
    }

    override fun listCachedPhotoPosters(): List<ContactPoster> {
        ensureCacheLoaded()
        return buildList {
            cachedGlobalPoster?.takeIf { it.background is PosterBackground.Photo && isPosterRenderable(it) }?.let(::add)
            cachedContactPosters.values.forEach { poster ->
                if (poster.background is PosterBackground.Photo && isPosterRenderable(poster)) {
                    add(poster)
                }
            }
        }
    }

    override fun peekCallPoster(query: ContactPosterQuery): ContactPoster? {
        if (!cacheReady) return null
        val matched = matchContactPoster(query, cachedContactPosters)
        if (matched != null && isPosterRenderable(matched)) {
            return matched
        }
        return cachedGlobalPoster?.takeIf { isPosterRenderable(it) }
    }

    private fun ensureCacheLoaded() {
        if (cacheReady) return
        synchronized(cacheLock) {
            if (cacheReady) return
            var globalPoster: ContactPoster? = null
            val contactMap = LinkedHashMap<String, ContactPoster>()
            for (key in prefs.all.keys) {
                if (key == KEY_GLOBAL_POSTER) {
                    globalPoster = readStoredPoster(key)
                } else if (key.startsWith(PREFIX_CONTACT_POSTER)) {
                    val decoded = readStoredPoster(key)
                    if (decoded != null) {
                        contactMap[key] = decoded
                    }
                }
            }
            cachedGlobalPoster = globalPoster
            cachedContactPosters = contactMap
            cacheReady = true
        }
    }

    override fun getGlobalPoster(): Flow<ContactPoster> {
        return _postersUpdateSignal.asStateFlow().map {
            ensureCacheLoaded()
            cachedGlobalPoster ?: readStoredPoster(KEY_GLOBAL_POSTER) ?: PosterPresets.VICE_CITY.poster
        }.flowOn(ioDispatcher)
    }

    override fun getPosterForContact(lookupKey: String): Flow<ContactPoster?> {
        return _postersUpdateSignal.asStateFlow().map {
            findContactPoster(ContactPosterQuery(lookupKey = lookupKey, isSavedContact = true))
        }.flowOn(ioDispatcher)
    }

    override fun resolvePoster(lookupKey: String?): Flow<ContactPoster> {
        return _postersUpdateSignal.asStateFlow().map {
            if (!lookupKey.isNullOrBlank()) {
                val contactPoster = findContactPoster(
                    ContactPosterQuery(lookupKey = lookupKey, isSavedContact = true)
                )
                if (contactPoster != null) return@map contactPoster
            }
            readValidPoster(KEY_GLOBAL_POSTER) ?: PosterPresets.VICE_CITY.poster
        }.flowOn(ioDispatcher)
    }

    override fun observeCallPoster(query: ContactPosterQuery): Flow<ContactPoster?> {
        return _postersUpdateSignal.asStateFlow().map {
            // Priority: 1. Valid custom poster for the resolved contact, 2. User-saved global custom poster (if any), else null (default caller card)
            findContactPoster(query) ?: readValidPoster(KEY_GLOBAL_POSTER)
        }.flowOn(ioDispatcher)
    }

    override suspend fun savePoster(poster: ContactPoster): Boolean =
        savePosterDetailed(poster) is PosterSaveResult.Success

    override suspend fun savePosterDetailed(poster: ContactPoster): PosterSaveResult = withContext(ioDispatcher) {
        writeMutex.withLock {
            val isContactScoped = !poster.contactLookupKey.isNullOrBlank() ||
                poster.contactId != null ||
                !poster.contactLookupUri.isNullOrBlank()

            val storageKey = when {
                !poster.contactLookupKey.isNullOrBlank() -> "$PREFIX_CONTACT_POSTER${poster.contactLookupKey.trim()}"
                !isContactScoped && poster.contactLookupKey == null -> KEY_GLOBAL_POSTER
                poster.contactId != null -> "${PREFIX_CONTACT_POSTER}id_${poster.contactId}"
                else -> {
                    return@withLock PosterSaveResult.Failure(
                        PosterError(PosterErrorReason.UNRESOLVABLE_CONTACT, "This contact could not be resolved.")
                    )
                }
            }

            // Step 1: Validate image asset integrity before touching persisted records
            val bg = poster.background
            if (bg is PosterBackground.Photo) {
                val assetValidation = validatePhotoAssetFile(File(bg.localFilePath))
                if (assetValidation != null) {
                    return@withLock PosterSaveResult.Failure(assetValidation)
                }
            }

            val previousJson = prefs.getString(storageKey, null)
            val previousPoster = previousJson?.let { runCatching { deserializePoster(it) }.getOrNull() }
            val previousPhotoPath = (previousPoster?.background as? PosterBackground.Photo)?.localFilePath

            val now = timeProvider()
            val normalizedNumbers = poster.associatedNumbers
                .mapNotNull { raw -> PhoneNumberNormalizer.normalize(raw).canonicalKey.takeIf { it.isNotBlank() } }
                .distinct()

            val sanitizedPoster = sanitizePosterForPersistence(
                poster = poster,
                normalizedKey = poster.contactLookupKey?.trim()?.takeIf { it.isNotBlank() }
                    ?: if (isContactScoped && poster.contactId != null) "id_${poster.contactId}" else null,
                normalizedNumbers = normalizedNumbers,
                previous = previousPoster,
                now = now
            )

            val json = try {
                serializePoster(sanitizedPoster)
            } catch (e: Exception) {
                Log.e(TAG, "Serialization failure for poster $storageKey", e)
                return@withLock PosterSaveResult.Failure(
                    PosterError(PosterErrorReason.PERSISTENCE_FAILED, "Couldn't save the poster. Try again.")
                )
            }

            // Step 2: Synchronous atomic commit & post-commit verification before deleting previous photo
            val committed = try {
                @SuppressLint("ApplySharedPref")
                val ok = prefs.edit().putString(storageKey, json).commit()
                ok
            } catch (e: Exception) {
                Log.e(TAG, "SharedPreferences commit failed for $storageKey", e)
                false
            }
            if (!committed) {
                restorePreviousValue(storageKey, previousJson)
                return@withLock PosterSaveResult.Failure(
                    PosterError(PosterErrorReason.PERSISTENCE_FAILED, "Couldn't save the poster. Try again.")
                )
            }

            val verified = readStoredPoster(storageKey)
            if (verified == null || verified.revision != sanitizedPoster.revision) {
                restorePreviousValue(storageKey, previousJson)
                return@withLock PosterSaveResult.Failure(
                    PosterError(PosterErrorReason.PERSISTENCE_FAILED, "Couldn't verify the saved poster. Your previous poster is still saved.")
                )
            }

            // Step 3: Prune obsolete private poster photo only after new revision is committed and verified
            val newPhotoPath = (sanitizedPoster.background as? PosterBackground.Photo)?.localFilePath
            if (!previousPhotoPath.isNullOrBlank() && previousPhotoPath != newPhotoPath) {
                pruneOrphanedPhotoIfUnreferenced(previousPhotoPath)
            }

            ensureCacheLoaded()
            synchronized(cacheLock) {
                if (storageKey == KEY_GLOBAL_POSTER) {
                    cachedGlobalPoster = verified
                } else if (storageKey.startsWith(PREFIX_CONTACT_POSTER)) {
                    val nextMap = LinkedHashMap(cachedContactPosters)
                    nextMap[storageKey] = verified
                    cachedContactPosters = nextMap
                }
            }

            _postersUpdateSignal.update { it + 1L }
            PosterSaveResult.Success(verified)
        }
    }

    override suspend fun deletePoster(lookupKey: String): Boolean = withContext(ioDispatcher) {
        deletePosterByAssociation(lookupKey = lookupKey)
    }

    override suspend fun deletePosterByAssociation(
        lookupKey: String?,
        contactId: Long?,
        lookupUri: String?
    ): Boolean = withContext(ioDispatcher) {
        writeMutex.withLock {
            try {
                val keysToRemove = mutableSetOf<String>()
                if (!lookupKey.isNullOrBlank()) {
                    keysToRemove.add("$PREFIX_CONTACT_POSTER${lookupKey.trim()}")
                }
                if (contactId != null) {
                    keysToRemove.add("${PREFIX_CONTACT_POSTER}id_$contactId")
                }
                for (prefKey in prefs.all.keys) {
                    if (!prefKey.startsWith(PREFIX_CONTACT_POSTER)) continue
                    val p = readStoredPoster(prefKey) ?: continue
                    val matchesKey = !lookupKey.isNullOrBlank() && p.contactLookupKey == lookupKey.trim()
                    val matchesUri = !lookupUri.isNullOrBlank() && p.contactLookupUri == lookupUri
                    val matchesId = contactId != null && p.contactId == contactId
                    if (matchesKey || matchesUri || matchesId) {
                        keysToRemove.add(prefKey)
                    }
                }
                if (keysToRemove.isEmpty()) return@withLock true

                val photoPathsToCheck = keysToRemove.mapNotNull { k ->
                    (readStoredPoster(k)?.background as? PosterBackground.Photo)?.localFilePath
                }

                val editor = prefs.edit()
                keysToRemove.forEach { editor.remove(it) }
                val committed = editor.commit()
                if (committed) {
                    photoPathsToCheck.forEach { pruneOrphanedPhotoIfUnreferenced(it) }
                    ensureCacheLoaded()
                    synchronized(cacheLock) {
                        val nextMap = LinkedHashMap(cachedContactPosters)
                        keysToRemove.forEach { nextMap.remove(it) }
                        cachedContactPosters = nextMap
                    }
                    _postersUpdateSignal.update { it + 1L }
                }
                committed
            } catch (e: Exception) {
                Log.e(TAG, "Error deleting poster", e)
                false
            }
        }
    }

    override suspend fun discardImport(path: String) = withContext(ioDispatcher) {
        pruneOrphanedPhotoIfUnreferenced(path)
    }

    override suspend fun importPhotoAsset(sourceUri: Uri): String? =
        (importPhotoAssetDetailed(sourceUri) as? PosterPhotoImportResult.Success)?.localFilePath

    override suspend fun importPhotoAssetDetailed(sourceUri: Uri): PosterPhotoImportResult = withContext(ioDispatcher) {
        val postersDir = File(context.filesDir, "posters").apply { mkdirs() }
        if (!hasSufficientStorage(postersDir)) {
            return@withContext PosterPhotoImportResult.Failure(
                PosterError(PosterErrorReason.STORAGE_FULL, "Not enough storage to save this poster.")
            )
        }

        // Best-effort persistable grant; even if the provider only gives one-shot read permission
        // (e.g., Photo Picker), we copy immediately into private internal storage below.
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                sourceUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        val mimeType = runCatching { context.contentResolver.getType(sourceUri) }.getOrNull()
        if (mimeType != null && !mimeType.startsWith("image/", ignoreCase = true)) {
            return@withContext PosterPhotoImportResult.Failure(
                PosterError(PosterErrorReason.UNSUPPORTED_FORMAT, "This file type isn't supported for posters.")
            )
        }

        val tempFile = File(postersDir, "poster_${UUID.randomUUID()}.tmp")
        val finalFile = File(postersDir, "poster_${UUID.randomUUID()}.jpg")
        var bitmap: Bitmap? = null
        try {
            val source = ImageDecoder.createSource(context.contentResolver, sourceUri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                val longest = maxOf(width, height)
                if (longest > MAX_PHOTO_DIMENSION) {
                    decoder.setTargetSize(
                        (width.toLong() * MAX_PHOTO_DIMENSION / longest).toInt().coerceAtLeast(1),
                        (height.toLong() * MAX_PHOTO_DIMENSION / longest).toInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            bitmap = decoded
            FileOutputStream(tempFile).use { out ->
                check(decoded.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                    "Bitmap JPEG compression returned false"
                }
                out.fd.sync()
            }
            decoded.recycle()
            bitmap = null

            val assetError = validatePhotoAssetFile(tempFile)
            if (assetError != null) {
                tempFile.delete()
                return@withContext PosterPhotoImportResult.Failure(assetError)
            }

            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            PosterPhotoImportResult.Success(finalFile.absolutePath)
        } catch (se: SecurityException) {
            Log.w(TAG, "Permission revoked or unavailable for source URI", se)
            tempFile.delete()
            PosterPhotoImportResult.Failure(
                PosterError(PosterErrorReason.IMAGE_UNAVAILABLE, "This photo is no longer available.")
            )
        } catch (de: ImageDecoder.DecodeException) {
            Log.w(TAG, "Corrupted or unsupported poster image", de)
            tempFile.delete()
            PosterPhotoImportResult.Failure(
                PosterError(PosterErrorReason.UNSUPPORTED_FORMAT, "Could not decode this photo. Try a different image.")
            )
        } catch (ioe: IOException) {
            Log.w(TAG, "I/O error reading poster photo", ioe)
            tempFile.delete()
            finalFile.delete()
            val storageIssue = !hasSufficientStorage(postersDir)
            PosterPhotoImportResult.Failure(
                PosterError(
                    if (storageIssue) PosterErrorReason.STORAGE_FULL else PosterErrorReason.IMAGE_UNAVAILABLE,
                    if (storageIssue) "Not enough storage to save this poster." else "This photo is no longer available."
                )
            )
        } catch (oom: OutOfMemoryError) {
            Log.e(TAG, "OOM decoding poster image", oom)
            tempFile.delete()
            PosterPhotoImportResult.Failure(
                PosterError(PosterErrorReason.INVALID_IMAGE, "This photo is too large to process right now.")
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error importing photo asset", e)
            tempFile.delete()
            finalFile.delete()
            PosterPhotoImportResult.Failure(
                PosterError(PosterErrorReason.INVALID_IMAGE, "Could not use that photo. Try another one.")
            )
        } finally {
            runCatching { bitmap?.recycle() }
        }
    }

    private fun hasSufficientStorage(dir: File): Boolean = runCatching {
        StatFs(dir.absolutePath).availableBytes >= MIN_REQUIRED_FREE_BYTES
    }.getOrDefault(true)

    private fun validatePhotoAssetFile(file: File): PosterError? {
        if (!file.exists() || !file.isFile || file.length() <= 0L) {
            return PosterError(PosterErrorReason.IMAGE_UNAVAILABLE, "This photo is no longer available.")
        }
        if (validateBitmapDecode) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                return PosterError(PosterErrorReason.INVALID_IMAGE, "This photo could not be loaded.")
            }
        }
        return null
    }

    private fun restorePreviousValue(storageKey: String, previousJson: String?) {
        runCatching {
            val editor = prefs.edit()
            if (previousJson != null) editor.putString(storageKey, previousJson) else editor.remove(storageKey)
            editor.commit()
        }
    }

    private fun pruneOrphanedPhotoIfUnreferenced(path: String) {
        val file = File(path)
        val postersDir = File(context.filesDir, "posters")
        if (file.parentFile != postersDir) return
        val stillReferenced = prefs.all.keys.any { key ->
            val p = readStoredPoster(key)
            (p?.background as? PosterBackground.Photo)?.localFilePath == path
        }
        if (!stillReferenced && file.exists()) {
            file.delete()
        }
    }

    /**
     * Resolves a contact poster reliably while avoiding false cross-contact matches:
     * 1. Exact ContactsContract lookupKey
     * 2. Contact lookupUri match (survives Android contact re-aggregation / sync)
     * 3. Contact ID match (when lookupKey was updated in-place)
     * 4. Saved canonical phone number match — ONLY when unambiguous (exactly 1 matching poster)
     */
    private fun findContactPoster(query: ContactPosterQuery): ContactPoster? {
        ensureCacheLoaded()
        val matched = matchContactPoster(query, cachedContactPosters) ?: return null
        return validatePosterForRead(matched)
    }

    private fun matchContactPoster(
        query: ContactPosterQuery,
        contactPostersByStorageKey: Map<String, ContactPoster>
    ): ContactPoster? {
        val trimmedKey = query.lookupKey?.trim()?.takeIf { it.isNotBlank() }
        if (trimmedKey != null) {
            val direct = contactPostersByStorageKey["$PREFIX_CONTACT_POSTER$trimmedKey"]
            if (direct != null) return direct
        }

        val allContactPosters = contactPostersByStorageKey.values
        if (allContactPosters.isEmpty()) return null

        val lookupUri = query.lookupUri?.trim()?.takeIf { it.isNotBlank() }
        if (lookupUri != null) {
            val byUri = allContactPosters.filter { it.contactLookupUri == lookupUri }
            if (byUri.size == 1) return byUri.first()
        }

        val contactId = query.contactId?.takeIf { it > 0L }
        if (contactId != null) {
            val byId = allContactPosters.filter { it.contactId == contactId }
            if (byId.size == 1) return byId.first()
        }

        if (query.isSavedContact && !query.normalizedNumber.isNullOrBlank()) {
            val targetCanon = PhoneNumberNormalizer.normalize(query.normalizedNumber).canonicalKey
            if (targetCanon.isNotBlank()) {
                val numberMatches = allContactPosters.filter { poster ->
                    poster.associatedNumbers.any { saved ->
                        PhoneNumberNormalizer.areCanonicalKeysEquivalent(targetCanon, saved)
                    }
                }
                // Only apply canonical number fallback when unambiguous (single saved contact owner)
                if (numberMatches.size == 1) return numberMatches.first()
            }
        }
        return null
    }

    private fun readValidPoster(key: String): ContactPoster? {
        ensureCacheLoaded()
        val cached = if (key == KEY_GLOBAL_POSTER) cachedGlobalPoster else cachedContactPosters[key]
        val poster = cached ?: readStoredPoster(key) ?: return null
        return validatePosterForRead(poster)
    }

    private fun validatePosterForRead(poster: ContactPoster): ContactPoster? {
        val bg = poster.background
        if (bg is PosterBackground.Photo) {
            if (validatePhotoAssetFile(File(bg.localFilePath)) != null) {
                return null
            }
        }
        return poster
    }

    private fun sanitizePosterForPersistence(
        poster: ContactPoster,
        normalizedKey: String?,
        normalizedNumbers: List<String>,
        previous: ContactPoster?,
        now: Long
    ): ContactPoster {
        val safeBg = when (val bg = poster.background) {
            is PosterBackground.Photo -> bg.copy(
                scale = bg.scale.coerceIn(1f, 4f),
                scrimAlpha = bg.scrimAlpha.coerceIn(0f, 0.85f),
                focalX = bg.focalX?.coerceIn(0f, 1f),
                focalY = bg.focalY?.coerceIn(0f, 1f),
                brightness = bg.brightness.coerceIn(-0.35f, 0.35f),
                contrast = bg.contrast.coerceIn(0.7f, 1.45f),
                saturation = bg.saturation.coerceIn(0f, 1.6f)
            )
            else -> bg
        }
        return poster.copy(
            contactLookupKey = normalizedKey,
            associatedNumbers = normalizedNumbers,
            background = safeBg,
            typography = poster.typography.copy(
                fontSizeSp = poster.typography.fontSizeSp.coerceIn(20f, 72f),
                weight = ((poster.typography.weight.coerceIn(100, 900)) / 100) * 100,
                letterSpacingSp = poster.typography.letterSpacingSp.coerceIn(-2f, 8f),
                rotationDegrees = poster.typography.rotationDegrees.coerceIn(-45f, 45f)
            ),
            nameX = poster.nameX.coerceIn(0f, 1f),
            nameY = poster.nameY.coerceIn(0f, 1f),
            contrastStrength = poster.contrastStrength.coerceIn(0f, 1f),
            version = 4,
            createdAtMillis = poster.createdAtMillis.takeIf { it > 0L }
                ?: previous?.createdAtMillis?.takeIf { it > 0L }
                ?: now,
            updatedAtMillis = now,
            revision = maxOf(poster.revision, previous?.revision ?: 0L) + 1L
        )
    }

    private fun readStoredPoster(key: String): ContactPoster? {
        val jsonStr = prefs.getString(key, null) ?: return null
        return try {
            deserializePoster(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Error deserializing poster for key $key; ignoring corrupt entry", e)
            null
        }
    }

    private fun serializePoster(poster: ContactPoster): String = PosterJsonCodec.encode(poster)

    private fun deserializePoster(jsonStr: String): ContactPoster = PosterJsonCodec.decode(jsonStr)
}
