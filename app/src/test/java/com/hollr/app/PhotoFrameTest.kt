package com.hollr.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoFrameTest {
    private val white = 0xFFFFFFFF.toInt()
    private val blue = 0xFF2040C0.toInt()

    /** White picture with a blue box from (x0, y0) up to (x1, y1). */
    private fun box(w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int) =
        IntArray(w * h) { if (it % w in x0 until x1 && it / w in y0 until y1) blue else white }

    @Test fun logoOnWhiteIsPlain() {
        val p = findPlain(box(100, 100, 20, 40, 80, 60), 100, 100)!!
        assertEquals(white, p.color)
        assertEquals(0.2f, p.left, 0.001f); assertEquals(0.8f, p.right, 0.001f)
        assertEquals(0.4f, p.top, 0.001f); assertEquals(0.6f, p.bottom, 0.001f)
    }

    @Test fun logoTouchingTheSidesStillCounts() = assertNotNull(findPlain(box(100, 100, 0, 40, 100, 60), 100, 100))

    @Test fun personReachingTheBottomIsAPhoto() = assertNull(findPlain(box(100, 100, 20, 30, 80, 100), 100, 100))

    @Test fun blankPictureIsNotALogo() = assertNull(findPlain(IntArray(10_000) { white }, 100, 100))

    @Test fun fitCentresTheContentWithSpaceAround() {
        // wide picture, box off to the left
        val p = findPlain(box(200, 100, 10, 30, 90, 70), 200, 100)!!
        val f = fitFraming(200, 100, p)
        assertEquals(0.1f, f.cx + (10 - 100) * f.scale, 0.001f)
        assertEquals(0.9f, f.cx + (90 - 100) * f.scale, 0.001f)
        assertEquals(0.5f, f.cy + (50 - 50) * f.scale, 0.001f)
    }

    @Test fun fillLeavesNoGaps() {
        val f = fillFraming(300, 200).copy(cx = 5f, cy = -3f).limited(300, 200, false)
        assertTrue(f.cx - 150 * f.scale <= 0.001f && f.cx + 150 * f.scale >= 0.999f)
        assertTrue(f.cy - 100 * f.scale <= 0.001f && f.cy + 100 * f.scale >= 0.999f)
    }

    @Test fun onlyTheHollrThemeShowsTheFullPhoto() {
        assertEquals(false, CallLooks.parse("PHONE FULL").fullPhoto)
        assertEquals(true, CallLooks.parse("HOLLR FULL").fullPhoto)
        assertEquals(false, CallLooks.parse("HOLLR CIRCLE").fullPhoto)
    }

    @Test fun unknownCallLookFallsBackToThePhone() {
        assertEquals(CallLook(), CallLooks.parse(""))
        assertEquals(CallLook(CallTheme.HOLLR, CallPhoto.CIRCLE), CallLooks.parse("HOLLR ???"))
        assertEquals(CallLook(CallTheme.HOLLR, CallPhoto.FULL), CallLooks.parse("HOLLR FULL\n"))
    }
}
