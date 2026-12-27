#include "ht.cpp"
int main() { setvbuf(stdout, nullptr, _IOLBF, 0); int dsf = makeDsf(4096 * 3 + 1000); char t[] = "/tmp/claude-0/s/419623225895/scratchpad/rw4a/tmpu_XXXXXX"; tmpDir = mkdtemp(t);
    testArmedStart(dsf); testSilence(dsf); testPositionTellsTheTruth(); testUsbFormatMatrix(); testUsbRateAndDepthTogether(); testUsbDsdUntouched(); testUsbForcedAlt(); testUsbChains(); testUsbReducedWithVolume(); testUsbTightPacket(); testHiMax(); testUsbEndings(); testUsbStumbles(); testUsbLongListening(); testAAudioDies(); testDirectStumbles(); testPlaybackVolumeUnit(); testUsbVolumeSteps();
    system(("rm -rf '" + tmpDir + "'").c_str()); printf(failures ? "%d FALLOS\n" : "Todo correcto\n", failures); return failures != 0; }
