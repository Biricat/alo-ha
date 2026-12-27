package app.marumaru.i18n

import app.marumaru.platform.localizedInteger
import kotlin.test.Test
import kotlin.test.assertEquals

class QuantitiesTest {
    @Test fun englishCountsIncludeTheFormattedNumber() {
        val text = stringsFor("en")
        for (n in listOf(0, 1, 2, 11, 21, 12_345)) {
            val number = localizedInteger(n)
            assertEquals("$number " + if (n == 1) "reply" else "replies", text.countReplies(n))
            assertEquals("$number " + if (n == 1) "like" else "likes", text.countLikes(n))
        }
        assertEquals("1K views", text.countViews(1_000, "1K"))
        assertEquals("one hour", text.countHours(1, "one"))
        assertEquals("one person", text.countPeople(1, "one"))
    }

    @Test fun polishCountsUseTheLastTwoDigits() {
        val counts = listOf(0, 1, 2, 4, 5, 12, 14, 21, 22, 1_002, 1_012)
        assertEquals(
            listOf("many", "one", "few", "few", "many", "many", "many", "many", "few", "few", "many"),
            counts.map { cardinal("pl", it) },
        )
    }

    @Test fun arabicCountsIncludeZeroDualAndOther() {
        val counts = listOf(0, 1, 2, 3, 10, 11, 99, 100, 102, 103, 111)
        assertEquals(
            listOf("zero", "one", "two", "few", "few", "many", "many", "other", "other", "few", "many"),
            counts.map { cardinal("ar", it) },
        )
    }

    @Test fun inheritedEnglishMessagesKeepTheirOwnGrammar() {
        val partial = object : UiStrings() {
            override fun countReplies(quantity: Int, count: String) = when (cardinal("pl", quantity)) {
                "one" -> "$count odpowiedź"
                "few" -> "$count odpowiedzi"
                else -> "$count odpowiedzi"
            }
        }
        assertEquals("2 odpowiedzi", partial.countReplies(2, "2"))
        assertEquals("2 likes", partial.countLikes(2, "2"))
    }
}
