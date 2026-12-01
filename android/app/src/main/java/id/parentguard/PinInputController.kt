package id.parentguard

/**
 * Pengelola state input keypad PIN tanpa auto-submit.
 * Pada layar login, input dibatasi 7 digit namun indikator titik dibatasi 6
 * agar digit ke-7 diterima diam-diam.
 */
class PinInputController(
    val maxDigits: Int = 7,
    val visibleDots: Int = 6,
    initialLockedOut: Boolean = false
) {
    private val buffer = StringBuilder()

    var isLockedOut: Boolean = initialLockedOut
        private set

    val currentPin: String
        get() = buffer.toString()

    val digitCount: Int
        get() = buffer.length

    val filledDotCount: Int
        get() = minOf(buffer.length, visibleDots)

    fun setLockedOut(locked: Boolean) {
        isLockedOut = locked
        if (locked) {
            buffer.clear()
        }
    }

    fun appendDigit(digit: Char): Boolean {
        if (isLockedOut || !digit.isDigit() || buffer.length >= maxDigits) {
            return false
        }
        buffer.append(digit)
        return true
    }

    fun backspace(): Boolean {
        if (isLockedOut || buffer.isEmpty()) {
            return false
        }
        buffer.deleteCharAt(buffer.length - 1)
        return true
    }

    fun clear() {
        buffer.clear()
    }

    fun canSubmit(): Boolean {
        return !isLockedOut && buffer.isNotEmpty()
    }
}
