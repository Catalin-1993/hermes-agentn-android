package com.mobilefork.hermesagent.ui.library

import android.content.Context
import android.content.ContextWrapper
import android.app.Activity
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.model.LibraryItem
import com.mobilefork.hermesagent.library.PageMarkdown
import com.mobilefork.hermesagent.library.fileNameOf
import com.mobilefork.hermesagent.library.pageBlocks

/** The page being laid out for the printer; nothing else holds on to it until the print window has it. */
private var printing: WebView? = null

/** Opens the phone's print window with the page, from which it can also be kept as a PDF. */
internal fun printPage(context: Context, page: LibraryItem): Boolean = runCatching {
    val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.firstOrNull { it is Activity } ?: return false
    val name = fileNameOf(page.title)
    WebView(activity).apply {
        printing = this
        // The page's own pictures are files of the app; its text never runs as a program.
        settings.allowFileAccess = true
        settings.javaScriptEnabled = false
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                runCatching { (activity.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(name, view.createPrintDocumentAdapter(name), PrintAttributes.Builder().build()) }
                printing = null
            }
        }
        loadDataWithBaseURL("file:///android_asset/", PageMarkdown.html(page.title, page.pageBlocks()), "text/html", "utf-8", null)
    }
    true
}.getOrDefault(false)
