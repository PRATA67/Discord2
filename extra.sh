set -e
D=proj/app/src/main/java/com/discord2/app
F=$D/MainActivity.kt
if [ ! -s p7.txt ] || ! grep -q "FIM-P7" p7.txt; then echo "p7.txt faltando ou cortado"; exit 1; fi
cp p7.txt $D/Stats.kt
sed -i 's#^\( *\)delay(500)$#\1if (sharing and (tick % 4 == 0)) coletarStats(r) { t -> statsTxt = t }\n\1if (!sharing) statsTxt = ""\n&#' $F
sed -i 's#segurar botao de tela: volume da transmissao)"$#&  + (if (statsTxt.isEmpty()) "" else " | " + statsTxt)#' $F
for T in "coletarStats(r)" "statsTxt.isEmpty()"; do
  grep -qF "$T" $F || { echo "AJUSTE NAO APLICADO: $T"; exit 1; }
done
