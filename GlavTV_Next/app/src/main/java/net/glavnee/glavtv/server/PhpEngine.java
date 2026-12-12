package net.glavnee.glavtv.server;

import android.content.Context;

/** JNI ABI shim; no original Java implementation or provider logic. */
public final class PhpEngine {
    private final String appFilesPath;
    static {
        System.loadLibrary("php");
        System.loadLibrary("php-jni");
    }
    public PhpEngine(Context context) {
        appFilesPath = context.getFilesDir().getAbsolutePath();
    }
    public native String runScript(String script, String query, String scriptDir, String iniDir, String tmpDir);
}
