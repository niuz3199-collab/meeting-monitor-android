# Add project specific ProGuard rules here.
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.sun.mail.** { *; }
-dontwarn com.sun.mail.**
-dontwarn javax.mail.**
