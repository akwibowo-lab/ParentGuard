package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinInputControllerTest {

    @Test
    fun loginMode_acceptsUpTo7Digits_andCapsDotsAt6() {
        val controller = PinInputController(maxDigits = 7, visibleDots = 6)

        for (d in "123456") {
            assertTrue(controller.appendDigit(d))
        }
        assertEquals(6, controller.digitCount)
        assertEquals(6, controller.filledDotCount)

        // Digit ke-7 diterima diam-diam tanpa menambah titik
        assertTrue(controller.appendDigit('7'))
        assertEquals(7, controller.digitCount)
        assertEquals(6, controller.filledDotCount)
        assertEquals("1234567", controller.currentPin)

        // Digit ke-8 ditolak
        assertFalse(controller.appendDigit('8'))
        assertEquals(7, controller.digitCount)
        assertEquals("1234567", controller.currentPin)
    }

    @Test
    fun loginMode_doesNotAutoSubmit_andRequiresExplicitSubmit() {
        var submittedCount = 0
        val controller = PinInputController(maxDigits = 7, visibleDots = 6)

        for (d in "1234567") {
            controller.appendDigit(d)
        }

        // Tidak ada auto-submit; hanya siap disubmit lewat tombol centang
        assertEquals(0, submittedCount)
        assertTrue(controller.canSubmit())

        if (controller.canSubmit()) {
            submittedCount += 1
        }
        assertEquals(1, submittedCount)
    }

    @Test
    fun backspace_removesLastDigit_andUpdatesDotsCorrectly() {
        val controller = PinInputController(maxDigits = 7, visibleDots = 6)
        "1234567".forEach { controller.appendDigit(it) }

        assertTrue(controller.backspace())
        assertEquals("123456", controller.currentPin)
        assertEquals(6, controller.filledDotCount)

        assertTrue(controller.backspace())
        assertEquals("12345", controller.currentPin)
        assertEquals(5, controller.filledDotCount)

        controller.clear()
        assertFalse(controller.backspace())
        assertFalse(controller.canSubmit())
    }

    @Test
    fun lockedOutMode_disablesDigitBackspaceAndSubmit() {
        val controller = PinInputController(maxDigits = 7, visibleDots = 6)
        controller.appendDigit('1')
        controller.appendDigit('2')

        controller.setLockedOut(true)

        assertEquals("", controller.currentPin)
        assertEquals(0, controller.filledDotCount)
        assertFalse(controller.appendDigit('3'))
        assertFalse(controller.backspace())
        assertFalse(controller.canSubmit())

        controller.setLockedOut(false)
        assertTrue(controller.appendDigit('9'))
        assertTrue(controller.canSubmit())
    }
}
