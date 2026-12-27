set -e
for N in 1 2 3 4; do
  if [ ! -s "q$N.txt" ]; then echo "FALTA o arquivo q$N.txt"; exit 1; fi
  if ! grep -q "FIM-Q$N" "q$N.txt"; then echo "O arquivo q$N.txt esta CORTADO (nao termina em FIM-Q$N)"; exit 1; fi
done
for N in 1 2; do
  if [ ! -s "t$N.txt" ]; then echo "FALTA o arquivo t$N.txt"; exit 1; fi
  if ! grep -q "FIM-T$N" "t$N.txt"; then echo "O arquivo t$N.txt esta CORTADO (nao termina em FIM-T$N)"; exit 1; fi
done
if [ ! -s m.txt ] || ! grep -q "FIM-M" m.txt; then echo "m.txt faltando ou cortado"; exit 1; fi
rm -rf proj2
D=proj2/app/src/main/java/com/discord2/p2p
F=$D/P2P.kt
mkdir -p $D proj2/app/src/main/res/drawable
for N in 1 2 3 4; do
  cat "q$N.txt" >> $F
  echo "" >> $F
done
cat t1.txt t2.txt > $D/Tela.kt
sed -i 's#^import org.webrtc.JavaAudioDeviceModule$#import org.webrtc.audio.JavaAudioDeviceModule#' $F
sed -i 's#private var factory: PeerConnectionFactory? = null#var factory: PeerConnectionFactory? = null#' $F
sed -i 's#private var trilha: AudioTrack? = null#var trilha: AudioTrack? = null#' $F
sed -i 's#private fun publicar(j: JSONObject) {#fun publicar(j: JSONObject) {#' $F
sed -i 's#private fun msg(t: String, para: String?): JSONObject {#fun msg(t: String, para: String?): JSONObject {#' $F
sed -i 's#^\( *\)\.setUseHardwareNoiseSuppressor(true)$#&\n\1.setAudioRecordDataCallback(JavaAudioDeviceModule.AudioRecordDataCallback { _, ch, _, buf -> Tela.mixar(buf, ch) })#' $F
sed -i 's#^\( *\)\.setAudioDeviceModule(m)$#&\n\1.setVideoEncoderFactory(org.webrtc.DefaultVideoEncoderFactory(Tela.egl.eglBaseContext, true, true))\n\1.setVideoDecoderFactory(org.webrtc.DefaultVideoDecoderFactory(Tela.egl.eglBaseContext))#' $F
sed -i 's#^\( *\)trilha?.setEnabled(on)$#\1Tela.setMicRede(trilha, on)#' $F
sed -i 's#^\( *\)"bye" -> remover(de)$#&\n\1"tela" -> Tela.aviso(de, m.optBoolean("on", false))#' $F
sed -i 's#^\( *\)if (t != null) pc.addTrack(t, listOf("s0"))$#&\n\1Tela.preparar(p.id, pc, f)#' $F
sed -i 's#^\( *\)override fun onTrack(t: RtpTransceiver?) {$#&\n\1    Tela.aoReceberTrack(p.id, t)#' $F
sed -i 's#^\( *\)p.estado = "ok"$#&\n\1Tela.reenviar()#' $F
sed -i 's#^\( *\)val p = peers.remove(id) ?: return$#&\n\1Tela.limpar(id)#' $F
sed -i 's#^    fun parar() {$#&\n        Tela.pararTudo()#' $F
sed -i 's#startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)#startForeground(1, n, if (intent?.getBooleanExtra("tela", false) == true) (ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)#' $F
sed -i '/^    private fun dp(v: Int) = /r m.txt' $F
sed -i 's#^\( *\)\.putExtra("mudo", !micOn)$#&\n\1.putExtra("tela", Tela.ativa || Tela.preparando)#' $F
sed -i 's#^\( *\)rede = r$#&\n\1Tela.rede = r\n\1Tela.aoMudarUI = { runOnUiThread { atualizarLista() } }#' $F
sed -i 's#^\( *\)root.addView(top, lp(-1, -2))$#&\n\1root.addView(Tela.videoBox(this, prefs), lp(-1, -2))#' $F
sed -i 's#^\( *\)val btnSair = circleBtn(.*sair() }$#&\n\1val btnTela = circleBtn("🖥", GRAY) { toggleTela() }\n\1Tela.btnRef = btnTela\n\1btnTela.setOnLongClickListener { Tela.dialogGanho(this, prefs); true }#' $F
sed -i 's#^\( *\)ctl.addView(btnMic, .*$#&\n\1ctl.addView(btnTela, lp(dp(56), dp(56)).apply { leftMargin = dp(16); rightMargin = dp(16) })#' $F
sed -i 's#^\( *\)tvSub.text = n.toString() + .*$#&\n\1Tela.atualizarUI()#' $F
sed -i 's#^    private fun sair() {$#&\n        Tela.limparUI()#' $F
for T in "org.webrtc.audio.JavaAudioDeviceModule" "Tela.mixar" "setVideoEncoderFactory" "Tela.setMicRede" "\"tela\" -> Tela.aviso" "Tela.preparar(p.id, pc, f)" "Tela.aoReceberTrack" "Tela.reenviar()" "Tela.limpar(id)" "Tela.pararTudo()" "FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION" "private val capLauncher" "Tela.tela" ; do
  if [ "$T" = "Tela.tela" ]; then continue; fi
  grep -qF "$T" $F || { echo "AJUSTE NAO APLICADO: $T"; exit 1; }
done
for T in "Tela.videoBox" "btnTela" "Tela.atualizarUI()" "Tela.limparUI()" "Tela.rede = r" "Tela.ativa || Tela.preparando" "fun publicar(j: JSONObject)"; do
  grep -qF "$T" $F || { echo "AJUSTE NAO APLICADO: $T"; exit 1; }
done
cd proj2
cat > settings.gradle.kts <<'EOF'
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "discord2p2p"
include(":app")
EOF
cat > build.gradle.kts <<'EOF'
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.1.0" apply false
}
EOF
cat > gradle.properties <<'EOF'
android.useAndroidX=true
org.gradle.jvmargs=-Xmx3g
EOF
cat > app/build.gradle.kts <<'EOF'
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.discord2.p2p"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.discord2.p2p"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
dependencies {
    implementation("io.getstream:stream-webrtc-android:1.3.10")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
}
EOF
cat > app/src/main/res/drawable/ic_notif.xml <<'EOF'
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="M4,4h16v12H4z M8,18h8v2H8z" />
</vector>
EOF
cat > app/src/main/AndroidManifest.xml <<'EOF'
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.CHANGE_NETWORK_STATE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.WAKE_LOCK" />
    <uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
    <application
        android:label="Discord2 P2P"
        android:icon="@drawable/ic_notif"
        android:allowBackup="false"
        android:theme="@android:style/Theme.DeviceDefault.NoActionBar">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:configChanges="orientation|screenSize|keyboardHidden|smallestScreenSize|screenLayout">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <service
            android:name=".CallService"
            android:exported="false"
            android:foregroundServiceType="microphone|mediaProjection" />
    </application>
</manifest>
EOF
