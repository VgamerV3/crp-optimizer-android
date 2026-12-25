package ro.cartierrp.optimizer.backup

import org.json.JSONArray
import org.json.JSONObject

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class BackedUpFileRecord(
    val relativePath: String,
    val existed: Boolean,
    val originalSha256: String?,
    val backupRelativePath: String?,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("relativePath", relativePath)
        put("existed", existed)
        put("originalSha256", originalSha256 ?: JSONObject.NULL)
        put("backupRelativePath", backupRelativePath ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(obj: JSONObject): BackedUpFileRecord = BackedUpFileRecord(
            relativePath = obj.getString("relativePath"),
            existed = obj.getBoolean("existed"),
            originalSha256 = obj.optString("originalSha256").takeIf {
                it.isNotEmpty() && !obj.isNull("originalSha256")
            },
            backupRelativePath = obj.optString("backupRelativePath").takeIf {
                it.isNotEmpty() && !obj.isNull("backupRelativePath")
            },
        )
    }
}

data class BackupManifest(
    val schemaVersion: Int = 1,
    val createdAtEpochMs: Long,
    val launcherKind: String,
    val targetRootDisplay: String,
    val records: MutableList<BackedUpFileRecord> = mutableListOf(),
) {
    fun hasRecord(relativePath: String): Boolean =
        records.any { it.relativePath == relativePath }

    fun toJsonString(): String {
        val arr = JSONArray()
        for (r in records) {
            arr.put(r.toJson())
        }
        return JSONObject().apply {
            put("schemaVersion", schemaVersion)
            put("createdAtEpochMs", createdAtEpochMs)
            put("launcherKind", launcherKind)
            put("targetRootDisplay", targetRootDisplay)
            put("records", arr)
        }.toString(2)
    }

    companion object {
        fun fromJsonString(raw: String): BackupManifest {
            val obj = JSONObject(raw)
            val arr = obj.getJSONArray("records")
            val list = mutableListOf<BackedUpFileRecord>()
            for (i in 0 until arr.length()) {
                list.add(BackedUpFileRecord.fromJson(arr.getJSONObject(i)))
            }
            return BackupManifest(
                schemaVersion = obj.optInt("schemaVersion", 1),
                createdAtEpochMs = obj.getLong("createdAtEpochMs"),
                launcherKind = obj.getString("launcherKind"),
                targetRootDisplay = obj.getString("targetRootDisplay"),
                records = list,
            )
        }
    }
}

data class RollbackReceipt(
    val restoredFiles: Int,
    val deletedNewFiles: Int,
    val verifiedChecksums: Int,
    val launcherKind: String,
)
