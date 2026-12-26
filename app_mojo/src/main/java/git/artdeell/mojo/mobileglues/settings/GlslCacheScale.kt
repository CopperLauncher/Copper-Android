package git.artdeell.mojo.mobileglues.settings
import git.artdeell.mojo.R

/**
 * GLSL 缓存滑块的量程。
 *
 * The slider picks a size in MiB in steps of 1, 0 turns the cache off.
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
}
