d=/tmp/claude-0/s/419623225895/scratchpad/pr4b; cd /home/user/Nimbeat; T=app/src/test/java/app/nimbeat/player/PlayerResumeTest.kt
python3 $d/carga.py 5 5000 & c=$!
for i in 1 2 3 4 5; do
[ $i = 1 ] && sed -i 's/= (1\.\.16)\.forEach { seed/= (1..90).forEach { seed/' $T
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4b-rep$i.log :app:testDebugUnitTest --tests 'app.nimbeat.player.Player*' --tests '*SoundGateTest' --tests '*NextTryTest' --tests '*PlaybackServiceTest' --tests '*LoudNoticeTest' --tests '*NimbeatAppTest' --rerun --continue --max-workers=2 | grep -E "BUILD"; grep " FAILED$" /opt/nimbeat-logs/pr4b-rep$i.log
[ $i = 1 ] && git checkout -- $T
done; kill $c; echo FIN
