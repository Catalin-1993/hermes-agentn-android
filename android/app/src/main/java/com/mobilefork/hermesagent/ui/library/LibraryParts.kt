package com.mobilefork.hermesagent.ui.library

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.LibraryItem
import com.example.data.model.NotionBlockType
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.library.coverPicture
import com.mobilefork.hermesagent.library.isNote
import java.io.File

/** The icons a page may carry, by the name they are saved under. */
internal val PAGE_ICONS: List<Triple<String, String, Int>> = listOf(
    Triple("Folder", "Folder", R.drawable.ic_page_folder),
    Triple("Book", "Book", R.drawable.ic_page_book),
    Triple("Lightbulb", "Idea", R.drawable.ic_tab_ideas),
    Triple("CheckCircle", "Tasks", R.drawable.ic_page_done),
    Triple("Work", "Project", R.drawable.ic_goal_career),
    Triple("Star", "Star", R.drawable.ic_page_star),
    Triple("Bookmark", "Bookmark", R.drawable.ic_page_bookmark),
    Triple("Tag", "Tag", R.drawable.ic_page_tag),
    Triple("Code", "Code", R.drawable.ic_mk_code),
    Triple("Terminal", "Terminal", R.drawable.ic_app_terminal),
    Triple("Storage", "Database", R.drawable.ic_page_database),
    Triple("AutoAwesome", "Smart", R.drawable.ic_menu_sparkle),
    Triple("Key", "Key", R.drawable.ic_page_key),
    Triple("Shield", "Security", R.drawable.ic_set_shield),
    Triple("Lock", "Private", R.drawable.ic_ui_lock),
    Triple("Rocket", "Launch", R.drawable.ic_page_rocket),
    Triple("AttachFile", "File", R.drawable.ic_page_clip),
    Triple("Link", "Link", R.drawable.ic_page_link),
    Triple("Palette", "Design", R.drawable.ic_set_palette),
    Triple("TableChart", "Table", R.drawable.ic_page_table),
    Triple("FormatQuote", "Quote", R.drawable.ic_page_quote),
    Triple("Travel", "Travel", R.drawable.ic_topic_travel),
    Triple("Home", "Home", R.drawable.ic_topic_home),
    Triple("Food", "Food", R.drawable.ic_topic_food),
    Triple("Finance", "Money", R.drawable.ic_topic_finance),
    Triple("Fitness", "Fitness", R.drawable.ic_topic_fitness),
    Triple("Shopping", "Shopping", R.drawable.ic_topic_shopping),
    Triple("Music", "Music", R.drawable.ic_topic_music),
)

internal val PAGE_EMOJI = listOf("📝", "🚀", "💡", "🎨", "📊", "📄", "💻", "📌", "⚙️", "🌟", "📚", "🎯", "⚡", "🧠", "💼", "🔥", "🔮", "✨", "🤖", "🔍", "📱", "🛠️", "🔒", "🌐", "🧪", "📈", "📐", "📂", "🖊️", "📅", "🏷️", "❤️", "🏠", "✈️", "🍽️", "🛒", "🎵", "🏋️", "🌱", "🎁", "☕", "🎓")

internal const val ICON_NAME = "icon:"

/** The colours a cover may have instead of a picture. The page keeps the place in this list, counted from one. */
internal val COVER_COLORS = listOf(
    listOf(Color(0xFF2B5876), Color(0xFF4E4376)),
    listOf(Color(0xFF00B4DB), Color(0xFF0083B0)),
    listOf(Color(0xFF11998E), Color(0xFF38EF7D)),
    listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)),
    listOf(Color(0xFFF2994A), Color(0xFFF2C94C)),
    listOf(Color(0xFF1F1C2C), Color(0xFF928DAB)),
)

internal val LibraryItem.hasOwnIcon: Boolean get() = iconEmoji.isNotBlank() && iconEmoji != "icon:Description"

internal val LibraryItem.hasCover: Boolean get() = coverPicture != null || coverGradientIndex > 0

/** A page's own icon or sign, or the plain sheet every page starts with. */
@Composable
internal fun PageIcon(icon: String, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = MaterialTheme.colorScheme.onSurface) {
    val drawn = PAGE_ICONS.firstOrNull { ICON_NAME + it.first == icon }?.third ?: R.drawable.ic_tab_note.takeIf { icon.isBlank() || icon.startsWith(ICON_NAME) || icon == "📄" || icon == "📝" }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (drawn != null) Icon(painterResource(drawn), contentDescription = null, tint = tint, modifier = Modifier.fillMaxSize(0.92f))
        else Text(icon, style = LocalTextStyle.current.copy(fontSize = with(LocalDensity.current) { (size * 0.78f).toSp() }, lineHeight = with(LocalDensity.current) { size.toSp() }))
    }
}

/** What an item is shown by in a list. */
@Composable
internal fun ItemIcon(item: LibraryItem, size: Dp = 24.dp) {
    if (item.isNote) PageIcon(item.iconEmoji, size = size)
    else Box(Modifier.size(size), contentAlignment = Alignment.Center) { Icon(painterResource(fileIcon(item)), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxSize(0.92f)) }
}

@DrawableRes
internal fun fileIcon(item: LibraryItem): Int = when (item.fileExtension.lowercase()) {
    "xls", "xlsx", "csv", "tsv", "ods" -> R.drawable.ic_page_table
    "ppt", "pptx", "odp" -> R.drawable.ic_topic_chart
    "mp3", "m4a", "wav", "ogg", "flac", "aac" -> R.drawable.ic_topic_music
    "zip", "rar", "7z", "tar", "gz" -> R.drawable.ic_page_database
    "json", "xml", "py", "kt", "js", "ts", "sh", "html", "css", "yaml", "yml" -> R.drawable.ic_mk_code
    else -> when {
        item.mimeType.startsWith("image/") -> R.drawable.ic_action_image
        item.mimeType.startsWith("video/") -> R.drawable.ic_topic_video
        item.filePath.isBlank() -> R.drawable.ic_page_link
        else -> R.drawable.ic_action_file
    }
}

/** An address of the web or a file of the phone, in the form a picture is loaded from. */
internal fun pictureFrom(address: String): Any = if (address.startsWith("/")) File(address) else if (address.startsWith("file://")) File(address.removePrefix("file://")) else address

/** The cover of a page, filling the room it is given. */
@Composable
internal fun PageCover(item: LibraryItem, modifier: Modifier = Modifier) {
    val picture = item.coverPicture
    if (picture != null) AsyncImage(pictureFrom(picture), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    else if (item.coverGradientIndex > 0) Box(modifier.background(Brush.linearGradient(COVER_COLORS[(item.coverGradientIndex - 1) % COVER_COLORS.size])))
}

/** The kinds of blocks a page is made of, as the menus name them. */
internal class BlockKind(val label: String, @DrawableRes val icon: Int, val type: NotionBlockType)

internal val TEXT_KINDS = listOf(
    BlockKind("Text", R.drawable.ic_page_text, NotionBlockType.PARAGRAPH),
    BlockKind("Heading 1", R.drawable.ic_page_heading, NotionBlockType.HEADING_1),
    BlockKind("Heading 2", R.drawable.ic_page_heading, NotionBlockType.HEADING_2),
    BlockKind("Heading 3", R.drawable.ic_page_heading, NotionBlockType.HEADING_3),
    BlockKind("To-do", R.drawable.ic_page_todo, NotionBlockType.TODO),
    BlockKind("Bulleted list", R.drawable.ic_page_list, NotionBlockType.BULLET_LIST_ITEM),
    BlockKind("Numbered list", R.drawable.ic_page_numbers, NotionBlockType.NUMBERED_LIST_ITEM),
    BlockKind("Quote", R.drawable.ic_page_quote, NotionBlockType.QUOTE),
    BlockKind("Callout", R.drawable.ic_tab_ideas, NotionBlockType.CALLOUT),
    BlockKind("Toggle", R.drawable.ic_page_toggle, NotionBlockType.TOGGLE),
    BlockKind("Code", R.drawable.ic_mk_code, NotionBlockType.CODE),
)
