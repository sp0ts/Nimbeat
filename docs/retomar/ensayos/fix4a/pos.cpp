#include "ht.cpp"
int main() { char t[] = "/tmp/claude-0/s/419623225895/scratchpad/fix4a/tmpp_XXXXXX"; tmpDir = mkdtemp(t); testPositionTellsTheTruth(); system(("rm -rf '" + tmpDir + "'").c_str()); printf("%d fallos\n", failures); return failures != 0; }
