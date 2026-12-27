import subprocess,os,shutil,sys
W=os.getcwd(); S=W+'/../rev4a/engine/src/main/cpp'; U='output/UsbAudioOutput.cpp'; D='output/UsbDescriptors.cpp'
M=[('sin mutar',U,'',''),
('al bajar no mira lo ya mandado',U,'want <= v.wanted ? std::min(grid, v.held) : grid','grid'),
('usa sent y no held',U,'std::min(grid, v.held)','std::min(grid, v.sent)'),
('held no sigue a lo aceptado',U,'if (now != kUnknown) held = sent;',''),
('vuelve a subir un paso para averiguar',U,'if (!orderVolume(v, ask)) return false;   // aunque','if (!orderVolume(v, ask + 256)) return false;   // aunque'),
('no repite lo pedido',U,'if (!orderVolume(v, ask)) return false;   // aunque','if (v.sent != ask && !orderVolume(v, ask)) return false;   // aunque'),
('asIs no repite lo pedido',U,'(v.sent == ask || leaving() || orderVolume(v, ask))','true'),
('detener no corta el reenvío',U,'v.sent == ask || leaving() ||','v.sent == ask ||'),
('sin tope de espera',U,'(i == 0 || checkLeft() >= kReadMs)','i < 150'),
('tope de 3 s',U,'kCheckMs = 2000','kCheckMs = 3000'),
('el tope no cuenta el reloj',U,'std::max((int)spent, checkWaits_ * kReadMs)','(void((int)spent), checkWaits_ * kReadMs)'),
('cada unidad con 2 s',U,'kCheckMs / (int)vols_.size()','kCheckMs'),
('todo el tiempo para la primera',U,'checkMs_ += kCheckMs / (int)vols_.size();','checkMs_ = kCheckMs;'),
('sin guardar tiempo para la última espera',U,'checkLeft() > kSure * kReadMs','checkLeft() > 0'),
('sin tiempo decide igual',U,'if (drop < kCoarse) return asIs();',''),
('leaving entre unidades',U,'&v != &vols_.front() && leaving()','false'),
('leaving no corta la lectura',U,'if (!v.answers || leaving())','if (!v.answers)'),
('no recuerda el mínimo',U,'v.bottomed = true;',''),
('el mínimo no se olvida',U,'bottomed &= now >= lowest - slack;',''),
('nunca acepta como mínimo',U,'if (v.lowest >= heard(was) - slack)','if (false)'),
('siempre acepta como mínimo',U,'if (v.lowest >= heard(was) - slack)','if (true)'),
('nunca falla',U,'    v.currentDb = v.seen / (double)kDb;\n    return false;','    v.currentDb = v.seen / (double)kDb;\n    return true;'),
('sin prueba de escala',U,'const bool proven = v.matchHigh - v.matchLow >= std::max(16 * slack, kProof);','const bool proven = true;'),
('la última paciencia no',U,'!moved && !obeys && least < ask','false'),
('el que se movió la última falla igual',U,'if (obeys) return true;',''),
('no busca más abajo',U,'drop < kCoarse && checkLeft()','false && checkLeft()'),
('canal más fuerte',U,'std::max_element(was.each.begin()','std::min_element(was.each.begin()'),
('erratic ignorado',U,'if (turns > 1) { a.erratic = true; break; }',''),
('misma escala siempre',U,'by + step < kSameScale * (wasAt - next)','false'),
('orden anterior no se nota',U,'v.seen == prior ? distrust() :',''),
('basta con que una acepte',U,'ok &= setVolume(v, db)','ok |= setVolume(v, db)'),
('digital cuenta como analógica',D,'if (!e.digital()) analog','if (true) analog'),
('rodeo no se mira',D,'upstream(d, e, ignored, c.entity)','std::find_if(d.entities.begin(), d.entities.end(), [&](const Entity& x) { return &x == c.entity; }) == d.entities.end() ? upstream(d, e, ignored) : Path{}'),
('analógica sin unidad se ignora',D,'else if (o.analog) return {};',''),
('digital sin unidad cuenta',D,'else if (o.analog) return {};','else return {};'),
('loose ignorado',D,'return loose ? std::vector<OutputVolume>{} : out;','return out;'),
]
for n,f,a,b in M:
    if len(sys.argv)>1 and sys.argv[1] not in n: continue
    d=W+'/msrc'; os.makedirs(d,exist_ok=True); subprocess.run(['rsync','-a','--delete',S+'/',d+'/'],check=True) if shutil.which('rsync') else (shutil.rmtree(d),shutil.copytree(S,d))
    s=open(d+'/'+f).read()
    if a:
        if s.count(a)!=1: print(n,'NO ENCONTRADO',s.count(a)); continue
        open(d+'/'+f,'w').write(s.replace(a,b))
    os.utime(d+'/'+f)
    r=subprocess.run(['./vt.sh',d,'mut'],capture_output=True,text=True)
    if 'error' in r.stderr or 'FALLO' in r.stdout: print(n,'NO COMPILA',r.stderr[:300]); continue
    try: r=subprocess.run(['./vt-mut'],capture_output=True,timeout=90); last=r.stdout.decode(errors='replace').strip().split('\n')[-1]
    except subprocess.TimeoutExpired: last='CUELGA'
    print(f'{n:45s} {last}',flush=True)
    for x in (U,D): 
        p='vo-mut/'+os.path.basename(x)[:-4]+'.o'
        if os.path.exists(p): os.remove(p)
