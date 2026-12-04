package dk.musicday.app

internal object ZkSourceSelection {
 const val PRIMARY = "easyapps"
 // Only native playback sources with an exercised in-app route are listed.
 // Keep legacy adapters available for old library entries, not as selectable catalogs.
 val choices = listOf(PRIMARY to "ЗК", "commons" to "Wikimedia Commons")
 fun selectable(provider:String?)=choices.any { (key,_) -> key==provider }
 fun initial(saved:String?):String=if(saved!=null&&selectable(saved)) saved else PRIMARY
}
