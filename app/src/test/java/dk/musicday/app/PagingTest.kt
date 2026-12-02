package dk.musicday.app
import org.junit.Test
import org.junit.Assert.*
class PagingTest{
 @Test fun offset(){assertEquals("30",Paging.nextOffset(0,30,30));assertEquals("60",Paging.nextOffset(30,30,30));assertNull(Paging.nextOffset(60,12,30));assertEquals(1,Paging.page(null))}
 @Test fun openversePageCount(){assertEquals("2",Paging.nextPage(1,10));assertNull(Paging.nextPage(10,10));assertNull(Paging.nextPage(100,200))}
 @Test fun noDuplicates(){assertEquals(listOf("a","b","c"),Paging.append(listOf("a","b"),listOf("b","c")){it})}
 @Test fun bound(){assertEquals(1000,Paging.append((1..990).map{it.toString()},(980..1200).map{it.toString()}){it}.size)}
}
