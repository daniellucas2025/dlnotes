# Regras R8/ProGuard para DL Notes (Release otimizado)
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Room Entities & Database
-keep class com.daniellucas.dlnotes.data.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# Widget & WorkManager Workers
-keep class com.daniellucas.dlnotes.widget.** { *; }
-keep class com.daniellucas.dlnotes.sync.DriveSyncWorker { *; }

# PDFBox Android & FontBox
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.bouncycastle.**
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }

# ML Kit / Google Play Services / Credentials
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.credentials.**

# JXL Coder (JNI native)
-keep class com.awxkee.jxlcoder.** { *; }
-dontwarn com.awxkee.jxlcoder.**

# Compose Rich Editor
-dontwarn com.mohamedrejeb.richeditor.**
