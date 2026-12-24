# ML Kit finds these classes by name and creates them by reflection.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
