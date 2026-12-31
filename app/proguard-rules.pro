# kotlinx.serialization y Navigation usan los serializadores generados.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class com.negovia.app.** { *** Companion; *** INSTANCE; kotlinx.serialization.KSerializer serializer(...); }
