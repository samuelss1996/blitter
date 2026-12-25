package es.soutullo.blitter

import es.soutullo.blitter.model.foreignSymbol
import es.soutullo.blitter.model.Money
import es.soutullo.blitter.model.parsePercent
import es.soutullo.blitter.model.percentText
import kotlin.test.Test
import kotlin.test.assertEquals

val euro = Money("EUR", "€", 2, ',', '.', symbolFirst = false, spaced = true)
private val dollar = Money("USD", "$", 2, '.', ',', symbolFirst = true, spaced = false)
private val yen = Money("JPY", "¥", 0, '.', ',', symbolFirst = true, spaced = false)
private val dinar = Money("KWD", "KD", 3, '.', ',', symbolFirst = true, spaced = true)

class MoneyTest {
    @Test
    fun writes() {
        assertEquals("1.234,50\u00a0€", euro.text(123_450))
        assertEquals("-0,05\u00a0€", euro.text(-5))
        assertEquals("$1,234,567.00", dollar.text(123_456_700))
        assertEquals("-$3.00", dollar.text(-300))
        assertEquals("¥1,950", yen.text(1_950))
        assertEquals("KD\u00a01.250", dinar.text(1_250))
        assertEquals("1234,50", euro.plain(123_450))
    }

    @Test
    fun readsWhatPeopleWrite() {
        val read = mapOf(
            "16" to 1_600L, "6,5" to 650, "6.5" to 650, "1.50" to 150, "1.234" to 123_400, "1.012,5" to 101_250, "1,234.50" to 123_450, "-10" to -1_000,
            "" to 0, "abc" to 0, "12,50 €" to 1_250, "12," to 1_200, ",5" to 50, "0,999" to 99_900, "-3.00" to -300,
        )
        for ((text, amount) in read) assertEquals(amount, euro.parse(text), text)
        assertEquals(1_950, yen.parse("1950"))
        assertEquals(1_950, yen.parse("1,950"))
        assertEquals(1_250, dinar.parse("1.250"))
        assertEquals(1_500, dinar.parse("1.5"))
        assertEquals(99_999_999_900, euro.parse("99999999999999999999"))
    }

    @Test
    fun readsWhatItWrites() {
        for (money in listOf(euro, dollar, yen, dinar)) for (amount in listOf(0L, 5, 99, 100, 1_234, 99_999, 1_234_567)) {
            assertEquals(amount, money.parse(money.text(amount)), money.text(amount))
            assertEquals(amount, money.parse(money.plain(amount)))
        }
    }

    @Test
    fun roundsUp() {
        assertEquals(27_000, euro.roundedUp(26_939))
        assertEquals(27_000, euro.roundedUp(27_000))
        assertEquals(1_960, yen.roundedUp(1_953))
    }

    @Test
    fun percentages() {
        assertEquals("12,5", percentText(1_250, ','))
        assertEquals("10", percentText(1_000, ','))
        assertEquals("0.05", percentText(5, '.'))
        assertEquals(1_250, parsePercent("12,5 %"))
        assertEquals(10_000, parsePercent("300"))
        assertEquals(0, parsePercent(""))
    }

    @Test fun dollarsAbroad() {
        assertEquals("$", foreignSymbol("USD", "US$", "$", setOf("€")))
        assertEquals("$", foreignSymbol("MXN", "MXN", "$", setOf("€")))
        assertEquals("USD", foreignSymbol("USD", "USD", "$", setOf("$")))
        assertEquals("CA$", foreignSymbol("CAD", "CA$", "$", setOf("$")))
        assertEquals("ARS", foreignSymbol("ARS", "$", "$", setOf("$")))
    }
}
