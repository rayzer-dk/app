package com.glavtvnext.player

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

internal val remainingMetadataSources=setOf("antenasport","kadikama","kinokong","kinotochka","livetvru","rufilmtv","voenhronika")
private fun Element.value(selector:String)=selectFirst(selector)?.text().orEmpty().trim().take(500)
private fun yearOf(value:String)=Regex("""(?<!\d)(?:18|19|20)\d{2}(?!\d)""").find(value)?.value.orEmpty()
private fun facts(vararg values:String)=values.map(String::trim).filter(String::isNotBlank).distinct().joinToString(" · ").take(1000)
private fun isAdultAge(value:String)=Regex("""(?:^|\D)(?:18|21)\s*\+""").containsMatchIn(value)
private fun shortTitle(value:String)=value.replace(Regex("""\s*\((?:18|19|20)\d{2}\)\s*$"""),"").trim().take(250)
private fun safeTitle(value:String)=value.trim().take(250).takeUnless{it.isBlank() || "://" in it || explicitlyAdult(it)}
internal fun parseAntenaDirectory(body:String):List<ProviderMovie>{
    require(body.length<=CatalogTransport.MAX_BYTES)
    val a=JSONArray(body)
    return (0 until minOf(a.length(),5000)).mapNotNull{ i->
        val r=a.optJSONArray(i)?:return@mapNotNull null
        val title=safeTitle(r.optString(0))?:return@mapNotNull null
        ProviderMovie(title,r.optString(2).take(100),genre="Телеканалы",country=r.optString(1).take(150))
    }.distinctBy{it.title}
}
internal fun parseRemainingMetadata(source:String,body:String):List<ProviderMovie>{
    require(source in remainingMetadataSources && body.length<=CatalogTransport.MAX_BYTES)
    if(source=="antenasport" && body.trimStart().startsWith("{")){
        val obj=JSONObject(body)
        val channels=obj.optJSONArray("channels")
        if(channels!=null)return (0 until minOf(channels.length(),5000)).mapNotNull{i->
            val row=channels.optJSONObject(i)?:return@mapNotNull null
            val title=safeTitle(row.optString("name"))?:return@mapNotNull null
            if(title=="SCHEDULE")return@mapNotNull null
            ProviderMovie(title,genre="Телеканалы")
        }.distinctBy{it.title}
        return obj.keys().asSequence().take(5000).mapNotNull{k->
            val row=obj.optJSONObject(k)?:return@mapNotNull null
            val title=safeTitle(row.optString("title"))?:return@mapNotNull null
            ProviderMovie(title,row.optString("lang").take(100),genre="Телеканалы",country=row.optString("country").take(150),image=safeMetadataImage(row.optString("image_url")))
        }.distinctBy{it.title}.toList()
    }
    val doc=Jsoup.parse(body)
    val rows=when(source){
        "antenasport"->doc.select(".live-card").take(1000).map{c->
            val strong=c.selectFirst(".live-title strong")
            val title=strong?.ownText().orEmpty().trim().ifBlank{strong?.text().orEmpty()}
            ProviderMovie(title,c.value(".live-tag"),genre=c.value(".live-title small").ifBlank{"Спорт"},kind="Событие")
        }
        "kadikama"->doc.select("a[title]:has(.info-i.new-mark)").take(1000).mapNotNull{c->
            val age=c.value(".info-i.new-mark")
            if(isAdultAge(age))return@mapNotNull null
            ProviderMovie(c.attr("title").trim(),age,genre="Анимация",image=c.posterArtwork())
        }
        "kinokong"->doc.select("#dle-content .owl-item").take(1000).map{c->
            val title=c.value("h2").ifBlank{c.value(".main-sliders-title")}
            ProviderMovie(shortTitle(title),c.value("i"),yearOf(title),c.value("em"),c.value("b"),image=c.posterArtwork(),
                serialInfo=c.value(".main-sliders-season"),kpRating=c.value(".main-sliders-kp").replace(" ",""),imdbRating=c.value(".main-sliders-imdb").replace(" ",""))
        }
        "kinotochka"->doc.select("#dle-content article,article:has(.name):has(.metadata)").take(1000).map{c->
            val title=c.value(".name")
            val serial=c.value(".icon-year").takeIf(::serialLabel).orEmpty().ifBlank{title.substringAfterLast('(',"").substringBefore(')').takeIf(::serialLabel).orEmpty()}
            ProviderMovie(shortTitle(title),facts(c.value(".text"),c.value(".metadata")),yearOf(title).ifBlank{yearOf(c.value(".metadata"))},
                c.value(".category").trimEnd(','),c.value(".icon-hd"),image=c.posterArtwork(),serialInfo=serial,
                kpRating=c.value(".rate-kp"),imdbRating=c.value(".rate"))
        }
        "livetvru"->doc.select("#upcoming table[cellpadding=1][cellspacing=2]").take(1000).map{c->
            val title=c.select("a[href]").firstOrNull{it.text().isNotBlank()}?.text().orEmpty()
            val tour=c.selectFirst("img[alt]")?.attr("alt").orEmpty()
            ProviderMovie(title,facts(c.value(".evdesc"),c.value("a.live")),genre=tour.ifBlank{"Спорт"},image=c.posterArtwork(),kind="Событие")
        }
        "rufilmtv"->doc.select("#content .item-video").take(1000).mapNotNull{c->
            val age=c.value(".label-age")
            if(isAdultAge(age))return@mapNotNull null
            ProviderMovie(c.value(".name-full"),facts(c.value(".tags-full"),age),yearOf(c.value(".name-full")),c.value(".tags-full"),c.value(".label-quality"),image=c.posterArtwork())
        }
        "voenhronika"->doc.select("[id^=entryID]").take(1000).map{c->
            val title=c.value("h2 a").ifBlank{c.value("a")}
            val desc=c.value(".eMessage")
            val details=c.value(".eDetails")
            val category=details.substringAfter("Категория:","").substringBefore('|').trim().take(200)
            val poster=c.select(".eMessage img[src]").firstOrNull{img->
                val src=img.attr("src")
                !src.contains("imdb_02.jpg") && !Regex("""/\d+\.gif$""").containsMatchIn(src) && safeMetadataImage(src).isNotBlank()
            }?.attr("src").orEmpty()
            ProviderMovie(shortTitle(title),facts(desc,details),yearOf(title),category,image=safeMetadataImage(poster))
        }
        else->emptyList()
    }
    return rows.filter{safeTitle(it.title)!=null && !explicitlyAdult(it.genre)}.distinct()
}
