set -e
# ---- qualidade da transmissao (mexa aqui se travar) ----
W=1280
H=720
FPS=30
KBPS=2500000
# ---------------------------------------------------------
for N in 1 2 3 4 5 6; do
  if [ ! -s "p$N.txt" ]; then echo "FALTA o arquivo p$N.txt"; exit 1; fi
  if ! grep -q "FIM-P$N" "p$N.txt"; then echo "O arquivo p$N.txt esta CORTADO (nao termina em FIM-P$N)"; exit 1; fi
done
D=proj/app/src/main/java/com/discord2/app
F=$D/MainActivity.kt
mkdir -p $D
: > $F
for N in 1 2 3 4 5; do
  cat "p$N.txt" >> $F
  echo "" >> $F
done
cp p6.txt $D/Volume.kt
sed -i 's#^import io.livekit.android.events.RoomEvent$#import io.livekit.android.events.RoomEvent\nimport io.livekit.android.events.collect#' $F
sed -i 's#^import io.livekit.android.RoomOptions$#&\nimport io.livekit.android.room.track.*\nimport io.livekit.android.room.participant.*#' $F
sed -i "s#^\( *\)dynacast = true,\$#&\n\1screenShareTrackCaptureDefaults = LocalVideoTrackOptions(isScreencast = true, captureParams = VideoCaptureParameters($W, $H, $FPS)),\n\1screenShareTrackPublishDefaults = VideoTrackPublishDefaults(videoEncoding = VideoEncoding($KBPS, $FPS), simulcast = false),#" $F
sed -i 's#createFromScreenShareTrack(screenTrack)$#createFromScreenShareTrack(screenTrack)!!#' $F
sed -i 's#^\( *\)capturer = cap$#&\n\1cap.gain = prefs.getInt("gain_tela", 40) / 100f#' $F
sed -i 's#^\( *\)btnShare = circleBtn(.*toggleShare() }$#&\n\1btnShare.setOnLongClickListener { dialogGanhoTela(this, prefs) { g -> capturer?.gain = g }; true }#' $F
sed -i 's#^\( *\)val pub = p.getTrackPublication(Track.Source.MICROPHONE)$#&\n\1aplicarVolume(prefs, p, nome)#' $F
sed -i 's#^\( *\)atualizarTile(t, nome, pf?.avatar, p.isSpeaking, mutado)$#&\n\1t.root.setOnClickListener { dialogVolume(this, prefs, nome) }#' $F
sed -i 's#^\( *\)top.addView(tvSub)$#&\n\1top.addView(barraGeral(this, prefs))#' $F
sed -i 's#^\( *\)super.onCreate(savedInstanceState)$#&\n\1if (Build.VERSION.SDK_INT >= 29) { (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).setAllowedCapturePolicy(android.media.AudioAttributes.ALLOW_CAPTURE_BY_NONE) }#' $F
sed -i 's#" pessoas na sala")$#" pessoas na sala") + "  (avatar: volume da pessoa | segurar botao de tela: volume da transmissao)"#' $F
for T in "aplicarVolume(prefs, p, nome)" "dialogVolume(this, prefs, nome)" "dialogGanhoTela(this, prefs" "cap.gain = " "barraGeral(this, prefs)" "ALLOW_CAPTURE_BY_NONE" "import io.livekit.android.events.collect" "createFromScreenShareTrack(screenTrack)!!" "screenShareTrackPublishDefaults" "simulcast = false"; do
  grep -qF "$T" $F || { echo "AJUSTE NAO APLICADO: $T"; exit 1; }
done
if grep -n "^ *&" $F; then echo "SOBROU UM & SOLTO NO CODIGO"; exit 1; fi
wc -l $F
