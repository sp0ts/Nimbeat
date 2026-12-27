import subprocess,os,shutil,sys
S='/tmp/claude-0/s/419623225895/scratchpad'; W=S+'/rw4a'; N=S+'/rev4a/engine/src/main/cpp'
M=[
('silencio no cuenta','output/UsbAudioOutput.cpp','if (nothing) silenceMs_ += waitMs;',''),
('gone nunca','output/UsbAudioOutput.cpp','return e == ENODEV || e == ESHUTDOWN || e == EBADF;','return false;'),
('deuda de cuadros','output/UsbAudioOutput.cpp','accQ16_ &= 0xFFFF;','accQ16_ -= (uint64_t)frames << 16;'),
('libera urb en curso','output/UsbAudioOutput.cpp','{ u->lost = true; lost_.push_back(std::move(u)); }','{ }'),
('lost entra en la rueda','output/UsbAudioOutput.cpp','if (u->lost) continue;',''),
('tracks sin cambio','output/UsbAudioOutput.cpp',' && now != before',''),
('tracks siempre','output/UsbAudioOutput.cpp','return vol_.tracks && now','return now'),
('redondea arriba','output/UsbAudioOutput.cpp','(want - r.min) / r.step * r.step','(want - r.min + r.step - 1) / r.step * r.step'),
('0 cuenta como prueba','output/UsbAudioOutput.cpp',' && ask != 0',''),
('stopping nunca','output/UsbAudioOutput.cpp','return opening_ && engine_->leaving();','return false;'),
('setInterface a un mudo','output/UsbAudioOutput.cpp','if (active_ && silenceMs_ < kMuteMs)','if (active_)'),
('steady sin mirar sync','output/UsbAudioOutput.cpp','(a.data.syncType() == 2 || a.data.syncType() == 3) && rate','rate'),
('steady sin mirar enteros','output/UsbAudioOutput.cpp',' && rate % perSecond == 0;',';'),
('reintento relleno','output/UsbAudioOutput.cpp','if (error && tries == 1) retries_++;','if (error && tries == 1) { retries_++; fillUrb(*waiting[0]); }'),
('volFor no se mira','output/UsbAudioOutput.cpp','if (terminalOf(*alt_) != volFor_)','if (false)'),
('dither con 0','engine/Engine.cpp','if (gain_ == 0) {','if (false) {'),
('DSD no calla','engine/Engine.cpp','if (muted_.load(std::memory_order_relaxed)) std::fill','if (false) std::fill'),
('mudo al abrir','engine/Engine.cpp','gain_ = gainGoal_ = wantedGain();\n    gainLeft_','gain_ = gainGoal_ = volTarget_.load();\n    gainLeft_'),
('reach siempre','engine/Engine.cpp','return to + 2ull *','return true || to + 2ull *'),
('at sin corregir','engine/Engine.cpp','goal_.offset = at; missedSeeks_++;','missedSeeks_++;'),
('nowhere no calla','decoder/FfmpegDecoder.cpp','if (nowhere_) return false;',''),
('dsf sigue tras fallar','decoder/DsdReader.cpp','{ delivered_ = fmt_.totalFrames; return false; }','return false;'),
('error tras terminar','output/AAudioOutput.cpp','if (self->finished_) return;',''),
('directo n==0 muere','output/DirectOutput.cpp','(n == 0 || n == kInterrupted','(n == kInterrupted'),
('captura no se descarta','output/UsbDescriptors.cpp','if ((c.capture && !c.playback) || (fromMic && !fromUsb)) continue;',''),
('cualquiera sirve','output/UsbDescriptors.cpp','c.serves += playsInto(d, a, upstream(d, unit, ignored));','c.serves += 1;'),
('cubre sin mirar canales','output/UsbDescriptors.h','for (size_t c = 1; c <= channels; ++c) if (!hasVolume(c, uac2)) return false;',''),
]
only=sys.argv[1:] 
for i,(name,f,a,b) in enumerate(M):
    if only and str(i) not in only: continue
    d=f'{W}/mutfull{i}'; shutil.rmtree(d,ignore_errors=True); shutil.copytree(N,d+'/src'); shutil.copytree(W+'/obj-asan',d+'/obj')
    p=d+'/src/'+f; s=open(p).read()
    if a not in s: print(i,name,'NO SE APLICA',flush=True); continue
    open(p,'w').write(s.replace(a,b))
    files=[f] if f.endswith('.cpp') else ['output/UsbDescriptors.cpp','output/UsbAudioOutput.cpp']
    for x in files: os.remove(d+'/obj/'+os.path.basename(x)[:-4]+'.o')
    # solo recompila lo que falta
    for o in os.listdir(d+'/obj'): os.utime(d+'/obj/'+o)
    subprocess.run([W+'/build.sh',d+'/src',d+'/obj','-O1','-g','-fsanitize=address,undefined'],check=True,stdout=subprocess.DEVNULL)
    subprocess.run([W+'/link.sh',d+'/src',d+'/obj','all.cpp',d+'/t','-O1','-g','-fsanitize=address,undefined'],check=True,cwd=W)
    try:
        r=subprocess.run([d+'/t'],capture_output=True,timeout=1500,env={**os.environ,'ASAN_OPTIONS':'detect_leaks=0:halt_on_error=1'}); fails=r.stderr.decode(errors='replace').count('FALLO')
        print(i,name,'-> MUERE' if r.returncode else '-> SOBREVIVE','salida',r.returncode,r.stdout.decode(errors='replace').strip().split('\n')[-1][:80],flush=True)
    except subprocess.TimeoutExpired: print(i,name,'-> MUERE (se cuelga)',flush=True)
    shutil.rmtree(d,ignore_errors=True)
print('FIN')
