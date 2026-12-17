# The native library calls these static methods by name (tvmirror_jni.c, JNI_OnLoad).
-keep class local.tvmirror.NativeBridge {
    native <methods>;
    static void on*(...);
}
