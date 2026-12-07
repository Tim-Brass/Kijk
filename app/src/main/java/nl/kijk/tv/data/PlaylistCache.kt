package nl.kijk.tv.data

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Ingelezen playlist in een snel binair formaat, zodat opstarten niet elke keer het hele M3U-bestand
 * opnieuw hoeft te ontleden (op tragere tv's ruim een halve minuut). Geldig zolang het M3U-bestand niet verandert.
 */
object PlaylistCache {
    private const val VERSION = 1

    private fun stamp(src: File, xtream: Boolean) = "${src.length()}|${src.lastModified()}|$xtream"

    fun read(bin: File, src: File, xtream: Boolean): Playlist? = runCatching {
        if (!bin.exists() || !src.exists()) return null
        DataInputStream(BufferedInputStream(bin.inputStream(), 1 shl 16)).use { i ->
            if (i.readInt() != VERSION || i.readUTF() != stamp(src, xtream)) return null
            fun s() = i.readUTF()
            fun n(): String? = if (i.readBoolean()) i.readUTF() else null
            val epg = n()
            val chans = ArrayList<Channel>(i.readInt())
            repeat(i.readInt()) {
                chans += Channel(s(), i.readInt(), s(), n(), s(), n(), n(), s(), n(), i.readInt(), n(), n())
            }
            val vod = ArrayList<VodEntry>()
            repeat(i.readInt()) { vod += VodEntry(s(), n(), s(), s(), i.readBoolean()) }
            Playlist(chans, epg, vod)
        }
    }.getOrNull()

    fun write(bin: File, src: File, xtream: Boolean, pl: Playlist) {
        runCatching {
            val tmp = File(bin.path + ".tmp")
            DataOutputStream(BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
                fun s(v: String) = o.writeUTF(v.take(20_000))
                fun n(v: String?) { o.writeBoolean(v != null); if (v != null) s(v) }
                o.writeInt(VERSION); o.writeUTF(stamp(src, xtream))
                n(pl.epgUrl)
                o.writeInt(pl.channels.size)   // capaciteit
                o.writeInt(pl.channels.size)
                pl.channels.forEach { c ->
                    s(c.key); o.writeInt(c.number); s(c.name); n(c.logo); s(c.group); n(c.tvgId); n(c.tvgName); s(c.url)
                    n(c.streamId); o.writeInt(c.archiveDays); n(c.catchup); n(c.catchupSource)
                }
                o.writeInt(pl.vod.size)
                pl.vod.forEach { v -> s(v.name); n(v.logo); s(v.group); s(v.url); o.writeBoolean(v.isSeries) }
            }
            tmp.renameTo(bin)
        }
    }
}
