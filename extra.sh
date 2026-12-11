set -e
D=proj/app/src/main/java/com/discord2/app
F=$D/MainActivity.kt
for N in 7 9; do
  if [ ! -s "p$N.txt" ] || ! grep -q "FIM-P$N" "p$N.txt"; then echo "p$N.txt faltando ou cortado"; exit 1; fi
done
cp p7.txt $D/Stats.kt
cp p9.txt $D/Gate.kt
sed -i 's#^\( *\)inner?.onBuffer(buffer, audioFormat, channelCount, sampleRate, bytesRead, captureTimeNs)$#\1(inner?.onBuffer(buffer, audioFormat, channelCount, sampleRate, bytesRead, captureTimeNs) ?: captureTimeNs)#' $D/Gate.kt
sed -i 's#^\( *\)delay(500)$#\1if (sharing and (tick % 4 == 0)) coletarStats(r) { t -> statsTxt = t }\n\1if (!sharing) statsTxt = ""\n&#' $F
sed -i 's#segurar botao de tela: volume da transmissao)"$#&  + (if (statsTxt.isEmpty()) "" else " | " + statsTxt)#' $F
sed -i 's#noiseSuppression = false,#noiseSuppression = prefs.getBoolean("ns", false),#' $F
sed -i 's#^\( *\)ContextCompat.startForegroundService(this@MainActivity, svcIntent(false))$#&\n\1installGate(r, prefs)#' $F
sed -i 's#private var wrapper: MuteWrapper? = null#private var wrapper: GateWrapper? = null#' $F
sed -i 's#MuteWrapper(cap)#GateWrapper(cap)#' $F
sed -i 's#^\( *\)btnMic = circleBtn(.*toggleMic() }$#&\n\1btnMic.setOnLongClickListener { dialogMic(this, prefs); true }#' $F
sed -i 's#^\( *\)top.addView(barraGeral(this, prefs))$#&\n\1top.addView(barraMic(this, prefs))#' $F
sed -i 's#^\( *\)col.addView(btn("Conex.*showConfig() }, lp(-1, -2).apply {$#\1col.addView(btn(if (prefs.getBoolean("ns", false)) "Cancelamento do Android: LIGADO (abafa a transmissao)" else "Cancelamento do Android: desligado", if (prefs.getBoolean("ns", false)) GREEN else GRAY) { prefs.edit().putBoolean("ns", !prefs.getBoolean("ns", false)).apply(); showHome() }, lp(-1, -2).apply { leftMargin = dp(16); rightMargin = dp(16); topMargin = dp(8) })\n&#' $F
for T in "coletarStats(r)" "statsTxt.isEmpty()" "prefs.getBoolean(\"ns\", false)" "installGate(r, prefs)" "GateWrapper(cap)" "dialogMic(this, prefs)" "barraMic(this, prefs)" "Cancelamento do Android"; do
  grep -qF "$T" $F || { echo "AJUSTE NAO APLICADO: $T"; exit 1; }
done
grep -qF "?: captureTimeNs" $D/Gate.kt || { echo "AJUSTE NAO APLICADO: retorno do filtro"; exit 1; }
