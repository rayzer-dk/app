package dk.musicday.app
object Paging{
 const val MAX_ROWS=1000
 fun offset(cursor:String?)=cursor?.toIntOrNull()?.coerceIn(0,10000)?:0
 fun page(cursor:String?)=(cursor?.toIntOrNull()?:1).coerceIn(1,100)
 fun nextPage(page:Int,total:Int):String?=if(page<total&&page<100)(page+1).toString()else null
 fun nextOffset(offset:Int,raw:Int,limit:Int):String?=if(raw>=limit&&offset+limit<=10000)(offset+limit).toString()else null
 fun <T> append(old:List<T>,fresh:List<T>,key:(T)->String):List<T> = (old+fresh).distinctBy(key).take(MAX_ROWS)
}
