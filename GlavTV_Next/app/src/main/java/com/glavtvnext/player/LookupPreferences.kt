package com.glavtvnext.player

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

internal val credentialSources = setOf("themoviedb", "kpapiunofficial", "vkt")
internal fun validLookupCredential(source: String, value: String): Boolean = when (source) {
    "themoviedb" -> value.length in 20..4096 && value.matches(Regex("[A-Za-z0-9._~-]+"))
    "vkt" -> value.length in 20..4096 && value.matches(Regex("[A-Za-z0-9._~-]+"))
    "kpapiunofficial" -> value.length in 12..256 && value.matches(Regex("[A-Za-z0-9_-]+"))
    else -> false
}

/** Secrets are encrypted with an Android Keystore key; no plaintext in preferences or logs. */
internal class LookupCredentials(context: Context) {
    private val prefs = context.getSharedPreferences("lookup_credentials", Context.MODE_PRIVATE)
    private val alias = "glavtv.lookup.credentials.v1"

    @Synchronized private fun key(create: Boolean): SecretKey? {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null || !create) return existing
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
        }.generateKey()
    }

    fun save(source: String, value: String) {
        require(validLookupCredential(source, value))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, requireNotNull(key(true)))
        cipher.updateAAD(source.toByteArray(Charsets.UTF_8))
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val data = Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        check(prefs.edit().putString(source, "$iv:$data").commit())
    }

    fun load(source: String): String {
        if (source !in credentialSources) return ""
        val stored = prefs.getString(source, "").orEmpty()
        if (stored.isBlank()) return ""
        return runCatching {
            val parts = stored.split(':', limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, requireNotNull(key(false)),
                GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            cipher.updateAAD(source.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
                .takeIf { validLookupCredential(source, it) }.orEmpty()
        }.getOrDefault("")
    }

    fun clear(source: String) {
        require(source in credentialSources)
        check(prefs.edit().remove(source).commit())
    }
}

internal fun validLookupBookmark(source: String, url: String): Boolean = runCatching {
    val u = URI(url)
    if (!httpsUrl(url) || u.port != -1 || u.fragment != null) return@runCatching false
    val host = u.host.lowercase(java.util.Locale.ROOT)
    val path = u.path
    when (source) {
        in externalVideoSources -> validPublicVideoPage(source,url)
        "imdb" -> host == "www.imdb.com" && Regex("/title/tt[0-9]{7,12}/").matches(path) && u.rawQuery == null
        "worldart" -> host == "www.world-art.ru" &&
            path in setOf("/cinema/cinema.php", "/animation/animation.php") &&
            Regex("id=[0-9]{1,9}").matches(u.rawQuery.orEmpty())
        "themoviedb" -> host == "www.themoviedb.org" && Regex("/movie/[0-9]{1,12}").matches(path) && u.rawQuery == null
        "kinopoisk", "kpapiunofficial" -> host == "www.kinopoisk.ru" && Regex("/film/[0-9]{1,9}/").matches(path) && u.rawQuery == null
        "vkt" -> host == "vkvideo.ru" && Regex("/video-?[0-9]+_[0-9]+").matches(path) && u.rawQuery == null
        "rutube" -> host == "rutube.ru" && Regex("/video/[a-fA-F0-9]{32}/").matches(path) && u.rawQuery == null
        else -> false
    }
}.getOrDefault(false)

internal fun decodeLookupFavorites(source: String, json: String): List<LookupItem> = runCatching {
    require(json.length <= CatalogTransport.MAX_BYTES)
    val array = JSONArray(json)
    (0 until minOf(array.length(), 300)).mapNotNull { i ->
        val item = array.optJSONObject(i) ?: return@mapNotNull null
        val url = item.optString("url")
        val title = item.optString("title").take(250)
        if (!validLookupBookmark(source, url) || title.isBlank()) return@mapNotNull null
        LookupItem(title, url, safeMetadataImage(item.optString("image")), item.optString("description").take(3000))
    }.distinctBy { it.url }
}.getOrDefault(emptyList())

internal fun encodeLookupFavorites(source: String, items: List<LookupItem>): String = JSONArray().apply {
    items.filter { validLookupBookmark(source, it.url) }.distinctBy { it.url }.take(300).forEach {
        put(JSONObject().put("title", it.title.take(250)).put("url", it.url).put("image",safeMetadataImage(it.image)).put("description", it.description.take(3000)))
    }
}.toString()

internal fun toggleLookupFavorite(items: List<LookupItem>, row: LookupItem): List<LookupItem> =
    if (items.any { it.url == row.url }) items.filter { it.url != row.url }
    else (listOf(row) + items).take(300)
