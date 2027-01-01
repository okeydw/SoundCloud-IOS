package com.scd.android

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.UIKit.*
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerMode
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
object IosFiles {
    var root: UIViewController? = null
    private var delegate: PickerDelegate? = null

    internal fun presenter(): UIViewController? {
        var vc = root ?: return null
        while (true) vc = vc.presentedViewController ?: return vc
    }

    fun pick(documentTypes: List<String> = listOf("public.item"), onPicked: (bytes: ByteArray, name: String) -> Unit) {
        val vc = presenter() ?: return
        val picker = UIDocumentPickerViewController(documentTypes = documentTypes, inMode = UIDocumentPickerMode.UIDocumentPickerModeImport)
        val d = PickerDelegate(
            onUrl = { url ->
                delegate = null
                val path = url.path ?: return@PickerDelegate
                AppScope.scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    val bytes = withContext(IoDispatcher) {
                        val size = StreamFiles.sizeOf(path)
                        if (size !in 1L..40L * 1024 * 1024) return@withContext null
                        NSData.dataWithContentsOfURL(url)?.takeIf { it.length == size.toULong() }?.toBytes()
                    }
                    if (bytes != null) onPicked(bytes, url.lastPathComponent ?: "file")
                    else Toasts.show(Strings.get("theme_failed"))
                }
            },
            onCancel = { delegate = null },
        )
        delegate = d
        picker.delegate = d
        vc.presentViewController(picker, animated = true, completion = null)
    }

    fun pickAudioFile(onPicked: (path: String, name: String) -> Unit) {
        val vc = presenter() ?: return
        val types = listOf(
            "public.audio",
            "public.mp3",
            "public.mpeg-4-audio",
            "com.apple.m4a-audio",
            "org.xiph.flac",
            "com.microsoft.waveform-audio",
            "public.aiff-audio",
        )
        val picker = UIDocumentPickerViewController(documentTypes = types, inMode = UIDocumentPickerMode.UIDocumentPickerModeImport)
        val d = PickerDelegate(
            onUrl = { url ->
                delegate = null
                val name = url.lastPathComponent ?: "audio.mp3"
                AppScope.scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    val tempPath = withContext(IoDispatcher) {
                        val scoped = url.startAccessingSecurityScopedResource()
                        try {
                            val src = url.path ?: return@withContext null
                            val dst = NSTemporaryDirectory() + "local_${nowMillis()}_" + name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                            val fm = platform.Foundation.NSFileManager.defaultManager
                            fm.removeItemAtPath(dst, null)
                            if (fm.copyItemAtPath(src, dst, null)) dst else null
                        } finally {
                            if (scoped) url.stopAccessingSecurityScopedResource()
                        }
                    }
                    if (tempPath != null) onPicked(tempPath, name)
                    else Toasts.show(Strings.get("local_audio_failed"))
                }
            },
            onCancel = { delegate = null },
        )
        delegate = d
        picker.delegate = d
        vc.presentViewController(picker, animated = true, completion = null)
    }

    fun share(name: String, bytes: ByteArray) {
        val path = NSTemporaryDirectory() + name
        Fs.writeAtomic(path, bytes)
        shareItem(NSURL.fileURLWithPath(path))
    }

    fun save(name: String, bytes: ByteArray, onDone: (Boolean) -> Unit = {}) {
        val vc = presenter() ?: run { onDone(false); return }
        val path = NSTemporaryDirectory() + name
        Fs.writeAtomic(path, bytes)
        val url = NSURL.fileURLWithPath(path)
        val picker = UIDocumentPickerViewController(uRL = url, inMode = UIDocumentPickerMode.UIDocumentPickerModeExportToService)
        val d = PickerDelegate(
            onUrl = {
                delegate = null
                onDone(true)
            },
            onCancel = {
                delegate = null
                onDone(false)
            },
        )
        delegate = d
        picker.delegate = d
        vc.presentViewController(picker, animated = true, completion = null)
    }

    internal fun shareItem(item: Any) {
        val vc = presenter() ?: return
        val sheet = UIActivityViewController(activityItems = listOf(item), applicationActivities = null)
        sheet.popoverPresentationController?.let { popover ->
            popover.sourceView = vc.view
            popover.sourceRect = vc.view.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 1.0, 1.0) }
        }
        vc.presentViewController(sheet, animated = true, completion = null)
    }

    private fun NSData.toBytes(): ByteArray {
        val size = length.toInt()
        val out = ByteArray(size)
        if (size > 0) out.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
        return out
    }
}

@OptIn(ExperimentalForeignApi::class)
private class PickerDelegate(private val onUrl: (NSURL) -> Unit, private val onCancel: () -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(onUrl)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        onCancel()
    }
}
