package com.mobilefork.hermesagent.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationTopicTest {
    private fun check(topic: ConversationTopic, vararg titles: String) = titles.forEach { assertEquals(it, topic, conversationTopic(it)) }

    @Test
    fun aTitleGetsTheIconOfItsSubjectInEveryLanguage() {
        check(ConversationTopic.Food, "Rețetă de clătite", "RETETA rapida", "Meal prep for the week", "Was soll ich kochen")
        check(ConversationTopic.Travel, "Vacanță în Grecia", "Weekend trip to Vienna")
        check(ConversationTopic.Weather, "Vremea la Cluj mâine")
        check(ConversationTopic.Finance, "Buget lunar", "Track my expenses")
        check(ConversationTopic.Code, "Python script for renaming files", "Codul din GitHub")
        check(ConversationTopic.Bug, "Rezolvă eroarea de build")
        check(ConversationTopic.Greeting, "Salut", "Hi there")
    }

    @Test
    fun aWordInsideAnotherWordDoesNotCount() {
        check(ConversationTopic.Other, "Ce se întâmplă", "Thinking out loud", "Something else entirely")
    }

    @Test
    fun theFirstLinesDecideOnlyWhenTheTitleSaysNothing() {
        assertEquals(ConversationTopic.Music, conversationTopic("New chat", "Fă-mi un playlist pentru alergat"))
        assertEquals(ConversationTopic.Legal, conversationTopic("Contract de închiriere", "Salut, ai un minut?"))
    }
}
