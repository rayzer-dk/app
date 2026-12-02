package dk.musicday.app
import org.junit.Test
import org.junit.Assert.*
class RulesTest{
 @Test fun duration(){assertEquals("3:05",Rules.duration(185000));assertEquals("0:00",Rules.duration(-1))}
 @Test fun licenses(){assertTrue(Rules.licensed("by-sa"));assertTrue(Rules.licensed("cc0"));assertFalse(Rules.licensed("unknown"))}
 @Test fun download(){val t=Track("a","A",uri="https://example.org/a.mp3",source="Openverse",license="by",sourcePage="https://example.org/a");assertTrue(Rules.canSave(t));assertFalse(Rules.canSave(t.copy(source="Радио")));assertFalse(Rules.canSave(t.copy(uri="http://example.org/a")))}
}
