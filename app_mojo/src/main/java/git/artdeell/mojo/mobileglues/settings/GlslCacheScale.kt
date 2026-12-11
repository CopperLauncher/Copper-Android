package git.artdeell.mojo.mobileglues.settings
import git.artdeell.mojo.R

/**
 * GLSL 缓存滑块的刻度换算。
 *
 * The slider holds positions, each one stands for a size in MiB. Position 0 turns the cache off.
 */
object GlslCacheScale {

    /** 滑块上限取总内存的几分之一。 */
    const val RAM_DIVISOR = 16L

    /** 内存特别小的设备上也要留出可用的调节范围。 */
    const val MIN_UPPER_BOUND_MIB = 64L
    const val MAX_UPPER_BOUND_MIB = 8192L

    /** 由设备总内存（字节）算出的基础上限（MiB）。 */
    fun baseCeiling(totalRamBytes: Long): Int =
        (totalRamBytes / (RAM_DIVISOR * 1024 * 1024))
            .coerceIn(MIN_UPPER_BOUND_MIB, MAX_UPPER_BOUND_MIB)
            .toInt()

    /**
     * 实际量程上限。配置里可能存着比设备内存 1/16 更大的值（旧配置或手工编辑）：
     * 把量程抬到它，宁可让滑块变长，也不能悄悄把用户的设置调低。
     */
    fun ceiling(totalRamBytes: Long, currentMebibytes: Int): Int =
        maxOf(baseCeiling(totalRamBytes), currentMebibytes)

    /**
     * The values the slider stops at: every MiB up to 64, then bigger steps, so that sizes like
     * 64, 128 or 512 can always be picked. The ceiling is the last stop.
     */
    private fun stops(ceiling: Int): List<Int> {
        val values = ArrayList<Int>()
        var value = 0
        while (value < ceiling) {
            values.add(value)
            value += when {
                value < 64 -> 1
                value < 128 -> 4
                value < 256 -> 8
                value < 512 -> 16
                value < 1024 -> 32
                value < 2048 -> 64
                else -> 256
            }
        }
        values.add(maxOf(ceiling, 0))
        return values
    }

    /** The maximum of the slider */
    fun steps(ceiling: Int): Int = stops(ceiling).size - 1

    /** 档位 → MiB。 */
    fun mebibytesAt(position: Int, ceiling: Int): Int {
        val values = stops(ceiling)
        return values[position.coerceIn(0, values.size - 1)]
    }

    /** The slider position closest to a size */
    fun positionFor(mebibytes: Int, ceiling: Int): Int {
        val values = stops(ceiling)
        return values.indices.minByOrNull { kotlin.math.abs(values[it] - mebibytes) } ?: 0
    }
}
