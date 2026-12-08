# libxposed API 102 required rules
-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

# Keep DexKit native JNI methods
-keep class org.luckypray.dexkit.** { *; }
-dontwarn org.luckypray.dexkit.**

# Keep reflection proxy, hook entries & host-launched ModuleActivity
-keep class io.github.bilimisc.xposed.BiliMiscModule { *; }
-keep class io.github.bilimisc.xposed.ZygiskEntry { *; }
-keep class io.github.bilimisc.ui.MainActivity { *; }
