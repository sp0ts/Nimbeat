import subprocess,os,shutil,sys,concurrent.futures as cf
S='/tmp/claude-0/s/419623225895/scratchpad/pr4a'; SRC='/home/user/Nimbeat/engine/src'
U='output/UsbAudioOutput.cpp'; D='output/UsbDescriptors.cpp'; E='engine/Engine.cpp'
usb='testUsbTightPacket(); testUsbEndings(); testUsbStumbles();'
vol='testHiMax(); testPlaybackVolumeUnit(); testUsbVolumeSteps(); testUsbVolume();'
seek='testPositionTellsTheTruth(); testSeekNearTheEnd();'
sil='int dsf = makeDsf(4096*3+1000); testSilence(dsf);'
out='testAAudioDies(); testDirectStumbles();'
M=[
(U,'if (active_ && silenceMs_ < kMuteMs)','if (active_)',usb),
(U,'for (auto& u : urbs_) if (u->flying) { u->lost = true; lost_.push_back(std::move(u)); }','',usb),
(U,'for (auto& l : lost_) (void)l.release();','',usb),
(U,'        if (u->lost) continue;\n','',usb),
(U,'(gone(error) || ++tries > kRetries)','gone(error)',usb),
(U,'(gone(error) || ++tries > kRetries)','(++tries > kRetries)',usb),
(U,'(gone(error) || ++tries > kRetries)','true',usb),
(U,'        else if (inflight == 0 && queued == 0) { finished_ = true; break; }','        else if (inflight == 0) { finished_ = true; break; }',usb),
(U,'if (submit(*fbUrb_)) feedbackIn = kFeedbackRetry;','submit(*fbUrb_);',usb),
(U,'    if (p.revents & (POLLHUP | POLLERR | POLLNVAL)) { errno = ENODEV; return -1; }','',usb),
(U,'accQ16_ &= 0xFFFF;','accQ16_ -= (uint64_t)frames << 16;',usb),
(U,'    if (stopping()) { errno = ECANCELED; return -1; }','',usb),
(U,'if (silenceMs_ < kDeadMs) continue;','continue;',usb),
(U,'if (error && tries == 1) retries_++;','if (error && tries == 1) { retries_++; fillUrb(*static_cast<Urb*>(waiting[0]->urb->usercontext)); }',usb),
(U,'rate / perSecond + (steady ? 0 : 1)','rate / perSecond',usb),
(U,' && rate % perSecond == 0;',';',usb),
(U,'v.availa','v.availa',vol) if False else (U,'r.min + (want - r.min) / r.step * r.step','r.min + (want - r.min + r.step / 2) / r.step * r.step',vol),
(U,'want >= r.max ? r.max :','false ? r.max :',vol),
(U,'vol_.tracks = true;',';',vol),
(U,'vol_.tracks && now !=','now !=',vol),(U,' && ask != 0 &&',' &&',vol),(U,'now != before && ','',vol),
(U,'(v < vol_.ranges.front().min || v > vol_.ranges.back().max)','false',vol),
(U,'const int less = vol_.atMost(ask - (now - limit), step);','const int less = ask;',vol),
(U,'loud() && i < kMoving','loud() && i < 0',vol),(U,'step > 1 ? step : kLooseStep','kLooseStep',vol),
(U,'if (terminalOf(*alt_) != volFor_)','if (false)',vol),
(U,'loudest = std::max(loudest, v);','loudest = v;',vol),
(U,'step > 1 ? step : kLooseStep','step',vol),
(D,'linked && usbInput(*linked) ? e == linked : usbInput(*e)','usbInput(*e)',vol),(D,'if (left != 1) out.clear();','',vol),(D,'if ((c.capture && !c.playback) || (fromMic && !fromUsb)) continue;','',vol),(D,'if (!captures || c.playback || fromUsb)','',vol),(D,'f.coversVolume(a.channels, d.uac2)','f.coversVolume(1, d.uac2)',vol),

(D,'if (!out.empty() || (reached && whole)) return out;','if (!out.empty()) return out;',vol),
(D,'return x.serves > y.serves;','return false;',vol),
(E,'if (gain_ == 0) {','if (false) {',sil),
(E,'if (muted_.load(std::memory_order_relaxed)) std::fill(out, out + got * ch, silence);','',sil),
(E,'    const double target = wantedGain();','    const double target = volTarget_.load();',sil),
(E,'            gain_ = gainGoal_ = wantedGain();\n','            gain_ = gainGoal_ = volTarget_.load();\n',sil),
(E,'        startOffset_ = 0;\n        cur_->seek(0);\n','        cur_->seek(0);\n',seek),
(E,'d.seek(sourceUnits(d.format(), (double)at / wire_.sampleRate));','',seek),
(E,'{ goal_.offset = at; missedSeeks_++; }','{ missedSeeks_++; }',seek),
('decoder/DsdReader.cpp','{ delivered_ = fmt_.totalFrames; return false; }','return false;',seek),
('decoder/FfmpegDecoder.cpp','        if (nowhere_) return false;\n','',seek),
(E,'if (s.sampleRate == 0) { w.refused = true; return w; }','',usb),
('output/AAudioOutput.cpp','.boolean("died", error != 0)','.boolean("died", disconnected_.load())',out),
('output/AAudioOutput.cpp','if (self->finished_) return;','',out),
('output/DirectOutput.cpp','(n == 0 || n == kInterrupted || n == kWouldBlock) && waited < kPatienceMs','(n == 0 || n == kInterrupted || n == kWouldBlock)',out),
('output/DirectOutput.cpp','n == kWouldBlock) &&','false) &&',out),
]
def run(k):
    f,a,b,t=M[k]; d=f'{S}/mut/{k}'; shutil.rmtree(d,ignore_errors=True); shutil.copytree(SRC+'/main/cpp',d+'/src/main/cpp')
    p=d+'/src/main/cpp/'+f; s=open(p).read()
    if a not in s: return k,'NO APLICA',a
    open(p,'w').write(s.replace(a,b)); os.makedirs(d+'/t')
    h=open(SRC+'/test/cpp/host_tests.cpp').read(); h=h[:h.index('\nint main() {')]+'\nint main(){ char tmpl[]="/tmp/nimbeat_mutXXXXXX"; tmpDir=mkdtemp(tmpl); '+t+' if(system(("rm -rf \'"+tmpDir+"\'").c_str())){} printf("%d FALLOS\\n",failures); return failures?1:0; }\n'
    open(d+'/t/main.cpp','w').write(h)
    r=subprocess.run([S+'/ht.sh',d+'/src',d+'/bin','-fsanitize=address',d+'/t/main.cpp'],capture_output=True,text=True,env=dict(os.environ,FAKE=SRC+'/test/cpp/fake'))
    if not os.path.exists(d+'/bin'): return k,'NO COMPILA',r.stderr[-300:]
    try:
        r=subprocess.run([d+'/bin'],capture_output=True,text=True,timeout=150); res='muere' if r.returncode else 'SOBREVIVE'
    except subprocess.TimeoutExpired: res='muere (no termina)'
    shutil.rmtree(d,ignore_errors=True)
    return k,res,a[:70]
ks=[int(x) for x in sys.argv[1:]] or range(len(M))
with cf.ThreadPoolExecutor(3) as ex:
    for k,res,a in ex.map(run,ks): print(k,res,repr(a),flush=True)
