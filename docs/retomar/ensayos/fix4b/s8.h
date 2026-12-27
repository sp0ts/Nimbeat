#include "s3body.h"
int main() { // retraso + otra escala: sesiones con música, midiendo contra max(nivel de antes, lo pedido)
  for (int L : {0, 100, 170, 250, 400}) for (double a : {.5, 1., 1.5}) for (double b : {0., 6., 12.}) { int sess = 0, most = 0; double over = 0, ms = 0; std::string ev; long n = 0, tot = 0, rej = 0;
    for (int s = 0; s < 40; ++s) { std::mt19937 g(s); auto U = [&](double x, double y) { return x + (y - x) * (g() / 4294967296.0); };
      Dac d; d.lag = L; d.say = [a, b](double r, double, double, Dac&) { return std::min(0., a * r + b); }; auto u = plug(d); double v = -30; int here = 0; drag(*u, d, -10, v, 500);
      for (int i = 0; i < 30; ++i) { double to = -U(3, 60), m = U(150, 2500); Out o = drag(*u, d, v, to, m); ++tot; rej += o.paused; if (o.over > 1) { static int gr=0; static bool reg=(atexit([]{printf("TOTAL subidas %d\n",gr);}),1); ++gr; ++here; if (o.over > over) { over = o.over; ms = o.overMs; char t[99]; snprintf(t, 99, "de %.0f a %.0f sonó a %.0f", v, to, std::max(v, to) + o.over); ev = t; } } v = to; }
      sess += here > 0; most = std::max(most, here); }
    if (sess || rej) printf("retraso %3d, dice %.1f·real%+.0f: %2d/40 sesiones, hasta %2d de 30 arrastres, máx %4.1f dB %4.0f ms (%s), rechazos %ld/%ld\n", L, a, b, sess, most, over, ms, ev.c_str(), rej, tot); } }
