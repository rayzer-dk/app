package dk.musicday.app

internal object ZkSourceSelection {
 const val PRIMARY = "easyapps"
 fun initial(saved: String?, migrated: Boolean): String {
  val provider = saved?.takeIf { it.isNotBlank() } ?: return PRIMARY
  // The old default and Z3 website did not represent the native ZK source.
  // An explicit choice made after migration is respected on the next launch.
  return if (!migrated && provider in setOf("auto", "z3")) PRIMARY else provider
 }
}
