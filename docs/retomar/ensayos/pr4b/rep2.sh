d=/tmp/claude-0/s/419623225895/scratchpad/pr4b; cd /home/user/Nimbeat; T=app/src/test/java/app/nimbeat/player/PlayerResumeTest.kt
cp $T $d/PRT.bak
python3 $d/carga.py 4 1200 & c=$!
for r in 1..150 151..300; do
sed "s/= (1\.\.16)\.forEach { seed/= ($r).forEach { seed/" $d/PRT.bak > $T
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4b-seed$r.log :app:testDebugUnitTest --tests '*PlayerResumeTest.random*' --rerun --max-workers=2 | grep BUILD; grep -A1 " FAILED$" /opt/nimbeat-logs/pr4b-seed$r.log | cut -c1-900
done; cp $d/PRT.bak $T; kill $c; echo FIN
