#!/usr/bin/env bash
set -euo pipefail

APP_DIR="android/app"
JAVA_DIR="$APP_DIR/src/main/java/com/dani/nocturne"
mkdir -p "$JAVA_DIR"

# Enable Kotlin for the native Media3 service/plugin.
cat >> android/build.gradle <<'GRADLE'

buildscript {
    repositories { google(); mavenCentral() }
    dependencies { classpath "org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21" }
}
GRADLE

cat >> "$APP_DIR/build.gradle" <<'GRADLE'

apply plugin: 'kotlin-android'

dependencies {
    implementation "androidx.media3:media3-session:1.6.1"
    implementation "androidx.media3:media3-common:1.6.1"
    implementation "androidx.core:core-ktx:1.15.0"
}
GRADLE

python3 - <<'PY'
from pathlib import Path
p = Path("android/app/src/main/AndroidManifest.xml")
s = p.read_text()
permissions = """
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
    <uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />
    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />
"""
if "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" not in s:
    s = s.replace("<application", permissions + "\n    <application", 1)
service = """
        <service
            android:name="com.dani.nocturne.PlaybackService"
            android:exported="true"
            android:foregroundServiceType="mediaPlayback">
            <intent-filter>
                <action android:name="androidx.media3.session.MediaSessionService" />
            </intent-filter>
        </service>
"""
if "com.dani.nocturne.PlaybackService" not in s:
    s = s.replace("</application>", service + "\n    </application>", 1)
p.write_text(s)
PY

cat > "$JAVA_DIR/MainActivity.java" <<'JAVA'
package com.dani.nocturne;

import android.os.Bundle;
import android.graphics.Color;
import android.view.WindowManager;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(NocturneMediaPlugin.class);
        super.onCreate(savedInstanceState);

        // Mantener visibles las barras de estado y navegación del sistema.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(0);
        getWindow().setStatusBarColor(Color.rgb(12, 12, 12));
        getWindow().setNavigationBarColor(Color.rgb(12, 12, 12));
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
            .show(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars());
    }
}
JAVA

cp android-native/NocturneMediaPlugin.kt "$JAVA_DIR/NocturneMediaPlugin.kt"
cp android-native/native-bridge.js www/native-bridge.js

python3 - <<'PY'
from pathlib import Path
p = Path("www/index.html")
s = p.read_text()
tag = '<script src="./native-bridge.js"></script>'
if tag not in s:
    s = s.replace("</body>", tag + "\n</body>")
p.write_text(s)
PY
