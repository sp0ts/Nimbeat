import subprocess,os,shutil,sys
W='/tmp/claude-0/s/419623225895/scratchpad/fix4a'; N='/tmp/claude-0/s/419623225895/scratchpad/rev4a/engine/src/main/cpp'
U='output/UsbAudioOutput.cpp'; D='output/UsbDescriptors.cpp'; E='engine/Engine.cpp'
M=[
('0 y extremos cuentan',U,' || ask == 0 || now == 0 || now <= ranges.front().min || now >= ranges.back().max) return;',') return;'),
('sin cambio cuenta',U,'misleads || now == before ||','misleads ||'),
('coincidió una vez y al subir ni se movió',U,'else if (now < ask && matchHigh - matchLow <= slack) tracks = false;','else {}'),
('el piso cuenta como contradicción',U,'    if (now > ask + slack && now <= floor + slack) return;\n',''),
('proven siempre',U,'const bool proven = v.matchHigh','const bool proven = true || v.matchHigh'),
('proven nunca',U,'const bool proven = v.matchHigh','const bool proven = false && v.matchHigh'),
('una contradicción no borra la prueba',U,'if (now != before) { matchLow = INT16_MAX; matchHigh = INT16_MIN; }','if (now != before) {}'),
('no detecta otra escala',U,'(!proven && by + step < kSameScale * (wasAt - next))','false'),
('no detecta la atrasada',U,'return v.seen == sent ? distrust() : v.accept(','return v.accept('),
('cree al que miente',U,'void distrust() { misleads = true; tracks = false; }','void distrust() { tracks = false; }'),
('no prueba hacia arriba',U,'!moved && last < v.atMost(top, step)','false'),
('no prueba hacia abajo',U,'sent > bottom; drop *= 2','false; drop *= 2'),
('arriba sin tope',U,'const int top = std::min({known + slack + 6 * kDb, v.ranges.back().max, 0});','const int top = std::min(v.ranges.back().max, 0);'),
('arriba desde lo de antes',U,'std::min(known + std::clamp(heard(was) - known, 0, slack), heard(was));','known + std::clamp(heard(was) - known, 0, slack);'),
('piso sin mirar lo más bajo visto',U,'if (moved && v.lowest >= heard(was) - slack) {','if (moved) {'),
('piso no se recuerda',U,'        v.floor = v.seen;\n',''),
('piso siempre',U,'if (moved && v.lowest','if (v.lowest'),
('lo débil también rechaza',U,'    if (moved && !proven) return distrust();\n    LOGE','    LOGE'),
('ruido no se nota',U,'if (turns > 1)','if (false)'),
('temblor es moverse',U,'kJitter = kDb / 4','kJitter = 0'),
('sin espera larga',U,'kSure = 20','kSure = 1'),
('no se mira si llegó tarde',U,'        moved |= turn(was, now) != 0;\n        was = now;\n    }\n    if','        was = now;\n    }\n    if'),
('no vuelve a lo pedido',U,'if (!orderVolume(v, sent = ask)) return false;',''),
('solo el canal 0',U,'(size_t)(std::max_element(was.each.begin(), was.each.end()) - was.each.begin())','0'),
('asked no sube',U,'    asked = std::max(ask, want);\n','    if (asked == INT16_MIN) asked = std::max(ask, want);\n'),
('no corta al leer',U,'if (!v.answers || leaving())','if (!v.answers)'),
('no pregunta antes del reposo',U,'silenceMs_ < kMuteMs && answers())','silenceMs_ < kMuteMs)'),
('nunca reposo',U,'silenceMs_ < kMuteMs && answers())','false)'),
('un error es no contestar',U,'>= 0 || errno != ETIMEDOUT;','>= 0;'),
('pregunta también a un mudo',U,'if (active_ && silenceMs_ < kMuteMs && answers())','if (active_ && answers())'),
('una sola unidad',U,'        if (!any && output.analog) return;\n    }','        if (!any && output.analog) return;\n        break;\n    }'),
('sin rango da igual',U,'        if (!any && output.analog) return;\n',''),
('digital obliga',U,'if (!any && output.analog) return;','if (!any) return;'),
('repite la unidad',U,'if (std::any_of(output.units.begin(), output.units.end(), ready)) continue;',''),
('basta que una acepte',U,'ok &= setVolume(v, db);','ok = setVolume(v, db);'),
('si falla una no manda las otras',U,'ok &= setVolume(v, db);','ok = ok && setVolume(v, db);'),
('confirmed de cualquiera',U,'confirmed &= v.confirmed;','confirmed |= v.confirmed;'),
('el volumen de la más baja',U,'current = std::max(current, v.currentDb);','current = v.currentDb;'),
('analógica sin volumen da igual',D,'else if (isAnalog) return {};',''),
('desconocida da igual',D,'return loose ? std::vector<OutputVolume>{} : out;','return out;'),
('digital es analógica','output/UsbDescriptors.h','return type == 0x0602 || (type >= 0x0605 && type <= 0x060A);','return false;'),
('todo 06xx es digital','output/UsbDescriptors.h','return type == 0x0602 || (type >= 0x0605 && type <= 0x060A);','return type >> 8 == 6;'),
('roto: no mira que llegue a todas',D,'if (all && (!captures','if ((!captures'),
('reach siempre',E,'return to + 2ull *','return true || to + 2ull *'),
('no vuelve a donde iba',E,'d.seek(sourceUnits(d.format(), (double)at / wire_.sampleRate));',''),
]
only=sys.argv[1:]
for i,(name,f,a,b) in enumerate(M):
    if only and str(i) not in only: continue
    d=f'{W}/m'; shutil.rmtree(d,ignore_errors=True); shutil.copytree(N,d+'/src'); os.makedirs(d+'/obj')
    for o in os.listdir(W+'/obj-plain'): shutil.copy2(W+'/obj-plain/'+o,d+'/obj/'+o)
    if name=='cree al que miente': f='output/UsbAudioOutput.h'
    p=d+'/src/'+f; s=open(p).read()
    if s.count(a)!=1: print(i,name,'NO SE APLICA',s.count(a),flush=True); continue
    open(p,'w').write(s.replace(a,b))
    R=W+'/../rev4a/engine'
    files=[f] if f.endswith('.cpp') else ['output/UsbDescriptors.cpp','output/UsbAudioOutput.cpp']
    inc=f'-I{d}/src -I{W} -I{R}/src/test/cpp/fake -I{R}/ffmpeg/out/host/include -I{R}/soxr/out/host/include'
    ok=True
    for x in files:
        ok&=subprocess.run(f"g++ -std=c++20 -O1 -w {inc} -c {d}/src/{x} -o {d}/obj/{os.path.basename(x)[:-4]}.o",shell=True).returncode==0
    if not f.endswith('.cpp'):
        ff=f'{R}/ffmpeg/out/host/lib'
        r=subprocess.run(f"g++ -std=c++20 -O0 -w {inc} {W}/volonly.cpp {d}/obj/*.o {ff}/libavformat.a {ff}/libavcodec.a {ff}/libswresample.a {ff}/libavutil.a {ff}/libopus.a {R}/soxr/out/host/lib/libsoxr.a -lm -lpthread -ldl -o {d}/t",shell=True)
    else:
        ff=f'{R}/ffmpeg/out/host/lib'
        r=subprocess.run(f"g++ {W}/volonly.o {d}/obj/*.o {ff}/libavformat.a {ff}/libavcodec.a {ff}/libswresample.a {ff}/libavutil.a {ff}/libopus.a {R}/soxr/out/host/lib/libsoxr.a -lm -lpthread -ldl -o {d}/t",shell=True)
    if not ok or r.returncode: print(i,name,'NO COMPILA',flush=True); continue
    try:
        r=subprocess.run([d+'/t'],capture_output=True,timeout=300); out=(r.stderr+r.stdout).decode(errors='replace')
        bad=[l for l in out.split('\n') if l and not l.startswith(('USB','  ','[','Todo'))]
        print(i,name,'VIVE' if r.returncode==0 else 'muere: '+(bad[0][:110] if bad else '?'),flush=True)
    except subprocess.TimeoutExpired: print(i,name,'muere (no termina)',flush=True)
