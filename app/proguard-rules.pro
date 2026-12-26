# Keep kotlinx.serialization generated serializers for the model classes.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class com.switchtowork.claudify.data.model.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
