-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod

-keep class cu.picta.adminstudio.core.model.** { *; }
-keepclassmembers class cu.picta.adminstudio.core.model.** { *; }
-dontwarn kotlinx.serialization.**
