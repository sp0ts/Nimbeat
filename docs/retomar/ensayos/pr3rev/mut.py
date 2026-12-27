import subprocess,shutil,os,sys
from concurrent.futures import ThreadPoolExecutor
R='/tmp/claude-0/s/419623225895/scratchpad/pr3rev'
E='engine/src/main/cpp/engine/Engine.cpp';U='engine/src/main/cpp/output/UsbAudioOutput.cpp'
M=[('nada',E,'',''),
('sin permiso estricto',E,'return most >= d.enough || !d.strict || caps.reduceBits ? most : 0;','return most;'),
('exact = mayor',E,'exact == 0 || f.bits < exact','exact == 0 || f.bits > exact'),
('float sin pérdida nunca estricto',E,'{32, kFloatBits, s.lossless}','{32, kFloatBits, false}'),
('float enough 32',E,'{32, kFloatBits, s.lossless}','{32, 32, s.lossless}'),
('fits: basta enough',E,'d.strict ? d.exact : d.enough','d.enough'),
('fits: siempre exact',E,'d.strict ? d.exact : d.enough','d.exact'),
('fits: sin own',E,'return std::min(d.strict ? d.exact : d.enough, own) <=','return own <='),
('fits: ignora cable_',E,'(cable ? cable : wire_.validBits)','wire_.validBits'),
('fits: sin refused',E,'if (w.refused || w.sampleRate','if (w.sampleRate'),
('precision sin conversión',E,'needsConversion(s) ? 32 : s.bitsPerSample','s.bitsPerSample'),
('no reduce si no hay proceso',E,'&& (cable == 0 || s.bits <= cable)',''),
('reduce de más',E,'s.bits <= cable)','s.bits < cable)'),
('etiqueta sin bits',E,'if (cable && precision(s) > cable) j.itemStr("bits");',''),
('etiqueta sentBits',E,'cable ? cable : wire_.validBits).str','wire_.validBits).str'),
('conv a cualquier frecuencia',E,'good.empty() ? all : good','all'),
('remuestrea aunque se ofrezca',E,'offered ? s.sampleRate : convertedRate(s.sampleRate, caps)','convertedRate(s.sampleRate, caps)'),
('seg bits',E,'s.bits = precision(f);','s.bits = 32;'),
('prepare no fija cable',E,'cable_ = wire_.cableBits;','cable_ = 0;'),
('altBits sin tope',U,'return std::min<uint32_t>(a.bitResolution, a.subslot * 8u);','return a.bitResolution;'),
('chooseAlt sin exacto',U,'altBits(a) != w.cableBits || ',''),
('chooseAlt sin paquete',U,' || !fitsPacket(a, w.sampleRate)',''),
('fitsPacket >=',U,'/ frame > rate','/ frame >= rate'),
('formats sin paquete',U,'if (fitsPacket(a, r)) out','out'),
('formats con mono',U,'!a.hasData || a.channels != 2 ||','!a.hasData ||'),
('formats con raw',U,': !a.isPcm() || altBits(a) == 0)',': altBits(a) == 0)'),
('dop en alt chico',U,'wire_.dop && alt_->subslot < 3','false'),
('nativo en alt chico',U,'wire_.nativeDsd ? alt_->subslot != 4','wire_.nativeDsd ? false'),
('cable tope 24',U,'wire_.dop || wire_.nativeDsd ? 0 : bits)','wire_.dop || wire_.nativeDsd ? 0 : std::min(bits,24u))'),
('outBits sin tope',U,'setOutputBits(std::min<uint32_t>(bits, 24)','setOutputBits(bits'),
('outBits siempre 24',U,'setOutputBits(std::min<uint32_t>(bits, 24)','setOutputBits(24'),
('UAC1 raras',U,'rates = a.rates;','rates = {};'),
('shift',U,'shift = 8 * (4 - ss)','shift = ss == 2 ? 8 : 8 * (4 - ss)'),
]
main='''int main(){ char t[]="/tmp/claude-0/s/419623225895/scratchpad/pr3rev/mtXXXXXX"; tmpDir=mkdtemp(t);
testGapless(); testFormatChange(); testUsbFormatMatrix(); testUsbRateAndDepthTogether(); testUsbDitherSpectrum(); testUsbDsdUntouched(); testUsbForcedAlt(); testUsbChains(); testUsbReducedWithVolume(); fprintf(stderr,"RES %d\\n",failures); return failures!=0; }'''
src=open('/home/user/Nimbeat/engine/src/test/cpp/host_tests.cpp').read(); i=src.index('int main() {\n    printf("Pruebas del motor'); open(R+'/rev/mm.cpp','w').write(src[:i]+main)
def go(k):
    n,f,a,b=M[k]; d=f'{R}/mut{k}'; shutil.rmtree(d,ignore_errors=True); shutil.copytree(R+'/new/engine/src/main/cpp',d+'/engine/src/main/cpp')
    p=d+'/'+f; s=open(p).read()
    if a: assert s.count(a)==1,(n,s.count(a)); s=s.replace(a,b); open(p,'w').write(s)
    c=subprocess.run([R+'/rev/cc.sh',d,R+'/rev/mm.cpp',d+'/t'],capture_output=True,text=True)
    if c.returncode: return n+': NO COMPILA '+c.stderr[-300:]
    try: r=subprocess.run([d+'/t'],capture_output=True,text=True,timeout=400); o=r.stderr.strip().split('\n')[-1]; rc=r.returncode
    except subprocess.TimeoutExpired: o='TIMEOUT'; rc=1
    shutil.rmtree(d); return f'{"detectada" if rc else "VIVE"}: {n} ({o[:80]})'
with ThreadPoolExecutor(4) as x:
    for r in x.map(go,range(len(M))): print(r,flush=True)
