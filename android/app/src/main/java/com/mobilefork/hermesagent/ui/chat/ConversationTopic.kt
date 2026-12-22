package com.mobilefork.hermesagent.ui.chat

import androidx.annotation.DrawableRes
import com.mobilefork.hermesagent.R
import java.text.Normalizer
import java.util.Locale

/**
 * What a conversation is about, for the icon in front of it. [keywords] are the beginnings of words in
 * English, Romanian and German, written without accents; one that ends in "." must be the whole word.
 * Where two topics fit equally well, the one named first in the text wins.
 */
enum class ConversationTopic(@DrawableRes val iconRes: Int, private val keywords: String) {
    Bug(R.drawable.ic_topic_bug, "bug. bugs. buguri error errors eroare erori fix. fixing debug crash conflict rezolv repar problem fehler nu.merge troubleshoot"),
    Weather(R.drawable.ic_topic_weather, "weather vreme. vremea meteo prognoz forecast wetter ploua ploaie rain. temperatur"),
    Food(R.drawable.ic_topic_food, "recipe retet food mancare cook cooking gatesc gateasc gatit meal meniu dinner lunch breakfast cina pranz mic.dejun restaurant rezept essen kochen ingredient"),
    Fitness(R.drawable.ic_topic_fitness, "workout fitness gym. sala. antren exercit exercise alerg running muscle muschi training yoga stretch"),
    Health(R.drawable.ic_goal_health, "health sanat doctor medic medical simptom symptom durere pain. sleep somn dieta diet. vitamin gesund arzt tratament psiholog anxiet stres stress"),
    Travel(R.drawable.ic_topic_travel, "travel trip. trips calator vacant holiday vacation zbor flight hotel itinerar reise urlaub city.break cazare bilet"),
    Car(R.drawable.ic_topic_car, "car. cars masina auto. automobil vehicle engine motor. anvelope itp. rca. fahrzeug"),
    Music(R.drawable.ic_topic_music, "music muzic song cantec playlist spotify album. chitar guitar piano pian. musik lied. versuri lyrics"),
    Video(R.drawable.ic_topic_video, "video film movie youtube serial netflix tiktok reel clip. clipuri"),
    Image(R.drawable.ic_action_image, "image imagin photo poza poze foto picture bild. bilder avatar screenshot captur"),
    Design(R.drawable.ic_set_palette, "design logo culoare culori color colour palet figma ui. ux. tema. theme brand layout font"),
    Email(R.drawable.ic_topic_email, "email e-mail mail. gmail mesaj message inbox scrisoare letter outlook brief newsletter"),
    Calendar(R.drawable.ic_tab_calendar, "calendar meeting intalnir programar appointment eveniment event schedule orar. termin reminder aminti zilnic"),
    Finance(R.drawable.ic_topic_finance, "finan money bani. banii budget buget invest econom saving salary salariu tax. taxe impozit factur invoice credit bank banc bursa stock actiuni crypto bitcoin eth. portfolio portofoliu geld pret. price cheltui expense"),
    Shopping(R.drawable.ic_topic_shopping, "shopping cumpar buy. buying kaufen magazin shop. store. emag amazon olx produs product comanda. order. reducer cadou gift"),
    Legal(R.drawable.ic_topic_legal, "legal. law. lawyer avocat contract gdpr lege. legea legi. drept. recht proces. termeni terms notar"),
    Security(R.drawable.ic_ui_lock, "security securit password parol vpn encrypt cript. privacy confidential sicherheit passwort 2fa. hack"),
    Translation(R.drawable.ic_topic_language, "translat traduc tradus language limba. limbi. ubersetz gramatic grammar engleza germana english. deutsch"),
    Server(R.drawable.ic_topic_cloud, "server cloud deploy host. hosting docker aws. supabase kubernetes linux termux vps. nas. domain domeniu dns. retea network wifi pi-hole"),
    Code(R.drawable.ic_mk_code, "code. coding cod. codul program. programar python java. javascript typescript kotlin react html css. sql. api. github git. commit script repo. repository function functie algorithm website site. webhook programmier npm"),
    Agents(R.drawable.ic_topic_robot, "ai. agent agents chatgpt gpt claude llm. prompt model. modele openrouter gemini openai robot automatiz automation workflow mcp. skill"),
    Phone(R.drawable.ic_app_phone, "phone telefon android iphone ios. apk. app. apps aplicat application samsung baterie battery handy tablet instal"),
    Data(R.drawable.ic_topic_chart, "data. date. chart grafic graph statistic analiz analys analy raport report dashboard excel spreadsheet tabel table csv. kpi diagram"),
    News(R.drawable.ic_topic_news, "news stiri stire actualitat nachricht politic alegeri election"),
    Learning(R.drawable.ic_action_teach, "learn invat study studi school scoala examen exam. curs. cursuri course lectie lesson teme. homework matemat math fizic physic istorie. history lernen schule universit facultat explain explic"),
    Work(R.drawable.ic_tab_projects, "job. jobs work. cariera career interviu interview cv. resume munca business afacer client startup marketing sales vanzar arbeit bewerbung office birou"),
    Home(R.drawable.ic_topic_home, "house. home. casa. apartament apartment chirie rent. mobila furniture gradina garden curat clean wohnung haus. renov plant"),
    Sport(R.drawable.ic_topic_sport, "sport fotbal football soccer tenis tennis basket meci. match. liga. champions fussball formula.1"),
    Games(R.drawable.ic_topic_games, "game. games joc. jocuri jocul gaming spiel playstation xbox minecraft steam. quiz"),
    People(R.drawable.ic_app_people, "family famil copil copii child children kids parint parent mama. tata. friend prieten relati relationship nunta wedding birthday aniversar geburtstag team. echip"),
    Goals(R.drawable.ic_tab_goals, "goal obiectiv plan. planul plans planner planific planning ziel habit obicei task. tasks sarcin todo roadmap"),
    Ideas(R.drawable.ic_tab_ideas, "idea ideas idee. idei. brainstorm sugest suggest inspir creativ"),
    Writing(R.drawable.ic_tab_note, "write writing scrie scriu text. texte essay eseu article articol blog poem poez story poveste notes notit note. nota. document pdf. summary rezum summar carte. book. books schreib post. postare"),
    Research(R.drawable.ic_action_research, "research cercet search cauta caut. gasest find. compare compar suche internet web. browser informat info."),
    Greeting(R.drawable.ic_topic_greeting, "hello hi. hey salut buna. hallo servus noroc. ce.faci good.morning"),
    Other(R.drawable.ic_tab_chat, "");

    private val matchers: List<Regex> by lazy {
        keywords.split(' ').filter { it.isNotBlank() }.map { word ->
            val whole = word.endsWith('.')
            val text = word.removeSuffix(".").split('.').joinToString("\\s+") { Regex.escape(it) }
            Regex("(?<![\\p{L}\\d])$text" + if (whole) "(?![\\p{L}\\d])" else "")
        }
    }

    /** Where this topic's words start in [text]. */
    internal fun places(text: String): List<Int> = matchers.mapNotNull { it.find(text)?.range?.first }
}

/** The topic of a conversation from its title and, for what the title leaves open, its first lines. */
internal fun conversationTopic(title: String, preview: String = ""): ConversationTopic =
    bestTopic(plainWords(title)) ?: bestTopic(plainWords(preview.take(200))) ?: ConversationTopic.Other

private fun bestTopic(text: String): ConversationTopic? = ConversationTopic.entries
    .map { it to it.places(text) }
    .filter { (_, places) -> places.isNotEmpty() }
    .minWithOrNull(compareBy({ (_, places) -> -places.size }, { (_, places) -> places.min() }))
    ?.first

/** Lower case without accents, so "Rețetă", "reteta" and "RETETA" are one word. */
internal fun plainWords(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(ACCENTS, "").replace("ß", "ss")

private val ACCENTS = Regex("\\p{Mn}+")
