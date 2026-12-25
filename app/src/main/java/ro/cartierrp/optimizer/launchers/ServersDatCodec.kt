package ro.cartierrp.optimizer.launchers

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/**
 * Pure Kotlin uncompressed Minecraft NBT codec for `servers.dat`.
 * Preserves existing server entries while ensuring `Cartier RP` (`play.cartier-rp.com`)
 * is present at the top of the multiplayer list with resource pack acceptance enabled.
 */
object ServersDatCodec {
    const val CARTIER_SERVER_NAME = "Cartier RP"
    const val CARTIER_SERVER_IP = "play.cartier-rp.com"

    private const val TAG_END = 0
    private const val TAG_BYTE = 1
    private const val TAG_SHORT = 2
    private const val TAG_INT = 3
    private const val TAG_LONG = 4
    private const val TAG_FLOAT = 5
    private const val TAG_DOUBLE = 6
    private const val TAG_BYTE_ARRAY = 7
    private const val TAG_STRING = 8
    private const val TAG_LIST = 9
    private const val TAG_COMPOUND = 10
    private const val TAG_INT_ARRAY = 11
    private const val TAG_LONG_ARRAY = 12

    data class ServerEntry(
        val name: String,
        val ip: String,
        val acceptTextures: Byte = 1,
        val hidden: Byte? = null,
        val icon: String? = null,
    )

    fun upsertCartierServer(existingBytes: ByteArray?): ByteArray {
        val existing = if (existingBytes != null && existingBytes.isNotEmpty()) {
            runCatching { decodeServers(existingBytes) }.getOrElse { emptyList() }
        } else {
            emptyList()
        }

        val existingCartier = existing.firstOrNull {
            it.ip.equals(CARTIER_SERVER_IP, ignoreCase = true)
        }
        val filtered = existing.filterNot {
            it.ip.equals(CARTIER_SERVER_IP, ignoreCase = true)
        }

        val cartierEntry = ServerEntry(
            name = CARTIER_SERVER_NAME,
            ip = CARTIER_SERVER_IP,
            acceptTextures = 1,
            hidden = existingCartier?.hidden,
            icon = existingCartier?.icon,
        )

        return encodeServers(listOf(cartierEntry) + filtered)
    }

    fun decodeServers(bytes: ByteArray): List<ServerEntry> {
        val dis = DataInputStream(ByteArrayInputStream(bytes))
        val rootType = dis.readUnsignedByte()
        if (rootType != TAG_COMPOUND) {
            throw IOException("servers.dat root tag invalid: $rootType")
        }
        dis.readUTF() // root name (usually "")

        val out = mutableListOf<ServerEntry>()
        while (true) {
            val tagType = dis.readUnsignedByte()
            if (tagType == TAG_END) break
            val name = dis.readUTF()
            if (name == "servers" && tagType == TAG_LIST) {
                val elemType = dis.readUnsignedByte()
                val count = dis.readInt()
                if (elemType == TAG_COMPOUND) {
                    for (i in 0 until count) {
                        out.add(readServerCompound(dis))
                    }
                } else {
                    for (i in 0 until count) {
                        skipPayload(dis, elemType)
                    }
                }
            } else {
                skipPayload(dis, tagType)
            }
        }
        return out
    }

    fun encodeServers(entries: List<ServerEntry>): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)

        dos.writeByte(TAG_COMPOUND)
        dos.writeUTF("")

        dos.writeByte(TAG_LIST)
        dos.writeUTF("servers")
        dos.writeByte(TAG_COMPOUND)
        dos.writeInt(entries.size)

        for (entry in entries) {
            dos.writeByte(TAG_STRING)
            dos.writeUTF("name")
            dos.writeUTF(entry.name)

            dos.writeByte(TAG_STRING)
            dos.writeUTF("ip")
            dos.writeUTF(entry.ip)

            dos.writeByte(TAG_BYTE)
            dos.writeUTF("acceptTextures")
            dos.writeByte(entry.acceptTextures.toInt())

            if (entry.hidden != null) {
                dos.writeByte(TAG_BYTE)
                dos.writeUTF("hidden")
                dos.writeByte(entry.hidden.toInt())
            }
            if (entry.icon != null) {
                dos.writeByte(TAG_STRING)
                dos.writeUTF("icon")
                dos.writeUTF(entry.icon)
            }
            dos.writeByte(TAG_END)
        }

        dos.writeByte(TAG_END)
        dos.flush()
        return baos.toByteArray()
    }

    private fun readServerCompound(dis: DataInputStream): ServerEntry {
        var name = ""
        var ip = ""
        var acceptTextures: Byte = 1
        var hidden: Byte? = null
        var icon: String? = null

        while (true) {
            val tagType = dis.readUnsignedByte()
            if (tagType == TAG_END) break
            val key = dis.readUTF()
            when (key) {
                "name" -> if (tagType == TAG_STRING) name = dis.readUTF() else skipPayload(dis, tagType)
                "ip" -> if (tagType == TAG_STRING) ip = dis.readUTF() else skipPayload(dis, tagType)
                "acceptTextures" -> if (tagType == TAG_BYTE) acceptTextures = dis.readByte() else skipPayload(dis, tagType)
                "hidden" -> if (tagType == TAG_BYTE) hidden = dis.readByte() else skipPayload(dis, tagType)
                "icon" -> if (tagType == TAG_STRING) icon = dis.readUTF() else skipPayload(dis, tagType)
                else -> skipPayload(dis, tagType)
            }
        }
        return ServerEntry(
            name = name,
            ip = ip,
            acceptTextures = acceptTextures,
            hidden = hidden,
            icon = icon,
        )
    }

    private fun skipPayload(dis: DataInputStream, tagType: Int) {
        when (tagType) {
            TAG_END -> Unit
            TAG_BYTE -> dis.readByte()
            TAG_SHORT -> dis.readShort()
            TAG_INT -> dis.readInt()
            TAG_LONG -> dis.readLong()
            TAG_FLOAT -> dis.readFloat()
            TAG_DOUBLE -> dis.readDouble()
            TAG_BYTE_ARRAY -> {
                val len = dis.readInt()
                if (len > 0) dis.skipBytes(len)
            }
            TAG_STRING -> dis.readUTF()
            TAG_LIST -> {
                val elemType = dis.readUnsignedByte()
                val count = dis.readInt()
                for (i in 0 until count) {
                    skipPayload(dis, elemType)
                }
            }
            TAG_COMPOUND -> {
                while (true) {
                    val nestedType = dis.readUnsignedByte()
                    if (nestedType == TAG_END) break
                    dis.readUTF()
                    skipPayload(dis, nestedType)
                }
            }
            TAG_INT_ARRAY -> {
                val len = dis.readInt()
                if (len > 0) dis.skipBytes(len * 4)
            }
            TAG_LONG_ARRAY -> {
                val len = dis.readInt()
                if (len > 0) dis.skipBytes(len * 8)
            }
            else -> throw IOException("Unsupported NBT tag type: $tagType")
        }
    }
}
