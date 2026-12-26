package com.scd.android

object AesCtr {
    private val sbox = IntArray(256)
    private val rcon = intArrayOf(0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80, 0x1B, 0x36)

    init {
        val log = IntArray(256)
        val exp = IntArray(256)
        var a = 1
        for (i in 0 until 255) {
            exp[i] = a
            log[a] = i
            a = (a xor (a shl 1)).let { if (it and 0x100 != 0) it xor 0x11B else it } and 0xFF
        }
        for (i in 0 until 256) {
            val inv = if (i == 0) 0 else exp[(255 - log[i]) % 255]
            var s = inv
            var q = inv
            for (k in 0 until 4) {
                s = ((s shl 1) or (s ushr 7)) and 0xFF
                q = q xor s
            }
            sbox[i] = (q xor 0x63) and 0xFF
        }
    }

    internal fun expandKey(key: ByteArray): IntArray {
        val rk = IntArray(176)
        for (i in 0 until 16) rk[i] = key[i].toInt() and 0xFF
        var i = 16
        var r = 0
        var t0: Int
        var t1: Int
        var t2: Int
        var t3: Int
        while (i < 176) {
            t0 = rk[i - 4]
            t1 = rk[i - 3]
            t2 = rk[i - 2]
            t3 = rk[i - 1]
            if (i % 16 == 0) {
                val tmp = t0
                t0 = sbox[t1] xor rcon[r++]
                t1 = sbox[t2]
                t2 = sbox[t3]
                t3 = sbox[tmp]
            }
            rk[i] = rk[i - 16] xor t0
            rk[i + 1] = rk[i - 15] xor t1
            rk[i + 2] = rk[i - 14] xor t2
            rk[i + 3] = rk[i - 13] xor t3
            i += 4
        }
        return rk
    }

    private fun xtime(v: Int): Int {
        val s = v shl 1
        return (if (s and 0x100 != 0) s xor 0x11B else s) and 0xFF
    }

    private fun encryptBlock(s: IntArray, rk: IntArray) {
        for (i in 0 until 16) s[i] = s[i] xor rk[i]
        for (round in 1..10) {
            for (i in 0 until 16) s[i] = sbox[s[i]]
            val r1 = s[1]; s[1] = s[5]; s[5] = s[9]; s[9] = s[13]; s[13] = r1
            val r2a = s[2]; val r2b = s[6]; s[2] = s[10]; s[6] = s[14]; s[10] = r2a; s[14] = r2b
            val r3 = s[15]; s[15] = s[11]; s[11] = s[7]; s[7] = s[3]; s[3] = r3
            if (round != 10) {
                var c = 0
                while (c < 16) {
                    val c0 = s[c]; val c1 = s[c + 1]; val c2 = s[c + 2]; val c3 = s[c + 3]
                    val x0 = xtime(c0); val x1 = xtime(c1); val x2 = xtime(c2); val x3 = xtime(c3)
                    s[c] = x0 xor (x1 xor c1) xor c2 xor c3
                    s[c + 1] = c0 xor x1 xor (x2 xor c2) xor c3
                    s[c + 2] = c0 xor c1 xor x2 xor (x3 xor c3)
                    s[c + 3] = (x0 xor c0) xor c1 xor c2 xor x3
                    c += 4
                }
            }
            val ro = 16 * round
            for (i in 0 until 16) s[i] = s[i] xor rk[ro + i]
        }
    }

    internal fun applyKeystream(
        buf: ByteArray,
        start: Int,
        len: Int,
        rk: IntArray,
        iv: ByteArray,
        counter: IntArray,
        block: IntArray,
    ) {
        if (len == 0) return
        for (i in 0 until 16) counter[i] = iv[i].toInt() and 0xFF
        var off = 0
        while (off < len) {
            for (i in 0 until 16) block[i] = counter[i]
            encryptBlock(block, rk)
            val n = minOf(16, len - off)
            val base = start + off
            for (i in 0 until n) {
                val idx = base + i
                buf[idx] = (buf[idx].toInt() xor block[i]).toByte()
            }
            var c = 15
            while (c >= 0) {
                val next = (counter[c] + 1) and 0xFF
                counter[c] = next
                if (next != 0) break
                c--
            }
            off += 16
        }
    }

    fun applyKeystream(buf: ByteArray, start: Int, len: Int, key: ByteArray, iv: ByteArray) {
        if (len == 0) return
        require(key.size == 16) { "key length ${key.size}" }
        require(iv.size == 16) { "iv length ${iv.size}" }
        applyKeystream(buf, start, len, expandKey(key), iv, IntArray(16), IntArray(16))
    }

    fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val out = data.copyOf()
        applyKeystream(out, 0, out.size, key, iv)
        return out
    }
}
