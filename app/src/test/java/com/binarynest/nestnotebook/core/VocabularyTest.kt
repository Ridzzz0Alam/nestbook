package com.binarynest.nestnotebook.core

import org.junit.Assert.assertEquals
import org.junit.Test

class VocabularyTest {
    private fun terms(old: String, new: String, existing: String = "") = Vocabulary.suggest(old, new, existing).map { it.wrong to it.right }
    private fun segment(idx: Int, text: String) = Segment(idx, null, idx * 1_000L, idx * 1_000L + 900, text, "0:0")
    private fun fixed(text: String, vararg corrections: Correction): String =
        Vocabulary.places(listOf(segment(0, text)), corrections.toList()).let { if (it.isEmpty()) text else Vocabulary.apply(it) }

    @Test
    fun oneWord() {
        assertEquals(listOf("base" to "Bayes"), terms("We use the base rule here.", "We use the Bayes rule here."))
        assertEquals(listOf("varients" to "variance"), terms("So the varients, of a sample.", "So the variance, of a sample."))
    }

    @Test
    fun neighbouringWordsAreOneTerm() {
        assertEquals(listOf("mark of" to "Markov"), terms("This is a mark of chain in time.", "This is a Markov chain in time."))
        assertEquals(listOf("pore son" to "Poisson process"), terms("Now look at the pore son for a while.", "Now look at the Poisson process for a while."))
        // Not across a full stop.
        assertEquals(listOf("meen" to "mean", "varience" to "Variance"), terms("That was the meen. varience is next for us today.", "That was the mean. Variance is next for us today."))
    }

    @Test
    fun severalPlaces() = assertEquals(
        listOf("base" to "Bayes", "gous" to "Gauss"),
        terms("First base wrote it and then gous came along with more.", "First Bayes wrote it and then Gauss came along with more."),
    )

    @Test
    fun capitalLetters() {
        assertEquals(listOf("bayes" to "Bayes"), terms("We use bayes here.", "We use Bayes here."))
        assertEquals(listOf("anova" to "ANOVA"), terms("Good. anova is a test.", "Good. ANOVA is a test."))
        // Only grammar.
        assertEquals(emptyList<Any>(), terms("We stop. then we go on.", "We stop. Then we go on."))
        assertEquals(emptyList<Any>(), terms("We use Variance here.", "We use variance here."))
    }

    @Test
    fun hungarianAccents() = assertEquals(
        listOf("szoras" to "szórás", "varhato ertek" to "várható érték"),
        terms("A szoras és a varhato ertek kiszámítása a mai téma.", "A szórás és a várható érték kiszámítása a mai téma."),
    )

    @Test
    fun whatIsNoTerm() {
        assertEquals(emptyList<Any>(), terms("There are 15 of them here.", "There are 50 of them here."))
        assertEquals(emptyList<Any>(), terms("So it is here for us.", "So he is here for us."))
        assertEquals(emptyList<Any>(), terms("One two three four", "One, two; three four!"))
        assertEquals(emptyList<Any>(), terms("We take the mean.", "We take the sample mean."))
        assertEquals(emptyList<Any>(), terms("We really take the mean.", "We take the mean."))
        assertEquals(emptyList<Any>(), terms("", "Something new"))
        // Six words are more than ElevenLabs takes as one term.
        assertEquals(emptyList<Any>(), terms("a b c d e f g h x1 i j k l", "a b c d e f g h Alpha Beta Gamma Delta Epsilon Zeta i j k l"))
    }

    @Test
    fun aRewriteTeachesNothing() = assertEquals(
        emptyList<Any>(), terms("The base rule is used a lot.", "Thomas Bayes found this famous theorem long ago."),
    )

    @Test
    fun aKnownTermIsNotSuggestedAgain() {
        assertEquals(emptyList<Any>(), terms("We use the base rule here.", "We use the Bayes rule here.", "Gauss\nBayes"))
        assertEquals("Bayes", Vocabulary.add("", "Bayes"))
        assertEquals("Gauss\nBayes", Vocabulary.add("Gauss\n", "Bayes"))
        assertEquals("Gauss, Bayes", Vocabulary.add("Gauss, Bayes", "Bayes"))
    }

    @Test
    fun findsWholeWordsOnly() {
        val base = Correction("base", "Bayes")
        assertEquals("Bayes, database, based (Bayes) Bayes", fixed("Base, database, based (base) Bayes", base))
        assertEquals("a Markov  chain, Markov's", fixed("a mark  of  chain, Mark of's", Correction("mark of", "Markov")))
        assertEquals("szórás szorasa", fixed("szoras szorasa", Correction("szoras", "szórás")))
        assertEquals("Bayes", fixed("bayes", Correction("bayes", "Bayes")))
        assertEquals(emptyList<Any>(), Vocabulary.places(listOf(segment(0, "Bayes is right")), listOf(Correction("bayes", "Bayes"))))
    }

    @Test
    fun keepsWhatIsAlreadyRight() {
        assertEquals("the p-value and a p-value", fixed("the p-value and a value", Correction("value", "p-value")))
        assertEquals("Variance is the variance", fixed("Varience is the varience", Correction("varience", "variance")))
    }

    @Test
    fun correctsOnlyTheChosenPlaces() {
        val places = Vocabulary.places(
            listOf(segment(0, "base and gous and base"), segment(3, "nothing"), segment(4, "a base")),
            listOf(Correction("base", "Bayes"), Correction("gous", "Gauss")),
        )
        assertEquals(listOf(0, 0, 0, 4), places.map { it.segmentIdx })
        assertEquals("base and Gauss and Bayes", Vocabulary.apply(listOf(places[1], places[2])))
        assertEquals("a Bayes", Vocabulary.apply(places.filter { it.segmentIdx == 4 }))
    }
}
