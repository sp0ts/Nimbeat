import subprocess,os,shutil,sys,concurrent.futures as cf
src=open('/tmp/claude-0/s/419623225895/scratchpad/pr4a/mut.py').read(); exec(src[:src.index('def run')])
N='/home/user/Nimbeat/engine'; I=f'-I{SRC}/test/cpp/fake -I{N}/ffmpeg/out/host/include -I{N}/soxr/out/host/include'
FL='-std=c++20 -O1 -g -w -fsanitize=address'
B=S+'/mutb'; os.makedirs(B,exist_ok=True)
cpps='engine/Engine engine/Analyzer engine/Converter engine/Transcoder engine/Dsp decoder/FileSource decoder/FfmpegDecoder decoder/DsdReader decoder/OpenDecoder output/UsbDescriptors output/UsbAudioOutput output/ElfSymbols output/AAudioOutput output/DirectOutput'.split()
sh=lambda c:subprocess.run(c,shell=True,capture_output=True,text=True)
sets={'usb':usb,'vol':vol,'seek':seek,'sil':sil,'out':out}
def cc(x):
    r=sh(x); 
    if r.returncode: print(r.stderr[-500:])
jobs=[f'c++ {FL} -I{SRC}/main/cpp {I} -c {SRC}/main/cpp/{c}.cpp -o {B}/{os.path.basename(c)}.o' for c in cpps]
h=open(SRC+'/test/cpp/host_tests.cpp').read(); h=h[:h.index('\nint main() {')]
m='\nint main(int, char** argv){ char tmpl[]="/tmp/nimbeat_mutXXXXXX"; tmpDir=mkdtemp(tmpl); const std::string w=argv[1];\n'
for n,t in sets.items(): m+=f' if (w=="{n}") {{ {t} }}\n'
m+=' if(system(("rm -rf \'"+tmpDir+"\'").c_str())){} return failures?1:0; }\n'
open(B+'/main.cpp','w').write(h+m)
jobs.append(f'c++ {FL} -I{SRC}/main/cpp {I} -c {B}/main.cpp -o {B}/main.o')
with cf.ThreadPoolExecutor(4) as ex: list(ex.map(cc,jobs))
LIB=' '.join(f'{N}/ffmpeg/out/host/lib/lib{x}.a' for x in ('avformat','avcodec','swresample','avutil','opus'))+f' {N}/soxr/out/host/lib/libsoxr.a -lm -lpthread -ldl'
def link(o,skip=None,extra=''): return sh(f'c++ -fsanitize=address {" ".join(f"{B}/{os.path.basename(c)}.o" for c in cpps if c!=skip)} {B}/main.o {extra} {LIB} -o {o}')
name={v:k for k,v in sets.items()}
def test(b,n):
    try: return 'SOBREVIVE' if subprocess.run([b,n],capture_output=True,timeout=170).returncode==0 else 'muere'
    except subprocess.TimeoutExpired: return 'muere (no termina)'
link(B+'/ok'); print('sin mutar',[ (n,test(B+'/ok',n)) for n in sets],flush=True)
def run(k):
    f,a,b,t=M[k]; s=open(SRC+'/main/cpp/'+f).read()
    if a not in s: return k,'NO APLICA',a
    d=f'{B}/{k}'; open(d+'.cpp','w').write(s.replace(a,b))
    r=sh(f'c++ {FL} -I{SRC}/main/cpp {I} -c {d}.cpp -o {d}.o')
    if r.returncode: return k,'NO COMPILA',r.stderr[-200:]
    link(d+'.bin',f[:-4],d+'.o'); x=test(d+'.bin',name[t]); os.remove(d+'.bin')
    return k,x,a[:80]
with cf.ThreadPoolExecutor(3) as ex:
    for r in ex.map(run,[int(x) for x in sys.argv[1:]] or range(len(M))): print(*r,flush=True)
