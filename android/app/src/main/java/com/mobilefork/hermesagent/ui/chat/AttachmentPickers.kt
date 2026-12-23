package com.mobilefork.hermesagent.ui.chat

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mobilefork.hermesagent.ui.i18n.LocalChatStrings
import com.mobilefork.hermesagent.ui.i18n.LocalHermesStrings
import java.io.File

/** What the plus button of a message box opens to fetch something from the phone. */
internal class AttachmentPickers(val camera: () -> Unit, val photos: () -> Unit, val files: () -> Unit)

/** The camera, the photos and the files of the phone; each hands back the address of what was picked. */
@Composable
internal fun rememberAttachmentPickers(
    onImage: (String) -> Unit,
    onFile: (String) -> Unit,
    onProblem: (String) -> Unit,
    onCameraOpen: () -> Unit = {},
    onCameraClosed: () -> Unit = {},
): AttachmentPickers {
    val context = LocalContext.current
    val strings = LocalHermesStrings.current
    val words = LocalChatStrings.current
    fun keep(uri: Uri) = runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val images = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            keep(uri)
            onImage(uri.toString())
        }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            keep(uri)
            onFile(uri.toString())
        }
    }
    // The camera app writes a full-size photo into a file of ours. The camera permission is asked for
    // first: the app declares it, so the camera app refuses to start without it.
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = pendingPath?.let(::File)
        pendingPath = null
        onCameraClosed()
        if (taken && file != null && file.length() > 0L) {
            onImage(Uri.fromFile(file).toString())
        } else {
            file?.delete()
            onProblem(strings.cameraCaptureCanceled())
        }
    }
    fun openCamera() {
        val directory = File(context.cacheDir, "hermes-camera").apply { mkdirs() }
        val file = File(directory, "camera-${System.currentTimeMillis()}.jpg")
        runCatching {
            val target = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            pendingPath = file.absolutePath
            onCameraOpen()
            camera.launch(target)
        }.onFailure { error ->
            pendingPath = null
            onCameraClosed()
            onProblem(
                when (error) {
                    is ActivityNotFoundException -> words.cameraUnavailable
                    is SecurityException -> words.cameraPermission
                    else -> strings.cameraAttachFailed(error.message ?: "unknown error")
                },
            )
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else onProblem(words.cameraPermission)
    }
    return AttachmentPickers(
        camera = {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (granted) openCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
        },
        photos = { images.launch(arrayOf("image/*")) },
        files = { files.launch(arrayOf("*/*")) },
    )
}
