package com.glavtvnext.player
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import org.json.JSONArray
class CatalogSnapshotTest{
 @Test fun capturedPublisherDataParsesInApp(){
    val candidates=listOf(File("src/main/assets/catalog-snapshots"),File("app/src/main/assets/catalog-snapshots"))
    val dir=candidates.firstOrNull{File(it,"report.json").isFile}?:return
    val report=JSONArray(File(dir,"report.json").readText())
    val expected=(0 until report.length()).count{report.getJSONObject(it).getString("status")=="captured"}
    var parsed=0
    var entries=0
    for(feed in builtinFeeds){
        val file=File(dir,feed.id+".txt")
        if(!file.isFile)continue
        val rows=parseCatalogSnapshot(feed,file.readText(Charsets.UTF_8))
        assertTrue("Empty parsed catalogue: "+feed.name,rows.isNotEmpty())
        assertTrue(rows.all{it.feedId==feed.id && it.sourceId==feed.sourceId && it.title.isNotBlank()})
        assertTrue(File(dir,feed.id+".date").readText().matches(Regex("""\d{4}-\d{2}-\d{2}""")))
        parsed++
        entries+=rows.size
        println("ANDROID_SNAPSHOT_PARSED: "+feed.name+" "+rows.size)
    }
    assertEquals(expected,parsed)
    println("ANDROID_SNAPSHOT_TOTAL: "+entries+" entries in "+parsed+" feeds")
 }
}
