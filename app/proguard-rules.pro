-keep class com.hossam.netmode.service.NetUserService { *; }
-keep class com.hossam.netmode.INetService { *; }
-keepclassmembers class * implements android.os.IInterface { *; }
-keepattributes *Annotation*
# Native bridge: the helper is launched by name through app_process, and this class is called by libadb.
-keep class com.hossam.netmode.bridge.BridgeHelperMain { *; }
-keep class io.github.muntashirakon.crypto.spake2.** { *; }
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**
-dontwarn io.github.muntashirakon.crypto.spake2.**
