package com.glavtvnext.player

import java.io.StringReader
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

const val YOUTUBE_ATOM = "YouTube Atom"
const val YOUTUBE_PAGE = "application/vnd.glavtv.youtube-page"
const val MOSFILM_CHANNEL = "UCEK3tT7DcfWGWJpNEDBdWog"
data class OfficialChannel(val sourceId: String, val title: String, val channelId: String)
val officialChannels = listOf(
    OfficialChannel("mosfilm","Мосфильм",MOSFILM_CHANNEL),
    OfficialChannel("chto_gde_kogda","Что? Где? Когда?","UCfDRjvQuyBA3YT0aXQ0DtLw"),
    OfficialChannel("peredelka","Переделка","UCMCki87naJE-NFYB0Ex5L4g"),
    OfficialChannel("youtube","Одесская киностудия","UCxh_TkSralaVxmsLNYCXeoQ"),
    OfficialChannel("youtube","Киностудия Горького","UCO4955GoiqlIB0yyybBx6KQ"),
    OfficialChannel("youtube","FilmRise Movies","UC8IHAQMuiJdY6ALuhG7iU8Q")
)
val builtinFeeds = officialChannels.map { channel -> Feed(channel.title+" · YouTube",
    "https://www.youtube.com/feeds/videos.xml?channel_id="+channel.channelId,
    YOUTUBE_ATOM, sourceId=channel.sourceId) } + firstChannelFeed + ntvFeed + mosfilmFeed + peredelkaFeeds + radioPotokFeed
fun officialChannelFor(feed: Feed): OfficialChannel? =
    officialChannels.firstOrNull { it.sourceId==feed.sourceId &&
        feed.url=="https://www.youtube.com/feeds/videos.xml?channel_id="+it.channelId }

fun mergeBuiltinFeeds(saved: List<Feed>, disabled: Set<String>): List<Feed> =
    (saved + builtinFeeds.filter { it.id !in disabled }).distinctBy { it.id }

fun youtubeWatchUrl(url: String): Boolean = runCatching {
    val u=URI(url)
    httpsUrl(url) && u.host.equals("www.youtube.com",true) &&
        u.port == -1 && u.path == "/watch" &&
        Regex("v=[A-Za-z0-9_-]{11}").matches(u.rawQuery.orEmpty()) && u.fragment==null
}.getOrDefault(false)

fun parseYoutubeAtom(xml: String, expectedChannel: String): List<Video> {
    require(xml.length <= 8*1024*1024)
    require(expectedChannel.matches(Regex("UC[A-Za-z0-9_-]{22}")))
    require(!Regex("<!\\s*(DOCTYPE|ENTITY)",RegexOption.IGNORE_CASE).containsMatchIn(xml))
    val factory=DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware=true
        isExpandEntityReferences=false
    }
    val builder=factory.newDocumentBuilder()
    builder.setEntityResolver { _,_ -> throw org.xml.sax.SAXException("External entities disabled") }
    val root=builder.parse(InputSource(StringReader(xml))).documentElement
    val atom="http://www.w3.org/2005/Atom"
    val yt="http://www.youtube.com/xml/schemas/2015"
    val media="http://search.yahoo.com/mrss/"
    require(root.localName=="feed" && root.namespaceURI==atom)
    fun Element.value(ns:String, tag:String)=getElementsByTagNameNS(ns,tag).item(0)?.textContent?.trim().orEmpty()
    val entries=root.getElementsByTagNameNS(atom,"entry")
    val category=officialChannels.firstOrNull{it.channelId==expectedChannel}?.title ?: "YouTube"
    val rows=mutableListOf<Video>()
    for(i in 0 until minOf(entries.length,100)){
        val e=entries.item(i) as? Element ?: continue
        if(e.value(yt,"channelId")!=expectedChannel)continue
        val id=e.value(yt,"videoId")
        if(!id.matches(Regex("[A-Za-z0-9_-]{11}")))continue
        val title=e.value(atom,"title").take(250)
        if(title.isBlank())continue
        val url="https://www.youtube.com/watch?v=$id"
        val image=(e.getElementsByTagNameNS(media,"thumbnail").item(0) as? Element)?.getAttribute("url").orEmpty().takeIf {
            httpsUrl(it) && runCatching{URI(it).host in setOf("i.ytimg.com","img.youtube.com")}.getOrDefault(false)
        } ?: youtubeArtwork(url,"hqdefault")
        rows+=Video(videoId(url),title,url,image,category+" · YouTube",description=e.value(media,"description").take(3000),mime=YOUTUBE_PAGE)
    }
    require(rows.isNotEmpty()){"В официальной ленте нет доступных записей"}
    return mergeVideos(rows)
}
