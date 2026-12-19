# kotlinx-datetime 0.9.0-0.6.x-compat references java.time.zone.ZoneRulesProvider from JvmTimeZone.toString().
# Android ships ZoneRulesProvider from API 26 (minSdk is 34), so the class is present at runtime.
-dontwarn java.time.zone.ZoneRulesProvider
