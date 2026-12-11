package com.mobilefork.hermesagent.ui.chat

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.WavingHand
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.ui.graphics.vector.ImageVector
import java.text.Normalizer
import java.util.Locale

/**
 * What a conversation is about, for the icon in front of it. [keywords] are the beginnings of words in
 * English, Romanian and German, written without accents; one that ends in "." must be the whole word.
 * Where two topics fit equally well, the one named first in the text wins.
 */
enum class ConversationTopic(val icon: ImageVector, private val keywords: String) {
    Bug(Icons.Outlined.BugReport, "bug. bugs. buguri error errors eroare erori fix. fixing debug crash conflict rezolv repar problem fehler nu.merge troubleshoot"),
    Weather(Icons.Outlined.WbSunny, "weather vreme. vremea meteo prognoz forecast wetter ploua ploaie rain. temperatur"),
    Food(Icons.Outlined.Restaurant, "recipe retet food mancare cook cooking gatesc gateasc gatit meal meniu dinner lunch breakfast cina pranz mic.dejun restaurant rezept essen kochen ingredient"),
    Fitness(Icons.Outlined.FitnessCenter, "workout fitness gym. sala. antren exercit exercise alerg running muscle muschi training yoga stretch"),
    Health(Icons.Outlined.FavoriteBorder, "health sanat doctor medic medical simptom symptom durere pain. sleep somn dieta diet. vitamin gesund arzt tratament psiholog anxiet stres stress"),
    Travel(Icons.Outlined.Flight, "travel trip. trips calator vacant holiday vacation zbor flight hotel itinerar reise urlaub city.break cazare bilet"),
    Car(Icons.Outlined.DirectionsCar, "car. cars masina auto. automobil vehicle engine motor. anvelope itp. rca. fahrzeug"),
    Music(Icons.Outlined.MusicNote, "music muzic song cantec playlist spotify album. chitar guitar piano pian. musik lied. versuri lyrics"),
    Video(Icons.Outlined.Movie, "video film movie youtube serial netflix tiktok reel clip. clipuri"),
    Image(Icons.Outlined.Image, "image imagin photo poza poze foto picture bild. bilder avatar screenshot captur"),
    Design(Icons.Outlined.Palette, "design logo culoare culori color colour palet figma ui. ux. tema. theme brand layout font"),
    Email(Icons.Outlined.MailOutline, "email e-mail mail. gmail mesaj message inbox scrisoare letter outlook brief newsletter"),
    Calendar(Icons.Outlined.Event, "calendar meeting intalnir programar appointment eveniment event schedule orar. termin reminder aminti zilnic"),
    Finance(Icons.Outlined.AccountBalanceWallet, "finan money bani. banii budget buget invest econom saving salary salariu tax. taxe impozit factur invoice credit bank banc bursa stock actiuni crypto bitcoin eth. portfolio portofoliu geld pret. price cheltui expense"),
    Shopping(Icons.Outlined.ShoppingBag, "shopping cumpar buy. buying kaufen magazin shop. store. emag amazon olx produs product comanda. order. reducer cadou gift"),
    Legal(Icons.Outlined.Gavel, "legal. law. lawyer avocat contract gdpr lege. legea legi. drept. recht proces. termeni terms notar"),
    Security(Icons.Outlined.Lock, "security securit password parol vpn encrypt cript. privacy confidential sicherheit passwort 2fa. hack"),
    Translation(Icons.Outlined.Translate, "translat traduc tradus language limba. limbi. ubersetz gramatic grammar engleza germana english. deutsch"),
    Server(Icons.Outlined.Cloud, "server cloud deploy host. hosting docker aws. supabase kubernetes linux termux vps. nas. domain domeniu dns. retea network wifi pi-hole"),
    Code(Icons.Outlined.Code, "code. coding cod. codul program. programar python java. javascript typescript kotlin react html css. sql. api. github git. commit script repo. repository function functie algorithm website site. webhook programmier npm"),
    Agents(Icons.Outlined.SmartToy, "ai. agent agents chatgpt gpt claude llm. prompt model. modele openrouter gemini openai robot automatiz automation workflow mcp. skill"),
    Phone(Icons.Outlined.PhoneAndroid, "phone telefon android iphone ios. apk. app. apps aplicat application samsung baterie battery handy tablet instal"),
    Data(Icons.Outlined.BarChart, "data. date. chart grafic graph statistic analiz analys analy raport report dashboard excel spreadsheet tabel table csv. kpi diagram"),
    News(Icons.Outlined.Newspaper, "news stiri stire actualitat nachricht politic alegeri election"),
    Learning(Icons.Outlined.School, "learn invat study studi school scoala examen exam. curs. cursuri course lectie lesson teme. homework matemat math fizic physic istorie. history lernen schule universit facultat explain explic"),
    Work(Icons.Outlined.WorkOutline, "job. jobs work. cariera career interviu interview cv. resume munca business afacer client startup marketing sales vanzar arbeit bewerbung office birou"),
    Home(Icons.Outlined.Home, "house. home. casa. apartament apartment chirie rent. mobila furniture gradina garden curat clean wohnung haus. renov plant"),
    Sport(Icons.Outlined.SportsSoccer, "sport fotbal football soccer tenis tennis basket meci. match. liga. champions fussball formula.1"),
    Games(Icons.Outlined.SportsEsports, "game. games joc. jocuri jocul gaming spiel playstation xbox minecraft steam. quiz"),
    People(Icons.Outlined.Groups, "family famil copil copii child children kids parint parent mama. tata. friend prieten relati relationship nunta wedding birthday aniversar geburtstag team. echip"),
    Goals(Icons.Outlined.Flag, "goal obiectiv plan. planul plans planner planific planning ziel habit obicei task. tasks sarcin todo roadmap"),
    Ideas(Icons.Outlined.Lightbulb, "idea ideas idee. idei. brainstorm sugest suggest inspir creativ"),
    Writing(Icons.Outlined.EditNote, "write writing scrie scriu text. texte essay eseu article articol blog poem poez story poveste notes notit note. nota. document pdf. summary rezum summar carte. book. books schreib post. postare"),
    Research(Icons.Outlined.TravelExplore, "research cercet search cauta caut. gasest find. compare compar suche internet web. browser informat info."),
    Greeting(Icons.Outlined.WavingHand, "hello hi. hey salut buna. hallo servus noroc. ce.faci good.morning"),
    Other(Icons.Outlined.ChatBubbleOutline, "");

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
private fun plainWords(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(ACCENTS, "").replace("ß", "ss")

private val ACCENTS = Regex("\\p{Mn}+")
