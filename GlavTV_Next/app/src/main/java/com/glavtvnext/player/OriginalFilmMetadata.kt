package com.glavtvnext.player

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

internal val originalFilmMetadataSources=setOf("baskino","filmpalast","goblins","kinovibe","kinobox","kinobd","kodik","videocdn")

private fun Element.value(selector:String)=selectFirst(selector)?.text().orEmpty().trim().take(500)
private fun JSONObject.field(key:String)=opt(key)?.takeUnless{it==JSONObject.NULL || it is JSONArray || it is JSONObject}?.toString()?.trim().orEmpty().take(1000)
private fun yearOf(value:String)=Regex("""(?<!\d)(?:18|19|20)\d{2}(?!\d)""").find(value)?.value.orEmpty()
private fun facts(vararg values:String)=values.filter(String::isNotBlank).distinct().joinToString(" · ").take(1000)
private fun textOnly(raw:String)=Jsoup.parse(raw).text().take(1000)
private fun genreOf(obj:JSONObject):String{
    val a=obj.optJSONArray("genres")?:return obj.field("genres")
    return (0 until minOf(a.length(),12)).mapNotNull{ i->
        when(val v=a.opt(i)){
            is String->v
            is JSONObject->v.field("name").ifBlank{v.field("title")}
            else->null
        }
    }.filter(String::isNotBlank).joinToString(", ").take(500)
}

internal fun parseOriginalFilmMetadata(source:String,body:String):List<ProviderMovie>{
    require(source in originalFilmMetadataSources && body.length<=CatalogTransport.MAX_BYTES)
    val rows=when(source){
        "baskino"->Jsoup.parse(body).select("div.shortpost").take(1000).map{card->
            ProviderMovie(card.selectFirst("img[title]")?.attr("title").orEmpty().trim(),
                card.value(".linline"),yearOf(card.value(".rinline")),rating=card.value(".current-rating"),image=card.posterArtwork())
        }
        "filmpalast"->Jsoup.parse(body).select("#content article").take(1000).map{card->
            val info=card.value("ul.clearfix")
            val year=Regex("""Jahr:\s*(\d{4})""").find(info)?.groupValues?.get(1).orEmpty()
            val rating=Regex("""Imdb:\s*([\d.,]+)""",RegexOption.IGNORE_CASE).find(info)?.groupValues?.get(1).orEmpty()
            ProviderMovie(card.value("h2"),info,year,rating=rating,image=card.posterArtwork())
        }
        "goblins"->Jsoup.parse(body).select(".featured-blog-item").take(1000).map{card->
            val title=card.value("h2")
            ProviderMovie(title,card.value(".result-text").ifBlank{card.value("p")},yearOf(title),card.value(".result-category"),image=card.posterArtwork())
        }
        "kinovibe"->Jsoup.parse(body).select(".custom1-item:not(.p-playlist-item)").take(1000).map{card->
            val title=card.value(".custom1-title").ifBlank{card.value(".top100-name")}.ifBlank{card.value(".custom-t-title")}
            val genre=card.select("div.clearfix").firstOrNull{it.text().startsWith("Жанр:")}?.text()?.removePrefix("Жанр:")?.trim().orEmpty()
            ProviderMovie(title,card.value(".ShortStorySerias"),yearOf(title),genre,image=card.posterArtwork())
        }
        else->{
            val clean=body.trim()
            val a=if(clean.startsWith("["))JSONArray(clean) else {
                val root=JSONObject(clean)
                when(source){
                    "kinobox"->root.getJSONObject("data").getJSONArray("items")
                    "kodik"->root.getJSONArray("results")
                    else->root.getJSONArray("data")
                }
            }
            (0 until minOf(a.length(),1000)).mapNotNull{i->
                val o=a.optJSONObject(i)?:return@mapNotNull null
                if(o.optBoolean("adult") || o.optInt("age",0)>=18 ||
                    o.optJSONObject("restriction")?.field("age")?.removePrefix("age")?.trimEnd('+')?.toIntOrNull()?.let{it>=18}==true)return@mapNotNull null
                when(source){
                    "kinobox"->{
                        val title=o.optJSONObject("title")
                        ProviderMovie(facts(title?.field("russian").orEmpty(),title?.field("original").orEmpty()),
                            textOnly(o.field("description")),yearOf(o.field("year")),genreOf(o),
                            rating=o.optJSONObject("rating")?.optJSONObject("kinopoisk")?.field("value").orEmpty(),
                            image=safeMetadataImage(o.optJSONObject("gallery")?.field("posterUrl").orEmpty()))
                    }
                    "kinobd"->ProviderMovie(facts(o.field("name_russian"),o.field("name_original")),textOnly(o.field("description")),yearOf(o.field("year")),genreOf(o),rating=o.field("rating_kp"))
                    "kodik"->ProviderMovie(o.field("title"),facts(o.optJSONObject("translation")?.field("title").orEmpty(),o.field("last_season").let{if(it.isBlank())"" else "Сезон "+it},o.field("last_episode").let{if(it.isBlank())"" else "Серия "+it}),yearOf(o.field("year")),quality=o.field("quality"))
                    else->ProviderMovie(facts(o.field("title"),o.field("orig_title")),facts(o.field("translation"),o.field("seasons_count").let{if(it.isBlank())"" else "Сезонов: "+it}),yearOf(o.field("year")),quality=o.field("quality"))
                }
            }
        }
    }
    return rows.filter{it.title.isNotBlank() && !explicitlyAdult(it.genre)}.distinct().take(1000)
}
