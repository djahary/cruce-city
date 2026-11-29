# Proguard rules for Cruce City Application

# Keep Hilt and Dagger classes
-keep class dagger.hilt.** { *; }
-keep class * implements dagger.hilt.internal.GeneratedComponent { *; }
-keep class * implements dagger.hilt.internal.GeneratedComponentManager { *; }

# Keep Firebase classes
-keep class com.google.firebase.** { *; }

# Atributos que necesitan Firestore y Gson para leer tipos genericos y anotaciones
-keepattributes Signature, InnerClasses, AnnotationDefault, EnclosingMethod

# Keep Gson
-keep class com.google.gson.** { *; }
-keepattributes *Annotation*
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Keep Glide
# Spec 022: el paquete real de Glide es com.bumptech.glide; las reglas de abajo (com.github.…) no coinciden con nada, estas sí
-keep public class * extends com.bumptech.glide.module.AppGlideModule
-keep class com.cruceelmilagro.app.data.imagenes.CruceGlideModule { *; }
-keep class com.bumptech.glide.GeneratedAppGlideModuleImpl { *; }
-keep public class * extends com.github.bumptech.glide.module.AppGlideModule
-keep public class * extends com.github.bumptech.glide.module.LibraryGlideModule
-keep class com.github.bumptech.glide.** { *; }
-dontwarn com.github.bumptech.glide.**

# Keep our models (vital for Firestore serialization)
-keep class com.cruceelmilagro.app.data.model.** { *; }

# General optimizations
-dontobfuscate
-dontoptimize
