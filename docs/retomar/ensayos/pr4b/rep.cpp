#define main host_main
#include "/home/user/Nimbeat/engine/src/test/cpp/host_tests.cpp"
#undef main
int main() { char t[] = "/tmp/claude-0/s/419623225895/scratchpad/pr4b/nbXXXXXX"; tmpDir = mkdtemp(t); for (int i = 0; i < 60; ++i) testRepeatOne(); if (system(("rm -rf '" + tmpDir + "'").c_str())) {} printf(failures ? "%d FALLOS\n" : "Todo correcto\n", failures); return failures ? 1 : 0; }
