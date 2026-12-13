package com.fearmikey.garage.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class MoneyFormattingTest {

    /** The JDK puts a no-break space between number and symbol; compare with plain spaces. */
    private fun String.plain() = replace('\u00A0', ' ').replace('\u202F', ' ')

    @Test
    fun `english totals get thousands separators and a leading symbol`() {
        assertEquals("$1,560.00", formatMoney(1560.0, "$", locale = Locale.US))
        assertEquals("$42,005.85", formatMoney(42005.85, "$", locale = Locale.US))
        assertEquals("$0.00", formatMoney(0.0, "$", locale = Locale.US))
    }

    @Test
    fun `german puts the symbol after the number with german separators`() {
        assertEquals("619,39 €", formatMoney(619.39, "€", locale = Locale.GERMANY).plain())
        assertEquals("42.005,85 €", formatMoney(42005.85, "€", locale = Locale.GERMANY).plain())
        // Language-only locale (how the in-app language can arrive) behaves the same.
        assertEquals("1.560,00 $", formatMoney(1560.0, "$", locale = Locale.GERMAN).plain())
    }

    @Test
    fun `the app's chosen symbol wins over the locale's own currency`() {
        assertEquals("£12.50", formatMoney(12.5, "£", locale = Locale.US))
        assertEquals("12,50 £", formatMoney(12.5, "£", locale = Locale.GERMANY).plain())
    }

    @Test
    fun `per unit prices keep three decimals and localize the separator`() {
        assertEquals("$0.725/mi", formatMoneyPerUnit(0.725, "$", "mi", locale = Locale.US))
        assertEquals("0,725 €/km", formatMoneyPerUnit(0.725, "€", "km", locale = Locale.GERMANY).plain())
        assertEquals("$3.500/gal", formatMoneyPerUnit(3.5, "$", "gal", locale = Locale.US))
    }

    @Test
    fun `a fraction range drops only the trailing zeros beyond the minimum`() {
        assertEquals("$0.725/mi", formatMoneyPerUnit(0.725, "$", "mi", 2, 4, Locale.US))
        assertEquals("0,4505 €/km", formatMoneyPerUnit(0.4505, "€", "km", 2, 4, Locale.GERMANY).plain())
        assertEquals("$0.70/mi", formatMoneyPerUnit(0.7, "$", "mi", 2, 4, Locale.US))
    }

    @Test
    fun `no symbol gives just the number`() {
        assertEquals("1,234.50", formatMoney(1234.5, "", locale = Locale.US))
        assertEquals("1.234,50", formatMoney(1234.5, " ", locale = Locale.GERMANY))
    }

    @Test
    fun `plain decimals use the language's separators`() {
        assertEquals("1,234.5", formatDecimal(1234.5, 1, locale = Locale.US))
        assertEquals("1.234,5", formatDecimal(1234.5, 1, locale = Locale.GERMANY))
    }
}
