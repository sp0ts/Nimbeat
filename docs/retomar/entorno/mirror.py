# Caché local del espejo oficial de Maven Central de Google. Uso: python3 -I mirror.py (127.0.0.1:8899)
import http.server, os, subprocess, tempfile, time, json
ROOT='/opt/nimbeat-mvn/cache'; miss=set(); import threading; gate=threading.Semaphore(2)
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(self,*a): pass
    def do_HEAD(self): self.go(False)
    def do_GET(self): self.go(True)
    def go(self, body):
        path=self.path.split('?')[0]
        f=os.path.normpath(ROOT+path)
        if not f.startswith(ROOT) or not path.startswith('/maven2/'): return self.send_error(400)
        if not os.path.isfile(f) and path not in miss:
            os.makedirs(os.path.dirname(f),exist_ok=True)
            for i in range(3):
                fd,t=tempfile.mkstemp(dir=os.path.dirname(f)); os.close(fd)
                gate.acquire(); c=subprocess.run(['curl','-sS','-o',t,'-w','%{http_code}','https://maven-central.storage-download.googleapis.com'+path],capture_output=True,text=True).stdout; gate.release()
                if c=='200': os.rename(t,f); break
                os.unlink(t); time.sleep(20 if c=='429' else min(0.3*i,3))
            else: miss.add(path)
        if not os.path.isfile(f):
            self.send_response(404); self.send_header('Content-Length','0'); self.end_headers(); return
        self.send_response(200); self.send_header('Content-Length',str(os.path.getsize(f))); self.end_headers()
        if body:
            with open(f,'rb') as h:
                while (b:=h.read(1<<16)): self.wfile.write(b)
http.server.ThreadingHTTPServer(('127.0.0.1',8899),H).serve_forever()
