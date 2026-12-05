#!/usr/bin/env bash
set -euo pipefail

APP_DIR="android/app"
PLUGIN_DIR="$APP_DIR/src/main/java/com/dani/nocturne"
mkdir -p "$PLUGIN_DIR"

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
permissions = [
    ('android.permission.INTERNET', ''),
    ('android.permission.POST_NOTIFICATIONS', ''),
    ('android.permission.FOREGROUND_SERVICE', ''),
    ('android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK', ''),
    ('android.permission.READ_MEDIA_AUDIO', ''),
    ('android.permission.READ_EXTERNAL_STORAGE', ' android:maxSdkVersion="32"'),
]
for name, extra in permissions:
    if name not in s:
        s = s.replace("<application", f'    <uses-permission android:name="{name}"{extra} />\n    <application', 1)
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

# Capacitor genera MainActivity usando el appId configurado (en Beta:
# com.dani.nocturne.beta). Hay que modificar ESA actividad, no crear otra
# clase en el paquete de la app original que Android nunca abre.
python3 - <<'PY'
import json
from pathlib import Path

app_id = json.loads(Path("capacitor.config.json").read_text())["appId"]
main_dir = Path("android/app/src/main/java") / app_id.replace(".", "/")
main_dir.mkdir(parents=True, exist_ok=True)
main = main_dir / "MainActivity.java"
main.write_text(f"""package {app_id};

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
import com.dani.nocturne.NocturneMediaPlugin;

public class MainActivity extends BridgeActivity {{
    @Override
    public void onCreate(Bundle savedInstanceState) {{
        registerPlugin(NocturneMediaPlugin.class);
        super.onCreate(savedInstanceState);
    }}
}}
""")
print(f"Plugin registrado en la actividad real: {main}")
PY

cp android-native/NocturneMediaPlugin.kt "$PLUGIN_DIR/NocturneMediaPlugin.kt"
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
