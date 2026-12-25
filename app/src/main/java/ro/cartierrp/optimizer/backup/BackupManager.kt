package ro.cartierrp.optimizer.backup

import ro.cartierrp.optimizer.storage.LauncherStorage
import ro.cartierrp.optimizer.storage.normalizeRelativePath

object BackupManager {
    const val BACKUP_ROOT = ".crp_optimizer_backup"
    const val MANIFEST_PATH = "$BACKUP_ROOT/backup_manifest.json"
    const val FILES_DIR = "$BACKUP_ROOT/files"

    fun loadManifest(storage: LauncherStorage): BackupManifest? {
        val bytes = storage.readBytes(MANIFEST_PATH) ?: return null
        return runCatching {
            BackupManifest.fromJsonString(bytes.toString(Charsets.UTF_8))
        }.getOrElse { ex ->
            throw BackupException("Manifestul de backup este corupt sau ilizibil.", ex)
        }
    }

    fun beginOrLoadManifest(
        storage: LauncherStorage,
        launcherKind: String,
    ): BackupManifest {
        return loadManifest(storage) ?: BackupManifest(
            createdAtEpochMs = System.currentTimeMillis(),
            launcherKind = launcherKind,
            targetRootDisplay = storage.displayPath,
        )
    }

    /**
     * Records a first-write-wins baseline snapshot of [relativePath].
     * If [relativePath] was already captured in this backup manifest, the original baseline is preserved.
     */
    fun backupFileOnce(
        storage: LauncherStorage,
        manifest: BackupManifest,
        relativePath: String,
    ) {
        val normalized = normalizeRelativePath(relativePath).joinToString("/")
        if (normalized.isEmpty() || manifest.hasRecord(normalized)) {
            return
        }

        val existingBytes = storage.readBytes(normalized)
        if (existingBytes != null) {
            val sha256 = ChecksumUtil.sha256Hex(existingBytes)
            val safeBakName = normalized.replace("/", "__") + ".bak"
            val backupPath = "$FILES_DIR/$safeBakName"
            storage.writeBytes(backupPath, existingBytes)

            val writtenBak = storage.readBytes(backupPath)
                ?: throw BackupException("Backup-ul nu a putut fi verificat dupa scriere: $backupPath")
            val verifySha = ChecksumUtil.sha256Hex(writtenBak)
            if (verifySha != sha256) {
                throw BackupException(
                    "Checksum SHA-256 invalid la salvarea backup-ului pentru $normalized",
                )
            }

            manifest.records.add(
                BackedUpFileRecord(
                    relativePath = normalized,
                    existed = true,
                    originalSha256 = sha256,
                    backupRelativePath = backupPath,
                ),
            )
        } else {
            manifest.records.add(
                BackedUpFileRecord(
                    relativePath = normalized,
                    existed = false,
                    originalSha256 = null,
                    backupRelativePath = null,
                ),
            )
        }
    }

    fun saveManifest(storage: LauncherStorage, manifest: BackupManifest) {
        val bytes = manifest.toJsonString().toByteArray(Charsets.UTF_8)
        storage.writeBytes(MANIFEST_PATH, bytes)
    }

    /**
     * Restores every modified file with strict SHA-256 verification and deletes newly created files.
     * Throws [BackupException] loudly on any checksum mismatch or I/O error.
     */
    fun restoreAll(storage: LauncherStorage): RollbackReceipt {
        val manifest = loadManifest(storage)
            ?: throw BackupException("Nu exista un backup activ pentru aceasta locatie.")

        var restoredFiles = 0
        var deletedNewFiles = 0
        var verifiedChecksums = 0

        for (record in manifest.records.asReversed()) {
            if (record.existed) {
                val bakPath = record.backupRelativePath
                    ?: throw BackupException("Lipseste calea de backup pentru ${record.relativePath}")
                val expectedSha = record.originalSha256
                    ?: throw BackupException("Lipseste SHA-256 original pentru ${record.relativePath}")
                val bakBytes = storage.readBytes(bakPath)
                    ?: throw BackupException("Fisierul de backup lipseste: $bakPath")

                val bakSha = ChecksumUtil.sha256Hex(bakBytes)
                if (bakSha != expectedSha) {
                    throw BackupException(
                        "Backup corupt pentru ${record.relativePath}: SHA-256 asteptat $expectedSha, gasit $bakSha",
                    )
                }

                storage.writeBytes(record.relativePath, bakBytes)
                val restoredBytes = storage.readBytes(record.relativePath)
                    ?: throw BackupException("Fisierul restaurat nu poate fi citit: ${record.relativePath}")
                val restoredSha = ChecksumUtil.sha256Hex(restoredBytes)
                if (restoredSha != expectedSha) {
                    throw BackupException(
                        "Verificarea post-restaurare a esuat pentru ${record.relativePath}",
                    )
                }
                restoredFiles++
                verifiedChecksums++
            } else {
                if (storage.exists(record.relativePath)) {
                    if (!storage.delete(record.relativePath)) {
                        throw BackupException(
                            "Nu s-a putut sterge fisierul nou creat: ${record.relativePath}",
                        )
                    }
                    deletedNewFiles++
                }
            }
        }

        // Remove backup artifacts only after 100% of restorations and checksum verifications succeed.
        for (record in manifest.records) {
            val bakPath = record.backupRelativePath
            if (bakPath != null && storage.exists(bakPath)) {
                if (!storage.delete(bakPath)) {
                    throw BackupException("Nu s-a putut curata backup-ul: $bakPath")
                }
            }
        }
        storage.delete(FILES_DIR)
        if (!storage.delete(MANIFEST_PATH)) {
            throw BackupException("Nu s-a putut sterge manifestul de backup dupa restaurare.")
        }
        storage.delete(BACKUP_ROOT)

        return RollbackReceipt(
            restoredFiles = restoredFiles,
            deletedNewFiles = deletedNewFiles,
            verifiedChecksums = verifiedChecksums,
            launcherKind = manifest.launcherKind,
        )
    }
}
