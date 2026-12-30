package com.purecomic.core.data.backup

import androidx.room.withTransaction
import com.purecomic.core.data.db.PureComicDatabase
import com.purecomic.core.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

/**
 * Exports and imports PureComic library state, rules, repositories, and preferences as a single JSON file.
 */
class BackupService(
    private val database: PureComicDatabase,
    private val preferencesRepository: PreferencesRepository,
    private val backupCrypto: BackupCrypto = BackupCrypto(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun isEncryptedBackup(rawJson: String): Boolean = backupCrypto.isEncryptedBackup(rawJson)

    suspend fun exportJson(passphrase: String? = null): String {
        val works = database.workDao().getAllOnce().map { it.toBackupDto() }
        val bindings = database.sourceBindingDao().getAllOnce().map { it.toBackupDto() }
        val progress = database.readingProgressDao().getAllOnce().map { it.toBackupDto() }
        val rules = database.sourceRuleDao().getAllOnce().map { it.toBackupDto() }
        val repos = database.sourceRepoDao().getAllOnce().map { it.toBackupDto() }
        val prefs = preferencesRepository.preferences.first().toBackupDto()

        val payload = BackupPayload(
            exportedAt = System.currentTimeMillis(),
            works = works,
            sourceBindings = bindings,
            readingProgress = progress,
            sourceRules = rules,
            sourceRepos = repos,
            preferences = prefs,
        )
        val plainJson = json.encodeToString(payload)
        return if (!passphrase.isNullOrBlank()) {
            backupCrypto.encrypt(plainJson, passphrase)
        } else {
            plainJson
        }
    }

    suspend fun importJson(
        rawJson: String,
        passphrase: String? = null,
        overwrite: Boolean = false,
    ): BackupImportSummary {
        val plainJson = if (backupCrypto.isEncryptedBackup(rawJson)) {
            backupCrypto.decrypt(rawJson, passphrase.orEmpty())
        } else {
            rawJson
        }
        val payload = json.decodeFromString<BackupPayload>(plainJson)
        require(payload.format == BackupPayload.FORMAT_PLAIN) {
            "不支持的备份格式：${payload.format}"
        }
        require(payload.version <= BackupPayload.CURRENT_VERSION) {
            "备份版本过高（v${payload.version}），请升级应用后导入"
        }

        database.withTransaction {
            if (overwrite) {
                database.readingProgressDao().deleteAll()
                database.sourceBindingDao().deleteAll()
                database.workDao().deleteAll()
                database.sourceRuleDao().deleteAll()
                database.sourceRepoDao().deleteAll()
            }
            payload.sourceRepos.forEach { database.sourceRepoDao().upsert(it.toEntity()) }
            if (payload.sourceRules.isNotEmpty()) {
                database.sourceRuleDao().upsertAll(payload.sourceRules.map { it.toEntity() })
            }
            payload.works.forEach { database.workDao().upsert(it.toEntity()) }
            val validWorkIds = mutableSetOf<String>().apply {
                if (!overwrite) {
                    addAll(database.workDao().getAllOnce().map { it.workId })
                }
                addAll(payload.works.map { it.workId })
            }
            payload.sourceBindings
                .filter { it.workId in validWorkIds }
                .forEach { database.sourceBindingDao().upsert(it.toEntity()) }
            payload.readingProgress
                .filter { it.workId in validWorkIds }
                .forEach { database.readingProgressDao().upsert(it.toEntity()) }
        }
        val restoredPrefs = payload.preferences.toDomain()
        preferencesRepository.update { restoredPrefs }

        return BackupImportSummary(
            worksCount = payload.works.size,
            bindingsCount = payload.sourceBindings.size,
            progressCount = payload.readingProgress.size,
            rulesCount = payload.sourceRules.size,
            reposCount = payload.sourceRepos.size,
        )
    }
}
