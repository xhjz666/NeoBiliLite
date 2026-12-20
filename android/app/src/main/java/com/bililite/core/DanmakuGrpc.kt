// ============================================================================
// v3.5.2 — PiliGlass 同款 gRPC 分段弹幕（DmSegMobile）
// ----------------------------------------------------------------------------
// 协议：POST https://app.bilibili.com/bilibili.community.service.dm.v1.DM/DmSegMobile
//   · gRPC 帧：1 字节压缩标记 + 4 字节大端长度 + 消息体（>64 字节先用 gzip 压缩）
//   · 请求 DmSegMobileReq：field2 oid(cid) / field3 type=1 / field4 segmentIndex
//   · 响应 DmSegMobileReply：field1 repeated DanmakuElem / field2 state
//   · DanmakuElem：1 id, 2 progress(ms), 3 mode, 4 fontsize, 5 color, 6 midHash, 7 content...
// 每段约 6 分钟，按播放进度按需拉取；拉不到时上层回退旧的 XML 弹幕。
// ============================================================================
package com.bililite.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class GrpcDanmaku(
    val id: Long,
    val progressMs: Int,
    val mode: Int,
    val fontSize: Int,
    val color: Int,
    val midHash: String,
    val content: String,
)

object DanmakuGrpc {
    /** 每段 6 分钟（与 PiliGlass `DmUtils.segLength` 一致） */
    const val SEGMENT_MS = 6 * 60 * 1000

    fun calcSegment(progressMs: Long): Int = (progressMs / SEGMENT_MS).toInt().coerceAtLeast(0)

    /** 组 gRPC 帧：DmSegMobileReq { oid=cid, type=1, segmentIndex }（segmentIndex 从 1 起）。 */
    fun encodeRequest(cid: Long, segmentIndex: Int): ByteArray {
        val proto = ByteArrayOutputStream()
        writeVarintField(proto, 2, cid)
        writeVarintField(proto, 3, 1L)
        writeVarintField(proto, 4, segmentIndex.toLong())
        return frame(proto.toByteArray())
    }

    private fun frame(proto: ByteArray): ByteArray {
        val compress = proto.size > 64
        val body = if (compress) {
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(proto) }
            out.toByteArray()
        } else proto
        val buf = ByteArray(5 + body.size)
        buf[0] = if (compress) 1 else 0
        buf[1] = ((body.size ushr 24) and 0xFF).toByte()
        buf[2] = ((body.size ushr 16) and 0xFF).toByte()
        buf[3] = ((body.size ushr 8) and 0xFF).toByte()
        buf[4] = (body.size and 0xFF).toByte()
        System.arraycopy(body, 0, buf, 5, body.size)
        return buf
    }

    /** 解响应 gRPC 帧（取第一帧；压缩则 gunzip）。失败返回 null。 */
    fun parseReply(raw: ByteArray): Pair<List<GrpcDanmaku>, Int>? {
        if (raw.size < 5) return null
        val flag = raw[0].toInt() and 0xFF
        if (flag > 1) return null
        val len = ((raw[1].toInt() and 0xFF) shl 24) or ((raw[2].toInt() and 0xFF) shl 16) or
            ((raw[3].toInt() and 0xFF) shl 8) or (raw[4].toInt() and 0xFF)
        if (len <= 0 || 5 + len > raw.size) {
            // 兼容无帧头的裸 protobuf（部分网关会吞掉 gRPC 头）
            return runCatching { parseReplyBody(raw) }.getOrNull()
        }
        val body = raw.copyOfRange(5, 5 + len)
        val proto = if (flag == 1) {
            runCatching {
                GZIPInputStream(ByteArrayInputStream(body)).use { it.readBytes() }
            }.getOrNull() ?: return null
        } else body
        return runCatching { parseReplyBody(proto) }.getOrNull()
    }

    private fun parseReplyBody(b: ByteArray): Pair<List<GrpcDanmaku>, Int> {
        val list = ArrayList<GrpcDanmaku>()
        var state = 0
        var i = 0
        while (i < b.size) {
            val (tag, ni) = readVarint(b, i) ?: break
            i = ni
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7L).toInt()
            when (wire) {
                0 -> {
                    val (v, n) = readVarint(b, i) ?: break
                    i = n
                    if (field == 2) state = v.toInt()
                }
                1 -> i += 8
                5 -> i += 4
                2 -> {
                    val (l, n) = readVarint(b, i) ?: break
                    val len = l.toInt()
                    val start = n
                    val end = start + len
                    if (len < 0 || end > b.size) break
                    if (field == 1) parseElem(b, start, end)?.let { list.add(it) }
                    i = end
                }
                else -> break
            }
            if (i < 0 || i > b.size) break
        }
        return list to state
    }

    private fun parseElem(b: ByteArray, start: Int, end: Int): GrpcDanmaku? {
        var id = 0L
        var progress = 0
        var mode = 1
        var fontSize = 25
        var color = 0xFFFFFF
        var midHash = ""
        var content = ""
        var i = start
        while (i < end) {
            val (tag, ni) = readVarint(b, i) ?: break
            i = ni
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7L).toInt()
            when (wire) {
                0 -> {
                    val (v, n) = readVarint(b, i) ?: break
                    i = n
                    when (field) {
                        1 -> id = v
                        2 -> progress = v.toInt()
                        3 -> mode = v.toInt()
                        4 -> fontSize = v.toInt()
                        5 -> color = (v.toInt() and 0xFFFFFF)
                    }
                }
                1 -> i += 8
                5 -> i += 4
                2 -> {
                    val (l, n) = readVarint(b, i) ?: break
                    val len = l.toInt()
                    val s = n
                    val e = s + len
                    if (len < 0 || e > end) break
                    when (field) {
                        6 -> midHash = String(b, s, len, Charsets.UTF_8)
                        7 -> content = String(b, s, len, Charsets.UTF_8)
                    }
                    i = e
                }
                else -> break
            }
        }
        if (content.isBlank()) return null
        return GrpcDanmaku(id, progress, mode, fontSize, color, midHash, content)
    }

    private fun readVarint(b: ByteArray, start: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var i = start
        while (i < b.size && shift <= 63) {
            val x = b[i].toInt() and 0xFF
            result = result or ((x and 0x7F).toLong() shl shift)
            i++
            if (x and 0x80 == 0) return result to i
            shift += 7
        }
        return null
    }

    private fun writeVarint(out: ByteArrayOutputStream, v: Long) {
        var x = v
        while (true) {
            if (x and 0x7FL.inv() == 0L) {
                out.write(x.toInt())
                return
            }
            out.write(((x and 0x7F) or 0x80).toInt())
            x = x ushr 7
        }
    }

    private fun writeVarintField(out: ByteArrayOutputStream, field: Int, v: Long) {
        writeVarint(out, ((field shl 3) or 0).toLong())
        writeVarint(out, v)
    }

    /** mid 的 CRC32 十六进制（小写、无前导 0），与 PiliGlass `midHash` 一致。 */
    fun crc32Hex(mid: String): String {
        if (mid.isBlank()) return ""
        val crc = java.util.zip.CRC32()
        crc.update(mid.toByteArray(Charsets.US_ASCII))
        return crc.value.toString(16)
    }
}
