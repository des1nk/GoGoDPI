# Keep native symbols and daemon bindings
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Android entrypoints
-keep class com.gogodpi.app.MainActivity { *; }
-keep class com.gogodpi.app.service.GoGoVpnService { *; }
-keep class com.gogodpi.app.receiver.BootReceiver { *; }

# Keep enum names persisted in SharedPreferences
-keepclassmembers enum com.gogodpi.app.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    **[] $VALUES;
}
-keep enum com.gogodpi.app.model.DpiStrategy { *; }
-keep enum com.gogodpi.app.model.DnsMode { *; }
-keep enum com.gogodpi.app.model.OperationMode { *; }
-keep enum com.gogodpi.app.model.AppThemeMode { *; }

# Keep coroutines internals cleanly
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**
