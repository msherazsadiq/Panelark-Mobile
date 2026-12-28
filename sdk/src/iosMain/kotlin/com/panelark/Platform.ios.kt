@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.panelark

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.panelark.core.HttpReply
import com.panelark.core.Platform
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSession
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.Foundation.writeToFile
import platform.Security.SecKeyCreateWithData
import platform.Security.SecKeyVerifySignature
import platform.Security.kSecAttrKeyClass
import platform.Security.kSecAttrKeyClassPublic
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import platform.Security.kSecKeyAlgorithmECDSASignatureMessageX962SHA256
import platform.UIKit.UIApplication
import platform.posix.memcpy

@Composable
internal actual fun rememberPlatform(): Platform = remember { IosPlatform() }

/** iPhones have no back button. Screens use the arrow in the top bar. */
@Composable
internal actual fun OnBack(enabled: Boolean, run: () -> Unit) {}

internal fun ByteArray.toData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
internal fun NSData.toBytes(): ByteArray = ByteArray(length.toInt()).also { out -> if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) } }

internal class IosPlatform : Platform {
    override val name = "ios"
    override val appVersion = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0"

    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpReply = suspendCancellableCoroutine { next ->
        val address = NSURL.URLWithString(url)
        if (address == null) { next.resumeWithException(IllegalArgumentException("Not an address: $url")); return@suspendCancellableCoroutine }
        val request = NSMutableURLRequest(uRL = address, cachePolicy = NSURLRequestReloadIgnoringLocalCacheData, timeoutInterval = 30.0)
        request.setHTTPMethod(method)
        headers.forEach { (k, v) -> request.setValue(v, forHTTPHeaderField = k) }
        body?.let { request.setHTTPBody(it.toData()) }
        val task = NSURLSession.sharedSession.dataTaskWithRequest(request) { data, response, error ->
            val http = response as? NSHTTPURLResponse
            if (error != null || http == null) next.resumeWithException(Exception(error?.localizedDescription ?: "No answer"))
            else next.resume(HttpReply(http.statusCode.toInt(), data?.toBytes() ?: ByteArray(0), http.valueForHTTPHeaderField("ETag")))
        }
        next.invokeOnCancellation { task.cancel() }
        task.resume()
    }

    /** iOS wants the bare 65-byte point. The published key has a fixed 26-byte header in front of it. */
    override fun isGenuine(bytes: ByteArray, signature: ByteArray, publicKey: ByteArray): Boolean {
        if (publicKey.size != 91) return false
        val point = CFBridgingRetain(publicKey.copyOfRange(26, 91).toData())
        val message = CFBridgingRetain(bytes.toData())
        val mark = CFBridgingRetain(signature.toData())
        val about = CFDictionaryCreateMutable(null, 2, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionaryAddValue(about, kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
        CFDictionaryAddValue(about, kSecAttrKeyClass, kSecAttrKeyClassPublic)
        @Suppress("UNCHECKED_CAST")
        val key = SecKeyCreateWithData(point as CFDataRef?, about, null)
        @Suppress("UNCHECKED_CAST")
        val good = key != null && SecKeyVerifySignature(key, kSecKeyAlgorithmECDSASignatureMessageX962SHA256, message as CFDataRef?, mark as CFDataRef?, null)
        listOf(point, message, mark, about, key).forEach { if (it != null) CFRelease(it) }
        return good
    }

    private fun path(name: String): String {
        val folder = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first() as String + "/panelark"
        NSFileManager.defaultManager.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
        return "$folder/$name"
    }

    override suspend fun load(name: String): String? = withContext(Dispatchers.IO) { NSFileManager.defaultManager.contentsAtPath(path(name))?.toBytes()?.decodeToString() }

    override suspend fun save(name: String, text: String) { withContext(Dispatchers.IO) { text.encodeToByteArray().toData().writeToFile(path(name), atomically = true) } }

    override fun openUrl(url: String) { NSURL.URLWithString(url)?.let { UIApplication.sharedApplication.openURL(it, options = emptyMap<Any?, Any>(), completionHandler = null) } }
}
