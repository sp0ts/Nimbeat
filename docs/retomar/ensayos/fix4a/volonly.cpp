#include "ht.cpp"
int main() { char t[] = "/tmp/claude-0/s/419623225895/scratchpad/fix4a/tmpu_XXXXXX"; tmpDir = mkdtemp(t);
    testUsbEndings(); testPlaybackVolumeUnit(); testUsbVolumeSteps(); testUsbVolumeTrust(); testUsbVolume(); testStopCutsTheVolumeCheck();
    system(("rm -rf '" + tmpDir + "'").c_str()); printf(failures ? "%d FALLOS\n" : "Todo correcto\n", failures); return failures != 0; }
