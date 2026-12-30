# Shizuku constructs this service reflectively in the privileged process.
-keepclassmembers class com.haoren.focusmode.shizuku.FocusModeUserService {
    public <init>(...);
}
